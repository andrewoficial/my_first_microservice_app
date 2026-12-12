package org.example.web.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class SerialTrafficPageControllerTest {

    @Test
    @DisplayName("/serialTraffic отдаёт страницу-заглушку 'serial/serialTraffic'")
    void returnsStubView() {
        assertEquals("serial/serialTraffic", new SerialTrafficPageController().serialTrafficPage());
    }
}
