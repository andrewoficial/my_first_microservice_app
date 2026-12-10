package org.example.web.controller;

import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * Страница-заглушка «Serial-трафик (Grabber)» — веб-дубль пункта меню Swing.
 *
 * <p>Функциональности пока нет ни в Swing, ни в вебе: там пункт меню тоже
 * открывает окно «в разработке». Страница нужна только для того, чтобы меню
 * Web и Swing совпадали и ссылка не вела в 404.</p>
 */
@Profile({ "srv-offline", "srv-online" })
@Controller
public class SerialTrafficPageController {

    @GetMapping("/serialTraffic")
    public String serialTrafficPage() {
        return "serial/serialTraffic";
    }
}
