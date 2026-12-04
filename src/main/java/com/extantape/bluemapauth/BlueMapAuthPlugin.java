package com.extantape.bluemapauth;

import com.extantape.bluemapauth.access.LiveAccess;
import com.extantape.bluemapauth.access.PosseState;
import com.extantape.bluemapauth.access.WithoutPosse;
import com.extantape.bluemapauth.web.MapServer;
import io.papermc.paper.command.brigadier.BasicCommand;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.command.CommandSender;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

import java.io.IOException;
import java.util.List;

/**
 * BlueMapAuth: BlueMap's web map behind a sign-in (docs/design.md). Off until {@code enabled: true} and every setting is
 * safe. {@code /bluemapauth status} says what's on and why not; {@code /bluemapauth reload} re-reads the config.
 */
public final class BlueMapAuthPlugin extends JavaPlugin {
    public static final String ADMIN = "bluemapauth.admin";

    private MapServer server;
    private LiveAccess access;
    private BukkitTask refresh, snapshots, bindCheck;
    private volatile List<String> problems = List.of();
    private volatile boolean enabled;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        start();
        getLifecycleManager().registerEventHandler(LifecycleEvents.COMMANDS, e -> e.registrar().register("bluemapauth",
                "BlueMapAuth's status, and reloading its settings.", List.of(), new BasicCommand() {
                    @Override
                    public void execute(CommandSourceStack source, String[] args) {
                        command(source.getSender(), args);
                    }

                    @Override
                    public String permission() { return ADMIN; }
                }));
    }

    @Override
    public void onDisable() { stop(); }

    private void start() {
        reloadConfig();
        Setup.Result r = Setup.read(getConfig());
        problems = r.problems();
        enabled = r.enabled();
        if (!r.enabled()) { getLogger().info("BlueMapAuth is off (enabled: false), so the map isn't served."); return; }
        if (!r.ok()) {
            for (String p : r.problems()) getLogger().severe(p);
            getLogger().severe("BlueMapAuth didn't start, so the map isn't served. Fix the lines above, then /bluemapauth reload.");
            return;
        }
        // The loopback self-check comes first: with BlueMap reachable another way, a sign-in protects nothing (K907).
        List<String> unsafe = bindProblems(r.settings().blueMap().getPort());
        if (!unsafe.isEmpty()) {
            problems = unsafe;
            for (String p : unsafe) getLogger().severe(p);
            return;
        }
        access = new LiveAccess(r.worldPermission(), r.withoutPosse(), getDataFolder().toPath().getParent(), getLogger(), System::currentTimeMillis);
        access.refreshMaps();
        access.takeSnapshot();
        refresh = getServer().getScheduler().runTaskTimer(this, access::refreshMaps, 20L * 30, 20L * 30);
        snapshots = getServer().getScheduler().runTaskTimer(this, access::takeSnapshot, 20L, 20L);
        server = new MapServer(r.settings(), access, getLogger(), System::currentTimeMillis);
        try {
            server.start();
            getLogger().info("Serving the map on " + r.settings().bind() + ":" + server.port() + " for " + r.settings().publicUrl()
                    + ", " + access.mapWorlds().size() + " map(s) known.");
        } catch (IOException e) {
            getLogger().severe("Couldn't listen on " + r.settings().bind() + ":" + r.settings().port() + " (" + e.getMessage() + "). Pick a free port.");
            stop();
            return;
        }
        PosseState posse = access.posseState();
        if (posse == PosseState.ABSENT) {
            if (r.withoutPosse().chosen()) getLogger().info("Posse isn't installed. Without Posse: " + r.withoutPosse().describe());
            else getLogger().warning("Posse isn't installed. Without Posse: " + r.withoutPosse().describe());
        } else if (posse != PosseState.READY) getLogger().warning("Posse: " + posse.line());
        // Checked again every 30 seconds, off the server thread. If it fails, the map shuts until a reload.
        MapServer serving = server;
        int bluePort = r.settings().blueMap().getPort();
        bindCheck = getServer().getScheduler().runTaskTimerAsynchronously(this, () -> {
            List<String> now = bindProblems(bluePort);
            if (!now.isEmpty() && serving.closedBecause() == null) {
                serving.close(now.getFirst());
                for (String p : now) getLogger().severe(p);
            }
        }, 20L * 30, 20L * 30);
    }

    /** The loopback self-check against BlueMap's config on disk and this machine's other addresses. */
    private List<String> bindProblems(int blueMapPort) {
        boolean blueMap = getServer().getPluginManager().getPlugin("BlueMap") != null;
        java.nio.file.Path conf = blueMap ? getDataFolder().toPath().resolveSibling("BlueMap").resolve("webserver.conf") : null;
        return BlueMapBind.check(conf, blueMapPort, BlueMapBind.localAddresses(), BlueMapBind::answers);
    }

    private void stop() {
        if (refresh != null) refresh.cancel();
        if (snapshots != null) snapshots.cancel();
        if (bindCheck != null) bindCheck.cancel();
        if (server != null) server.stop();
        refresh = null;
        snapshots = null;
        bindCheck = null;
        server = null;
        access = null;
    }

    private void command(CommandSender to, String[] args) {
        String sub = args.length == 0 ? "status" : args[0];
        switch (sub) {
            case "reload" -> {
                stop();
                start();
                to.sendMessage(Component.text(server != null ? "BlueMapAuth reloaded and serving the map." : "BlueMapAuth reloaded. The map isn't served: see /bluemapauth status.",
                        server != null ? NamedTextColor.GREEN : NamedTextColor.YELLOW));
            }
            case "status" -> {
                MapServer serving = server;
                LiveAccess live = access;
                String shut = serving == null ? null : serving.closedBecause();
                if (serving != null && shut == null) {
                    to.sendMessage(Component.text("Serving the map on port " + serving.port() + ", " + live.mapWorlds().size() + " map(s) known.", NamedTextColor.GREEN));
                } else {
                    to.sendMessage(Component.text("Not serving the map.", NamedTextColor.YELLOW));
                    if (shut != null) to.sendMessage(Component.text("- " + shut, NamedTextColor.RED));
                    if (!enabled) to.sendMessage(Component.text("- It's off (enabled: false in config.yml). Set enabled: true once the settings here are right, then /bluemapauth reload.", NamedTextColor.YELLOW));
                }
                for (String p : problems) to.sendMessage(Component.text("- " + p, NamedTextColor.RED));
                for (String name : List.of("WelcomeWagon", "BlueMap", "LuckPerms")) {
                    boolean on = getServer().getPluginManager().isPluginEnabled(name);
                    to.sendMessage(Component.text(name + ": " + (on ? "found" : "missing, so " + missing(name)), on ? NamedTextColor.WHITE : NamedTextColor.RED));
                }
                LiveAccess asked = live != null ? live : new LiveAccess("", Setup.read(getConfig()).withoutPosse(), getDataFolder().toPath().getParent(), getLogger(), System::currentTimeMillis);
                PosseState posse = asked.posseState();
                WithoutPosse without = asked.withoutPosse();
                boolean fine = posse == PosseState.READY || (posse == PosseState.ABSENT && without.chosen());
                to.sendMessage(Component.text("Posse: " + posse.line(), fine ? NamedTextColor.WHITE : NamedTextColor.RED));
                if (posse == PosseState.ABSENT) {
                    to.sendMessage(Component.text("Without Posse: " + without.describe(), without.chosen() ? NamedTextColor.WHITE : NamedTextColor.RED));
                    if (without.worlds() == WithoutPosse.Worlds.AUTO)
                        to.sendMessage(Component.text("Multiverse-Core: " + (asked.mode().multiverse() ? "installed, so maps follow world-permission." : "not installed, so every world's map is listed."), NamedTextColor.WHITE));
                    if (asked.mode().openToEveryone())
                        to.sendMessage(Component.text("Every viewer sees " + (asked.mode().everyoneVisible() ? "every player on the map" : "every world's map")
                                + ". That suits a server of adults. On a server with kids, set without-posse.players: self and without-posse.worlds: permission, or install Posse and use circles.", NamedTextColor.YELLOW));
                }
                if (live != null && posse == PosseState.READY && !live.snapshotFresh())
                    to.sendMessage(Component.text("The player list hasn't been updated for over 5 seconds, so each viewer sees only themselves until it is.", NamedTextColor.RED));
            }
            default -> to.sendMessage(Component.text("Use /bluemapauth status or /bluemapauth reload.", NamedTextColor.RED));
        }
    }

    private static String missing(String plugin) {
        return switch (plugin) {
            case "WelcomeWagon" -> "nobody can sign in to the map";
            case "BlueMap" -> "there are no maps to show";
            default -> "someone who isn't in game sees no maps and no other players";
        };
    }
}
