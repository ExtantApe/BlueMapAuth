package com.extantape.bluemapauth.access;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiPredicate;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * Who may see whom on the map, read on the server thread once a second (K907). Posse's {@code inSharedCircle} only
 * works there, and the map answers from web threads, so they read this instead. One rule for every viewer: a shared
 * Posse circle, and only while Posse says circles are set up (owner, 2026-12-03: "Circles only"). Fails closed: no
 * snapshot, one older than {@link #FRESH_FOR_MS}, or circles not set up means each viewer sees only themselves.
 *
 * @param at      when it was taken, in milliseconds
 * @param circles whether Posse said circles are set up when it was taken
 * @param inGame  each player in game to the other players in game they may see
 * @param online  the players in game, by id, for the check made for a viewer who isn't in game
 */
public record Snapshot<P>(long at, boolean circles, Map<UUID, Set<UUID>> inGame, Map<UUID, P> online) {
    /** A snapshot this old or older counts as empty. Five seconds. */
    public static final long FRESH_FOR_MS = 5_000;

    public Snapshot {
        inGame = Map.copyOf(inGame);
        online = Map.copyOf(online);
    }

    /** Nobody may see anybody: Posse missing, too old, paused, or with no circles. */
    public static <P> Snapshot<P> nobody(long at) {
        return new Snapshot<>(at, false, Map.of(), Map.of());
    }

    public boolean fresh(long now) {
        return now >= at && now - at < FRESH_FOR_MS;
    }

    /**
     * Of {@code players}, the ones {@code viewer} may see: always themselves; a viewer in game, the players this snapshot
     * lists for them; a viewer who isn't, the players in game who share a circle with them, asked of Posse with their
     * permissions read while they're away. Nobody else when the snapshot is stale or circles aren't set up.
     *
     * @param awayPermissions the viewer's permissions while they're away, or null if they can't be read
     * @param sharesCircle    Posse's away check: may someone with these permissions see this player
     */
    public Set<UUID> visible(long now, UUID viewer, Set<UUID> players, Supplier<Predicate<String>> awayPermissions,
                             BiPredicate<Predicate<String>, P> sharesCircle) {
        Set<UUID> out = new HashSet<>();
        if (players.contains(viewer)) out.add(viewer);
        if (!circles || !fresh(now)) return out;
        Set<UUID> mine = inGame.get(viewer);
        if (mine != null) {
            for (UUID id : players) if (mine.contains(id)) out.add(id);
            return out;
        }
        Predicate<String> has = awayPermissions.get();
        if (has == null) return out;
        for (UUID id : players) {
            if (id.equals(viewer)) continue;
            P them = online.get(id);
            if (them == null) continue;
            try {
                if (sharesCircle.test(has, them)) out.add(id);
            } catch (RuntimeException e) {
                // a check that fails is a no
            }
        }
        return out;
    }
}
