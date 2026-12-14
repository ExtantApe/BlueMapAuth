package com.extantape.bluemapauth.access;

import org.junit.jupiter.api.Test;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Predicate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * K907: with Posse installed, a world's map needs the world's permission and Posse's home worlds, and a Posse that can't
 * answer means no maps. Without Posse, without-posse in config.yml decides, and nothing is shown while it's unset
 * (owner, 2026-12-04).
 */
class WorldRuleAndPosseStateTest {
    static final String NODE = "multiverse.access.{world}";
    static final WithoutPosse SELF_AUTO = new WithoutPosse(WithoutPosse.Players.SELF, WithoutPosse.Worlds.AUTO);
    static final Mode WITH_POSSE = new Mode(PosseState.READY, WithoutPosse.UNSET, true);
    static final UUID KID = new UUID(0, 1), MUM = new UUID(0, 2), ADULT = new UUID(0, 3);

    static Mode without(WithoutPosse w, boolean multiverse) {
        return new Mode(PosseState.ABSENT, w, multiverse);
    }

    // --- Posse installed: always obeyed ---

    @Test
    void withPosseBothTheWorldPermissionAndHomeWorldsAreNeeded() {
        Predicate<String> kid = Set.of("multiverse.access.kidland", "multiverse.access.grownups")::contains;
        assertTrue(WorldRule.maySee(WITH_POSSE, kid, NODE, "kidland", (h, w) -> w.equals("kidland")));
        assertFalse(WorldRule.maySee(WITH_POSSE, kid, NODE, "grownups", (h, w) -> w.equals("kidland")), "access to an adult world their home worlds exclude");
        assertFalse(WorldRule.maySee(WITH_POSSE, kid, NODE, "other", (h, w) -> true), "home worlds alone aren't enough");
    }

    @Test
    void withPosseTheWorldPermissionIsCheckedEvenWithoutMultiverse() {
        Mode noMv = new Mode(PosseState.NO_CIRCLES, SELF_AUTO, false);
        assertFalse(WorldRule.maySee(noMv, n -> false, NODE, "kidland", (h, w) -> true));
        assertTrue(WorldRule.maySee(noMv, n -> true, NODE, "kidland", (h, w) -> true));
    }

    @Test
    void withPosseWithoutPosseSettingsAreIgnored() {
        Mode everyone = new Mode(PosseState.READY, new WithoutPosse(WithoutPosse.Players.EVERYONE, WithoutPosse.Worlds.EVERYONE), false);
        assertFalse(everyone.everyoneVisible(), "everyone is a without-Posse choice only");
        assertTrue(everyone.checkWorldPermission());
        assertFalse(WorldRule.maySee(everyone, n -> true, NODE, "kidland", (h, w) -> false), "home worlds still say no");
    }

    @Test
    void posseIsNotAskedWithoutTheWorldPermission() {
        AtomicInteger asked = new AtomicInteger();
        assertFalse(WorldRule.maySee(WITH_POSSE, n -> false, NODE, "kidland", (h, w) -> { asked.incrementAndGet(); return true; }));
        assertEquals(0, asked.get());
    }

    @Test
    void unknownPermissionsOrAFailureMeanNoMap() {
        assertFalse(WorldRule.maySee(WITH_POSSE, null, NODE, "kidland", (h, w) -> true));
        assertFalse(WorldRule.maySee(WITH_POSSE, n -> true, NODE, null, (h, w) -> true));
        assertFalse(WorldRule.maySee(WITH_POSSE, n -> true, NODE, "", (h, w) -> true));
        assertFalse(WorldRule.maySee(WITH_POSSE, n -> { throw new IllegalStateException("made up"); }, NODE, "kidland", (h, w) -> true));
        assertFalse(WorldRule.maySee(WITH_POSSE, n -> true, NODE, "kidland", (h, w) -> { throw new IllegalStateException("made up"); }), "a Posse error means no");
        assertFalse(WorldRule.maySee(null, n -> true, NODE, "kidland", (h, w) -> true));
    }

    @Test
    void anInstalledPosseThatCantAnswerMeansNoMapsWhateverWithoutPosseSays() {
        WithoutPosse open = new WithoutPosse(WithoutPosse.Players.EVERYONE, WithoutPosse.Worlds.EVERYONE);
        for (PosseState s : new PosseState[]{PosseState.NOT_RUNNING, PosseState.TOO_OLD, PosseState.PAUSED}) {
            Mode m = new Mode(s, open, false);
            assertFalse(m.mapsAllowed(), s.name());
            assertFalse(m.everyoneVisible(), s.name());
            assertFalse(WorldRule.maySee(m, n -> true, NODE, "kidland", (h, w) -> true), s.name());
            assertTrue(s.line().contains("no maps"), s.name());
        }
    }

    // --- Posse not installed: without-posse decides ---

    @Test
    void withoutPosseNothingIsShownUntilBothPartsAreSet() {
        for (WithoutPosse w : new WithoutPosse[]{WithoutPosse.UNSET, new WithoutPosse(WithoutPosse.Players.SELF, null),
                new WithoutPosse(null, WithoutPosse.Worlds.EVERYONE)}) {
            for (boolean mv : new boolean[]{true, false}) {
                Mode m = without(w, mv);
                assertFalse(m.mapsAllowed());
                assertFalse(WorldRule.maySee(m, n -> true, NODE, "world", (h, w2) -> true));
                assertEquals(Set.of(KID), WorldRule.withoutPosse(m, KID, Set.of(KID, MUM, ADULT)), "never more than themselves");
            }
        }
        assertTrue(WithoutPosse.UNSET.describe().contains("without-posse.players") && WithoutPosse.UNSET.describe().contains("no maps"));
    }

    @Test
    void autoWithMultiverseFollowsTheWorldPermission() {
        Mode m = without(SELF_AUTO, true);
        assertTrue(m.checkWorldPermission());
        assertFalse(m.askPosse());
        assertTrue(WorldRule.maySee(m, Set.of("multiverse.access.world")::contains, NODE, "world", (h, w) -> false), "Posse isn't asked");
        assertFalse(WorldRule.maySee(m, Set.of("multiverse.access.world")::contains, NODE, "world_the_end", (h, w) -> true));
        assertFalse(WorldRule.maySee(m, null, NODE, "world", (h, w) -> true), "unknown permissions mean no");
    }

    @Test
    void autoWithoutMultiverseSkipsTheWorldCheck() {
        Mode m = without(SELF_AUTO, false);
        assertFalse(m.checkWorldPermission());
        assertTrue(WorldRule.maySee(m, n -> false, NODE, "world_the_end", (h, w) -> false));
        assertTrue(WorldRule.maySee(m, null, NODE, "world", (h, w) -> false), "permissions aren't needed, so unknown ones don't matter");
    }

    @Test
    void permissionAlwaysChecksAndEveryoneNeverDoes() {
        Mode perm = without(new WithoutPosse(WithoutPosse.Players.SELF, WithoutPosse.Worlds.PERMISSION), false);
        assertFalse(WorldRule.maySee(perm, n -> false, NODE, "world", (h, w) -> true));
        assertTrue(WorldRule.maySee(perm, n -> true, NODE, "world", (h, w) -> false));
        Mode all = without(new WithoutPosse(WithoutPosse.Players.SELF, WithoutPosse.Worlds.EVERYONE), true);
        assertTrue(WorldRule.maySee(all, n -> false, NODE, "world", (h, w) -> false), "even with Multiverse installed");
    }

    @Test
    void playersSelfShowsOnlyTheViewerAndEveryoneShowsAll() {
        Mode self = without(SELF_AUTO, false);
        assertEquals(Set.of(KID), WorldRule.withoutPosse(self, KID, Set.of(KID, MUM, ADULT)));
        assertEquals(Set.of(), WorldRule.withoutPosse(self, KID, Set.of(MUM, ADULT)), "an away viewer isn't listed, so sees no one");
        Mode all = without(new WithoutPosse(WithoutPosse.Players.EVERYONE, WithoutPosse.Worlds.AUTO), false);
        assertTrue(all.everyoneVisible());
        assertEquals(Set.of(KID, MUM, ADULT), WorldRule.withoutPosse(all, KID, Set.of(KID, MUM, ADULT)));
    }

    // --- Posse's state ---

    @Test
    void posseStatesInOrder() {
        assertEquals(PosseState.ABSENT, PosseState.of(false, false, false, false, true, false), "not loaded and no folder: not installed");
        assertEquals(PosseState.NOT_RUNNING, PosseState.of(false, true, false, true, false, true), "its folder is there: installed but didn't load");
        assertEquals(PosseState.NOT_RUNNING, PosseState.of(true, true, false, true, false, true), "loaded but disabled");
        assertEquals(PosseState.TOO_OLD, PosseState.of(true, true, true, false, false, true), "0.12.0 has no mayBeIn");
        assertEquals(PosseState.PAUSED, PosseState.of(true, true, true, true, true, true));
        assertEquals(PosseState.NO_CIRCLES, PosseState.of(true, true, true, true, false, false));
        assertEquals(PosseState.READY, PosseState.of(true, true, true, true, false, true));
    }

    @Test
    void onlyARunningNewEnoughPosseAllowsMaps() {
        assertFalse(PosseState.ABSENT.mapsAllowed(), "on its own; without-posse decides then");
        assertFalse(PosseState.NOT_RUNNING.mapsAllowed());
        assertFalse(PosseState.TOO_OLD.mapsAllowed());
        assertFalse(PosseState.PAUSED.mapsAllowed());
        assertTrue(PosseState.NO_CIRCLES.mapsAllowed());
        assertTrue(PosseState.READY.mapsAllowed());
        assertTrue(PosseState.TOO_OLD.line().contains("0.13.0"));
        assertTrue(PosseState.NO_CIRCLES.line().contains("Maps follow world access."));
    }

    @Test
    void onlyAReadyPosseLetsCirclesDecideWhoIsShown() {
        for (PosseState st : PosseState.values())
            assertEquals(st == PosseState.READY, new Mode(st, SELF_AUTO, false).circlesAnswer(), st.name());
    }

    @Test
    void statusWarnsWhenTheChoiceShowsEveryoneOrEveryWorld() {
        assertTrue(without(SELF_AUTO, false).openToEveryone(), "auto without Multiverse lists every map");
        assertFalse(without(SELF_AUTO, true).openToEveryone());
        assertFalse(without(new WithoutPosse(WithoutPosse.Players.SELF, WithoutPosse.Worlds.PERMISSION), false).openToEveryone());
        assertTrue(without(new WithoutPosse(WithoutPosse.Players.EVERYONE, WithoutPosse.Worlds.PERMISSION), true).openToEveryone());
        assertTrue(without(new WithoutPosse(WithoutPosse.Players.SELF, WithoutPosse.Worlds.EVERYONE), true).openToEveryone());
        assertFalse(without(WithoutPosse.UNSET, false).openToEveryone(), "unset shows nothing");
        assertFalse(new Mode(PosseState.READY, new WithoutPosse(WithoutPosse.Players.EVERYONE, WithoutPosse.Worlds.EVERYONE), false).openToEveryone(), "Posse decides");
    }
}
