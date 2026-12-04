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
- **The loopback self-check.** A sign-in in front of BlueMap protects nothing if BlueMap can be reached another way, so BlueMapAuth refuses to serve when BlueMap's config listens anywhere but this machine, when the config can't be read, or when anything answers on BlueMap's port at another of this machine's addresses. At runtime the map shuts until a reload. It can't see port forwarding on a router or a tunnel; that's for an outside check.
