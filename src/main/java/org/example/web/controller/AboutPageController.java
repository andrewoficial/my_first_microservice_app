package org.example.web.controller;

import lombok.RequiredArgsConstructor;
import org.example.services.AboutInfo;
import org.example.services.SettingsService;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * Страница «О программе» — веб-дубль диалога {@code About}.
 */
@Profile({ "srv-offline", "srv-online" })
@Controller
@RequiredArgsConstructor
public class AboutPageController {

    private final SettingsService settingsService;

    @GetMapping("/about")
    public String aboutPage(Model model) {
        model.addAttribute("title", AboutInfo.TITLE);
        model.addAttribute("versionLine", AboutInfo.versionLine(settingsService.currentVersion()));
        model.addAttribute("site", AboutInfo.SITE);
        model.addAttribute("github", AboutInfo.GITHUB);
        model.addAttribute("gitflic", AboutInfo.GITFLIC);
        return "about/about";
    }
}
