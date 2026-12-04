package com.extantape.bluemapauth.access;

import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BiPredicate;
import java.util.function.Predicate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * K907: one player rule for the map, a shared circle, read from a snapshot taken once a second. Kid and Mum share the
 * family circle; Adult is in another circle; all three stand in the same world.
 */
class SnapshotTest {
    static final UUID KID = UUID.fromString("00000000-0000-0000-0000-00000000000a");
    static final UUID MUM = UUID.fromString("00000000-0000-0000-0000-00000000000b");
    static final UUID ADULT = UUID.fromString("00000000-0000-0000-0000-00000000000c");
    static final UUID AWAY = UUID.fromString("00000000-0000-0000-0000-0000000000ff");
    static final Set<UUID> ALL = Set.of(KID, MUM, ADULT);
    static final long T = 1_800_000_000_000L;

    /** The away check: the family circle's permission on the viewer, and the target being Kid or Mum. */
    static final BiPredicate<Predicate<String>, String> SHARES = (has, them) -> has.test("posse.circle.family") && Set.of("Kid", "Mum").contains(them);
    static final Predicate<String> FAMILY = "posse.circle.family"::equals;

    static Snapshot<String> taken(boolean circles) {
        return new Snapshot<>(T, circles,
                Map.of(KID, Set.of(MUM), MUM, Set.of(KID), ADULT, Set.of()),
                Map.of(KID, "Kid", MUM, "Mum", ADULT, "Adult"));
    }

    @Test
    void aKidInGameNeverSeesAnAdultFromAnotherCircleInTheSameWorld() {
        assertEquals(Set.of(KID, MUM), taken(true).visible(T + 500, KID, ALL, () -> null, SHARES));
        assertEquals(Set.of(ADULT), taken(true).visible(T + 500, ADULT, ALL, () -> null, SHARES), "nor does the adult see the kid");
    }

    @Test
    void anInGameViewerIsNeverAskedTheAwayCheck() {
        AtomicInteger asked = new AtomicInteger();
        taken(true).visible(T, ADULT, ALL, () -> { asked.incrementAndGet(); return n -> true; }, (h, t) -> true);
        assertEquals(0, asked.get(), "permissions read while away could be wider than the snapshot");
    }

    @Test
    void aViewerWhoIsntInGameSeesOnlyTheirCircle() {
        assertEquals(Set.of(KID, MUM), taken(true).visible(T, AWAY, ALL, () -> FAMILY, SHARES));
        assertEquals(Set.of(), taken(true).visible(T, AWAY, ALL, () -> node -> false, SHARES));
    }

    @Test
    void anAwayViewerWhosePermissionsCantBeReadSeesOnlyThemselves() {
        assertEquals(Set.of(AWAY), taken(true).visible(T, AWAY, Set.of(AWAY, KID), () -> null, SHARES));
    }

    @Test
    void noCirclesSetUpMeansOnlyThemselves() {
        assertEquals(Set.of(KID), taken(false).visible(T, KID, ALL, () -> FAMILY, SHARES));
        assertEquals(Set.of(KID), Snapshot.<String>nobody(T).visible(T, KID, ALL, () -> FAMILY, SHARES));
        assertEquals(Set.of(), Snapshot.<String>nobody(T).visible(T, AWAY, ALL, () -> FAMILY, SHARES));
    }

    @Test
    void aSnapshotFiveSecondsOldOrFromTheFutureCountsAsEmpty() {
        assertEquals(Set.of(KID, MUM), taken(true).visible(T + 4_999, KID, ALL, () -> null, SHARES));
        assertEquals(Set.of(KID), taken(true).visible(T + 5_000, KID, ALL, () -> null, SHARES));
        assertEquals(Set.of(KID), taken(true).visible(T - 1, KID, ALL, () -> null, SHARES), "a clock that went back");
        assertEquals(Set.of(), taken(true).visible(T + 5_000, AWAY, ALL, () -> FAMILY, SHARES), "away viewers too");
        assertTrue(taken(true).fresh(T) && !taken(true).fresh(T + Snapshot.FRESH_FOR_MS));
    }

    @Test
    void aPlayerTheSnapshotDoesntListIsNeverShownToAnAwayViewer() {
        UUID late = UUID.fromString("00000000-0000-0000-0000-0000000000ee");
        AtomicInteger asked = new AtomicInteger();
        var s = taken(true).visible(T, AWAY, Set.of(late), () -> FAMILY, (h, t) -> { asked.incrementAndGet(); return true; });
        assertEquals(Set.of(), s);
        assertEquals(0, asked.get());
    }

    @Test
    void aFailingCheckIsANo() {
        assertEquals(Set.of(), taken(true).visible(T, AWAY, ALL, () -> FAMILY, (h, t) -> { throw new IllegalStateException("made up"); }));
    }

    @Test
    void aViewerIsShownOnlyWhenListed() {
        assertEquals(Set.of(MUM), taken(true).visible(T, KID, Set.of(MUM), () -> null, SHARES), "themselves only when BlueMap lists them");
    }
}
