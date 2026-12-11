package org.example.web.controller;

import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * Страница «Расходомер ACU10FD-MM» — веб-дубль {@code Acu10fdWindow}.
 */
@Profile({ "srv-offline", "srv-online" })
@Controller
public class Acu10fdPageController {

    @GetMapping("/acu")
    public String acuPage(Model model) {
        model.addAttribute("canEdit", TerminalController.currentUserCanSend());
        return "acu/acu";
    }
}
