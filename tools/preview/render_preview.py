#!/usr/bin/env python3
"""WavesRanks tierlist preview renderer.

Renders two PNG previews of the Waves SMP tierlist:

  preview/wavesranks-tierlist.png  - Discord/TickerMaker style tier list
  preview/wavesranks-gui.png       - in-game chest-GUI mockup (page 1)

Usage:
    python render_preview.py [--tierlist PATH] [--demo] [--no-net] [--timeout N]

Tier data comes from --tierlist (a WavesRanks tierlist.yml) when given, otherwise
from the auto-detected server plugin file if it exists and has players, otherwise
from a built-in demo dataset.  Head avatars are downloaded from mc-heads.net
(then minotar.net) and cached under tools/preview/cache/; on any network failure a
placeholder head is drawn instead.  Never crashes on network errors.
"""

from __future__ import annotations

import argparse
import io
import re
import sys
import urllib.error
import urllib.parse
import urllib.request
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path

from PIL import Image, ImageDraw, ImageFont

# --------------------------------------------------------------------------
# Tier model (fixed order, top -> bottom)
# --------------------------------------------------------------------------

TIER_ORDER = [
    "S",
    "High A", "Low A",
    "High B", "Low B",
    "High C", "Low C",
    "High D", "Low D",
    "High E", "Low E",
    "High F", "Low F",
]

TIER_HEX = {
    "S":      "#a27ef5",
    "High A": "#5b8def",
    "Low A":  "#9bc1ff",
    "High B": "#4fc3d0",
    "Low B":  "#93e0e8",
    "High C": "#58c96a",
    "Low C":  "#9be8a5",
    "High D": "#e6d84f",
    "Low D":  "#f5efa0",
    "High E": "#eb9a45",
    "Low E":  "#f7c992",
    "High F": "#e05656",
    "Low F":  "#f2a0a0",
}

# Approximate Minecraft stained-glass colours for the chest GUI mockup.
GLASS_HEX = {
    "S":      "#9a5bd6",  # purple
    "High A": "#3d56c9",  # blue
    "Low A":  "#6ab6e8",  # light_blue
    "High B": "#158f9c",  # cyan
    "Low B":  "#6ab6e8",  # light_blue
    "High C": "#4f7d33",  # green
    "Low C":  "#71b53a",  # lime
    "High D": "#f5d63d",  # yellow
    "Low D":  "#f5d63d",  # yellow
    "High E": "#f08519",  # orange
    "Low E":  "#f08519",  # orange
    "High F": "#f03e3e",  # red
    "Low F":  "#f1a7b5",  # pink
}

# --------------------------------------------------------------------------
# Paths
# --------------------------------------------------------------------------

SCRIPT_DIR = Path(__file__).resolve().parent
PROJECT_ROOT = SCRIPT_DIR.parents[1]          # ...\WavesRanks
OUT_DIR = PROJECT_ROOT / "preview"
CACHE_DIR = SCRIPT_DIR / "cache"
AUTO_TIERLIST = PROJECT_ROOT / "server" / "plugins" / "WavesRanks" / "tierlist.yml"

# --------------------------------------------------------------------------
# Built-in demo dataset (used when no real tierlist data is available)
# --------------------------------------------------------------------------

DEMO_TIERS = {
    "S":      ["Notch", "Dinnerbone", "jeb_"],
    "High A": ["Grumm", "deadmau5", "C418"],
    "Low A":  ["WavesCaptain", "TideTurner"],
    "High B": ["CoralKing", "ReefRunner", "KelpForest"],
    "Low B":  ["DeepDiver", "ShellShocker"],
    "High C": ["SandbarSam", "FoamPilot"],
    "Low C":  ["NautilusNed", "MantaMike"],
    "High D": ["DriftwoodDan", "BubbleBaz"],
    "Low D":  ["SeaBreeze"],
    "High E": ["PebblePete"],
    "Low E":  ["Kelpy"],
    "High F": ["SandyShores"],
    "Low F":  ["SmallFry"],
}

# --------------------------------------------------------------------------
# Small helpers
# --------------------------------------------------------------------------


def hex_to_rgb(value: str) -> tuple:
    value = value.lstrip("#")
    return tuple(int(value[i:i + 2], 16) for i in (0, 2, 4))


def mix(color_a, color_b, factor: float) -> tuple:
    """Blend colour_a towards colour_b by factor (0..1)."""
    return tuple(
        round(a + (b - a) * factor) for a, b in zip(color_a, color_b)
    )


def text_color_for(bg_hex: str) -> str:
    """Contrast-appropriate text colour for a background colour."""
    r, g, b = hex_to_rgb(bg_hex)
    luminance = (0.299 * r + 0.587 * g + 0.114 * b) / 255.0
    return "#1b1c1e" if luminance > 0.6 else "#ffffff"


_FONT_PATHS_BOLD = [
    r"C:\Windows\Fonts\segoeuib.ttf",
    r"C:\Windows\Fonts\arialbd.ttf",
]
_FONT_PATHS_REGULAR = [
    r"C:\Windows\Fonts\segoeui.ttf",
    r"C:\Windows\Fonts\arial.ttf",
]


def load_font(size: int, bold: bool = False) -> ImageFont.FreeTypeFont:
    paths = _FONT_PATHS_BOLD if bold else _FONT_PATHS_REGULAR
    for path in paths:
        try:
            return ImageFont.truetype(path, size)
        except OSError:
            continue
    try:
        return ImageFont.load_default(size=size)
    except TypeError:  # very old Pillow
        return ImageFont.load_default()


def fit_font(draw: ImageDraw.ImageDraw, text: str, max_width: int,
             start_size: int, bold: bool = True, min_size: int = 8) -> ImageFont.FreeTypeFont:
    """Largest font <= start_size whose text fits max_width."""
    size = start_size
    while size > min_size:
        font = load_font(size, bold=bold)
        if draw.textlength(text, font=font) <= max_width:
            return font
        size -= 1
    return load_font(min_size, bold=bold)


def draw_centered(draw: ImageDraw.ImageDraw, cx: float, cy: float, text: str,
                  font: ImageFont.FreeTypeFont, fill,
                  stroke_width: int = 0, stroke_fill=None) -> None:
    bbox = draw.textbbox((0, 0), text, font=font, stroke_width=stroke_width)
    w = bbox[2] - bbox[0]
    h = bbox[3] - bbox[1]
    draw.text((cx - w / 2 - bbox[0], cy - h / 2 - bbox[1]), text, font=font,
              fill=fill, stroke_width=stroke_width, stroke_fill=stroke_fill)


# --------------------------------------------------------------------------
# Tierlist parsing (YAML-ish; PyYAML used when available)
# --------------------------------------------------------------------------


def parse_tierlist_text(text: str) -> dict:
    """Fallback indentation-based parser for tierlist.yml.

    Understands:
        tiers:
          S: []
          High A:
            - Notch
    Missing tiers stay absent (filled in later), unknown tiers are ignored later.
    """
    tiers: dict = {}
    current = None
    root_seen = False

    for raw in text.splitlines():
        # Strip full-line comments and trailing " #" comments (not names).
        if not raw.strip() or raw.lstrip().startswith("#"):
            continue
        line = re.sub(r"\s+#.*$", "", raw).rstrip()
        if not line.strip():
            continue

        indent = len(line) - len(line.lstrip(" "))
        content = line.strip()

        if content.startswith("- "):
            item = content[2:].strip().strip("\"'")
            if current is not None and item:
                tiers.setdefault(current, []).append(item)
            continue

        match = re.match(r"^(.*?):\s*(.*)$", content)
        if not match:
            continue
        key = match.group(1).strip().strip("\"'")
        value = match.group(2).strip()

        if indent == 0 and key in ("tiers", "tierlist", "players"):
            # Root mapping key.
            root_seen = True
            current = None
            continue

        if value in ("", "[]", "[ ]", "{}"):
            current = key
            tiers.setdefault(key, [])
        elif value.startswith("[") and value.endswith("]"):
            # Inline list:  S: [Notch, jeb_]
            current = key
            items = [i.strip().strip("\"'") for i in value[1:-1].split(",")]
            tiers[key] = [i for i in items if i]
        else:
            # Scalar value: treat as a single player.
            current = key
            tiers.setdefault(key, []).append(value.strip("\"'"))

    if not root_seen and not tiers:
        return {}
    return tiers


def load_tierlist(path: Path) -> dict:
    """Parse a tierlist.yml into {tier: [players]} using only known tiers."""
    try:
        text = path.read_text(encoding="utf-8-sig")
    except OSError as exc:
        print(f"[tierlist] cannot read {path}: {exc}")
        return {}

    raw = None
    try:  # optional PyYAML
        import yaml  # type: ignore
        loaded = yaml.safe_load(text)
        if isinstance(loaded, dict):
            tiers = loaded.get("tiers", loaded)
            if isinstance(tiers, dict):
                raw = tiers
    except Exception:
        raw = None
    if raw is None:
        raw = parse_tierlist_text(text)

    # Keep known tiers only, deduplicate names case-insensitively.
    seen: set = set()
    result: dict = {}
    for tier in TIER_ORDER:
        names = raw.get(tier, []) if isinstance(raw, dict) else []
        if isinstance(names, str):
            names = [names]
        if not isinstance(names, (list, tuple)):
            continue
        kept = []
        for name in names:
            name = str(name).strip()
            if not name:
                continue
            key = name.lower()
            if key in seen:
                continue
            seen.add(key)
            kept.append(name)
        if kept:
            result[tier] = kept
    return result


def count_players(tiers: dict) -> int:
    return sum(len(v) for v in tiers.values())


# --------------------------------------------------------------------------
# Head avatars
# --------------------------------------------------------------------------

HEAD_SOURCES = [
    "https://mc-heads.net/avatar/{name}/64",
    "https://minotar.net/helm/{name}/64.png",
]

def _http_get(url: str, timeout: float) -> bytes:
    request = urllib.request.Request(
        url, headers={"User-Agent": "WavesRanks-Preview/1.0"}
    )
    with urllib.request.urlopen(request, timeout=timeout) as response:
        return response.read()


def _decode_head(data: bytes) -> Image.Image | None:
    try:
        image = Image.open(io.BytesIO(data))
        image.load()
        if image.width < 8 or image.height < 8:
            return None
        return image.convert("RGBA")
    except Exception:
        return None


def placeholder_head(name: str) -> Image.Image:
    """Skin-like rounded square with the player's first letter."""
    palette = ["#d9a066", "#c68642", "#8d5524", "#f1c27d", "#e0ac69", "#a56b46"]
    seed = sum(ord(c) for c in name.lower()) or 1
    tone = hex_to_rgb(palette[seed % len(palette)])
    hair = mix(tone, (0, 0, 0), 0.45)

    size = 64
    image = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    draw = ImageDraw.Draw(image)
    draw.rounded_rectangle([2, 2, size - 3, size - 3], radius=10, fill=tone)
    # Simple hair band + face hint so it reads as a head.
    draw.rounded_rectangle([2, 2, size - 3, 20], radius=10, fill=hair)
    draw.rectangle([2, 12, size - 3, 20], fill=hair)
    letter = name.strip()[:1].upper() or "?"
    draw_centered(draw, size / 2, size / 2 + 6, letter,
                  load_font(30, bold=True), fill=mix(tone, (0, 0, 0), 0.6),
                  stroke_width=1, stroke_fill=(255, 255, 255, 90))
    return image


def load_cached_head(name: str) -> Image.Image | None:
    path = CACHE_DIR / f"{name.lower()}.png"
    if not path.exists():
        return None
    try:
        image = Image.open(path)
        image.load()
        return image.convert("RGBA")
    except Exception:
        try:
            path.unlink()  # corrupt cache entry
        except OSError:
            pass
        return None


def fetch_head(name: str, timeout: float, use_net: bool) -> tuple:
    """Return (image, source) where source is cache|mc-heads|minotar|placeholder."""
    cached = load_cached_head(name)
    if cached is not None:
        return cached, "cache"

    if use_net:
        quoted = urllib.parse.quote(name)
        for source, template in zip(("mc-heads", "minotar"), HEAD_SOURCES):
            try:
                data = _http_get(template.format(name=quoted), timeout)
            except Exception:
                continue
            image = _decode_head(data)
            if image is None:
                continue
            if image.size != (64, 64):
                image = image.resize((64, 64), Image.LANCZOS)
            try:
                CACHE_DIR.mkdir(parents=True, exist_ok=True)
                image.save(CACHE_DIR / f"{name.lower()}.png", format="PNG")
            except OSError:
                pass
            return image, source

    return placeholder_head(name), "placeholder"


def load_heads(names: list, timeout: float, use_net: bool, workers: int = 8) -> tuple:
    """Download/load all heads concurrently. Returns (dict name->image, stats)."""
    heads: dict = {}
    stats = {"cache": 0, "mc-heads": 0, "minotar": 0, "placeholder": 0}
    unique = list(dict.fromkeys(names))
    if not unique:
        return heads, stats

    with ThreadPoolExecutor(max_workers=min(workers, len(unique))) as pool:
        results = pool.map(lambda n: fetch_head(n, timeout, use_net), unique)
        for name, (image, source) in zip(unique, results):
            heads[name] = image
            stats[source] = stats.get(source, 0) + 1
    return heads, stats


# --------------------------------------------------------------------------
# Output 1: tierlist.png (Discord/TierMaker style)
# --------------------------------------------------------------------------

TL_MARGIN = 28
TL_HEADER_H = 84
TL_ROW_H = 76
TL_ROW_GAP = 8
TL_LABEL_W = 144
TL_HEAD = 64
TL_HEAD_GAP = 6
TL_PAD = 10
TL_MAX_HEADS = 8
TL_BADGE_W = 48


def render_tierlist(tiers: dict, heads: dict) -> Image.Image:
    strip_w = TL_PAD + TL_MAX_HEADS * TL_HEAD + (TL_MAX_HEADS - 1) * TL_HEAD_GAP \
        + 8 + TL_BADGE_W + TL_PAD
    width = TL_MARGIN + TL_LABEL_W + strip_w + TL_MARGIN
    height = TL_MARGIN + TL_HEADER_H + 13 * (TL_ROW_H + TL_ROW_GAP) \
        - TL_ROW_GAP + TL_MARGIN

    image = Image.new("RGBA", (width, height), hex_to_rgb("#111214"))
    draw = ImageDraw.Draw(image)

    # Header.
    title_font = load_font(34, bold=True)
    draw.text((TL_MARGIN, TL_MARGIN + 12), "Waves SMP Tierlist",
              font=title_font, fill="#ffffff")
    subtitle = "13 tiers  ·  waves SMP"
    sub_font = load_font(15, bold=False)
    sub_w = draw.textlength(subtitle, font=sub_font)
    draw.text((width - TL_MARGIN - sub_w, TL_MARGIN + 34), subtitle,
              font=sub_font, fill="#8a8d93")

    y = TL_MARGIN + TL_HEADER_H
    for tier in TIER_ORDER:
        color_hex = TIER_HEX[tier]
        color = hex_to_rgb(color_hex)
        text_color = text_color_for(color_hex)

        # Label cell (rounded on the left).
        draw.rounded_rectangle(
            [TL_MARGIN, y, TL_MARGIN + TL_LABEL_W, y + TL_ROW_H],
            radius=14, fill=color, corners=(True, False, False, True))
        label_font = fit_font(draw, tier, TL_LABEL_W - 16, 26, bold=True)
        draw_centered(draw, TL_MARGIN + TL_LABEL_W / 2, y + TL_ROW_H / 2,
                      tier, label_font, fill=text_color)

        # Row strip (rounded on the right).
        strip_x0 = TL_MARGIN + TL_LABEL_W
        strip_x1 = strip_x0 + strip_w
        draw.rounded_rectangle(
            [strip_x0, y, strip_x1, y + TL_ROW_H],
            radius=14, fill=hex_to_rgb("#2b2d31"), corners=(False, True, True, False))

        names = tiers.get(tier, [])
        shown = names[:TL_MAX_HEADS]
        head_y = y + (TL_ROW_H - TL_HEAD) // 2
        for index, name in enumerate(shown):
            head = heads.get(name) or placeholder_head(name)
            if head.size != (TL_HEAD, TL_HEAD):
                head = head.resize((TL_HEAD, TL_HEAD), Image.LANCZOS)
            x = strip_x0 + TL_PAD + index * (TL_HEAD + TL_HEAD_GAP)
            image.alpha_composite(head, (x, head_y))

        overflow = len(names) - len(shown)
        if overflow > 0:
            badge_x0 = strip_x1 - TL_PAD - TL_BADGE_W
            badge_x1 = strip_x1 - TL_PAD
            cy = y + TL_ROW_H / 2
            draw.rounded_rectangle(
                [badge_x0, cy - 15, badge_x1, cy + 15],
                radius=8, fill=hex_to_rgb("#1a1b1e"),
                outline=color, width=2)
            badge_font = load_font(17, bold=True)
            draw_centered(draw, (badge_x0 + badge_x1) / 2, cy,
                          f"+{overflow}", badge_font, fill="#ffffff")

        y += TL_ROW_H + TL_ROW_GAP

    return image.convert("RGB")


# --------------------------------------------------------------------------
# Output 2: gui.png (chest GUI mockup)
# --------------------------------------------------------------------------

GUI_SCALE = 2
GUI_SLOT = 54 * GUI_SCALE              # 108 px
GUI_COLS = 9
GUI_ROWS = 6
GUI_HEADER_H = 72
GUI_MARGIN = 12
GUI_FOOTER_H = 52
GUI_TIERS_PER_PAGE = 5

GUI_SLOT_FILL = hex_to_rgb("#3f4145")
GUI_SLOT_LIGHT = hex_to_rgb("#4d5054")
GUI_SLOT_DARK = hex_to_rgb("#2e3033")
GUI_BG = hex_to_rgb("#15161a")
GUI_FILLER = hex_to_rgb("#8f9296")      # gray glass


def _slot_box(col: int, row: int) -> tuple:
    x0 = GUI_MARGIN + col * GUI_SLOT
    y0 = GUI_HEADER_H + row * GUI_SLOT
    return x0, y0, x0 + GUI_SLOT, y0 + GUI_SLOT


def _draw_slot(draw: ImageDraw.ImageDraw, box: tuple, fill=GUI_SLOT_FILL) -> None:
    x0, y0, x1, y1 = box
    draw.rectangle(box, fill=fill)
    draw.line([(x0, y0), (x1 - 1, y0)], fill=GUI_SLOT_LIGHT, width=2)
    draw.line([(x0, y0), (x0, y1 - 1)], fill=GUI_SLOT_LIGHT, width=2)
    draw.line([(x1 - 1, y0), (x1 - 1, y1 - 1)], fill=GUI_SLOT_DARK, width=2)
    draw.line([(x0, y1 - 1), (x1 - 1, y1 - 1)], fill=GUI_SLOT_DARK, width=2)


def _draw_glass_block(image: Image.Image, box: tuple, color_hex: str) -> None:
    """Stained-glass-pane style block drawn inside a slot box."""
    draw = ImageDraw.Draw(image)
    x0, y0, x1, y1 = box
    inset = 7
    bx0, by0, bx1, by1 = x0 + inset, y0 + inset, x1 - inset, y1 - inset
    color = hex_to_rgb(color_hex)
    draw.rectangle([bx0, by0, bx1, by1], fill=color)
    draw.rectangle([bx0, by0, bx1, by1],
                   outline=mix(color, (0, 0, 0), 0.4), width=4)
    draw.rectangle([bx0 + 6, by0 + 6, bx1 - 6, by1 - 6],
                   outline=mix(color, (255, 255, 255), 0.5), width=3)

    # Diagonal glassy streaks on an overlay (keeps alpha intact).
    overlay = Image.new("RGBA", image.size, (0, 0, 0, 0))
    od = ImageDraw.Draw(overlay)
    od.line([(bx0 + 12, by1 - 16), (bx1 - 18, by0 + 12)],
            fill=(255, 255, 255, 70), width=5)
    od.line([(bx0 + 30, by1 - 6), (bx1 - 6, by0 + 30)],
            fill=(255, 255, 255, 45), width=3)
    image.alpha_composite(overlay)


def _draw_arrow(draw: ImageDraw.ImageDraw, box: tuple, direction: str,
                color: tuple) -> None:
    x0, y0, x1, y1 = box
    cx, cy = (x0 + x1) / 2, (y0 + y1) / 2
    span, thick = 26, 11
    if direction == "right":
        tip = (cx + span, cy)
        tri = [tip, (cx - 4, cy - 20), (cx - 4, cy + 20)]
        shaft = [cx - 24, cy - thick // 2, cx - 2, cy + thick // 2]
    else:
        tip = (cx - span, cy)
        tri = [tip, (cx + 4, cy - 20), (cx + 4, cy + 20)]
        shaft = [cx + 2, cy - thick // 2, cx + 24, cy + thick // 2]
    draw.polygon(tri, fill=color)
    draw.rectangle(shaft, fill=color)


def _draw_paper(draw: ImageDraw.ImageDraw, box: tuple, text: str) -> None:
    x0, y0, x1, y1 = box
    inset = 16
    draw.rounded_rectangle(
        [x0 + inset, y0 + inset, x1 - inset, y1 - inset],
        radius=5, fill=hex_to_rgb("#e9e6da"), outline=hex_to_rgb("#b9b6aa"), width=3)
    font = fit_font(draw, text, (x1 - x0) - 2 * inset - 6, 15, bold=True, min_size=9)
    draw_centered(draw, (x0 + x1) / 2, (y0 + y1) / 2, text, font,
                  fill=hex_to_rgb("#3b3b38"))


def render_gui(tiers: dict, heads: dict) -> Image.Image:
    pages = (len(TIER_ORDER) + GUI_TIERS_PER_PAGE - 1) // GUI_TIERS_PER_PAGE
    page = 1

    grid_w = GUI_COLS * GUI_SLOT
    grid_h = GUI_ROWS * GUI_SLOT
    width = GUI_MARGIN * 2 + grid_w
    height = GUI_HEADER_H + grid_h + GUI_FOOTER_H

    image = Image.new("RGBA", (width, height), GUI_BG)
    draw = ImageDraw.Draw(image)

    # Header.
    title_font = load_font(30, bold=True)
    draw_centered(draw, width / 2, GUI_HEADER_H / 2,
                  "Waves SMP - Tierlist", title_font, fill="#ffffff")

    # Grid slots.
    for row in range(GUI_ROWS):
        for col in range(GUI_COLS):
            _draw_slot(draw, _slot_box(col, row))

    # Tier rows for this page.
    page_tiers = TIER_ORDER[(page - 1) * GUI_TIERS_PER_PAGE: page * GUI_TIERS_PER_PAGE]
    for row, tier in enumerate(page_tiers):
        tier_hex = TIER_HEX[tier]

        # Column 0: stained-glass block with the tier name over it.
        box = _slot_box(0, row)
        _draw_glass_block(image, box, GLASS_HEX[tier])
        inner = (box[0] + 12, box[1] + 12, box[2] - 12, box[3] - 12)
        name_font = fit_font(draw, tier, inner[2] - inner[0], 22, bold=True, min_size=11)
        # Light text with dark outline reads on every glass colour.
        draw_centered(draw, (inner[0] + inner[2]) / 2, (inner[1] + inner[3]) / 2,
                      tier, name_font, fill=tier_hex,
                      stroke_width=3, stroke_fill=hex_to_rgb("#101113"))

        # Columns 1-8: head avatars (max 8).
        for col, name in enumerate(tiers.get(tier, [])[:8], start=1):
            head = heads.get(name) or placeholder_head(name)
            target = GUI_SLOT - 20
            if head.size != (target, target):
                head = head.resize((target, target), Image.LANCZOS)
            x0, y0, _, _ = _slot_box(col, row)
            image.alpha_composite(head, (x0 + 10, y0 + 10))

    # Bottom row: prev arrow / page paper / next arrow / gray glass filler.
    for col in range(GUI_COLS):
        _draw_slot(draw, _slot_box(col, 5), fill=GUI_FILLER)
        if col not in (0, 4, 8):  # 45=prev, 49=paper, 53=next
            # Pane texture for filler slots.
            x0, y0, x1, y1 = _slot_box(col, 5)
            draw.rectangle([x0 + 6, y0 + 6, x1 - 6, y1 - 6],
                           outline=mix(GUI_FILLER, (255, 255, 255), 0.45), width=3)

    dim = hex_to_rgb("#6a6d72")
    bright = hex_to_rgb("#e6e7ea")

    # Slot 45: previous arrow (dimmed on page 1).
    _draw_arrow(draw, _slot_box(0, 5), "left",
                bright if page > 1 else dim)

    # Slot 49: paper page indicator.
    _draw_paper(draw, _slot_box(4, 5), f"Page {page}/{pages}")

    # Slot 53: next arrow when there are more pages.
    if pages > 1:
        _draw_arrow(draw, _slot_box(8, 5), "right", bright)

    # Footer.
    total = count_players(tiers)
    footer = f"Total: {total} players across {len(TIER_ORDER)} tiers"
    footer_font = load_font(15, bold=False)
    draw_centered(draw, width / 2, GUI_HEADER_H + grid_h + GUI_FOOTER_H / 2 - 4,
                  footer, footer_font, fill=hex_to_rgb("#9a9da3"))

    # Subtle border around the whole inventory panel.
    draw.rectangle([GUI_MARGIN - 3, GUI_HEADER_H - 3,
                    GUI_MARGIN + grid_w + 2, GUI_HEADER_H + grid_h + 2],
                   outline=hex_to_rgb("#33363b"), width=2)

    return image.convert("RGB")


# --------------------------------------------------------------------------
# Main
# --------------------------------------------------------------------------


def resolve_tierlist(args) -> tuple:
    """Return (tiers dict, source description)."""
    if args.demo:
        return dict(DEMO_TIERS), "built-in demo dataset (--demo)"

    if args.tierlist:
        path = Path(args.tierlist)
        if not path.exists():
            print(f"[tierlist] {path} not found, using demo data")
        else:
            tiers = load_tierlist(path)
            if count_players(tiers) == 0:
                print(f"[tierlist] {path} has no players, using demo data")
            else:
                return tiers, str(path)
        return dict(DEMO_TIERS), "built-in demo dataset (tierlist missing/empty)"

    if AUTO_TIERLIST.exists():
        tiers = load_tierlist(AUTO_TIERLIST)
        if count_players(tiers) > 0:
            return tiers, str(AUTO_TIERLIST)

    return dict(DEMO_TIERS), "built-in demo dataset (no server tierlist found)"


def main(argv=None) -> int:
    parser = argparse.ArgumentParser(description="Render WavesRanks PNG previews")
    parser.add_argument("--tierlist", metavar="PATH",
                        help="path to a WavesRanks tierlist.yml")
    parser.add_argument("--demo", action="store_true",
                        help="force the built-in demo dataset")
    parser.add_argument("--no-net", action="store_true",
                        help="skip head downloads (placeholders only)")
    parser.add_argument("--timeout", type=float, default=6.0,
                        help="per-request timeout in seconds (default: 6)")
    parser.add_argument("--workers", type=int, default=8,
                        help="concurrent head downloads (default: 8)")
    args = parser.parse_args(argv)

    tiers, source = resolve_tierlist(args)
    total = count_players(tiers)
    print(f"[tierlist] source: {source}")
    print(f"[tierlist] {total} players across "
          f"{sum(1 for t in TIER_ORDER if tiers.get(t))} populated tiers")

    # Load/download every avatar concurrently.
    all_names = [n for tier in TIER_ORDER for n in tiers.get(tier, [])]
    heads, stats = load_heads(all_names, timeout=args.timeout,
                              use_net=not args.no_net, workers=args.workers)
    print(f"[heads] cache={stats['cache']} mc-heads={stats['mc-heads']} "
          f"minotar={stats['minotar']} placeholder={stats['placeholder']}")
    if stats["placeholder"] and not args.no_net:
        print("[heads] some avatars fell back to placeholders "
              "(offline or unknown player name)")

    OUT_DIR.mkdir(parents=True, exist_ok=True)

    tierlist_png = OUT_DIR / "wavesranks-tierlist.png"
    gui_png = OUT_DIR / "wavesranks-gui.png"

    render_tierlist(tiers, heads).save(tierlist_png, format="PNG")
    print(f"[out] {tierlist_png} ({tierlist_png.stat().st_size} bytes)")

    render_gui(tiers, heads).save(gui_png, format="PNG")
    print(f"[out] {gui_png} ({gui_png.stat().st_size} bytes)")

    return 0


if __name__ == "__main__":
    sys.exit(main())
