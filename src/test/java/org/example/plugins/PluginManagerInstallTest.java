package org.example.plugins;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Установка jar в папку плагинов. */
class PluginManagerInstallTest {
    private static final byte[] JAR_BYTES = {1, 2, 3, 4};
    private static final int JAR_SIZE = JAR_BYTES.length;

    @TempDir
    Path tempDir;

    private PluginManager managerOver(Path folder) {
        return new PluginManager(folder, "2.0.2", PluginStateStore.alwaysEnabled());
    }

    private Path emptyJar(Path dir, String name) throws IOException {
        Path jar = dir.resolve(name);
        try (ZipOutputStream out = new ZipOutputStream(Files.newOutputStream(jar))) {
            out.putNextEntry(new ZipEntry("m/"));
            out.closeEntry();
        }
        return jar;
    }

    @Test
    @DisplayName("из потока: jar сохраняется в папку под чистым именем")
    void installFromStream() throws IOException {
        Path folder = tempDir.resolve("plugins");
        byte[] content = JAR_BYTES;

        Path added = managerOver(folder)
                .installJar(new ByteArrayInputStream(content), "my-plugin.jar");

        assertEquals("my-plugin.jar", added.getFileName().toString());
        assertTrue(Files.exists(folder.resolve("my-plugin.jar")));
        assertEquals(JAR_SIZE, Files.size(folder.resolve("my-plugin.jar")));
        // .part-файл не остаётся
        assertFalse(Files.exists(folder.resolve("my-plugin.jar.part")));
    }

    @Test
    @DisplayName("из файла: копия попадает в папку плагинов")
    void installFromFile() throws IOException {
        Path folder = tempDir.resolve("plugins");
        Path source = emptyJar(tempDir, "demo.jar");

        Path added = managerOver(folder).installJar(source);

        assertTrue(Files.exists(folder.resolve("demo.jar")));
        assertEquals(Files.size(source), Files.size(added));
    }

    @Test
    @DisplayName("не jar отклоняется; имя с путём обрезается до файла")
    void rejectsNonJarAndStripsPath() throws IOException {
        PluginManager manager = managerOver(tempDir.resolve("plugins"));

        assertThrows(IllegalArgumentException.class,
                () -> manager.installJar(new ByteArrayInputStream(new byte[0]), "plugin.zip"));
        assertThrows(IllegalArgumentException.class,
                () -> manager.installJar(new ByteArrayInputStream(new byte[0]), ""));

        // браузер может прислать полный путь Windows
        Path added = manager.installJar(
                new ByteArrayInputStream(new byte[0]), "C:\\Users\\test\\win.jar");
        assertEquals("win.jar", added.getFileName().toString());
    }

    @Test
    @DisplayName("перезапись запрещена: второй jar с тем же именем → IllegalStateException, .part не остаётся")
    void duplicateRejectedAndStagingCleaned() throws IOException {
        Path folder = tempDir.resolve("plugins");
        PluginManager manager = managerOver(folder);
        manager.installJar(new ByteArrayInputStream(new byte[]{1}), "same.jar");

        assertThrows(IllegalStateException.class,
                () -> manager.installJar(new ByteArrayInputStream(new byte[]{2}), "same.jar"));

        // первый jar не пострадал
        assertEquals(1, Files.size(folder.resolve("same.jar")));
        assertFalse(Files.exists(folder.resolve("same.jar.part")));
    }

    @Test
    @DisplayName("обрыв загрузки: .part удаляется в finally, папка не замусоривается")
    void stagingCleanedWhenStreamFails() throws IOException {
        Path folder = tempDir.resolve("plugins");
        PluginManager manager = managerOver(folder);

        java.io.InputStream failing = new java.io.InputStream() {
            @Override
            public int read() throws IOException {
                throw new IOException("сеть отвалилась");
            }
        };

        assertThrows(IOException.class, () -> manager.installJar(failing, "broken.jar"));

        assertFalse(Files.exists(folder.resolve("broken.jar")));
        assertFalse(Files.exists(folder.resolve("broken.jar.part")));
    }
}
