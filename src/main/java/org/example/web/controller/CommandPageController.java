package org.example.web.controller;

import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * Страница «Список команд» — веб-дубль окна {@code CommandsWindow}.
 * Вся выдача команд живёт в сервисе; страница только рисует список.
 */
@Profile({ "srv-offline", "srv-online" })
@Controller
public class CommandPageController {

    @GetMapping("/commands")
    public String commandsPage() {
        return "commands/commands";
    }
}
