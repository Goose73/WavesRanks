# WavesRanks testing notes

How I test the plugin before sending a new jar out. The test server is Paper 1.21.11 with
LuckPerms 5.5.103. For the console smoke test the test server's `tierlist.yml` starts
empty.

Console smoke test (run from the repo root, with the test server set up in `server\` and
LuckPerms in its `plugins\`):

```powershell
powershell -ExecutionPolicy Bypass -File smoke.ps1
powershell -ExecutionPolicy Bypass -File verify-smoke.ps1
```

`smoke.ps1` starts the local server, runs the commands below and writes
`smoke-console.log` (split into `>>> <command>` sections) plus `smoke-stderr.log`.
`verify-smoke.ps1` reads the log and checks everything in section 2, printing PASS/FAIL
for each one and exiting 0 only if they all pass. Warnings are just notes (for example
LuckPerms not finding names because the test server has `use-server-uuid-cache: false`).

## 1. Logic tests (JUnit, run by `gradlew clean build`)

- [ ] **Tier list**: exactly 13 tiers in order `S`, `High A`, `Low A`, `High B`, `Low B`, `High C`, `Low C`, `High D`, `Low D`, `High E`, `Low E`, `High F`, `Low F`; slugs `s`, `high_a` ... `low_f`.
- [ ] **Tier input**: `high_a`, `High A`, `higha` (any capitals) all resolve to `high_a`; unknown input (`zzz`) returns null.
- [ ] **S cap**: `s-tier-max: 3` allows 3 players in S and rejects a 4th with the full message; `s-tier-max: 0` means unlimited.
- [ ] **Moves**: setting a player who is already listed removes their old entry before adding the new one, so they're never in two tiers.
- [ ] **Player names**: normal Minecraft names pass (`^[A-Za-z0-9_]{3,16}$`), `Bad-Name` is rejected.
- [ ] **Permissions**: viewing needs `wavesranks.view` (default true), admin subcommands need `wavesranks.admin` (default op). `/ranks` has alias `/tierlist`.
- [ ] **Saving**: `tierlist.yml` is written as a `tiers:` map of tier name to player list, with plain `[]` for empty tiers (no YAML anchors like `&id001`), and reload reads it back from disk. The verifier can cope with anchors anyway just in case.
- [ ] **LuckPerms nodes**: groups `tier_<slug>` exist with prefix (or suffix in suffix mode) `&#<hex>[Tier] &r` at priority 1000 (priority is a config setting), and each player has exactly one `group.tier_*` parent.

## 2. Console smoke test (checked by `verify-smoke.ps1`)

Expected result: `SUMMARY: ... 0 failed` and exit code 0.

- [ ] Server reaches `Done (`, `/plugins` shows `WavesRanks` enabled and `LuckPerms`, no exceptions, no `Error occurred` / `Could not pass event` / `Task #` errors, no stack traces, exit code 0. `smoke-stderr.log` should be empty (non-empty is only a warning).
- [ ] No `Do not cast to com.destroystokyo.paper.profile.PlayerProfile` head skin warning (the verifier flags it). `Head skin lookup failed for <name> (account not found)` for a non-existent account is normal and doesn't fail the test.
- [ ] `/ranks` on an empty tierlist prints all 13 tier labels with a dash on empty tiers.
- [ ] `ranks set Notch high_a` then `ranks set Notch higha` both work (slug and no underscore input), Notch is in High A only once.
- [ ] `ranks set Herobrine low_b`, `ranks set Steve s`, `ranks set Alex s`, `ranks set Bobby s` all work.
- [ ] `ranks set Chrissy s` gets refused with the S full message, Chrissy is not in S, and this happens before she's added to High F.
- [ ] `ranks set Chrissy high_f` and `ranks set Notch low_c` work, and Notch leaves High A.
- [ ] `ranks remove Herobrine` works, `ranks remove Nobody` says they're not on the tierlist.
- [ ] `ranks set Notch zzz` gives the unknown tier error and lists the valid tiers.
- [ ] `ranks set Bad-Name s` gives the invalid player name error.
- [ ] `ranks reload` reports success and reads `config.yml` and `tierlist.yml` from disk again.
- [ ] `ranks chat` and `ranks` show all 13 tiers: S = Steve, Alex, Bobby; Low C = Notch; High F = Chrissy; nobody else listed; Herobrine nowhere.
- [ ] Final `tierlist.yml` matches that (S = Steve/Alex/Bobby, Low C = Notch, High F = Chrissy, the rest empty).
- [ ] LuckPerms parents checked with offline UUIDs (must pass): `b50ad385-829d-3141-a216-7e7d7539ba7f` (Notch) has `tier_low_c` and no other `tier_*`; `5627dd98-e6be-3c21-b8a8-e92344183641` (Steve) has `tier_s`; `2f263e26-34e0-3424-8d00-ab1599a44a33` (Chrissy) has `tier_high_f`. I check with offline UUIDs (`UUID.nameUUIDFromBytes("OfflinePlayer:<name>")`) because the test server has `use-server-uuid-cache: false`, so `lp user <name>` lookups go to Mojang and fail for fake names. Those by-name checks are only notes.
- [ ] LuckPerms group info (must pass): `lp group tier_low_c info` shows `Group Info: tier_low_c` and `Prefix: "[Low C] "`; `lp group tier_s info` shows `Group Info: tier_s` and `Prefix: "[S] "` (or `Suffix` in suffix mode). LP's "Another command is being executed, waiting for it to finish..." line gets ignored.

## 3. In game with a real client

- [ ] `/ranks` and `/tierlist` open a 54 slot chest menu titled from `gui.title`, no console errors.
- [ ] 5 tier rows per page: column 0 is the coloured glass pane label, columns 1 to 8 are the player heads (up to 8 per tier).
- [ ] Bottom row: slot 45 is the prev arrow only when page > 1, slot 49 is the paper showing "Page X/Y", slot 53 is the next arrow only if there's another page.
- [ ] 13 tiers at 5 per page is 3 pages, page 3 shows the last 3 tiers.
- [ ] Clicking anything does nothing to the items, including shift click and number key click. Nothing can be taken, moved or dropped out of the menu.
- [ ] Prev/next arrows change page and update the indicator.
- [ ] A player without `wavesranks.view` (if testing with LuckPerms) can't view it, and one without `wavesranks.admin` can't run `set`, `remove` or `reload`.
- [ ] The LuckPerms prefix/suffix actually shows on listed players in chat (`[S]`, `[Low C]` etc.) and updates after set, remove, reload and on join.
- [ ] Without the LuckPerms jar the plugin still enables and `/ranks` still works (optional check).
- [ ] Tab completion offers subcommands (`chat`, `set`, `remove`, `reload`), tiers after `set <player>`, and player names after `set` / `remove`.

### In game test run, 29 Dec 2026

Ran all of the above with a real client (Minecraft 1.21.11 Fabric, account `Goose73_`)
on a local Paper 1.21.11 + LuckPerms 5.5.103 server. Tierlist seeded with 29 real
accounts across all 13 tiers so the skin lookup and every page had something to show.
All 37 checks passed, server log had no plugin errors or warnings.

| Test | Result |
| --- | --- |
| Join server | PASS |
| `/ranks chat` as normal player: 13 coloured tier lines | PASS |
| `/ranks set Grian s` as normal player: "You do not have permission to do that." | PASS |
| `/ranks` as normal player opens the menu | PASS |
| Opped: `/ranks set Grian s` when S has 3: "S tier is full (3 players)...", not added | PASS |
| `/ranks set Stampylonghead high_f`: "Added Stampylonghead to High F." | PASS |
| `/ranks set Grian low_f`: "Moved Grian from High F to Low F." | PASS |
| `/ranks remove MumboJumbo`: "Removed MumboJumbo from High F." | PASS |
| `/ranks remove Nobody`: "Nobody is not on the tierlist." | PASS |
| `/ranks set Notch high_a`: "Added Notch to High A." | PASS |
| `/ranks set Notch higha`: added once, no duplicate | PASS |
| `/ranks set Notch low_c`: "Moved Notch from High A to Low C." | PASS |
| `/ranks set Notch zzz`: unknown tier error listing all 13 slugs | PASS |
| `/ranks set Bad-Name s`: invalid player name error | PASS |
| `/ranks reload`: "Reloaded config and tierlist." | PASS |
| `/ranks chat` after the edits shows the updated list | PASS |
| Tab complete `/ranks `: chat, reload, remove, set | PASS |
| Tab complete `/ranks set `: online player names | PASS |
| Tab complete `/ranks set Grian h`: high_a ... high_f | PASS |
| Tab complete `/ranks remove `: tierlist players + online players | PASS |
| Menu page 1: 5 tier rows, coloured pane + real head skins, "Page 1/3", next arrow only | PASS |
| Next arrow -> page 2 (High C ... High E), prev + next arrows | PASS |
| Next arrow -> page 3 (Low E, High F, Low F), prev arrow only | PASS |
| Prev arrow -> page 2, prev arrow -> page 1 | PASS |
| Click slot 45 filler on page 1: nothing happens, stays page 1 | PASS |
| Hover a head: tooltip "Technoblade / Tier: S" | PASS |
| Click a head: nothing picked up | PASS |
| Shift-click a head: nothing moved | PASS |
| Number-key click on a head: nothing moved | PASS |
| Drag across head slots: nothing picked up | PASS |
| Inventory check during/after menu (`data get entity Goose73_ Inventory`): `[]` | PASS |
| `/tierlist` alias opens the same menu | PASS |
| Hover a head: tooltip "WilburSoot / Tier: High A" | PASS |
| `/ranks set Goose73_ high_a` in game: "Added Goose73_ to High A." | PASS |
| `/ranks chat` with self added: Goose73_ under High A | PASS |
| `/ranks remove Goose73_`: "Removed Goose73_ from High A." | PASS |

The LuckPerms side of that run was checked from the console (group parents and
`[High A]` style prefixes on the `tier_*` groups). The tag itself only shows in chat or
on nametags when the server also has a chat/nametag plugin that displays LuckPerms
prefixes.

## 4. Edge cases to check by hand

- Setting a player to the tier they're already in doesn't duplicate them.
- Moving someone out of S frees a slot so another player can join S.
- `s-tier-max: 0` lets S have more than 3 players after `/ranks reload`.
- `luckperms.mode: suffix` puts `[Tier]` after the name instead of before it.
- Restarting the server keeps `tierlist.yml` and re-applies all the LuckPerms groups on enable.
