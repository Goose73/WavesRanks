# Upgrading WavesRanks to 1.1.1

For MS, server owner. Short version: swap the jar, restart, move the old E players (only
if you're coming from 1.0.0). Your rankings carry over.

**Coming from 1.1.0?** Swap `WavesRanks-1.1.0.jar` for `WavesRanks-1.1.1.jar` and
restart. That's the whole upgrade, your config and tierlist are untouched. The only new
thing to know about is the staff-tag suffix note in section 4.

**Coming from 1.0.0?** Do all the steps below.

## 1. Back up first

Stop the server (or just swap the jar while it's running, but stopping is safer). Copy
the whole `plugins/WavesRanks/` folder somewhere - `config.yml` and `tierlist.yml` are
the two files that matter. The plugin also makes its own backup on first start after
upgrading from 1.0.0: it copies your old config and tierlist into
`plugins/WavesRanks/backups/` as `config-v1.0.0-<stamp>.yml` and
`tierlist-v1.0.0-<stamp>.yml`, once.

## 2. Swap the jar

1. Drop `WavesRanks-1.1.1.jar` into `plugins/`.
2. Delete the old jar (`WavesRanks-1.0.0.jar` or `WavesRanks-1.1.0.jar`, otherwise you'll run both).
3. Start the server again.

Your config keeps working as-is - all the new settings have defaults, so you only need to
edit `config.yml` if you want to change the new staff-tag labels, colours, priorities or
group names.

## 3. Move the old E players

There is no E tier any more (your call), so `High E` / `Low E` are gone and `Sub F` is
in. Players you had in the old E rows are **not** moved automatically. After restart you'll
see:

- Their old `High E` / `Low E` rows still there, at the bottom of the list in grey.
- Console lines saying who's in them, e.g. `tierlist.yml: 'High E' is no longer a tier in v1.1.0 ... manual reassignment`.

Move them yourself once you've decided where they go:

```
/ranks set Grian High F
/ranks set Someone sub_f
/ranks remove PlayerName
```

Once an old E row is empty it disappears from the list. Everyone in the other tiers stays
exactly where they were, and `High E` / `Low E` can't be typed into `set` any more (you
get the unknown tier error, same as any typo).

## 4. Staff tags (new)

Four tags, separate from the competitive tiers: OWNER, ADMIN, STAFF, TIER TESTER. They're
not tier rows, so they never show in the tierlist itself.

```
/ranks tag set <player> owner
/ranks tag set <player> admin
/ranks tag set <player> staff
/ranks tag set <player> tier_tester
/ranks tag remove <player> owner
/ranks tag list <player>
```

Tags can be typed however (`owner`, `OWNER`, `tier tester`, `tiertester` - capitals don't
matter). A player can hold more than one. Data is stored in
`plugins/WavesRanks/staff-tags.yml`.

**Groups:** each tag maps to a LuckPerms group - `owner`, `admin`, `staff`, `tier_tester`
by default. If you already have groups with those names the plugin reuses them instead of
creating duplicates (check with `/lp group list`). If yours have different names, set
`luckperms.staff-tags.<tag>.group` in `config.yml` to match, then `/ranks reload`.

**Priorities:** OWNER 4000, ADMIN 3000, STAFF 2000, TIER TESTER 1500, competitive tier
tags 1000. LuckPerms only shows one prefix per player (highest priority wins), so your
OWNER/ADMIN/STAFF tag now shows *over* the tier tag while the player keeps their rank on
the tierlist (their `tier_<slug>` group stays, they're still in the list). This fixes the
old problem where the tier tag replaced OWNER. If you have your own staff prefixes at a
lower priority than these, they might still lose - nudge the numbers in config.yml (keep
staff tags above `luckperms.priority`) and `/ranks reload`.

**Both tags show now (new in 1.1.1):** a staff-tagged player who is also on the tierlist
keeps their staff tag before the name and their competitive tier tag now shows *after*
the name too, as a LuckPerms suffix: `[OWNER] M5ives [Low F]`. The plugin adds that
suffix on the player's LuckPerms user (not a group) at priority 1000 by default
(`luckperms.staff-tags.tier-suffix-priority`), using the tier's normal suffix text from
`luckperms.suffix-format`. It only applies in prefix mode (the default); in suffix mode
the tier tags are already suffixes so it's skipped. It only applies to players with a
staff tag from `/ranks tag set` who are on the tierlist, and removing the staff tag or
taking them off the tierlist removes it. If you don't want the tier after the name, set
`luckperms.staff-tags.tier-suffix: false` in config.yml then `/ranks reload`.

**About `/lp user <name> parent remove tier_low_f`:** don't - the group name has
underscores (`tier_low_f`, not `tierlowf`), and the plugin re-adds it on join and on
reload anyway because the tierlist is the source of truth. To move or drop someone, use
`/ranks remove <player>` or `/ranks set <player> <tier>` instead.

## 5. Only ops can change things now

`/ranks set`, `/ranks remove`, `/ranks reload` and every `/ranks tag ...` command now
check `player.isOp()` on the server - only server operators and the console. A
permissions plugin can't hand them to a non-op either. Non-ops get:
`Only server operators can change the tierlist or tags.`

Normal players are unaffected: `/ranks` (menu), `/ranks chat` and `wavesranks.view`
(default true) all still work. The old `wavesranks.admin` permission node is gone from
plugin.yml, so remove it from any permissions setup you had.

## Quick check it worked

- `/ranks chat` shows 12 tiers including `Sub F` at the bottom, and no `High E` / `Low E` unless players are still sitting in them (grey, at the bottom).
- `/ranks set <player> sub_f` works; `/ranks set <player> high_e` gives the unknown tier error.
- `/ranks tag set <yourself> owner` (you're an op), then check chat: `[OWNER]` shows before your name while your name is still on the tierlist.
- An owner/admin who is on the tierlist shows the staff tag before the name and the tier tag after it at the same time (`[OWNER] M5ives [Low F]` style), unless you've set `luckperms.staff-tags.tier-suffix: false`.
- `/ranks tag list <player>` shows their tags and their competitive tier.
- A non-op runs `/ranks set ...`: they get `Only server operators can change the tierlist or tags.`
- Menu has 3 pages, page 3 shows Low F and Sub F.
- `plugins/WavesRanks/backups/` has your old config and tierlist in it.

`README.md` has the full details, `TESTING.md` has the test checklist.
