package com.extantape.bluemapauth.access;

/**
 * What Posse lets the map do, for {@code /bluemapauth status} (K907). Every state but {@link #READY} keeps the map shut
 * in some way, and its line says how and what to do.
 */
public enum PosseState {
    MISSING("missing, so no maps are listed and each viewer sees only themselves. Install Posse 0.13.0 or newer."),
    TOO_OLD("too old for the map (it needs 0.13.0 or newer), so no maps are listed and each viewer sees only themselves. Update Posse."),
    PAUSED("paused or not running, so no maps are listed and each viewer sees only themselves. See /posse status."),
    NO_CIRCLES("found, with no circles set up, so each viewer sees only themselves. Maps still follow world access and home worlds."),
    READY("found, with circles set up. Viewers see only players who share a circle with them.");

    private final String line;

    PosseState(String line) {
        this.line = line;
    }

    /** The status line after "Posse: ". */
    public String line() {
        return line;
    }

    /** Whether maps may be listed at all: Posse is new enough and running. */
    public boolean mapsAllowed() {
        return this == NO_CIRCLES || this == READY;
    }

    /**
     * @param installed   whether a plugin called Posse is installed and enabled
     * @param newEnough   whether it has {@code mayBeIn} (0.13.0 or newer)
     * @param paused      whether it says it's paused, or couldn't say
     * @param circlesSetUp what its {@code circlesSetUp()} answered
     */
    public static PosseState of(boolean installed, boolean newEnough, boolean paused, boolean circlesSetUp) {
        if (!installed) return MISSING;
        if (!newEnough) return TOO_OLD;
        if (paused) return PAUSED;
        return circlesSetUp ? READY : NO_CIRCLES;
    }
}
