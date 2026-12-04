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

    /** Whether every player on a map is shown, which only an admin's without-posse choice can turn on. */
    public boolean everyoneVisible() {
        return posse == PosseState.ABSENT && without.chosen() && without.players() == WithoutPosse.Players.EVERYONE;
    }
}
