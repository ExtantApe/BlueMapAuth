# Decisions

Dated decisions for this repo, newest last.

- 2026-11-10: created from the ops starter kit, area `minecraft-plugins`.
- 2026-11-10 (owner, D40): Mapkeeper is its own plugin, with no hard dependency on any other.
- 2026-11-10 (owner, D41): players on the map follow chat's reach rules; anyone Mapkeeper can't check stays hidden.
- 2026-11-10 (owner, D43): the map has its own address, `map.<domain>`, and its own host-only cookie from a one-time hand-off. There is never a cookie on the whole domain.
- 2026-11-10 (owner, D54): a viewer who isn't in game sees only players who share a HouseRules circle with them. In game, D41's full chat reach applies. Anything Mapkeeper can't check stays hidden. (Replaced on 2026-12-03, below.)

## 2026-11-14

- **First release and going public.** The owner approved release tags for the staged jars (Helm chat, 2026-11-14, "Go (Recommended)"), under the standing yes of 2026-11-07 for a private Minecraft plugin repo to go public at its first release. Before going public: a history audit (no secrets, private terms, server addresses or player data; only noreply commit emails; no build output), the leak check in CI, an MIT LICENSE and a README status line.

## 2026-11-14

- **Name (owner, D194):** Mapkeeper is renamed BlueMapAuth, so people looking for BlueMap add-ons find it. The owner: "yes… BlueMapAuth". Released as 0.2.0. The owner asked that no old names be kept, so there's no alias, old permission or folder copy.

## 2026-12-03: the web map behind circles (0.4.0, K907)

The owner's answers to the K907 memo (2026-12-03), with D464 (2026-12-04) putting the web map on before the Sunday reset.

- **Map players follow circles only.** In game and away alike, a viewer sees a player only if they share a Posse circle. This replaces D41 and D54's in-game chat reach, under which a kid in game could see an adult in the same world. `posse.bypass` doesn't count either way, on the map only.
- **A world's map needs both Multiverse world access and Posse home worlds.** Posse 0.13.0's `mayBeIn` answers the second part.
- **Everyone with access may sign in.** No extra permission for the map.
- **Waycave gate markers stay off the web map.** Live markers aren't passed on, as before.
- **How this build applies it** (for the Head of Games to review): Posse missing, too old (before 0.13.0) or paused means no maps for anyone, operators included, since home worlds can't be checked. No circles means each viewer sees only themselves, while maps still follow world access and home worlds, which say yes with no circles. Pairs are read once a second on the server thread, and a copy more than 5 seconds old counts as empty. In game, a pair needs both Posse's circles-only check and its permission check, so a player still being placed by home worlds doesn't count.
- **Superseded 2026-12-04, below:** Posse not installed no longer means no maps.
- **The loopback self-check.** A sign-in in front of BlueMap protects nothing if BlueMap can be reached another way, so BlueMapAuth refuses to serve when BlueMap's config listens anywhere but this machine, when the config can't be read, or when anything answers on BlueMap's port at another of this machine's addresses. At runtime the map shuts until a reload. It can't see port forwarding on a router or a tunnel; that's for an outside check.

## 2026-12-04: without Posse, the admin decides (K907)

- **Owner, Head of Games chat, 2026-12-04:** "I think that it shouldn't be opinionated with the BlueMap stuff. IF Posse/circles, etc exists, then always obey them. If not, then run agnostically and allow those server admins to config how they want. For example, a server with no multiverse and only adults doesnt need to worry about this".
- **How this build applies it:** with Posse installed, Posse decides as before, and a Posse that's too old, paused, stopped (including installed but not loaded, seen by its `plugins/Posse` folder) or erroring means no maps. Without Posse, `without-posse.players` (`self` or `everyone`) and `without-posse.worlds` (`auto`, `permission` or `everyone`) decide. Both ship empty, and while either is empty no maps are listed, so a fresh install never opens the map to everyone. `enabled: false` stays the shipped default. `auto` follows `world-permission` while Multiverse-Core is installed (loaded, or its folder there) and skips the world check while it isn't. Posse's `mayBeIn` still says yes when home worlds are off or there are no circles, as in game.
- **Optional plugins are accounted for** (owner, 2026-12-04: optional dependencies are "really great, but need to be accounted for"). Every plugin BlueMapAuth looks up is declared optional in `paper-plugin.yml` with `load: BEFORE`, Multiverse-Core included, and the README says what each one's absence means.

## 2026-12-04: safety review answers (D469)

- **Owner, Games chat, 2026-12-04:** "We don't want the plugin to be opinionated, just able to be set up as public auth agnostically for BlueMap, but it also can work with Posse and Multiverse". So `worlds: auto` without Multiverse-Core, and `everyone` for either key, stay allowed and documented. The README and `/bluemapauth status` say what they show and that servers with kids should use `players: self` with `worlds: permission`, or Posse's circles. Posse's `mayBeIn` stays as built.
- **Fail-closed fixes from the review:** an installed Posse is found by its jar as well as its folder (finding 3); addresses that can't be listed fail the loopback check (finding 4); who's shown re-checks Posse's state per request (finding 5); the README warns about LuckPerms wildcards and circles (finding 8).
