package com.extantape.bluemapauth;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Every plugin BlueMapAuth looks up is declared in paper-plugin.yml as optional and loading first, so none is missed
 * because it loaded later (owner, 2026-12-04: optional dependencies "need to be accounted for").
 */
class OptionalPluginsTest {
    static final Pattern LOOKUP = Pattern.compile("(?:getPlugin|isPluginEnabled)\\(\"([A-Za-z0-9_-]+)\"\\)|List\\.of\\((\"[A-Za-z]+\"(?:, \"[A-Za-z]+\")*)\\)");

    @Test
    void everyPluginLookedUpIsDeclaredOptionalAndLoadsFirst() throws IOException {
        Set<String> looked = new TreeSet<>();
        try (Stream<Path> files = Files.walk(Path.of("src/main/java"))) {
            for (Path f : files.filter(p -> p.toString().endsWith(".java")).toList()) {
                Matcher m = LOOKUP.matcher(Files.readString(f));
                while (m.find()) {
                    if (m.group(1) != null) looked.add(m.group(1));
                    else if (f.endsWith("BlueMapAuthPlugin.java")) for (String s : m.group(2).split(", ")) looked.add(s.replace("\"", ""));
                }
            }
        }
        assertTrue(looked.containsAll(Set.of("BlueMap", "LuckPerms", "WelcomeWagon", "Posse", "Multiverse-Core")), looked.toString());
        ConfigurationSection deps;
        try (var in = getClass().getResourceAsStream("/paper-plugin.yml")) {
            deps = YamlConfiguration.loadConfiguration(new InputStreamReader(in)).getConfigurationSection("dependencies.server");
        }
        assertNotNull(deps);
        for (String name : looked) {
            assertTrue(deps.contains(name), name + " is looked up but not in paper-plugin.yml");
            assertEquals("BEFORE", deps.getString(name + ".load"), name);
            assertFalse(deps.getBoolean(name + ".required", true), name + " must be optional");
        }
        for (String called : Set.of("WelcomeWagon", "Posse", "Multiverse-Core"))
            assertFalse(deps.getBoolean(called + ".join-classpath", true), called + " is called by name only, so it stays off the classpath");
    }
}
