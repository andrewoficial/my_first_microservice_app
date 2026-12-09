package org.example.services.update;

import org.example.services.properties.MyProperties;
import org.example.services.update.UpdateSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Characterization-тесты ProgramUpdater без сети и без записи файлов.
 * Проверяются чистые части: сравнение версий, список источников, нормализация URL
 * и разбор Content-Disposition (через reflection).
 */
class ProgramUpdaterAdditionalTest {
    private MyProperties previousProperties;
    private ProgramUpdater updater;

    @BeforeEach
    void setUp() {
        previousProperties = MyProperties.getInstance();
        MyProperties.restoreInstance(null);
        updater = new ProgramUpdater();
    }

    @AfterEach
    void tearDown() {
        MyProperties.restoreInstance(previousProperties);
    }

    private static Object callPrivate(String methodName, Class<?>[] types, Object... args) throws Exception {
        Method method = ProgramUpdater.class.getDeclaredMethod(methodName, types);
        method.setAccessible(true);
        return method.invoke(null, args);
    }

    private static Object callPrivate(ProgramUpdater target, String methodName, Class<?>[] types, Object... args)
            throws Exception {
        Method method = ProgramUpdater.class.getDeclaredMethod(methodName, types);
        method.setAccessible(true);
        return method.invoke(target, args);
    }

    @Test
    @DisplayName("Начальное состояние: busy=false, 0%, пустые заметки")
    void initialState() {
        assertFalse(updater.isBusy());
        assertEquals(0, updater.getUpdatePercents());
        assertEquals("", updater.getInfo());
    }

    @Test
    @DisplayName("isAvailableNewVersion: null, неверный формат и v-префикс")
    void versionValidation() {
        assertFalse(updater.isAvailableNewVersion(null, "1.2.3"));
        assertFalse(updater.isAvailableNewVersion("1.2.3", null));
        assertFalse(updater.isAvailableNewVersion("1.2", "1.2.3"));
        assertFalse(updater.isAvailableNewVersion("abc", "1.2.3"));
        assertFalse(updater.isAvailableNewVersion("1.2.3.4", "1.2.3"));

        assertTrue(updater.isAvailableNewVersion("v2.0.0", "v1.9.9"));
        assertTrue(updater.isAvailableNewVersion("v2.0.0", "1.9.9"));
        assertFalse(updater.isAvailableNewVersion("1.0.0", "v2.0.0"));
    }

    @Test
    @DisplayName("isAvailableNewVersion: сравнение numeric-частей по позициям")
    void versionNumericParts() {
        assertTrue(updater.isAvailableNewVersion("1.3.0", "1.2.9"));
        assertTrue(updater.isAvailableNewVersion("2.0.0", "1.9.9"));
        assertFalse(updater.isAvailableNewVersion("1.2.9", "1.3.0"));
        assertFalse(updater.isAvailableNewVersion("1.2.3", "1.2.3"));
    }

    @Test
    @DisplayName("isAvailableNewVersion: суффиксы сравниваются лексикографически")
    void versionSuffixes() {
        assertTrue(updater.isAvailableNewVersion("1.2.3", "1.2.3-Beta"));
        assertFalse(updater.isAvailableNewVersion("1.2.3-Beta", "1.2.3"));
        assertTrue(updater.isAvailableNewVersion("1.2.3-alpha", "1.2.3-beta"));
        assertFalse(updater.isAvailableNewVersion("1.2.3-beta", "1.2.3-alpha"));
        assertFalse(updater.isAvailableNewVersion("1.2.3-Beta", "1.2.3-Beta"));
    }

    @Test
    @DisplayName("getActiveSources без Spring: только GitHub и GitFlic, URL валидны")
    void activeSourcesWithoutSpring() {
        List<UpdateSource> sources = updater.getActiveSources();

        assertEquals(2, sources.size());
        assertEquals("GitHub", sources.get(0).name);
        assertTrue(sources.get(0).listUrl.contains("api.github.com/repos/"));
        assertTrue(sources.get(0).listUrl.contains("per_page=100"));
        assertEquals("GitFlic", sources.get(1).name);
        assertTrue(sources.get(1).listUrl.contains("gitflic.ru/project/"));
        assertTrue(sources.get(0).isValid());
        assertTrue(sources.get(1).isValid());
    }

    @Test
    @DisplayName("addSource через reflection: пустые URL и дубликаты с другим регистром/query отбрасываются")
    void addSourceDeduplication() throws Exception {
        List<UpdateSource> sources = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        Class<?>[] types = {List.class, Set.class, String.class, String.class};

        callPrivate(updater, "addSource", types, sources, seen, "A", "  ");
        callPrivate(updater, "addSource", types, sources, seen, "B", null);
        assertTrue(sources.isEmpty());

        callPrivate(updater, "addSource", types, sources, seen, "GitHub", "http://host/releases?per_page=100");
        callPrivate(updater, "addSource", types, sources, seen, "Дубль", "HTTP://HOST/releases?per_page=1");
        assertEquals(1, sources.size());
        assertEquals("http://host/releases?per_page=100", sources.get(0).listUrl);
    }

    @Test
    @DisplayName("toListUrl через reflection: GitHub latest/per_page и GitFlic-нормализация")
    void toListUrl() throws Exception {
        Class<?>[] types = {String.class};

        assertEquals("", callPrivate(updater, "toListUrl", types, (Object) null));
        assertEquals("", callPrivate(updater, "toListUrl", types, "  "));
        assertEquals("http://host/releases?per_page=100",
                callPrivate(updater, "toListUrl", types, "http://host/releases/latest"));
        assertEquals("http://host/releases?per_page=100",
                callPrivate(updater, "toListUrl", types, "http://host/latest"));
        assertEquals("http://host/releases?per_page=5",
                callPrivate(updater, "toListUrl", types, "http://host/releases?per_page=5"));
        assertEquals("https://api.gitflic.ru/project/a/b/release",
                callPrivate(updater, "toListUrl", types, "https://gitflic.ru/project/a/b/release?sort=TIME"));
    }

    @Test
    @DisplayName("extractFileNameFromContentDisposition: filename, filename* и их приоритет")
    void contentDisposition() throws Exception {
        Class<?>[] types = {String.class};

        assertNull(callPrivate("extractFileNameFromContentDisposition", types, (Object) null));
        assertNull(callPrivate("extractFileNameFromContentDisposition", types, "attachment"));
        assertEquals("app.jar",
                callPrivate("extractFileNameFromContentDisposition", types, "attachment; filename=\"app.jar\""));
        assertEquals("app.jar",
                callPrivate("extractFileNameFromContentDisposition", types, "attachment; filename=app.jar; size=1"));
        // Баг №19 исправлен: RFC 5987 percent-encoding декодируется, '+' остаётся плюсом
        assertEquals("My File.jar", callPrivate("extractFileNameFromContentDisposition", types,
                "attachment; filename*=UTF-8''My%20File.jar"));
        assertEquals("My+File.jar", callPrivate("extractFileNameFromContentDisposition", types,
                "attachment; filename*=UTF-8''My%2BFile.jar"));
        assertEquals("Real.jar", callPrivate("extractFileNameFromContentDisposition", types,
                "attachment; filename=download; filename*=UTF-8''Real.jar"));
    }
}
