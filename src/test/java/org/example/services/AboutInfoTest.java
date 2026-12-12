package org.example.services;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class AboutInfoTest {

    @Test
    @DisplayName("номер версии дописывается после слова Version")
    void versionLine() {
        assertEquals("Version 2.0.2", AboutInfo.versionLine("2.0.2"));
    }

    @Test
    @DisplayName("пустая версия даёт запасную строку, а не устаревший номер")
    void blankKeepsDesignerLabel() {
        assertEquals("Version unknown (dev run)", AboutInfo.versionLine(null));
        assertEquals("Version unknown (dev run)", AboutInfo.versionLine("  "));
    }

    @Test
    @DisplayName("ссылка диалога белая и ведёт на тот же адрес")
    void linkHtml() {
        String html = AboutInfo.linkHtml(AboutInfo.GITHUB);
        assertTrue(html.contains("color:white"));
        assertTrue(html.contains("href='" + AboutInfo.GITHUB + "'"));
        assertTrue(html.contains(">" + AboutInfo.GITHUB + "<"));
    }
}
