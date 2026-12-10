package org.example.web.controller;

import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * Страница «Переадресация вкладок» — веб-дубль окна {@code TabMarkersSettings}.
 * Вся логика связок живёт в {@code TabRedirectService}; страница только рисует
 * список и форму.
 */
@Profile({ "srv-offline", "srv-online" })
@Controller
public class TabRedirectPageController {

    @GetMapping("/tabRedirect")
    public String tabRedirectPage(Model model) {
        model.addAttribute("canEdit", TerminalController.currentUserCanSend());
        return "tabRedirect/tabRedirect";
    }
}
