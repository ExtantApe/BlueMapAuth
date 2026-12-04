package com.extantape.bluemapauth.access;

import java.util.Set;
import java.util.UUID;
import java.util.function.BiPredicate;
import java.util.function.Predicate;

/** Whether a viewer may see a world's map, and who they see without Posse, for the current {@link Mode} (K907). Pure, for tests. */
final class WorldRule {
    private WorldRule() {}

    /**
     * With Posse: the world's permission and Posse's home worlds. Without it: what without-posse says. Unknown
     * permissions, when they're needed, mean no.
     *
     * @param has             the viewer's permissions, or null if they can't be read
     * @param worldPermission the access permission with {@code {world}} in it, such as {@code multiverse.access.{world}}
     * @param posseMayBeIn    Posse's {@code mayBeIn}; false when Posse can't answer
     */
    static boolean maySee(Mode mode, Predicate<String> has, String worldPermission, String world, BiPredicate<Predicate<String>, String> posseMayBeIn) {
        if (mode == null || !mode.mapsAllowed() || world == null || world.isEmpty()) return false;
        boolean permission = mode.checkWorldPermission(), posse = mode.askPosse();
        if ((permission || posse) && has == null) return false;
        try {
            if (permission && !has.test(worldPermission.replace("{world}", world))) return false;
            return !posse || posseMayBeIn.test(has, world);
        } catch (RuntimeException e) {
            return false;
        }
    }

    /** Without Posse, the players a viewer sees: every listed player if the admin chose that, otherwise only themselves. */
    static Set<UUID> withoutPosse(Mode mode, UUID viewer, Set<UUID> players) {
        if (mode.everyoneVisible()) return Set.copyOf(players);
        return players.contains(viewer) ? Set.of(viewer) : Set.of();
    }
}
