package org.example;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class MainStartupProfileTest {

    @TempDir
    Path tempDir;

    @Test
    @DisplayName("startupProfile читается из config и trim-ится")
    void readsTrimmedStartupProfile() throws Exception {
        Path config = tempDir.resolve("configAccess.properties");
        Files.writeString(config, "startupProfile = srv-online \nother=x\n");

        assertEquals("srv-online", Main.readStartupProfile(config, "gui-only"));
    }

    @Test
    @DisplayName("пустой/пробельный startupProfile -> default")
    void blankProfileFallsBackToDefault() throws Exception {
        Path config = tempDir.resolve("configAccess.properties");
        Files.writeString(config, "startupProfile=   \n");

        assertEquals("gui-only", Main.readStartupProfile(config, "gui-only"));
    }

    @Test
    @DisplayName("отсутствующий ключ startupProfile -> default")
    void missingKeyFallsBackToDefault() throws Exception {
        Path config = tempDir.resolve("configAccess.properties");
        Files.writeString(config, "url=127.0.0.1\n");

        assertEquals("gui-only", Main.readStartupProfile(config, "gui-only"));
    }

    @Test
    @DisplayName("отсутствующий файл -> default")
    void missingFileFallsBackToDefault() {
        Path config = tempDir.resolve("nope.properties");
        assertEquals("gui-only", Main.readStartupProfile(config, "gui-only"));
    }
}
