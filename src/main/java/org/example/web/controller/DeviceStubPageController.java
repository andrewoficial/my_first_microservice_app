package org.example.web.controller;

import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * Заглушки разделов «Панели управления приборами»: в Swing меню «Приборы»
 * открывает управление/эмуляцию, в вебе пока показывается заглушка.
 * Реальные страницы добавляются по готовому шаблону (модель + сервис + страница),
 * как сделано для STU MCPS (/stu-mcps).
 */
@Profile({ "srv-offline", "srv-online" })
@Controller
public class DeviceStubPageController {

    @GetMapping("/stub")
    public String stubPage(@RequestParam(value = "name", defaultValue = "Раздел") String name,
                           Model model) {
        model.addAttribute("name", name);
        return "stub/stub";
    }
}
