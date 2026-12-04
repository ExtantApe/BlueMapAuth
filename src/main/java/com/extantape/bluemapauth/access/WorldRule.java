package com.extantape.bluemapauth.access;

import java.util.function.BiPredicate;
import java.util.function.Predicate;

/** Whether a viewer may see a world's map: both its access permission and Posse's home worlds (K907). Pure, for tests. */
final class WorldRule {
    private WorldRule() {}

    /**
     * @param has             the viewer's permissions, or null if they can't be read
     * @param worldPermission the access permission with {@code {world}} in it, such as {@code multiverse.access.{world}}
     * @param posseMayBeIn    Posse's {@code mayBeIn}; false when Posse can't answer
     */
    static boolean maySee(Predicate<String> has, String worldPermission, String world, BiPredicate<Predicate<String>, String> posseMayBeIn) {
        if (has == null || world == null || world.isEmpty()) return false;
        try {
            if (!has.test(worldPermission.replace("{world}", world))) return false;
            return posseMayBeIn.test(has, world);
        } catch (RuntimeException e) {
            return false;
        }
    }
}
