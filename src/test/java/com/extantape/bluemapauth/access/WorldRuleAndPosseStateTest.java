package com.extantape.bluemapauth.access;

import org.junit.jupiter.api.Test;

import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Predicate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** K907: a world's map needs Multiverse access and Posse's home worlds, and Posse's state decides what the map may do. */
class WorldRuleAndPosseStateTest {
    static final String NODE = "multiverse.access.{world}";

    @Test
    void bothTheWorldPermissionAndHomeWorldsAreNeeded() {
        Predicate<String> kid = Set.of("multiverse.access.kidland", "multiverse.access.grownups")::contains;
        assertTrue(WorldRule.maySee(kid, NODE, "kidland", (h, w) -> w.equals("kidland")));
        assertFalse(WorldRule.maySee(kid, NODE, "grownups", (h, w) -> w.equals("kidland")), "access to an adult world their home worlds exclude");
        assertFalse(WorldRule.maySee(kid, NODE, "other", (h, w) -> true), "home worlds alone aren't enough");
    }

    @Test
    void posseIsNotAskedWithoutTheWorldPermission() {
        AtomicInteger asked = new AtomicInteger();
        assertFalse(WorldRule.maySee(n -> false, NODE, "kidland", (h, w) -> { asked.incrementAndGet(); return true; }));
        assertEquals(0, asked.get());
    }

    @Test
    void unknownPermissionsOrAFailureMeanNoMap() {
        assertFalse(WorldRule.maySee(null, NODE, "kidland", (h, w) -> true));
        assertFalse(WorldRule.maySee(n -> true, NODE, null, (h, w) -> true));
        assertFalse(WorldRule.maySee(n -> true, NODE, "", (h, w) -> true));
        assertFalse(WorldRule.maySee(n -> { throw new IllegalStateException("made up"); }, NODE, "kidland", (h, w) -> true));
        assertFalse(WorldRule.maySee(n -> true, NODE, "kidland", (h, w) -> { throw new IllegalStateException("made up"); }));
    }

    @Test
    void posseStatesInOrder() {
        assertEquals(PosseState.MISSING, PosseState.of(false, true, false, true));
        assertEquals(PosseState.TOO_OLD, PosseState.of(true, false, false, true), "0.12.0 has no mayBeIn");
        assertEquals(PosseState.PAUSED, PosseState.of(true, true, true, true));
        assertEquals(PosseState.NO_CIRCLES, PosseState.of(true, true, false, false));
        assertEquals(PosseState.READY, PosseState.of(true, true, false, true));
    }

    @Test
    void onlyARunningNewEnoughPosseAllowsMaps() {
        assertFalse(PosseState.MISSING.mapsAllowed());
        assertFalse(PosseState.TOO_OLD.mapsAllowed());
        assertFalse(PosseState.PAUSED.mapsAllowed());
        assertTrue(PosseState.NO_CIRCLES.mapsAllowed());
        assertTrue(PosseState.READY.mapsAllowed());
        assertTrue(PosseState.TOO_OLD.line().contains("0.13.0") && PosseState.TOO_OLD.line().contains("no maps"));
    }
}
