package com.extantape.bluemapauth.access;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Whether a plugin is installed even though it didn't load, from the plugins folder (K907 safety review, finding 3).
 * A Posse whose first start failed has a jar but maybe no folder yet, and must still count as installed, so the map
 * stays shut instead of following without-posse. Anything that can't be read counts as installed. Pure, for tests.
 */
public final class Installed {
    private Installed() {}

    /**
     * True if {@code plugins/<name>} exists, or a jar in {@code plugins} declares that name or has it in its file name,
     * or the folder can't be read.
     */
    public static boolean inFolder(Path plugins, String name) {
        if (plugins == null) return true;
        try {
            if (!Files.isDirectory(plugins)) return true;
            if (Files.exists(plugins.resolve(name))) return true;
            Pattern declared = Pattern.compile("(?m)^name:\\s*['\"]?" + Pattern.quote(name) + "['\"]?\\s*$");
            String lower = name.toLowerCase(Locale.ROOT);
            try (DirectoryStream<Path> jars = Files.newDirectoryStream(plugins, "*.jar")) {
                for (Path jar : jars) {
                    if (jar.getFileName().toString().toLowerCase(Locale.ROOT).contains(lower)) return true;
                    if (declares(jar, declared)) return true;
                }
            }
            return false;
        } catch (IOException | RuntimeException e) {
            return true;
        }
    }

    /** Whether a jar's paper-plugin.yml or plugin.yml has this name. A jar that can't be opened doesn't count either way. */
    private static boolean declares(Path jar, Pattern declared) {
        try (ZipFile z = new ZipFile(jar.toFile())) {
            for (String file : new String[]{"paper-plugin.yml", "plugin.yml"}) {
                ZipEntry e = z.getEntry(file);
                if (e == null || e.getSize() > 1_000_000) continue;
                try (InputStream in = z.getInputStream(e)) {
                    if (declared.matcher(new String(in.readNBytes(1_000_000), StandardCharsets.UTF_8)).find()) return true;
                }
            }
        } catch (IOException | RuntimeException e) {
            return false;
        }
        return false;
    }
}
