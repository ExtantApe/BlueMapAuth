package com.extantape.bluemapauth;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.net.InetAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** K907: the loopback self-check refuses to serve whenever BlueMap might be reachable without the sign-in. */
class BlueMapBindTest {
    @TempDir Path dir;
    /** A documentation address. The probe here is always a made-up one, so it's never contacted. */
    static final InetAddress LAN = InetAddress.ofLiteral("192.0.2.10");
    static final List<InetAddress> NONE = List.of();

    Path conf(String text) throws Exception {
        Path p = dir.resolve("webserver.conf");
        Files.writeString(p, text);
        return p;
    }

    static boolean closed(InetAddress a, Integer p) { return false; }

    @Test
    void loopbackPasses() throws Exception {
        for (String ip : List.of("ip: \"127.0.0.1\"", "ip: \"::1\"", "ip: localhost", "ip = \"127.0.0.1\""))
            assertEquals(List.of(), BlueMapBind.check(conf("enabled: true\nport: 8100\n" + ip + "\n"), 8100, NONE, BlueMapBindTest::closed), ip);
    }

    @Test
    void everyAddressOrAnotherAddressIsRefused() throws Exception {
        for (String ip : List.of("ip: \"0.0.0.0\"", "ip: \"::\"", "ip: \"192.0.2.10\"", "ip: \"\"")) {
            List<String> p = BlueMapBind.check(conf("port: 8100\n" + ip + "\n"), 8100, NONE, BlueMapBindTest::closed);
            assertEquals(1, p.size(), ip);
            assertTrue(p.getFirst().contains("ip: \"127.0.0.1\"") && p.getFirst().contains("isn't served"), p.getFirst());
        }
    }

    @Test
    void noIpLineMeansEveryAddress() throws Exception {
        List<String> p = BlueMapBind.check(conf("port: 8100\n# ip: \"127.0.0.1\"\n// ip: \"127.0.0.1\"\n"), 8100, NONE, BlueMapBindTest::closed);
        assertEquals(1, p.size());
        assertTrue(p.getFirst().contains("every address"), "BlueMap's default, and a commented-out line doesn't count");
    }

    @Test
    void theLastIpLineWinsAsInHocon() throws Exception {
        assertEquals(List.of(), BlueMapBind.check(conf("ip: \"0.0.0.0\"\nip: \"127.0.0.1\"\n"), 8100, NONE, BlueMapBindTest::closed));
        assertEquals(1, BlueMapBind.check(conf("ip: \"127.0.0.1\"\nip: \"0.0.0.0\"\n"), 8100, NONE, BlueMapBindTest::closed).size());
    }

    @Test
    void aWebServerThatIsOffPassesTheConfigCheck() throws Exception {
        assertEquals(List.of(), BlueMapBind.check(conf("enabled: false\nip: \"0.0.0.0\"\n"), 8100, NONE, BlueMapBindTest::closed));
    }

    @Test
    void anUnreadableConfigIsRefused() {
        List<String> p = BlueMapBind.check(dir.resolve("missing.conf"), 8100, NONE, BlueMapBindTest::closed);
        assertEquals(1, p.size());
        assertTrue(p.getFirst().startsWith("Couldn't read BlueMap's webserver.conf"));
    }

    @Test
    void somethingAnsweringOnAnotherAddressIsRefusedWithoutNamingTheAddress() throws Exception {
        List<String> p = BlueMapBind.check(conf("ip: \"127.0.0.1\"\nport: 8100\n"), 8100, List.of(LAN), (a, port) -> true);
        assertEquals(1, p.size());
        assertTrue(p.getFirst().contains("port 8100") && !p.getFirst().contains("192.0.2.10"), p.getFirst());
    }

    @Test
    void bothTheUrlPortAndTheConfigPortAreTried() throws Exception {
        List<Integer> tried = new ArrayList<>();
        BlueMapBind.check(conf("ip: \"127.0.0.1\"\nport: 8123\n"), 8100, List.of(LAN), (a, port) -> { synchronized (tried) { tried.add(port); } return false; });
        assertEquals(List.of(8100, 8123), tried.stream().sorted().toList());
    }

    @Test
    void aProbeThatFailsCountsAsReachable() throws Exception {
        List<String> p = BlueMapBind.check(conf("ip: \"127.0.0.1\"\n"), 8100, List.of(LAN), (a, port) -> { throw new IllegalStateException("made up"); });
        assertEquals(1, p.size());
    }

    @Test
    void loopbackAddressesAreNeverProbedAndNoBlueMapSkipsTheConfig() {
        assertEquals(List.of(), BlueMapBind.check(null, 8100, List.of(InetAddress.getLoopbackAddress()), (a, port) -> true));
    }

    @Test
    void theRealProbeSeesALocalListener() throws Exception {
        try (var s = new java.net.ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
            assertTrue(BlueMapBind.answers(InetAddress.getLoopbackAddress(), s.getLocalPort()));
        }
    }

    @Test
    void addressesThatCantBeListedStopTheMap() throws Exception {
        List<String> p = BlueMapBind.check(conf("ip: \"127.0.0.1\"\n"), 8100, null, (a, port) -> false);
        assertEquals(1, p.size(), p.toString());
        assertTrue(p.getFirst().startsWith("Couldn't list this machine's network addresses"));
        assertEquals(1, BlueMapBind.check(null, 8100, null, (a, port) -> false).size(), "even with BlueMap not installed");
        assertEquals(List.of(), BlueMapBind.check(null, 8100, List.of(), (a, port) -> true), "an empty list is a machine with loopback only");
    }
}
