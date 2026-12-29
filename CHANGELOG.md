# Changelog

## 1.0.0 (29 December 2026)

First version.

- `/ranks` (alias `/tierlist`) opens the tierlist menu for players and prints the chat list from console
- `/ranks chat`, `/ranks set <player> <tier>`, `/ranks remove <player>`, `/ranks reload`
- 13 tiers: S (top 3), High/Low A down to F, colours from the mockups
- `tierlist.yml` you can edit by hand and reload, `config.yml` for messages and settings
- Menu: coloured tier rows + player heads with real skins, 3 pages, arrow buttons, clicks cancelled so nothing can be taken
- LuckPerms link: `tier_*` groups with a coloured `[High A]` prefix at priority 1000, synced automatically
- 55 JUnit tests, console smoke test + in game test run (see `TESTING.md`)
