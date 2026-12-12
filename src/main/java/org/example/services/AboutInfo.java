package org.example.services;

/**
 * Текст окна «О программе». Окно Swing и страница /about читают одни и те же
 * строки. Пустая версия подставляется из манифеста jar.
 */
public final class AboutInfo {

    public static final String TITLE = "Elephant Monitor";
    public static final String SITE = "https://elephant.freedev.app/project-elephant-monitor.html";
    public static final String GITHUB = "https://github.com/andrewoficial/my_first_microservice_app";
    public static final String GITFLIC = "https://gitflic.ru/project/andrewkantser/elephant-monitor";

    private AboutInfo() {
    }

    /** Как подпись в диалоге: {@code Version } и номер; без него — версия из манифеста jar. */
    public static String versionLine(String version) {
        if (version != null && !version.isBlank()) {
            return "Version " + version;
        }
        Package pkg = AboutInfo.class.getPackage();
        String manifest = pkg == null ? null : pkg.getImplementationVersion();
        if (manifest != null && !manifest.isBlank()) {
            return "Version " + manifest;
        }
        return "Version unknown (dev run)";
    }

    /** HTML-ссылка диалога: белый текст, адрес и в href, и на экране. */
    public static String linkHtml(String url) {
        return "<html><a style='color:white' href='" + url + "'>" + url + "</a></html>";
    }
}
