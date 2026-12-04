package com.extantape.bluemapauth.access;

/**
 * What the map shows on a server without Posse, from {@code without-posse} in config.yml (owner, 2026-12-04: "If not,
 * then run agnostically and allow those server admins to config how they want"). Both parts start unset, and nothing
 * is shown until the admin sets them. With Posse installed this is ignored.
 *
 * @param players who each viewer sees, or null while unset
 * @param worlds  which worlds' maps each viewer gets, or null while unset
 */
public record WithoutPosse(Players players, Worlds worlds) {
    public static final WithoutPosse UNSET = new WithoutPosse(null, null);

    public enum Players {
        /** Only themselves. */
        SELF,
        /** Every player BlueMap shows on that map. */
        EVERYONE
    }

    public enum Worlds {
        /** {@code world-permission} when Multiverse is installed; every world's map when it isn't. */
        AUTO,
        /** Always {@code world-permission}. */
        PERMISSION,
        /** Every world's map. */
        EVERYONE
    }

    /** Whether the admin has set both parts. */
    public boolean chosen() {
        return players != null && worlds != null;
    }

    /** For {@code /bluemapauth status}, after "Without Posse: ". */
    public String describe() {
        if (!chosen()) return "not set, so no maps are listed. To open the map without Posse, set without-posse.players "
                + "(self or everyone) and without-posse.worlds (auto, permission or everyone) in config.yml, then /bluemapauth reload.";
        String who = players == Players.SELF ? "each viewer sees only themselves" : "each viewer sees every player on the map";
        String where = switch (worlds) {
            case AUTO -> "maps follow world-permission while Multiverse is installed, and every map is listed while it isn't";
            case PERMISSION -> "maps follow world-permission";
            case EVERYONE -> "every map is listed";
        };
        return who + ", and " + where + ".";
    }
}
