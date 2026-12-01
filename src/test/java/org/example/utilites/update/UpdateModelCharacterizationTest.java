package org.example.utilites.update;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Characterization чистых моделей/парсеров обновлений: без сети и без записи файлов.
 * Фиксирует текущее поведение, включая потерю имени файла из assets (ReleaseParser).
 */
class UpdateModelCharacterizationTest {

    @Test
    @DisplayName("Release: null-поля превращаются в пустые строки; hasDownload по URL")
    void releaseNullSafety() {
        Release release = new Release(null, null, null, null);

        assertEquals("", release.version);
        assertEquals("", release.notes);
        assertEquals("", release.downloadUrl);
        assertEquals("", release.fileName);
        assertFalse(release.hasDownload());
        assertTrue(new Release("1.0", "", "http://x/a.jar").hasDownload());
    }

    @Test
    @DisplayName("Release.resolveFileName: явное имя, сегмент URL, query и fallback по версии")
    void resolveFileName() {
        assertEquals("My.jar", new Release("1.0", "", "http://x/other.jar", " My.jar ").resolveFileName());
        // "download" считается заглушкой и игнорируется и в имени, и в URL
        assertEquals("Elephant-Monitor-1.0.jar",
                new Release("1.0", "", "http://x/download", "download").resolveFileName());
        assertEquals("app.jar", new Release("1.0", "", "http://host/app.jar?token=1").resolveFileName());
        assertEquals("Elephant-Monitor-1.0.jar",
                new Release("1.0", "", "http://host/download?f=app.jar").resolveFileName());
        assertEquals("Elephant-Monitor-2.3.4.jar", new Release("2.3.4", "", "http://host/download").resolveFileName());
        assertEquals("Elephant-Monitor-update.jar", new Release("", "", "").resolveFileName());
    }

    @Test
    @DisplayName("ReleaseParser.parseSingle: tag_name/body/assets и запасные поля")
    void parseSingleRelease() throws Exception {
        JSONObject github = new JSONObject("""
                {"tag_name":"v1.2.3","body":"notes","assets":[
                  {"browser_download_url":"http://host/download","name":"app.jar"}]}
                """);
        Release release = ReleaseParser.parseSingle(github);

        assertEquals("v1.2.3", release.version);
        assertEquals("notes", release.notes);
        assertEquals("http://host/download", release.downloadUrl);
        // Баг №18 исправлен: имя из assets сохраняется и имеет приоритет над URL
        assertEquals("app.jar", release.fileName);
        assertEquals("app.jar", release.resolveFileName());

        Release alternate = ReleaseParser.parseSingle(new JSONObject("""
                {"version":"2.0","notes":"n","download_url":"http://host/b.jar"}
                """));
        assertEquals("2.0", alternate.version);
        assertEquals("n", alternate.notes);
        assertEquals("http://host/b.jar", alternate.downloadUrl);

        assertEquals("", ReleaseParser.parseSingle(null).version);
        assertEquals("", ReleaseParser.parseSingle(new JSONObject()).version);
    }

    @Test
    @DisplayName("ReleaseParser.parseReleases: null → пусто; не-объекты и пустые версии пропускаются")
    void parseReleases() throws Exception {
        assertTrue(ReleaseParser.parseReleases(null).isEmpty());
        JSONArray array = new JSONArray();
        array.put(new JSONObject().put("tag_name", "1.0"));
        array.put("мусор");
        array.put(new JSONObject());
        array.put(new JSONObject().put("version", ""));

        List<Release> releases = ReleaseParser.parseReleases(array);
        assertEquals(1, releases.size());
        assertEquals("1.0", releases.get(0).version);
    }

    @Test
    @DisplayName("SourceChangelog: null-замещения, hasError/hasNewer, версия и склеенные заметки")
    void sourceChangelog() {
        SourceChangelog empty = new SourceChangelog(null, null, null);
        assertEquals("Unknown", empty.sourceName);
        assertTrue(empty.newerReleases.isEmpty());
        assertFalse(empty.hasError());
        assertFalse(empty.hasNewer());
        assertEquals("0.0.0", empty.getLatestVersion());
        assertEquals("", empty.getCombinedNotes());

        SourceChangelog failed = new SourceChangelog("GitHub", List.of(new Release("9.0", "", "")), "HTTP 500");
        assertTrue(failed.hasError());
        assertFalse(failed.hasNewer());
        assertEquals("0.0.0", failed.getLatestVersion());

        SourceChangelog ok = new SourceChangelog("Локальный", List.of(
                new Release("2.0", "  новое  ", "u"), new Release("1.9", "", "u")), "");
        assertTrue(ok.hasNewer());
        assertEquals("2.0", ok.getLatestVersion());
        assertEquals("=== Версия 2.0 ===\nновое\n\n=== Версия 1.9 ===", ok.getCombinedNotes());
    }

    @Test
    @DisplayName("UpdateSource/UpdateSourceResult: isValid и hasError")
    void updateSourceModels() {
        assertFalse(new UpdateSource(null, null).isValid());
        assertEquals("Unknown", new UpdateSource(null, "http://x").name);
        assertTrue(new UpdateSource("x", "http://x").isValid());

        assertTrue(new UpdateSourceResult(null, null, null, null, null).hasError() == false);
        UpdateSourceResult failed = new UpdateSourceResult("GitHub", null, null, null, "timeout");
        assertTrue(failed.hasError());
        assertEquals("0.0.0", failed.version);
        assertEquals("", failed.notes);
        assertEquals("", failed.downloadUrl);
    }

    @Test
    @DisplayName("GitFlic URL: isGitFlicUrl и нормализация web/API-адресов")
    void gitFlicUrls() {
        assertFalse(GitFlicReleaseClient.isGitFlicUrl(null));
        assertFalse(GitFlicReleaseClient.isGitFlicUrl(" "));
        assertFalse(GitFlicReleaseClient.isGitFlicUrl("https://github.com/a/b"));
        assertTrue(GitFlicReleaseClient.isGitFlicUrl("https://GITFLIC.ru/project/a/b/release"));

        assertEquals("", GitFlicReleaseClient.toListUrl(null));
        assertEquals("", GitFlicReleaseClient.toListUrl("  "));
        assertEquals("https://github.com/a/releases", GitFlicReleaseClient.toListUrl("https://github.com/a/releases"));
        assertEquals("https://api.gitflic.ru/project/a/b/release",
                GitFlicReleaseClient.toListUrl("https://gitflic.ru/project/a/b/release?sort=TIME"));
        assertEquals("https://api.gitflic.ru/project/a/b/release",
                GitFlicReleaseClient.toListUrl("https://api.gitflic.ru/project/a/b/release/latest"));
        assertEquals("https://api.gitflic.ru/project/a/b/release",
                GitFlicReleaseClient.toListUrl(
                        "https://gitflic.ru/project/a/b/release/123e4567-e89b-12d3-a456-426614174000/file/x/download"));
    }

    @Test
    @DisplayName("GitFlic parseApiJson: массив, _embedded, одиночный объект и пустой объект")
    void parseApiJsonShapes() {
        List<Release> embedded = GitFlicReleaseClient.parseApiJson("""
                {"_embedded":{"releaseTagModelList":[
                  {"tagName":"v1.2.3","description":"<p>Новое <b>исправление</b></p>",
                   "attachmentFiles":[{"name":"notes.txt","link":"http://x/notes.txt"},
                                      {"name":"app.jar","link":"http://x/app.jar"}]}]}}
                """);
        assertEquals(1, embedded.size());
        assertEquals("1.2.3", embedded.get(0).version);
        assertEquals("Новое исправление", embedded.get(0).notes);
        assertEquals("http://x/app.jar", embedded.get(0).downloadUrl);
        assertEquals("app.jar", embedded.get(0).fileName);

        List<Release> single = GitFlicReleaseClient.parseApiJson(
                "{\"tag_name\":\"3.0\",\"body\":\"text\"}");
        assertEquals(1, single.size());
        assertEquals("3.0", single.get(0).version);
        assertEquals("text", single.get(0).notes);

        assertTrue(GitFlicReleaseClient.parseApiJson("{}").isEmpty());
        assertTrue(GitFlicReleaseClient.parseApiJson("[]").isEmpty());
        assertThrows(JSONException.class, () -> GitFlicReleaseClient.parseApiJson("не JSON"));
    }

    @Test
    @DisplayName("GitFlic parseApiJson: версия без вложений и мусорные элементы пропускаются")
    void parseApiJsonWithoutAttachments() {
        List<Release> releases = GitFlicReleaseClient.parseApiJson("""
                [{"tagName":"4.0","description":""}, 42, {"attachmentFiles":[{"name":"x.jar"}]}]
                """);
        assertEquals(1, releases.size());
        assertEquals("4.0", releases.get(0).version);
        assertFalse(releases.get(0).hasDownload());
        assertNotNull(releases.get(0).resolveFileName());
    }
}
