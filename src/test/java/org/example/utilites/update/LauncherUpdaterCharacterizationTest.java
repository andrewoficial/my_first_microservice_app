package org.example.utilites.update;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Characterization-тесты лаунчер-апдейтера без сети: чистая модель, CRC и guard'ы
 * перед скачиванием. Реальные HTTP-запросы и запись в установочную папку не выполняются.
 */
class LauncherUpdaterCharacterizationTest {

    @TempDir
    Path tempDir;

    private static Object callStatic(String name, Class<?> type, Object arg) throws Exception {
        Method method = LauncherUpdater.class.getDeclaredMethod(name, type);
        method.setAccessible(true);
        return method.invoke(null, arg);
    }

    @Test
    @DisplayName("LauncherReleaseInfo: null-значения нормализуются, имя файла по умолчанию launcher.exe")
    void releaseInfoDefaults() {
        LauncherUpdater.LauncherReleaseInfo empty =
                new LauncherUpdater.LauncherReleaseInfo(null, null, null, null, null);

        assertEquals("", empty.version);
        assertEquals("", empty.notes);
        assertEquals("", empty.downloadUrl);
        assertEquals(LauncherUpdater.LAUNCHER_FILE_NAME, empty.fileName);
        assertEquals("", empty.digest);
        assertFalse(empty.hasDownload());

        LauncherUpdater.LauncherReleaseInfo full = new LauncherUpdater.LauncherReleaseInfo(
                "1.2.3", "notes", "https://host/launcher.exe", "launcher.exe", "sha256:abcd");
        assertEquals("1.2.3", full.version);
        assertEquals("notes", full.notes);
        assertEquals("https://host/launcher.exe", full.downloadUrl);
        assertEquals("launcher.exe", full.fileName);
        assertEquals("sha256:abcd", full.digest);
        assertTrue(full.hasDownload());

        assertEquals(LauncherUpdater.LAUNCHER_FILE_NAME, new LauncherUpdater.LauncherReleaseInfo(
                "v", "", "", "   ", "").fileName);
    }

    @Test
    @DisplayName("normalizeDigest: lowercase и снятие префикса sha256:")
    void normalizeDigest() throws Exception {
        assertEquals("abcdef", callStatic("normalizeDigest", String.class, "  SHA256:ABCDEF  "));
        assertEquals("abcdef", callStatic("normalizeDigest", String.class, "ABCDEF"));
        assertEquals("", callStatic("normalizeDigest", String.class, "sha256:"));
    }

    @Test
    @DisplayName("sha256: фиксированный дайджест содержимого файла")
    void sha256() throws Exception {
        Path file = tempDir.resolve("launcher.exe");
        Files.write(file, "abc".getBytes(StandardCharsets.US_ASCII));

        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
                callStatic("sha256", Path.class, file));
    }

    @Test
    @DisplayName("findInstalledLauncher: возвращает null либо существующий регулярный файл")
    void findInstalledLauncher() {
        Path found = new LauncherUpdater().findInstalledLauncher();

        if (found != null) {
            assertTrue(Files.isRegularFile(found));
            assertTrue(found.isAbsolute());
        }
    }

    @Test
    @DisplayName("download: guard'ы на null-релиз, пустую ссылку и отсутствие целевого пути")
    void downloadGuards() {
        LauncherUpdater updater = new LauncherUpdater();
        Path target = tempDir.resolve(LauncherUpdater.LAUNCHER_FILE_NAME);
        LauncherUpdater.LauncherReleaseInfo noUrl =
                new LauncherUpdater.LauncherReleaseInfo("1", "", "", "", "");

        assertThrows(IOException.class, () -> updater.download(null, target));
        assertThrows(IOException.class, () -> updater.download(noUrl, target));
        assertThrows(IOException.class, () -> updater.download(
                new LauncherUpdater.LauncherReleaseInfo("1", "", "https://host/launcher.exe", "", ""), null));
    }

    @Test
    @DisplayName("CheckResult.failed: константы отказа без исключений")
    void failedResult() throws Exception {
        LauncherUpdater.CheckResult result = LauncherUpdater.CheckResult.failed("нет файла");

        assertFalse(result.updateAvailable);
        assertTrue(result.failed);
        assertEquals("нет файла", result.error);
        assertNull(result.localLauncher);
        assertEquals("", result.localHash);
        assertNull(result.latest);

        Field version = LauncherUpdater.LauncherReleaseInfo.class.getDeclaredField("version");
        assertNotNull(version);
    }
}
