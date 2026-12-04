package com.extantape.bluemapauth;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.NetworkInterface;
import java.net.Socket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.BiPredicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The loopback self-check (K907). BlueMapAuth is only a sign-in if BlueMap's own web server can't be reached any other
 * way, so BlueMapAuth refuses to serve the map when it isn't sure BlueMap listens on this machine only. Two checks, and
 * either one stops the map:
 * <ol>
 *   <li>BlueMap's {@code webserver.conf} must set {@code ip} to 127.0.0.1, ::1 or localhost, unless its web server is
 *       turned off. No {@code ip} line means every address, which is BlueMap's default.</li>
 *   <li>Nothing may answer on BlueMap's port at any of this machine's other addresses, tried directly.</li>
 * </ol>
 * It can't see past this machine: a router or tunnel forwarding to it is the proxy's side, checked from outside.
 */
public final class BlueMapBind {
    private static final Pattern IP = Pattern.compile("(?m)^\\s*ip\\s*[:=]\\s*\"?([^\"\\s#,]*)\"?");
    private static final Pattern PORT = Pattern.compile("(?m)^\\s*port\\s*[:=]\\s*(\\d{1,5})");
    private static final Pattern ENABLED = Pattern.compile("(?m)^\\s*enabled\\s*[:=]\\s*(true|false)");
    private static final Set<String> LOOPBACK = Set.of("127.0.0.1", "::1", "[::1]", "localhost");
    static final int PROBE_TIMEOUT_MS = 300;

    private BlueMapBind() {}

    /**
     * Problems that mean the map mustn't be served, each saying what to do. Empty when both checks pass.
     *
     * @param conf      BlueMap's webserver.conf, or null when BlueMap isn't installed
     * @param urlPort   the port in {@code bluemap-url}
     * @param elsewhere this machine's addresses other than loopback, or null if they couldn't be listed
     * @param answers   whether something answers at an address and port
     */
    public static List<String> check(Path conf, int urlPort, List<InetAddress> elsewhere, BiPredicate<InetAddress, Integer> answers) {
        List<String> problems = new ArrayList<>();
        Set<Integer> ports = new LinkedHashSet<>();
        ports.add(urlPort);
        if (conf != null) {
            String text;
            try {
                text = Files.readString(conf);
            } catch (IOException | RuntimeException e) {
                text = null;
            }
            if (text == null) {
                problems.add("Couldn't read BlueMap's webserver.conf, so BlueMapAuth can't tell whether BlueMap listens on this machine only. "
                        + "The map isn't served until it can.");
            } else {
                String body = withoutComments(text);
                // HOCON keeps the last value for a key, so the last line wins here too.
                String enabled = last(ENABLED, body);
                boolean webOn = !"false".equals(enabled);
                String port = last(PORT, body);
                if (port != null) ports.add(Integer.parseInt(port));
                String bound = last(IP, body);
                if (bound != null) bound = bound.strip();
                if (webOn && (bound == null || !LOOPBACK.contains(bound))) {
                    problems.add("BlueMap's web server listens on " + (bound == null || bound.isEmpty() || bound.equals("0.0.0.0") || bound.equals("::")
                            ? "every address" : "an address other than this machine")
                            + ", so anyone could skip the sign-in. In plugins/BlueMap/webserver.conf set ip: \"127.0.0.1\", run /bluemap reload, "
                            + "then /bluemapauth reload. The map isn't served until then.");
                }
            }
        }
        if (elsewhere == null) {
            problems.add("Couldn't list this machine's network addresses, so BlueMapAuth can't check that BlueMap answers on this machine only. "
                    + "The map isn't served until it can. Try /bluemapauth reload.");
            return List.copyOf(problems);
        }
        // Tried together, so many addresses still take about one timeout in all.
        for (int p : ports) {
            List<java.util.concurrent.Future<Boolean>> tries = new ArrayList<>();
            try (var pool = java.util.concurrent.Executors.newVirtualThreadPerTaskExecutor()) {
                for (InetAddress a : elsewhere) {
                    if (a.isLoopbackAddress()) continue;
                    tries.add(pool.submit(() -> {
                        try {
                            return answers.test(a, p);
                        } catch (RuntimeException e) {
                            return true; // can't tell counts as reachable
                        }
                    }));
                }
            }
            boolean open = false;
            for (var t : tries) {
                try {
                    open |= t.get();
                } catch (Exception e) {
                    open = true;
                }
            }
            if (open) {
                problems.add("Something answers on port " + p + " at one of this machine's network addresses, so BlueMap may be "
                        + "reachable without the sign-in. Keep BlueMap's web server on 127.0.0.1, then /bluemapauth reload. "
                        + "The map isn't served until then.");
            }
        }
        return List.copyOf(problems);
    }

    private static String last(Pattern p, String body) {
        Matcher m = p.matcher(body);
        String found = null;
        while (m.find()) found = m.group(1);
        return found;
    }

    /** HOCON allows # and // comments; a commented-out ip line must not count. */
    static String withoutComments(String text) {
        StringBuilder out = new StringBuilder();
        for (String line : text.split("\n", -1)) {
            String t = line.stripLeading();
            if (t.startsWith("#") || t.startsWith("//")) continue;
            out.append(line).append('\n');
        }
        return out.toString();
    }

    /** This machine's addresses other than loopback, on interfaces that are up. Null if they can't be listed (finding 4). */
    public static List<InetAddress> localAddresses() {
        List<InetAddress> out = new ArrayList<>();
        try {
            for (NetworkInterface n : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!n.isUp() || n.isLoopback()) continue;
                for (InetAddress a : Collections.list(n.getInetAddresses())) if (!a.isLoopbackAddress()) out.add(a);
            }
        } catch (IOException | RuntimeException e) {
            return null;
        }
        return out;
    }

    /** Whether a TCP connection to the address and port opens within {@link #PROBE_TIMEOUT_MS}. */
    public static boolean answers(InetAddress a, int port) {
        try (Socket s = new Socket()) {
            s.connect(new InetSocketAddress(a, port), PROBE_TIMEOUT_MS);
            return true;
        } catch (IOException e) {
            return false;
        }
    }
}
