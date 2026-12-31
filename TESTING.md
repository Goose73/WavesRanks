# WavesRanks testing notes

How I test the plugin before sending a new jar out. The test server is Paper 1.21.11 with
LuckPerms 5.5.103. For the console smoke test the test server's `tierlist.yml` starts
empty (fresh install scenario) or seeded from a v1.0.0 file with old E rows (upgrade
scenario).

Console smoke test (run from the repo root, with the test server set up in `server\` and
LuckPerms in its `plugins\`):

```powershell
powershell -ExecutionPolicy Bypass -File smoke.ps1
powershell -ExecutionPolicy Bypass -File verify-smoke.ps1
```

`smoke.ps1` starts the local server and runs two scenarios: a fresh install, written to
`smoke-console.log`, and an upgrade from a v1.0.0 tierlist, written to
`smoke-legacy-console.log` (both split into `>>> <command>` sections, plus
`smoke-stderr.log`). `verify-smoke.ps1` reads both logs and checks everything in section
2, printing PASS/FAIL for each one and exiting 0 only if they all pass. Warnings are just
notes (for example LuckPerms not finding names because the test server has
`use-server-uuid-cache: false`).

## 1. Logic tests (JUnit, run by `gradlew clean build`)

- [ ] **Tier list**: exactly 12 tiers in order `S`, `High A`, `Low A`, `High B`, `Low B`, `High C`, `Low C`, `High D`, `Low D`, `High F`, `Low F`, `Sub F`; slugs `s`, `high_a` ... `low_f`, `sub_f`. No `High E` / `Low E` anywhere.
- [ ] **Tier input**: `high_a`, `High A`, `higha` (any capitals) all resolve to `high_a`; `sub_f`, `Sub F`, `subf` all resolve to `sub_f`; unknown input (`zzz`) returns null, and so does `high_e` / `low_e`.
- [ ] **S cap**: `s-tier-max: 3` allows 3 players in S and rejects a 4th with the full message; `s-tier-max: 0` means unlimited.
- [ ] **Moves**: setting a player who is already listed removes their old entry before adding the new one, so they're never in two tiers.
- [ ] **Player names**: normal Minecraft names pass (`^[A-Za-z0-9_]{3,16}$`), `Bad-Name` is rejected.
- [ ] **Access**: viewing needs `wavesranks.view` (default true); `set`, `remove`, `reload` and `tag` subcommands are gated on `player.isOp()` (or console), not a permission node. `wavesranks.admin` is gone from plugin.yml. `/ranks` has alias `/tierlist`.
- [ ] **Staff tags**: tag input `owner` / `OWNER` / `tier tester` / `tiertester` etc. all resolve to the same tag id; a player can hold more than one; `staff-tags.yml` writes `players:` as a map of player to tag list.
- [ ] **Saving**: `tierlist.yml` is written as a `tiers:` map of tier name to player list, with plain `[]` for empty tiers (no YAML anchors like `&id001`), and reload reads it back from disk. The verifier can cope with anchors anyway just in case.
- [ ] **Legacy load**: a v1.0.0 `tierlist.yml` (with `High E` / `Low E` rows) loads with those players kept in the grey unknown rows, and saving writes back only the 12 normal tiers.
- [ ] **LuckPerms nodes**: groups `tier_<slug>` exist with prefix (or suffix in suffix mode) `&#<hex>[Tier] &r` at priority 1000 (priority is a config setting), and each player has exactly one `group.tier_*` parent. Staff-tag groups use the configured label/colour/priority (OWNER 4000, ADMIN 3000, STAFF 2000, TIER TESTER 1500 by default).

## 2. Console smoke test (checked by `verify-smoke.ps1`)

Expected result: `SUMMARY: ... 0 failed` and exit code 0, for both scenarios.

- [ ] Server reaches `Done (`, `/plugins` shows `WavesRanks` enabled and `LuckPerms`, no exceptions, no `Error occurred` / `Could not pass event` / `Task #` errors, no stack traces, exit code 0. `smoke-stderr.log` should be empty (non-empty is only a warning).
- [ ] No `Do not cast to com.destroystokyo.paper.profile.PlayerProfile` head skin warning (the verifier flags it). `Head skin lookup failed for <name> (account not found)` for a non-existent account is normal and doesn't fail the test.
- [ ] `/ranks` on an empty tierlist prints all 12 tier labels (including `Sub F`, no `High E` / `Low E`) with a dash on empty tiers.
- [ ] `ranks set Notch high_a` then `ranks set Notch higha` both work (slug and no underscore input), Notch is in High A only once.
- [ ] `ranks set Herobrine low_b`, `ranks set Steve s`, `ranks set Alex s`, `ranks set Bobby s` all work.
- [ ] `ranks set Chrissy s` gets refused with the S full message, Chrissy is not in S, and this happens before she's added to High F.
- [ ] `ranks set Chrissy high_f` and `ranks set Notch low_c` work, and Notch leaves High A.
- [ ] `ranks set Notch sub_f` works (new tier), and `ranks set Notch high_e` gives the unknown tier error - old E tiers can't be assigned any more.
- [ ] `ranks remove Herobrine` works, `ranks remove Nobody` says they're not on the tierlist.
- [ ] `ranks set Notch zzz` gives the unknown tier error and lists the valid tiers.
- [ ] `ranks set Bad-Name s` gives the invalid player name error.
- [ ] `ranks reload` reports success and reads `config.yml` and `tierlist.yml` from disk again.
- [ ] `ranks chat` and `ranks` show all 12 tiers: S = Steve, Alex, Bobby; Low C = Notch; High F = Chrissy; nobody else listed; Herobrine nowhere.
- [ ] Final `tierlist.yml` matches that (S = Steve/Alex/Bobby, Low C = Notch, High F = Chrissy, the rest empty, no E tiers written back).
- [ ] **Staff tags**: `ranks tag set Steve owner` succeeds and `ranks tag list Steve` shows the OWNER tag plus his competitive tier; `ranks tag set Steve owner` again says he already has it; `ranks tag remove Steve owner` works and a second remove says he doesn't have it; `ranks tag set Steve zzz` gives the unknown tag error listing the valid tags. `staff-tags.yml` matches.
- [ ] **LuckPerms staff groups**: after `tag set`, `lp group owner info` shows the `&#f5c542[OWNER] &r` style prefix at priority 4000, Steve has `group.owner` as well as `group.tier_s`, and after `tag remove` the staff group is gone while `tier_s` stays. An existing group named `owner` gets reused, not duplicated.
- [ ] **LuckPerms users export, tier suffix (new in 1.1.1)**: in prefix mode (the default), a player with a plugin-managed staff tag who is on the tierlist gets a suffix node on their LP *user* (not a group) at priority 1000 (`luckperms.staff-tags.tier-suffix-priority`) with the tier's normal suffix text from `luckperms.suffix-format`; after `tag remove` that suffix node is gone while the `tier_s` parent stays; players with no staff tag have no such suffix node at all.
- [ ] **Operator only**: the same `ranks set` / `tag set` commands run fine from console (console is always allowed).
- [ ] LuckPerms parents checked with offline UUIDs (must pass): `b50ad385-829d-3141-a216-7e7d7539ba7f` (Notch) has `tier_low_c` and no other `tier_*`; `5627dd98-e6be-3c21-b8a8-e92344183641` (Steve) has `tier_s`; `2f263e26-34e0-3424-8d00-ab1599a44a33` (Chrissy) has `tier_high_f`. I check with offline UUIDs (`UUID.nameUUIDFromBytes("OfflinePlayer:<name>")`) because the test server has `use-server-uuid-cache: false`, so `lp user <name>` lookups go to Mojang and fail for fake names. Those by-name checks are only notes.
- [ ] LuckPerms group info (must pass): `lp group tier_low_c info` shows `Group Info: tier_low_c` and `Prefix: "[Low C] "`; `lp group tier_s info` shows `Group Info: tier_s` and `Prefix: "[S] "` (or `Suffix` in suffix mode). LP's "Another command is being executed, waiting for it to finish..." line gets ignored.

**Upgrade scenario (`smoke-legacy-console.log`)** - the server starts with a copied
v1.0.0 `config.yml` and a `tierlist.yml` that still has `High E` / `Low E` rows:

- [ ] First start copies the old files into `plugins/WavesRanks/backups/` as `config-v1.0.0-<stamp>.yml` and `tierlist-v1.0.0-<stamp>.yml`, and only once (second start makes no new backups).
- [ ] The old config loads without edits - no missing-key errors, new keys fall back to the bundled defaults.
- [ ] Players in the old E rows are still listed, shown at the bottom in grey, and the console logs `tierlist.yml: 'High E' is no longer a tier in v1.1.0 ... manual reassignment` naming them.
- [ ] Players in the other tiers are untouched.
- [ ] `/ranks set <e-player> high_f` moves them out of the grey row; once an old E row is empty it disappears from chat and from the saved file.

## 3. In game with a real client

- [ ] `/ranks` and `/tierlist` open a 54 slot chest menu titled from `gui.title`, no console errors.
- [ ] 5 tier rows per page: column 0 is the coloured glass pane label, columns 1 to 8 are the player heads (up to 8 per tier).
- [ ] Bottom row: slot 45 is the prev arrow only when page > 1, slot 49 is the paper showing "Page X/Y", slot 53 is the next arrow only if there's another page.
- [ ] 12 tiers at 5 per page is 3 pages, page 3 shows Low F and Sub F (brown pane).
- [ ] Clicking anything does nothing to the items, including shift click and number key click. Nothing can be taken, moved or dropped out of the menu.
- [ ] Prev/next arrows change page and update the indicator.
- [ ] A player without `wavesranks.view` (if testing with LuckPerms) can't view it.
- [ ] **Operator only**: a non-op gets `Only server operators can change the tierlist or tags.` for `/ranks set`, `/ranks remove`, `/ranks reload` and `/ranks tag set|remove|list`. A permissions plugin giving them a fake admin node doesn't help (the check is `isOp()`).
- [ ] **Staff tags in game**: `/ranks tag set <me> owner` on an op, their `[OWNER]` tag shows in chat while they're still on the tierlist; `/ranks tag list <me>` shows OWNER + competitive tier; tab completion offers `set` / `remove` / `list` after `/ranks tag `, player names after that, and the tag names after the player.
- [ ] **Both tags at once (new in 1.1.1)**: a staff-tagged op who is on the tierlist shows their staff tag before the name and the tier tag after the name (`[OWNER] M5ives [Low F]` style). This needs a chat/nametag plugin that renders LuckPerms prefixes *and* suffixes; players without a staff tag should still show only the tier tag as the prefix.
- [ ] The LuckPerms prefix/suffix actually shows on listed players in chat (`[S]`, `[Low C]` etc.) and updates after set, remove, reload and on join.
- [ ] Without the LuckPerms jar the plugin still enables and `/ranks` still works (optional check).
- [ ] Tab completion offers subcommands (`chat`, `set`, `remove`, `reload`, `tag`), tiers after `set <player>`, and player names after `set` / `remove`.

### In game test run

### In game test run, 31 December 2026 (v1.1.0)

Ran with a real client (Minecraft 1.21.11 Fabric, account `Goose73_`) on a local Paper 1.21.11 + LuckPerms 5.5.103 server with the v1.1.0 jar. Started from the upgrade-scenario state (S = Steve, Alex, Bobby; High F = Chrissy, Grian; Low F = Notch; Sub F = MumboJumbo). Every check passed. (A spider killed the player partway through the first pass, so I set the test world to peaceful + day, respawned and re-ran the tab-complete and final checks cleanly.)

| Test | Result |
| --- | --- |
| `/ranks chat` as a normal player: 12 coloured tier lines, last one Sub F, no E rows | PASS |
| `/ranks set Steve s` as a non-op: "Only server operators can change the tierlist or tags." | PASS |
| `/ranks tag set Steve owner` as a non-op: same operator-only message | PASS |
| `/ranks reload` as a non-op: same operator-only message | PASS |
| `/ranks` menu page 1: S row 3 heads, High A..Low B rows, "Page 1/3", next arrow only | PASS |
| Next arrow -> page 2: High C..Low D empty, High F (red pane) shows Chrissy + Grian | PASS |
| Next arrow -> page 3: Low F (pink pane) Notch, Sub F (brown pane) MumboJumbo, prev arrow only, no next | PASS |
| Prev arrow -> page 2 ("Previous page" tooltip), prev arrow -> page 1 | PASS |
| Opped via console: `/ranks set Dream sub_f`: "Added Dream to Sub F." | PASS |
| `/ranks tag set Steve owner`: "Gave Steve the OWNER tag." (OWNER shown in its gold colour) | PASS |
| `/ranks tag list Steve`: header, "- OWNER", "Competitive tier: S" | PASS |
| `/ranks tag remove Steve owner`: "Removed the OWNER tag from Steve." | PASS |
| `/ranks set Notch low_e`: "Unknown tier: low_e. Valid tiers: s, high_a, ..., low_f, sub_f" (no E tiers) | PASS |
| `/ranks set Goose73_ high_a`: "Added Goose73_ to High A." | PASS |
| Tab complete `/ranks `: chat, reload, remove, set, tag | PASS |
| Tab complete `/ranks tag `: list, remove, set | PASS |
| Tab complete `/ranks tag set Steve `: admin, owner, staff, tier_tester | PASS |
| Final `/ranks chat`: High F = Chrissy, Grian; Low F = Notch; Sub F = MumboJumbo, Dream | PASS |
| Final `/ranks` menu page 1: High A row now has Goose73_'s head (4th head) | PASS |
| LuckPerms `lp export` after the run: Goose73_ -> `tier_high_a`, Steve -> `tier_s` only (OWNER removed again), Dream -> `tier_sub_f`, everyone else in their tier group; only `owner/admin/staff/tier_tester` + the 12 `tier_*` groups exist | PASS |

Same note as before: the LuckPerms tag itself only shows in chat/nametag when the server has a chat or nametag plugin that renders LuckPerms prefixes. On the test server the groups and priorities were checked via `lp export` instead.

## 4. Edge cases to check by hand

- Setting a player to the tier they're already in doesn't duplicate them.
- Moving someone out of S frees a slot so another player can join S.
- `s-tier-max: 0` lets S have more than 3 players after `/ranks reload`.
- `luckperms.mode: suffix` puts `[Tier]` after the name instead of before it.
- Restarting the server keeps `tierlist.yml` and re-applies all the LuckPerms groups on enable.
- Giving the same player two staff tags (e.g. `owner` and `staff`) keeps both groups; the higher priority prefix (OWNER) is the one that shows.
- A staff-tag group that already exists on the server (`lp group owner listmembers`) gets reused, its old prefix/suffix nodes replaced, and no second group is created.
- `/ranks reload` after editing `luckperms.staff-tags.<tag>.priority` re-applies the new priority without a restart.
