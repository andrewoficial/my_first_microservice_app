package org.example.web.controller;

import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * Страница «BLE-устройства» — веб-дубль окна {@code BlueScanWindow}
 * (скан + список + NUS-терминал).
 */
@Profile({ "srv-offline", "srv-online" })
@Controller
public class BlePageController {

    @GetMapping("/ble")
    public String blePage(Model model) {
        model.addAttribute("canControl", TerminalController.currentUserCanSend());
        return "ble/ble";
    }
}
