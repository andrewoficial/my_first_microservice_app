package org.example.web.controller;

import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * Страница «HID-устройства» — веб-дубль окон {@code HidDevWindow} и
 * {@code HidDeviceMonitorWindow}. Вся логика — в сервисах; страница только
 * рисует таблицу/монитор и ходит в REST.
 */
@Profile({ "srv-offline", "srv-online" })
@Controller
public class HidPageController {

    @GetMapping("/hid")
    public String hidPage(Model model) {
        model.addAttribute("canControl", TerminalController.currentUserCanSend());
        return "hid/hid";
    }
}
