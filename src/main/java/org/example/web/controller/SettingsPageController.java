package org.example.web.controller;

import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * Страничные маршруты настроек и плагинов (веб-дубли окон Swing).
 * Вся логика — в сервисах; страницы только рисуют формы и ходят в REST.
 */
@Profile({ "srv-offline", "srv-online" })
@Controller
public class SettingsPageController {

    @GetMapping("/settings")
    public String settingsPage() {
        return "settings/settings";
    }

    /** Заглушка веб-аналога окна «Экспериментальные настройки»: панели будут добавляться по мере готовности. */
    @GetMapping("/settings/experimental")
    public String experimentalPage() {
        return "settings/experimental";
    }

    @GetMapping("/plugins")
    public String pluginsPage() {
        return "plugins/plugins";
    }

    @GetMapping("/stu-mcps")
    public String stuMcpsPage() {
        return "stu/stu-mcps";
    }
}
