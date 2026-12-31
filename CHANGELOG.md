# Changelog

## 1.1.1 (31 December 2026)

- **Staff tag and tier tag both show now.** A staff-tagged player who is also on the tierlist keeps their staff tag before the name (same as 1.1.0) and their competitive tier tag now also shows *after* the name as a LuckPerms suffix, e.g. `[OWNER] M5ives [Low F]`. Players without a staff tag are unchanged (competitive tier tag as the prefix, no suffix), and removing the staff tag or taking them off the tierlist removes the suffix again.
- **How it works:** the plugin adds a suffix node on the player's LuckPerms user (not a group) at priority 1000 by default, using the tier's normal suffix text from the `luckperms.suffix-format` template. Only players with a plugin-managed staff tag (from `/ranks tag set`) who are on the tierlist get it. It works in prefix mode (`luckperms.mode: prefix`, the default); in suffix mode the tier tags are already suffixes so the extra tier suffix is skipped.
- **New config keys:** `luckperms.staff-tags.tier-suffix` (default `true`, set `false` to turn the after-name tier tag off) and `luckperms.staff-tags.tier-suffix-priority` (default `1000`). `/ranks reload` applies changes.
- **Jar:** `WavesRanks-1.1.1.jar`. Everything from 1.1.0 is unchanged: 12 tiers with Sub F and no E, staff tags with priorities 4000/3000/2000/1500 vs the tier tag at 1000, operator-only admin, and the v1.0.0 migration with backups.
- Smoke test: `verify-smoke.ps1` now also checks the LuckPerms users export for the new suffix nodes (staff + tierlist players get the tier suffix, a removed staff tag takes it away, non-staff players have none). Docs updated (README, TESTING, UPGRADING-FOR-MS).
- Last run: 89 JUnit tests (added a suffix text test for every tier), `verify-smoke.ps1` 107 passed / 0 failed / 0 warnings on a local Paper 1.21.11 + LuckPerms 5.5.103 server.

## 1.1.0 (31 December 2026)

- **12 tiers now.** The old `High E` / `Low E` rows are gone (MS said there is no E tier) and `Sub F` (slug `sub_f`, `#b85975`, brown pane in the menu) is added below Low F. Same order otherwise: S (top 3) down to Low F, then Sub F. 12 tiers at 5 rows a page is still 3 menu pages (page 3 = Low F + Sub F).
- **Staff tags.** New `OWNER`, `ADMIN`, `STAFF` and `TIER TESTER` tags, separate from the competitive tiers, managed with `/ranks tag set|remove|list <player> <tag>`. Stored in `staff-tags.yml`, each mapped to a LuckPerms group (`owner`, `admin`, `staff`, `tier_tester` by default - existing groups with those names get reused, not duplicated).
- **Staff tags beat tier tags.** Priorities are OWNER 4000, ADMIN 3000, STAFF 2000, TIER TESTER 1500 vs the competitive tier tag at 1000, so a staff member's OWNER/ADMIN/STAFF tag shows while they keep their competitive tier group and their place on the tierlist. That fixes the old problem where the tier tag replaced OWNER.
- **Operator-only admin.** `/ranks set`, `/ranks remove`, `/ranks reload` and every `/ranks tag ...` command now need `player.isOp()` (or console), so a permissions plugin can't hand them to a non-op. Non-ops get `Only server operators can change the tierlist or tags.` Viewing is unchanged (`/ranks`, `/ranks chat`, `wavesranks.view` default true). The `wavesranks.admin` node is gone from plugin.yml.
- **v1.0.0 migration.** On first start the old `config.yml` and `tierlist.yml` are copied into `plugins/WavesRanks/backups/` as `config-v1.0.0-<stamp>.yml` / `tierlist-v1.0.0-<stamp>.yml` (once). Players sitting in the old E rows are not moved automatically: those rows stay at the bottom in grey with the console logging who's in them until I reassign them with `/ranks set`, and an empty E row disappears. Everyone else stays exactly where they were. Old configs keep working; new keys fall back to the bundled defaults.
- **Config additions:** `luckperms.staff-tags.enabled` plus a `label` / `colour` / `priority` / `group` block per tag, and the new `admin-only` / `tag-*` message keys. Everything existing is unchanged.
- Docs updated (README, TESTING, new `UPGRADING-FOR-MS.md`). 88 JUnit tests pass, the smoke test now covers two scenarios (fresh install + upgrade from a v1.0.0 tierlist, 100 passed / 0 failed) and I ran the in game checks on a local Paper 1.21.11 + LuckPerms server (see `TESTING.md`).

## 1.0.0 (29 December 2026)

First version.

- `/ranks` (alias `/tierlist`) opens the tierlist menu for players and prints the chat list from console
- `/ranks chat`, `/ranks set <player> <tier>`, `/ranks remove <player>`, `/ranks reload`
- 13 tiers: S (top 3), High/Low A down to F, colours from the mockups
- `tierlist.yml` you can edit by hand and reload, `config.yml` for messages and settings
- Menu: coloured tier rows + player heads with real skins, 3 pages, arrow buttons, clicks cancelled so nothing can be taken
- LuckPerms link: `tier_*` groups with a coloured `[High A]` prefix at priority 1000, synced automatically
- 55 JUnit tests, console smoke test + in game test run (see `TESTING.md`)
