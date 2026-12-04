package com.extantape.bluemapauth.access;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;
import java.util.function.Predicate;
import java.util.logging.Logger;

/**
 * The real answers, from the plugins on the server. WelcomeWagon and Posse are called by method name with plain Java
 * and Bukkit types, so BlueMapAuth builds without them (D40). BlueMap and LuckPerms are used only when installed. Each
 * missing piece answers "no" (docs/design.md):
 * <ul>
 *   <li>no WelcomeWagon: nobody can sign in, and every map session ends at its next check;</li>
 *   <li>no BlueMap: no maps;</li>
 *   <li>a viewer who isn't in game, and no LuckPerms: no maps that need a permission, and only themselves;</li>
 *   <li>Posse installed (loaded, or its folder there) but not running, older than 0.13.0 or paused: no maps, and only
 *       themselves (K907);</li>
 *   <li>Posse with no circles: only themselves;</li>
 *   <li>no Posse at all: without-posse in config.yml decides, and while it's unset there are no maps (owner, 2026-12-04).</li>
 * </ul>
 */
public final class LiveAccess implements Access {
    static final long PERMISSIONS_FOR_MS = 30_000;
    private static final Class<?>[] MAY_BE_IN = {Predicate.class, String.class};
    private static final Class<?>[] SHARES_CIRCLE = {Predicate.class, Player.class};
    private static final Class<?>[] IN_SHARED_CIRCLE = {Player.class, Player.class};

    private final String worldPermission;
    private final WithoutPosse withoutPosse;
    private final Path pluginsFolder;
    private final boolean posseInstalled, multiverseInstalled;
    private final Logger log;
    private final LongSupplier clock;
    private volatile Map<String, String> mapWorlds = Map.of();
    private volatile Snapshot<Player> snapshot = null;
    private record Cached(Predicate<String> has, long at) {}
    private final Map<UUID, Cached> offline = new ConcurrentHashMap<>();

    /** @param pluginsFolder the server's plugins folder, to tell an installed plugin that didn't load from one that isn't there */
    public LiveAccess(String worldPermission, WithoutPosse withoutPosse, Path pluginsFolder, Logger log, LongSupplier clockMillis) {
        this.worldPermission = worldPermission;
        this.withoutPosse = withoutPosse == null ? WithoutPosse.UNSET : withoutPosse;
        this.pluginsFolder = pluginsFolder;
        // Read once per start or reload: a jar only changes with a restart.
        this.posseInstalled = Installed.inFolder(pluginsFolder, "Posse");
        this.multiverseInstalled = Installed.inFolder(pluginsFolder, "Multiverse-Core");
        this.log = log;
        this.clock = clockMillis;
    }

    /** Re-reads which world each map shows. Call on the server thread, now and then. */
    public void refreshMaps() {
        if (Bukkit.getPluginManager().getPlugin("BlueMap") == null) { mapWorlds = Map.of(); return; }
        try {
            mapWorlds = Map.copyOf(BlueMapWorlds.read());
        } catch (Exception | LinkageError e) {
            log.warning("Couldn't read BlueMap's maps (" + e.getClass().getSimpleName() + "), so the map shows none until it can.");
            mapWorlds = Map.of();
        }
    }

    /**
     * Works out who may see whom among the players in game, from Posse, for the next few seconds of map requests (K907).
     * Call on the server thread, once a second. A pair counts only when Posse's {@code inSharedCircle} and its away
     * check {@code sharesCircle} both say yes, so it's a shared circle and nothing else: standing in the same world
     * doesn't count, and neither does posse.bypass. Anything that goes wrong leaves nobody visible.
     */
    public void takeSnapshot() {
        long now = clock.getAsLong();
        try {
            snapshot = read(now);
        } catch (RuntimeException | LinkageError e) {
            snapshot = Snapshot.nobody(now);
        }
    }

    private Snapshot<Player> read(long now) {
        if (posseState() != PosseState.READY) return Snapshot.nobody(now);
        Plugin posse = Bukkit.getPluginManager().getPlugin("Posse");
        Method inShared, shares;
        try {
            inShared = posse.getClass().getMethod("inSharedCircle", IN_SHARED_CIRCLE);
            shares = posse.getClass().getMethod("sharesCircle", SHARES_CIRCLE);
        } catch (ReflectiveOperationException | RuntimeException e) {
            return Snapshot.nobody(now);
        }
        Map<UUID, Player> online = new HashMap<>();
        for (Player p : Bukkit.getOnlinePlayers()) online.put(p.getUniqueId(), p);
        Map<UUID, Set<UUID>> sees = new HashMap<>();
        for (Player a : online.values()) {
            Set<UUID> mine = new HashSet<>();
            Predicate<String> aHas = a::hasPermission;
            for (Player b : online.values()) {
                if (a == b) continue;
                if (yes(posse, inShared, a, b) && yes(posse, shares, aHas, b)) mine.add(b.getUniqueId());
            }
            sees.put(a.getUniqueId(), mine);
        }
        return new Snapshot<>(now, true, sees, online);
    }

    private static boolean yes(Plugin p, Method m, Object... args) {
        try {
            return Boolean.TRUE.equals(m.invoke(p, args));
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            return false;
        }
    }

    /** What Posse lets the map do right now. Safe from any thread. */
    public PosseState posseState() {
        Plugin p = Bukkit.getPluginManager().getPlugin("Posse");
        if (p == null) return PosseState.of(false, posseInstalled || folderThere("Posse"), false, false, true, false);
        if (!p.isEnabled()) return PosseState.NOT_RUNNING;
        boolean newEnough;
        try {
            p.getClass().getMethod("mayBeIn", MAY_BE_IN);
            newEnough = true;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            newEnough = false;
        }
        Object paused = call("Posse", "paused", new Class<?>[0]);
        Object circles = call("Posse", "circlesSetUp", new Class<?>[0]);
        return PosseState.of(true, true, true, newEnough, !Boolean.FALSE.equals(paused), Boolean.TRUE.equals(circles));
    }

    /** Who decides the map right now. Safe from any thread. */
    public Mode mode() {
        boolean multiverse = Bukkit.getPluginManager().getPlugin("Multiverse-Core") != null || multiverseInstalled || folderThere("Multiverse-Core");
        return new Mode(posseState(), withoutPosse, multiverse);
    }

    public WithoutPosse withoutPosse() { return withoutPosse; }

    /** An unreadable folder counts as there, so a plugin that may be installed is never taken as absent. */
    private boolean folderThere(String plugin) {
        if (pluginsFolder == null) return true;
        try {
            return Files.exists(pluginsFolder.resolve(plugin)) || !Files.isDirectory(pluginsFolder);
        } catch (RuntimeException e) {
            return true;
        }
    }

    /** Whether the player list is being kept up to date: false when the last snapshot is missing or stale. */
    public boolean snapshotFresh() {
        Snapshot<Player> s = snapshot;
        return s != null && s.fresh(clock.getAsLong());
    }

    @Override
    public Optional<Viewer> redeem(String token) {
        Object r = call("WelcomeWagon", "redeemMapHandoff", new Class<?>[]{String.class}, token);
        if (!(r instanceof Map<?, ?> m)) return Optional.empty();
        Object u = m.get("uuid"), n = m.get("name"), s = m.get("session");
        if (!(u instanceof String us) || !(n instanceof String ns) || !(s instanceof String ss)) return Optional.empty();
        try {
            return Optional.of(new Viewer(UUID.fromString(us), ns, ss));
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    @Override
    public boolean live(String session) {
        return Boolean.TRUE.equals(call("WelcomeWagon", "handoffSessionLive", new Class<?>[]{String.class}, session));
    }

    @Override
    public Map<String, String> mapWorlds() { return mapWorlds; }

    /**
     * A world's map needs both: the world's own permission, such as Multiverse's, and Posse's home worlds saying the
     * viewer may be there (owner, 2026-12-03: "Both required"). No Posse, an old or paused one, or permissions that
     * can't be read mean no.
     */
    @Override
    public boolean mayEnter(UUID viewer, String world) {
        Mode mode = mode();
        if (!mode.mapsAllowed()) return false;
        Player p = Bukkit.getPlayer(viewer);
        Predicate<String> has = p != null ? p::hasPermission
                : (mode.checkWorldPermission() || mode.askPosse()) ? offlinePermissions(viewer) : null;
        return WorldRule.maySee(mode, has, worldPermission, world,
                (perms, w) -> Boolean.TRUE.equals(call("Posse", "mayBeIn", MAY_BE_IN, perms, w)));
    }

    @Override
    public Set<UUID> visible(UUID viewer, Set<UUID> players) {
        Mode mode = mode();
        if (mode.posse() == PosseState.ABSENT) return WorldRule.withoutPosse(mode, viewer, players);
        // Asked again here, so a Posse that pauses or stops shows nobody but the viewer at once, not when the copy goes stale.
        if (!mode.circlesAnswer()) return players.contains(viewer) ? Set.of(viewer) : Set.of();
        Snapshot<Player> s = snapshot;
        long now = clock.getAsLong();
        if (s == null) s = Snapshot.nobody(now);
        return s.visible(now, viewer, players, () -> offlinePermissions(viewer),
                (has, them) -> Boolean.TRUE.equals(call("Posse", "sharesCircle", SHARES_CIRCLE, has, them)));
    }

    private Predicate<String> offlinePermissions(UUID viewer) {
        long now = clock.getAsLong();
        Cached c = offline.get(viewer);
        if (c != null && now - c.at() < PERMISSIONS_FOR_MS && now >= c.at()) return c.has();
        if (Bukkit.getPluginManager().getPlugin("LuckPerms") == null) return null;
        Predicate<String> has = OfflinePermissions.of(viewer);
        if (has == null) { offline.remove(viewer); return null; }
        if (offline.size() > 5_000) offline.clear();
        offline.put(viewer, new Cached(has, now));
        return has;
    }

    /** A public method on another plugin by name, or null if the plugin, the method or the call fails. */
    private Object call(String plugin, String method, Class<?>[] types, Object... args) {
        Plugin p = Bukkit.getPluginManager().getPlugin(plugin);
        if (p == null || !p.isEnabled()) return null;
        try {
            Method m = p.getClass().getMethod(method, types);
            return m.invoke(p, args);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            return null;
        }
    }
}
