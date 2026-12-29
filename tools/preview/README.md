# WavesRanks preview renderer

Little Python 3 + Pillow script I wrote to render PNG previews of the Waves SMP
tierlist. It doesn't need the plugin or a server running.

## Usage

Run from this folder:

```powershell
python render_preview.py                 # demo data (or the server tierlist if it exists)
python render_preview.py --tierlist ..\..\server\plugins\WavesRanks\tierlist.yml
python render_preview.py --demo          # always use the built-in demo dataset
python render_preview.py --no-net        # no downloads, placeholder heads only
```

Options:

| Flag | Meaning |
|---|---|
| `--tierlist PATH` | Read a WavesRanks `tierlist.yml`. Missing file or no players falls back to the demo data. |
| `--demo` | Force the built-in demo data (ignores `--tierlist`). |
| `--no-net` | Skip head downloads and draw placeholder heads. |
| `--timeout N` | Timeout per request in seconds (default 6). |
| `--workers N` | How many heads to download at once (default 8). |

With no arguments it looks for `..\..\server\plugins\WavesRanks\tierlist.yml` first.
If that file exists and has players it uses it, otherwise it uses the built-in demo data.

## Data input (`tierlist.yml`)

```yaml
tiers:
  S: []
  High A:
    - Notch
  Low A: []
  ...
```

* Missing tiers are treated as empty, unknown tier keys are ignored.
* Duplicate player names are only kept once (case-insensitive, first one wins).
* The 13 tiers, in order: `S, High A, Low A, High B, Low B, High C, Low C,
  High D, Low D, High E, Low E, High F, Low F`.
* Uses PyYAML if it's installed, otherwise my own simple indentation parser (so
  PyYAML isn't needed).

## Outputs (written to `..\preview\`)

1. **`wavesranks-tierlist.png`**: Discord/TierMaker style list on a dark
   `#111214` background with a bold `Waves SMP Tierlist` header. 13 rows, each
   with a coloured tier label cell (the tier's hex colour, text colour picked
   to match) and a dark row strip with 64 px head icons, max 8 per row plus a
   `+N` badge if there's more.
2. **`wavesranks-gui.png`**: mockup of the in game chest menu, page 1. 9x6 slots
   at 2x scale, header `Waves SMP - Tierlist`, the first 5 tiers one per row
   (stained glass pane with the tier name in column 0, heads in columns 1 to 8),
   bottom row with a dimmed prev arrow, `Page 1/3` paper, next arrow and gray
   glass filler, and a `Total: N players across 13 tiers` footer.

## Head avatars

* Downloaded by player name from `https://mc-heads.net/avatar/<name>/64`,
  falling back to `https://minotar.net/helm/<name>/64.png`.
* Cached in `cache\<lowercase-name>.png`, so running it again is instant.
* If a download fails (or with `--no-net`) it draws a placeholder head: a
  rounded skin coloured square with the player's first letter. It never crashes
  on network errors.
* Downloads run in an 8 thread pool, so 15 to 30 heads take a couple of seconds.

## Requirements

* Python 3 with Pillow (`pip install pillow`). It uses the Windows fonts
  `segoeuib.ttf` / `segoeui.ttf` if they're there, falling back to Arial and
  then the default PIL font.
