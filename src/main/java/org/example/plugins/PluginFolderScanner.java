package org.example.plugins;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Properties;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.stream.Stream;

import org.example.plugins.api.PluginApiVersion;
import org.example.plugins.api.PluginCard;

/**
 * Читает jar из папки плагинов и сверяет карточку с версией слона.
 * Классы из jar не загружаются: на этом шаге нужен только перечень в логе.
 */
public final class PluginFolderScanner {

    public static final String PLUGINS_DIR_NAME = "plugins";
    public static final String CARD_ENTRY = "META-INF/elephant-plugin.properties";

    public List<PluginListing> scan(Path folder, String hostVersion) {
        if (folder == null || !Files.isDirectory(folder)) {
            return List.of(PluginListing.missingFolder(folder));
        }
        List<Path> jars;
        try (Stream<Path> listing = Files.list(folder)) {
            jars = listing
                    .filter(path -> path.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".jar"))
                    .sorted(Comparator.comparing(path -> path.getFileName().toString(), String.CASE_INSENSITIVE_ORDER))
                    .toList();
        }
        catch (IOException e) {
            return List.of(PluginListing.unreadableFolder(folder, e.getMessage()));
        }
        if (jars.isEmpty()) {
            return List.of(PluginListing.emptyFolder(folder));
        }
        List<PluginListing> found = new ArrayList<>();
        for (Path jar : jars) {
            found.add(readJar(jar, hostVersion));
        }
        return found;
    }

    private PluginListing readJar(Path jar, String hostVersion) {
        String fileName = jar.getFileName().toString();
        try (JarFile jarFile = new JarFile(jar.toFile())) {
            JarEntry card = jarFile.getJarEntry(CARD_ENTRY);
            if (card == null) {
                return PluginListing.notAPlugin(fileName);
            }
            Properties properties = new Properties();
            try (InputStreamReader reader = new InputStreamReader(
                    jarFile.getInputStream(card), StandardCharsets.UTF_8)) {
                properties.load(reader);
            }
            return fromCard(fileName, properties, hostVersion);
        }
        catch (IOException e) {
            return PluginListing.broken(fileName, e.getMessage());
        }
    }

    private PluginListing fromCard(String fileName, Properties properties, String hostVersion) {
        String id = properties.getProperty("id", "").trim();
        String title = properties.getProperty("title", "").trim();
        String description = properties.getProperty("description", "").trim();
        String version = properties.getProperty("version", "").trim();
        String date = properties.getProperty("date", "").trim();
        String apiVersion = properties.getProperty("apiVersion", "").trim();
        String minHostVersion = properties.getProperty("minHostVersion", "").trim();
        String mainClass = properties.getProperty("mainClass", "").trim();
        List<String> channels = parseChannels(properties.getProperty("channels", ""));
        if (id.isEmpty() || version.isEmpty() || minHostVersion.isEmpty()) {
            return PluginListing.broken(fileName, "в карточке нет id, version или minHostVersion");
        }
        if (apiVersion.isEmpty() || mainClass.isEmpty()) {
            return PluginListing.broken(fileName, "в карточке нет apiVersion или mainClass");
        }
        if (title.isEmpty()) {
            title = id;
        }
        PluginCard card = new PluginCard(id, title, description, version, date, apiVersion,
                minHostVersion, mainClass, channels);
        String shownHost = hostVersion == null || hostVersion.isBlank() ? "не задана" : hostVersion.trim();
        if (!PluginApiVersion.isCompatible(apiVersion)) {
            return PluginListing.incompatible(fileName, title, version, date, minHostVersion,
                    shownHost, "чужой apiVersion: " + apiVersion + " (нужна мажорная версия "
                            + PluginApiVersion.major(PluginApiVersion.CURRENT) + ")", card);
        }
        if (!HostVersion.parsable(minHostVersion)) {
            return PluginListing.incompatible(fileName, title, version, date, minHostVersion, shownHost,
                    "минимальная версия в карточке не разобрана: " + minHostVersion, card);
        }
        if (!HostVersion.parsable(shownHost)) {
            return PluginListing.incompatible(fileName, title, version, date, minHostVersion, shownHost,
                    "версия слона не разобрана: " + shownHost, card);
        }
        if (HostVersion.atLeast(shownHost, minHostVersion)) {
            return PluginListing.compatible(fileName, title, version, date, minHostVersion, shownHost, card);
        }
        return PluginListing.incompatible(fileName, title, version, date, minHostVersion, shownHost,
                "нужна версия " + minHostVersion + " и выше", card);
    }

    private static List<String> parseChannels(String raw) {
        if (raw == null || raw.isBlank()) {
            return List.of();
        }
        return Arrays.stream(raw.split(","))
                .map(String::trim)
                .filter(value -> !value.isEmpty())
                .distinct()
                .toList();
    }
}
