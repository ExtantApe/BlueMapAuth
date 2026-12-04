# Changelog

Changes before 0.4.0 are in `docs/decisions.md`, `docs/test-audit.md` and the git history.

## 0.4.0

- **Read this before upgrading.** If Posse is installed, it must be 0.13.0 or newer and running, or nobody gets a map, operators included. If Posse isn't installed, nobody gets a map until you set `without-posse` in `config.yml`. `/bluemapauth status` says which applies and what to do.
- **With Posse installed, Posse decides. Without it, you do** (owner, 2026-12-04). A new `without-posse` section sets who sees what on a server without Posse. Both keys ship empty, and while either is empty no maps are listed:
  - `players`: `self` (each viewer sees only themselves) or `everyone` (every player BlueMap shows on that map).
  - `worlds`: `auto` (follow `world-permission` while Multiverse-Core is installed, and list every map while it isn't), `permission` (always follow `world-permission`) or `everyone` (every map).
  - A value it doesn't know stops the map with a message naming the key. With Posse installed, `without-posse` is ignored, and a Posse that is too old, paused, stopped or erroring still means no maps.
  - The safest working choice is `players: self` and `worlds: auto`. A server with no Multiverse and only adults might choose `everyone` for both.
- **Every optional plugin is declared and loads first.** `paper-plugin.yml` lists BlueMap, LuckPerms, WelcomeWagon, Posse and now Multiverse-Core as optional, each loading before BlueMapAuth, so none is missed because it loaded later. A unit test checks every plugin the code looks up is declared that way. What each one's absence means:
  - **WelcomeWagon** missing: nobody can sign in, and open map sessions end within 30 seconds.
  - **BlueMap** missing: no maps.
  - **LuckPerms** missing: a viewer who isn't in game gets no maps that need a permission, and only themselves.
  - **Posse** not installed: `without-posse` decides. Installed but not loaded (its `plugins/Posse` folder is there), disabled, older than 0.13.0 or paused: no maps.
  - **Multiverse-Core** missing: only matters without Posse and with `worlds: auto`, where the world check is skipped. Its `plugins/Multiverse-Core` folder counts as installed even if it didn't load.
- `/bluemapauth status` says when the map is off (`enabled: false`) and how to turn it on, and without Posse it shows the `without-posse` choice and whether Multiverse-Core is installed.
- **Players on the map follow circles only** (K907, owner 2026-12-03). In game or away, a viewer sees a player only if they share a Posse circle. Standing in the same world no longer counts, and neither does `posse.bypass`. Before, a viewer in game saw everyone chat let them reach, so a kid in game could see an adult in the same world. With no circles set up, or Posse missing, too old or paused, each viewer sees only themselves.
- **Who shares a circle with whom is read once a second** on the server thread, and the web side reads that copy. A copy more than 5 seconds old counts as empty, so each viewer sees only themselves until it's fresh again.
- **A world's map needs both world access and home worlds.** The map is listed only when the viewer has the world permission (`multiverse.access.<world>` by default) and Posse's home worlds let them be in that world. Unknown permissions mean no map.
- **BlueMapAuth checks that BlueMap can't be reached around it.** At start, on reload and every 30 seconds, it reads `plugins/BlueMap/webserver.conf` and tries BlueMap's port on this machine's other network addresses. If BlueMap listens anywhere but 127.0.0.1, or the file can't be read, or anything answers on those addresses, the map isn't served (503 to everything while running) until it's fixed and `/bluemapauth reload` is run. `/bluemapauth status` says what's wrong and how to fix it, without printing any address. It can't see port forwarding on a router or a tunnel.
- `/bluemapauth status` has a Posse line: not installed, installed but not running, too old, paused, no circles, or found.
- Tested: `./gradlew build` passes with 77 unit tests. Before the without-posse change, the bot test passed on a throwaway Paper 26.3 server with BlueMap 5.29, LuckPerms, Posse 0.13.0 and WelcomeWagon 0.7.0: 39 of 39, covering a kid in game who never sees an adult in another circle in the same world, no circles, Posse paused on a broken config, a kid with the End's permission whose home worlds leave it out (404), and the loopback refusal. It also passed 7 of 7 without Posse and LuckPerms, and 6 of 6 with Posse 0.12.0 (no maps, status says too old).
- **Not tested:** the bot test since the without-posse change, on any version, including the new no-Posse mode (fresh install, opt-in choices, Multiverse-Core) and the two Posse load orders; the bot test on 26.2 and 26.1.2 for this version (another helper held the shared test server); the network probe against a real listener on another address, since the test never opens BlueMap to the network (unit-tested with stand-ins); the 30-second recheck closing a running map on a server (unit-tested through `MapServer.close`); the Caddy proxy mode; a real browser or game client.
