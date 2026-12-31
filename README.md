# WavesRanks

My tierlist plugin for Waves SMP. MS asked me to make a plugin that shows the server's
tierlist in game, and later asked if the tier could show as a tag next to players' names
like his LuckPerms tags. So this does both.

It shows the tier list in a menu for players or in chat for console, and I can edit the
list with commands or by hand in a yaml file. If LuckPerms is installed it also gives
every listed player a coloured `[High A]` style tag automatically.

The tiers go top to bottom like this: **S** (top 3 only), then **High A / Low A** down to
**High F / Low F**, then **Sub F** at the bottom. There is no E tier (MS's call), so v1.1.0
dropped the old High E / Low E rows and added Sub F instead. The colours match the
mockups: S is purple, A is blue, B is teal, C is green, D is yellow, F is red, Sub F is
brown/maroon (`#b85975`), and the Low tier is the lighter shade.

![Tierlist preview](preview/wavesranks-tierlist.png)
![Menu preview](preview/wavesranks-gui.png)

(Those two are mockups from `tools\preview\render_preview.py`; the real menu is a normal
chest GUI with those rows and player heads.)

## Commands

| Command | What it does | Who can run it |
| --- | --- | --- |
| `/ranks` | Players open the menu, console prints the chat view | everyone (`wavesranks.view`) |
| `/ranks chat` | Prints the whole tierlist in chat, one line per tier | everyone (`wavesranks.view`) |
| `/ranks set <player> <tier>` | Adds or moves a player to a tier and saves the file | ops / console only |
| `/ranks remove <player>` | Removes a player from the list and saves the file | ops / console only |
| `/ranks reload` | Reloads `config.yml` and `tierlist.yml` from disk | ops / console only |
| `/ranks tag set <player> <tag>` | Gives a player a staff tag and syncs LuckPerms | ops / console only |
| `/ranks tag remove <player> <tag>` | Takes a staff tag off a player | ops / console only |
| `/ranks tag list <player>` | Shows a player's staff tags and their competitive tier | ops / console only |

`/tierlist` also works (it's an alias for `/ranks`). You can type a tier as `sub_f`,
`Sub F` or `subf`, capitals don't matter. Same rules for tags: `owner`, `admin`, `staff`,
`tier_tester`, `tier tester` or `tiertester` all work.

S is capped at 3 players by default. `/ranks set` won't add a 4th player unless they're
already in S, so moving people around inside a full S tier still works.

## Who can change the list

Only server operators (and the server console) can run `/ranks set`, `/ranks remove`,
`/ranks reload` and every `/ranks tag ...` command. That's checked with `player.isOp()` on
the server, not a permission default, so a permissions plugin can't hand admin commands to
a non-op either. Non-ops get `Only server operators can change the tierlist or tags.`

Normal players can still view: `/ranks` (the menu), `/ranks chat`, and the `wavesranks.view`
permission (default `true`) still gates viewing. The old `wavesranks.admin` permission node
is gone from plugin.yml - admin stuff is ops and console only now.

## Staff tags

New in v1.1.0. Four staff tags that sit separate from the competitive tiers: **OWNER**,
**ADMIN**, **STAFF** and **TIER TESTER**. They're not tier rows, so they never show up in
the tierlist itself.

- `/ranks tag set <player> owner` gives the tag (a player can hold more than one),
  `/ranks tag remove <player> owner` takes it off, `/ranks tag list <player>` shows what
  they've got plus their competitive tier.
- Data lives in `plugins/WavesRanks/staff-tags.yml`.
- Each tag maps to a LuckPerms group: default names `owner`, `admin`, `staff`,
  `tier_tester` (config `luckperms.staff-tags.<id>.group`). If a group with that name
  already exists on the server it gets reused, not duplicated; if not it's created. The
  plugin clears that group's prefix/suffix nodes and sets its own coloured tag in the same
  format as the tier tags, `&#hex[OWNER] &r` style. Label, colour, priority and group are
  all configurable per tag.
- Priorities: OWNER 4000, ADMIN 3000, STAFF 2000, TIER TESTER 1500, competitive tier
  tags stay at 1000. LuckPerms shows one prefix per player and the highest priority wins,
  so a staff member keeps their competitive tier group (still on the tierlist, still
  `tier_<slug>` in LuckPerms) but their OWNER/ADMIN/STAFF/TIER TESTER tag is the one that
  displays before their name. That fixes the old problem where the tier tag replaced OWNER.
- **Both tags show (new in v1.1.1).** A staff-tagged player who is also on the tierlist
  keeps their staff tag before the name and their competitive tier tag now shows *after*
  the name too, as a LuckPerms suffix: `[OWNER] M5ives [Low F]`. The suffix only applies
  to players with a staff tag from `/ranks tag set` who are on the tierlist, so plain
  players are unchanged (tier tag as the prefix, no suffix). Remove the staff tag or take
  them off the tierlist and the suffix goes away. It's prefix mode only (in suffix mode
  the tier tag is already after the name, so the extra one is skipped) and it's controlled
  by `luckperms.staff-tags.tier-suffix` (default `true`) at `tier-suffix-priority`
  (default `1000`). Set it to `false` and `/ranks reload` if you don't want the tier after
  the name.
- `/ranks tag set` and `remove` sync LuckPerms straight away (async), and tags also sync
  on `/ranks reload` and when the player joins.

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
12 normal tier names back in the right order.

Other settings are in `plugins/WavesRanks/config.yml`: the S tier cap (`s-tier-max`),
the menu title, all the messages (MiniMessage, with placeholders like `{player}`,
`{tier}` and `{max}`), and the LuckPerms staff-tag block (including the two new v1.1.1
keys `tier-suffix` and `tier-suffix-priority` that control the tier tag after a staff
member's name, prefix mode only).

## Menu

`/ranks` as a player opens a 6 row chest menu. It fits 5 tier rows per page so the 12
tiers take 3 pages (page 3 has Low F and Sub F). Each row has a coloured glass pane with
the tier name and player count, then up to 8 player heads. The bottom row has prev/next
arrows and the page number. Nobody can take items out of it, every click gets cancelled.
If you hover a head it shows the player's name and their tier.

Head skins are fetched from Mojang and cached, off the main thread, so the menu doesn't
lag the server. If a skin isn't loaded yet the head just shows the player's name. It
works on online mode and offline mode servers; a name that isn't a real Minecraft
account just stays a plain head.

## LuckPerms tags

If [LuckPerms](https://luckperms.net/) is installed, WavesRanks keeps one group per tier
(`tier_s`, `tier_high_a`, `tier_low_a` ... `tier_sub_f`) and puts each listed player in
the group for their tier. A coloured tag like `[High B] ` then shows next to their name
wherever your chat or nametag plugin shows LuckPerms prefixes. The prefix priority is
1000 by default so it beats lower priority rank tags.

Staff tags use the same format but higher priority, so the display order is
OWNER 4000 > ADMIN 3000 > STAFF 2000 > TIER TESTER 1500 > competitive tier 1000. The
staff groups (`owner`, `admin`, `staff`, `tier_tester` by default) get reused if they
already exist on the server. The plugin only touches the groups it manages: tier groups
are `tier_*`, staff-tag groups are the ones mapped in the config, and it only removes
staff groups from players it assigned them to via `/ranks tag set` (tracked in
`staff-synced.yml`). It never touches other LuckPerms permissions, groups or metadata.

New in v1.1.1: for a player who has a staff tag *and* is on the tierlist, the plugin also
puts a suffix node on their LuckPerms user (not a group) so their competitive tier shows
after the name as well: `[OWNER] M5ives [Low F]`. That suffix uses the tier's normal text
from `suffix-format` at priority `tier-suffix-priority` (1000 by default). It's only added
in prefix mode (in suffix mode the tier tags are already suffixes, so it's skipped), only
for players with a plugin-managed staff tag, and it's removed again when the staff tag or
the tierlist entry goes away.

Config (`config.yml`):

```yaml
luckperms:
  enabled: true
  mode: prefix        # "prefix" = before the name, "suffix" = after
  priority: 1000      # LuckPerms prefix/suffix priority (tier tags)
  prefix-format: "&#{hex}[{tier}] &r"
  suffix-format: " &r&#{hex}[{tier}]"
  staff-tags:
    enabled: true
    tier-suffix: true              # new in 1.1.1: also show the tier tag after the name for staff
    tier-suffix-priority: 1000     # new in 1.1.1: priority for that after-name suffix
    owner:
      label: "OWNER"
      colour: "#f5c542"
      priority: 4000
      group: "owner"
    admin:
      label: "ADMIN"
      colour: "#e05a5a"
      priority: 3000
      group: "admin"
    staff:
      label: "STAFF"
      colour: "#4fc3d0"
      priority: 2000
      group: "staff"
    tier_tester:
      label: "TIER TESTER"
      colour: "#b07bd6"
      priority: 1500
      group: "tier_tester"
```

`{hex}` is the tier colour without the `#` and `{tier}` is the tier name. It syncs on
startup, `/ranks set`, `/ranks remove`, `/ranks reload`, `/ranks tag set`/`remove` and
when a player joins (in case I edited `tierlist.yml` while they were offline). Players
taken off the list lose their `tier_*` group, tracked in `synced.yml`. If LuckPerms isn't
installed or `enabled` is `false`, it logs one line and everything else works normally.

One priority tip: if the server already has its own staff prefixes with a lower priority
than 4000/3000/2000/1500, LuckPerms might still pick the tier tag for those players. Keep
staff-tag priorities above `luckperms.priority`, and nudge them above or below any
existing tags as wanted - just numbers in config.yml, then `/ranks reload`.

## Upgrading from v1.0.0

Drop `WavesRanks-1.1.1.jar` in `plugins/` and delete the old jar, then restart. On first
start the plugin copies the old `config.yml` and `tierlist.yml` into
`plugins/WavesRanks/backups/` as `config-v1.0.0-<stamp>.yml` and
`tierlist-v1.0.0-<stamp>.yml` (once). Your existing config keeps working without edits;
missing new keys fall back to the bundled defaults.

Players in the old `High E` / `Low E` rows are NOT moved automatically. Those rows stay
at the bottom of the list in grey and the console logs who's in them, until I move them
with `/ranks set <player> <tier>` or take them off with `/ranks remove <player>`. Once an
old E row is empty it disappears. Players in the other tiers stay exactly where they
were. `High E` / `Low E` can no longer be assigned - they give the unknown tier error
like any other unknown tier.

Full walkthrough: `UPGRADING-FOR-MS.md`.

## Building

Needs Java 21. From the repo root:

```powershell
.\gradlew.bat clean build
```

That runs the JUnit tests and puts the jar in `build\libs\WavesRanks-1.1.1.jar`. It also
copies the jar to `server\plugins\` if you keep a local test server there (that folder
isn't in git, see `.gitignore`).

## Testing

- `src\test\java\...` has the logic tests (tiers, S cap, moves, saving/loading,
  pagination, LuckPerms tag formatting, staff tags, skin parser).
- `powershell -ExecutionPolicy Bypass -File smoke.ps1` starts my local Paper 1.21.11
  test server and runs two scenarios: a fresh install (`smoke-console.log`) and an
  upgrade from a v1.0.0 tierlist (`smoke-legacy-console.log`).
- `powershell -ExecutionPolicy Bypass -File verify-smoke.ps1` checks both logs and prints
  PASS/FAIL for each thing (commands, messages, listings, saved file, LuckPerms groups,
  the new LuckPerms users-export suffix nodes for staff + tierlist players, legacy
  migration).
- `TESTING.md` has the full checklist, the in game checks, and the results of my last
  in game run.

Last run: 89 JUnit tests pass, `verify-smoke.ps1` gave 107 passed / 0 failed / 0 warnings
across the fresh-install and v1.0.0-upgrade scenarios (including the LuckPerms users export
checking the staff-tag tier suffix), and the in game run in `TESTING.md` passed too.

`tools\preview\render_preview.py` is a little Python script that renders the two preview
images from a `tierlist.yml` (see `tools\preview\README.md`).

## Project layout

- `src\main\java\dev\goose73\wavesranks\` - plugin code (`command`, `gui`, `storage`, `logic`, `luckperms`).
- `src\main\resources\` - `plugin.yml`, default `config.yml` and `tierlist.yml`.
- `src\test\java\...` - JUnit tests.
- `tools\preview\` - preview image renderer.
- `preview\` - the two preview PNGs used at the top.
- `smoke.ps1`, `verify-smoke.ps1` - console smoke test (fresh install + v1.0.0 upgrade) for a local Paper server.
- `server\` - my local test server (not in git).
