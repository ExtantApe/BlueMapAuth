package com.extantape.bluemapauth.access;

/**
 * Who decides the map right now (K907; owner, 2026-12-04: "IF Posse/circles, etc exists, then always obey them. If
 * not, then run agnostically"). With Posse installed, Posse decides, and any Posse that can't answer means no maps.
 * Without it, {@code without-posse} in config.yml decides, and nothing is shown until that's set. Pure, for tests.
 *
 * @param posse      Posse's state
 * @param without    the without-posse settings
 * @param multiverse whether Multiverse is installed (loaded, or its folder is there)
 */
public record Mode(PosseState posse, WithoutPosse without, boolean multiverse) {
    /** Whether any map may be listed. */
    public boolean mapsAllowed() {
        return posse == PosseState.ABSENT ? without.chosen() : posse.mapsAllowed();
    }

    /** Whether a world's map needs {@code world-permission}. With Posse it always does, as before. */
    public boolean checkWorldPermission() {
        if (posse != PosseState.ABSENT) return true;
        return without.worlds() == WithoutPosse.Worlds.PERMISSION || (without.worlds() == WithoutPosse.Worlds.AUTO && multiverse);
    }

    /** Whether Posse's home worlds must also say yes. */
    public boolean askPosse() {
        return posse != PosseState.ABSENT;
    }

    /**
     * Without Posse, whether the admin's choice shows every player or every world's map to every viewer, so status
     * says what that means for kids. Never a refusal: the owner wants it settable (D469, 2026-12-04).
     */
    public boolean openToEveryone() {
        if (posse != PosseState.ABSENT || !without.chosen()) return false;
        return everyoneVisible() || without.worlds() == WithoutPosse.Worlds.EVERYONE || (without.worlds() == WithoutPosse.Worlds.AUTO && !multiverse);
    }

    /** Whether Posse's circles decide who's shown right now. Anything else means the viewer sees only themselves. */
    public boolean circlesAnswer() {
        return posse == PosseState.READY;
    }

    /** Whether every player on a map is shown, which only an admin's without-posse choice can turn on. */
    public boolean everyoneVisible() {
        return posse == PosseState.ABSENT && without.chosen() && without.players() == WithoutPosse.Players.EVERYONE;
    }
}
