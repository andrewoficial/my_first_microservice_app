package org.example.plugins;

import java.nio.file.Path;

/**
 * Одна строка отчёта сканера: найденный плагин либо причина, почему папка ничего не дала.
 */
public final class PluginListing {

    public enum Status {
        COMPATIBLE,
        INCOMPATIBLE,
        NOT_A_PLUGIN,
        BROKEN,
        NO_FOLDER,
        EMPTY_FOLDER,
        UNREADABLE_FOLDER
    }

    private final Status status;
    private final String fileName;
    private final String title;
    private final String version;
    private final String date;
    private final String minHostVersion;
    private final String hostVersion;
    private final String detail;

    private PluginListing(Status status, String fileName, String title, String version, String date,
                          String minHostVersion, String hostVersion, String detail) {
        this.status = status;
        this.fileName = fileName;
        this.title = title;
        this.version = version;
        this.date = date;
        this.minHostVersion = minHostVersion;
        this.hostVersion = hostVersion;
        this.detail = detail;
    }

    public Status status() {
        return status;
    }

    public String fileName() {
        return fileName;
    }

    public String title() {
        return title;
    }

    public String version() {
        return version;
    }

    public String logLine() {
        return switch (status) {
            case COMPATIBLE -> pluginLine("совместим со слоном " + hostVersion
                    + " (нужна " + minHostVersion + " и выше)");
            case INCOMPATIBLE -> pluginLine("несовместим со слоном " + hostVersion + ": " + detail);
            case NOT_A_PLUGIN -> "Файл " + fileName + " не плагин слона: нет " + PluginFolderScanner.CARD_ENTRY;
            case BROKEN -> "Файл " + fileName + " не прочитан: " + detail;
            case NO_FOLDER -> "Папка плагинов не найдена"
                    + (fileName == null ? "" : ": " + fileName) + ". Сканирование пропущено.";
            case EMPTY_FOLDER -> "Папка плагинов " + fileName + " пуста.";
            case UNREADABLE_FOLDER -> "Папка плагинов " + fileName + " не прочитана: " + detail;
        };
    }

    private String pluginLine(String verdict) {
        StringBuilder line = new StringBuilder("Плагин ");
        line.append(fileName).append(": ").append(title)
                .append(" ver ").append(version);
        if (date != null && !date.isBlank()) {
            line.append(" от ").append(date);
        }
        line.append(" — ").append(verdict);
        return line.toString();
    }

    static PluginListing compatible(String fileName, String title, String version, String date,
                                    String minHostVersion, String hostVersion) {
        return new PluginListing(Status.COMPATIBLE, fileName, title, version, date,
                minHostVersion, hostVersion, "");
    }

    static PluginListing incompatible(String fileName, String title, String version, String date,
                                      String minHostVersion, String hostVersion, String detail) {
        return new PluginListing(Status.INCOMPATIBLE, fileName, title, version, date,
                minHostVersion, hostVersion, detail);
    }

    static PluginListing notAPlugin(String fileName) {
        return new PluginListing(Status.NOT_A_PLUGIN, fileName, "", "", "", "", "", "");
    }

    static PluginListing broken(String fileName, String detail) {
        return new PluginListing(Status.BROKEN, fileName, "", "", "", "", "", detail);
    }

    static PluginListing missingFolder(Path folder) {
        return new PluginListing(Status.NO_FOLDER, folder == null ? null : folder.toString(),
                "", "", "", "", "", "");
    }

    static PluginListing emptyFolder(Path folder) {
        return new PluginListing(Status.EMPTY_FOLDER, folder.toString(), "", "", "", "", "", "");
    }

    static PluginListing unreadableFolder(Path folder, String detail) {
        return new PluginListing(Status.UNREADABLE_FOLDER, folder.toString(), "", "", "", "", "", detail);
    }
}
