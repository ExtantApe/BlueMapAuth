package com.extantape.bluemapauth.access;

/**
 * Posse's state, for the map and for {@code /bluemapauth status} (K907). Without Posse, {@code without-posse} in
 * config.yml decides. With Posse installed, only {@link #NO_CIRCLES} and {@link #READY} allow maps: a Posse that's
 * installed but can't answer keeps the map shut.
 */
public enum PosseState {
    ABSENT("not installed, so without-posse in config.yml decides what the map shows."),
    NOT_RUNNING("installed but not running, so no maps are listed and each viewer sees only themselves. "
            + "If you removed Posse on purpose, delete the plugins/Posse folder too, then run /bluemapauth reload."),
    TOO_OLD("too old for the map (it needs 0.13.0 or newer), so no maps are listed and each viewer sees only themselves. Update Posse."),
    PAUSED("paused, so no maps are listed and each viewer sees only themselves. See /posse status."),
    NO_CIRCLES("found, with no circles set up, so each viewer sees only themselves. Maps follow world access. Posse allows every world when circles or home worlds are off."),
    READY("found, with circles set up. Viewers see only players who share a circle with them.");

    private final String line;

    PosseState(String line) {
        this.line = line;
    }

    /** The status line after "Posse: ". */
    public String line() {
        return line;
    }

    /** With Posse installed, whether maps may be listed: it's new enough and running. */
    public boolean mapsAllowed() {
        return this == NO_CIRCLES || this == READY;
    }

    /**
     * @param loaded       whether a plugin called Posse is loaded
     * @param folderThere  whether plugins/Posse exists, so Posse was installed even if it didn't load
     * @param enabled      whether that plugin is enabled
     * @param newEnough    whether it has {@code mayBeIn} (0.13.0 or newer)
     * @param paused       whether it says it's paused, or couldn't say
     * @param circlesSetUp what its {@code circlesSetUp()} answered
     */
    public static PosseState of(boolean loaded, boolean folderThere, boolean enabled, boolean newEnough, boolean paused, boolean circlesSetUp) {
        if (!loaded) return folderThere ? NOT_RUNNING : ABSENT;
        if (!enabled) return NOT_RUNNING;
        if (!newEnough) return TOO_OLD;
        if (paused) return PAUSED;
        return circlesSetUp ? READY : NO_CIRCLES;
    }
}
