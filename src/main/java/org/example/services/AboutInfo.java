package org.example.services;

/**
 * Текст окна «О программе». Окно Swing и страница /about читают одни и те же
 * строки. Пустая версия оставляет подпись из дизайнера.
 */
public final class AboutInfo {

    public static final String TITLE = "Elephant Monitor";
    public static final String SITE = "https://elephant.freedev.app/project-elephant-monitor.html";
    public static final String GITHUB = "https://github.com/andrewoficial/my_first_microservice_app";
    public static final String GITFLIC = "https://gitflic.ru/project/andrewkantser/elephant-monitor";
    public static final String FALLBACK_VERSION = "Version 1.8.48";

    private AboutInfo() {
    }

    /** Как подпись в диалоге: {@code Version } и номер, либо запасная строка дизайнера. */
    public static String versionLine(String version) {
        if (version != null && !version.isBlank()) {
            return "Version " + version;
        }
        return FALLBACK_VERSION;
    }

    /** HTML-ссылка диалога: белый текст, адрес и в href, и на экране. */
    public static String linkHtml(String url) {
        return "<html><a style='color:white' href='" + url + "'>" + url + "</a></html>";
    }
}
