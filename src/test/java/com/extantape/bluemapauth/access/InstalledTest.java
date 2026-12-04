package com.extantape.bluemapauth.access;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.*;

/** Finding 3: a Posse that's installed but didn't load still counts as installed, so the map stays shut. */
class InstalledTest {
    @TempDir Path plugins;

    void jar(String file, String entry, String yaml) throws IOException {
        try (var z = new ZipOutputStream(Files.newOutputStream(plugins.resolve(file)))) {
            z.putNextEntry(new ZipEntry(entry));
            z.write(yaml.getBytes(StandardCharsets.UTF_8));
            z.closeEntry();
        }
    }

    @Test
    void nothingThereIsNotInstalled() throws IOException {
        jar("BlueMap.jar", "plugin.yml", "name: BlueMap\n");
        jar("Mayor.jar", "paper-plugin.yml", "name: Mayor\n");
        assertFalse(Installed.inFolder(plugins, "Posse"));
        assertFalse(Installed.inFolder(plugins, "Multiverse-Core"));
    }

    @Test
    void aFolderAloneCounts() throws IOException {
        Files.createDirectory(plugins.resolve("Posse"));
        assertTrue(Installed.inFolder(plugins, "Posse"));
    }

    @Test
    void aJarThatNeverLoadedCountsByItsDeclaredNameOrItsFileName() throws IOException {
        jar("x1.jar", "paper-plugin.yml", "name: Posse\nversion: '0.13.0'\n");
        assertTrue(Installed.inFolder(plugins, "Posse"), "a broken first install has a jar and no folder yet");
        Files.delete(plugins.resolve("x1.jar"));
        jar("posse-0.12.0.jar", "nothing.txt", "");
        assertTrue(Installed.inFolder(plugins, "Posse"), "its file name is enough");
        jar("mv.jar", "plugin.yml", "name: 'Multiverse-Core'\n");
        assertTrue(Installed.inFolder(plugins, "Multiverse-Core"));
    }

    @Test
    void aBrokenJarIsSkippedAndAMissingFolderCountsAsInstalled() throws IOException {
        Files.writeString(plugins.resolve("broken.jar"), "not a zip");
        assertFalse(Installed.inFolder(plugins, "Posse"));
        assertTrue(Installed.inFolder(plugins.resolve("nowhere"), "Posse"), "can't read means installed");
        assertTrue(Installed.inFolder(null, "Posse"));
    }
}
