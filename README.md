# WavesRanks

My tierlist plugin for Waves SMP. MS asked me to make a plugin that shows the server's
tierlist in game, and later asked if the tier could show as a tag next to players' names
like his LuckPerms tags. So this does both.

It shows the tier list in a menu for players or in chat for console, and I can edit the
list with commands or by hand in a yaml file. If LuckPerms is installed it also gives
every listed player a coloured `[High A]` style tag automatically.

The tiers go top to bottom like this: **S** (top 3 only), then **High A / Low A** down to
**High F / Low F**. The colours match the mockups: S is purple, A is blue, B is teal,
C is green, D is yellow, E is orange, F is red, and the Low tier is the lighter shade.

![Tierlist preview](preview/wavesranks-tierlist.png)
![Menu preview](preview/wavesranks-gui.png)

(Those two are mockups from `tools\preview\render_preview.py`; the real menu is a normal
chest GUI with those rows and player heads.)

## Commands

| Command | What it does | Permission |
| --- | --- | --- |
| `/ranks` | Players open the menu, console prints the chat view | `wavesranks.view` |
| `/ranks chat` | Prints the whole tierlist in chat, one line per tier | `wavesranks.view` |
| `/ranks set <player> <tier>` | Adds or moves a player to a tier and saves the file | `wavesranks.admin` |
| `/ranks remove <player>` | Removes a player from the list and saves the file | `wavesranks.admin` |
| `/ranks reload` | Reloads `config.yml` and `tierlist.yml` from disk | `wavesranks.admin` |

`/tierlist` also works (it's an alias for `/ranks`). You can type a tier as `high_a`,
`High A` or `higha`, capitals don't matter.

S is capped at 3 players by default. `/ranks set` won't add a 4th player unless they're
already in S, so moving people around inside a full S tier still works.

## Permissions

- `wavesranks.view`, default `true`. Lets players see the tierlist.
- `wavesranks.admin`, default `op`. Lets them edit it.

## Editing the tierlist

Two ways, whichever is easier at the time:

1. **In game**: `/ranks set Notch High A`, `/ranks remove Notch`. Every change saves
   straight away.
2. **By hand**: edit `plugins/WavesRanks/tierlist.yml`:

   ```yaml
   tiers:
     S:
     - Notch
     High A:
     - Steve
     Low A: []
     # ...
   ```

   then run `/ranks reload`.

The file is hard to break by mistake. Unknown tiers get kept and shown at the bottom in
grey, missing tiers come back empty, blank or non-text entries are skipped with a console
warning, and if a player is in two tiers the first one wins. When it saves, it writes the
13 normal tier names back in the right order.

Other settings are in `plugins/WavesRanks/config.yml`: the S tier cap (`s-tier-max`),
the menu title, and all the messages (MiniMessage, with placeholders like `{player}`,
`{tier}` and `{max}`).

## Menu

`/ranks` as a player opens a 6 row chest menu. It fits 5 tier rows per page so the 13
tiers take 3 pages. Each row has a coloured glass pane with the tier name and player
count, then up to 8 player heads. The bottom row has prev/next arrows and the page
number. Nobody can take items out of it, every click gets cancelled. If you hover a
head it shows the player's name and their tier.

Head skins are fetched from Mojang and cached, off the main thread, so the menu doesn't
lag the server. If a skin isn't loaded yet the head just shows the player's name. It
works on online mode and offline mode servers; a name that isn't a real Minecraft
account just stays a plain head.

## LuckPerms tier tags

If [LuckPerms](https://luckperms.net/) is installed, WavesRanks keeps one group per tier
(`tier_s`, `tier_high_a`, `tier_low_a` ... `tier_low_f`) and puts each listed player in
the group for their tier. A coloured tag like `[High B] ` then shows next to their name
wherever your chat or nametag plugin shows LuckPerms prefixes. The prefix priority is
1000 by default so it beats lower priority rank tags.

Config (`config.yml`):

```yaml
luckperms:
  enabled: true
  mode: prefix        # "prefix" = before the name, "suffix" = after
  priority: 1000      # LuckPerms prefix/suffix priority
  prefix-format: "&#{hex}[{tier}] &r"
  suffix-format: " &r&#{hex}[{tier}]"
```

`{hex}` is the tier colour without the `#` and `{tier}` is the tier name. It syncs on
startup, `/ranks set`, `/ranks remove`, `/ranks reload` and when a player joins (in case
I edited `tierlist.yml` while they were offline). Players taken off the list lose their
`tier_*` group, tracked in `synced.yml`. It never touches any other groups or tags. If
LuckPerms isn't installed or `enabled` is `false`, it logs one line and everything else
works normally.

## Building

Needs Java 21. From the repo root:

```powershell
.\gradlew.bat clean build
```

That runs the JUnit tests (55 of them) and puts the jar in `build\libs\WavesRanks-1.0.0.jar`.
It also copies the jar to `server\plugins\` if you keep a local test server there (that
folder isn't in git, see `.gitignore`).

## Testing

- `src\test\java\...` has the logic tests (tiers, S cap, moves, saving/loading,
  pagination, LuckPerms tag formatting, skin parser).
- `powershell -ExecutionPolicy Bypass -File smoke.ps1` starts my local Paper 1.21.11
  test server, drives console commands and writes `smoke-console.log`.
- `powershell -ExecutionPolicy Bypass -File verify-smoke.ps1` checks that log and prints
  PASS/FAIL for each thing (commands, messages, listings, saved file, LuckPerms groups).
- `TESTING.md` has the full checklist, the in game checks, and the results of my last
  in game run.

`tools\preview\render_preview.py` is a little Python script that renders the two preview
images from a `tierlist.yml` (see `tools\preview\README.md`).

## Project layout

- `src\main\java\dev\goose73\wavesranks\` - plugin code (`command`, `gui`, `storage`, `logic`, `luckperms`).
- `src\main\resources\` - `plugin.yml`, default `config.yml` and `tierlist.yml`.
- `src\test\java\...` - JUnit tests.
- `tools\preview\` - preview image renderer.
- `preview\` - the two preview PNGs used at the top.
- `smoke.ps1`, `verify-smoke.ps1` - console smoke test for a local Paper server.
- `server\` - my local test server (not in git).
