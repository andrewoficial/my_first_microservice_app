package org.example.web.controller;

import org.example.services.AboutInfo;
import org.example.services.SettingsService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ui.ExtendedModelMap;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class AboutPageControllerTest {

    @Test
    @DisplayName("/about отдаёт страницу и ту же подпись версии, что диалог")
    void page() {
        SettingsService settings = mock(SettingsService.class);
        when(settings.currentVersion()).thenReturn("2.0.2");
        AboutPageController controller = new AboutPageController(settings);
        ExtendedModelMap model = new ExtendedModelMap();

        assertEquals("about/about", controller.aboutPage(model));
        assertEquals(AboutInfo.TITLE, model.get("title"));
        assertEquals("Version 2.0.2", model.get("versionLine"));
        assertEquals(AboutInfo.SITE, model.get("site"));
        assertEquals(AboutInfo.GITHUB, model.get("github"));
        assertEquals(AboutInfo.GITFLIC, model.get("gitflic"));
    }
}
