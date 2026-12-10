package org.example.web.controller;

import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * Страница «Пользовательские правила» — веб-дубль {@code RuleManagmentDialog}.
 */
@Profile({ "srv-offline", "srv-online" })
@Controller
public class CustomRulesPageController {

    @GetMapping("/rules")
    public String rulesPage(Model model) {
        model.addAttribute("canEdit", TerminalController.currentUserCanSend());
        return "rules/rules";
    }
}
