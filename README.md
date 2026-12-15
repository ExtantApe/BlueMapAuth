# BlueMapAuth

BlueMapAuth for Paper: BlueMap's web map behind a sign-in, showing each player only the worlds and players they're allowed to see.

**Status:** early, version 0.4.0. Works with Posse 0.13.0 or newer, or without Posse once you set `without-posse`. The current suite has 86 unit tests. The [changelog](CHANGELOG.md) records the bot runs on Posse 0.13.0.

## What it does

- Serves BlueMap's web map at its own address, such as `map.example.org`, and nothing of it to anyone who isn't signed in. BlueMap's own web server stays on 127.0.0.1, so BlueMapAuth is the only way in. BlueMapAuth checks that at start, on reload and every 30 seconds, and stops serving the map if BlueMap listens anywhere else, answers on another of this machine's addresses, or the machine's addresses can't be listed.
- Signs a browser in with a one-time link from WelcomeWagon's invite page ("Open the map"). The link works once, for a minute. The map then has its own cookie for its own address only, and it ends within 30 seconds of the WelcomeWagon session ending.
- With Posse, lists a world's map only when the viewer has the world's permission (`multiverse.access.<world>` by default) and Posse's home worlds let them be in it. Without Posse, `without-posse.worlds` decides. Any other map answers 404, the same as one that doesn't exist.
- Passes on only an exact list of paths, case-sensitive, and refuses any percent-encoding or `.`/`..` segment, so nothing reaches BlueMap in a form it would read differently. Live markers and the live event stream aren't passed on.
- Shows only the players the viewer may see, and never a player BlueMap marks as being in another world. A player's head picture is there only for players the viewer may see. With Posse, that's players who share a Posse circle with the viewer, in game or away. The same world doesn't count, and neither does `posse.bypass`. Who shares a circle is read once a second, and a copy more than 5 seconds old shows nobody but the viewer. Without Posse, `without-posse.players` decides.
- Fails closed. An installed Posse that's older than 0.13.0, paused or not running means no maps. With no circles set up, each viewer sees only themselves. Without Posse, nothing is shown until you choose. See Optional plugins below for the rest.

## Works with

**Requires**

Requires nothing else.

**Works with**

None of these are needed for BlueMapAuth to work.

- **BlueMap**: the maps themselves.
- **WelcomeWagon**: sign-in.
- **LuckPerms**: permissions for someone who isn't in game.
- **Posse**: circles and home worlds decide who sees which maps and players.
- **Multiverse-Core**: decides which worlds to list when there's no Posse.

**Required by**

Nothing requires it.

## Install or build

Needs Paper 26.1 or newer and Java 25. Everything else is optional; see below.

```
./gradlew build
```

The jar is `build/libs/BlueMapAuth-<version>.jar`. In `plugins/BlueMapAuth/config.yml`, set `enabled: true` and `public-url`. Point your HTTPS proxy at `127.0.0.1:8180`, and set BlueMap's web server to `ip: "127.0.0.1"`. In WelcomeWagon, set `page.map-address` to the same address.

## Optional plugins

Each loads before BlueMapAuth when it's there, so it's never missed.

- **WelcomeWagon** (0.4 or newer): the sign-in. Without it nobody can sign in, and open map sessions end within 30 seconds.
- **BlueMap**: the maps. Without it there are none.
- **LuckPerms**: permissions for someone who isn't in game. Without it, a viewer who isn't in game gets no maps that need a permission, and sees only themselves.
- **Posse** (0.13.0 or newer): circles and home worlds. When it's installed, it always decides. If it's installed but too old, paused, stopped or unable to answer, nobody gets a map. Installed means it's loaded, its `plugins/Posse` folder is there, or a jar in `plugins` is named or declares Posse, so a first install that failed to start still keeps the map shut. If it isn't installed at all, `without-posse` decides.
- Posse's circles come from permissions (`posse.circle.<name>`), so a broad LuckPerms wildcard such as `*` puts whoever holds it in every circle, and they see every player in any circle on the map. Give wildcards only to people you'd trust with that.
- **Multiverse-Core**: only used without Posse, with `without-posse.worlds: auto`. When it's installed, maps follow `world-permission`. When it isn't, every world's map is listed.

## Without Posse

In `config.yml`, `without-posse` has two keys. Both ship empty, and while either is empty no maps are listed, so the map never opens to everyone by default.

- `players`: `self`, each viewer sees only themselves; or `everyone`, every player BlueMap shows on that map.
- `worlds`: `auto`, follow `world-permission` while Multiverse-Core is installed and list every map while it isn't; `permission`, always follow `world-permission`; or `everyone`, list every map.

What each choice does:

- `players: self` with `worlds: permission` shows each viewer only themselves, on the maps of worlds they have `world-permission` for. **Servers with kids should use this, or install Posse and use circles.**
- `worlds: auto` follows `world-permission` on a server with Multiverse-Core. On a server without it, every viewer gets every world's map.
- `players: everyone` or `worlds: everyone` show every viewer every player or every world's map. That suits a server of adults, such as one with no Multiverse and no kids.

BlueMapAuth doesn't refuse any of these. `/bluemapauth status` says what the choice shows, and when it shows every player or every world's map, it says what a server with kids should use instead. Run `/bluemapauth reload` after changing them.

## Bot test

`test/live/bluemapauth.mjs` builds a throwaway server in a temp folder, runs bots and browser requests against it, and deletes it. The settings it needs are at the top of the file. `MK_TEST_MISSING=1` runs it without Posse and LuckPerms, and `MK_TEST_OLD_POSSE` with Posse 0.12.0, to check those paths fail closed. `MK_TEST_NO_POSSE=1` runs it without Posse, from a fresh install through each `without-posse` choice, with and without Multiverse-Core. `MK_TEST_PROXY=1` puts a throwaway Caddy in front, running the staged map site block. It needs Node 22 or newer, and `npm ci` in `test/live` first.

## Commands

- `/bluemapauth status`: whether the map is served, what's wrong with the config or BlueMap's address, which plugins it found, what Posse's state means for the map, and without Posse, what `without-posse` is set to. Needs `bluemapauth.admin`.
- `/bluemapauth reload`: re-reads `config.yml`.

## License

GPL 3.0 only (GPL-3.0-only). Copyright (C) 2026 EXTANT APE. See [LICENSE](LICENSE) and [NOTICE](NOTICE). Releases before this change were MIT and stay MIT.

### What this means for you

A plain summary, not the license itself. The LICENSE file is what counts.

- **Players and server owners:** use it for anything, free, including on a public or paid server. Running it for other people doesn't mean you have to share anything.
- **If you change it for yourself:** go ahead. Changes you keep to yourself stay yours.
- **If you share or sell a copy, changed or not:** give everyone who gets it the full source code under GPL 3.0, and keep the copyright and license notices.
- **If you build it into your own plugin and share that:** your whole plugin has to be GPL 3.0 too.
- **Businesses:** you can use it freely, but you can't ship a closed version.
