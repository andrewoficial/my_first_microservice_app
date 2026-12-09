package org.example.services.utilites;

import org.junit.jupiter.api.DisplayName;
import org.example.core.utilites.DeviceNameShortener;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Тесты сервиса сокращения имён приборов для вывода во вкладки.
 * Данные хранятся длинными (до 50), при выводе длинное имя сворачивается
 * в «первые три + … + последние два». Лимит вывода — v2-настройка tabNameLimit.
 */
public class DeviceNameShortenerTest {

    @Test
    @DisplayName("Короткие имена (<= 8) не меняются")
    public void shortNamesUnchanged() {
        assertEquals("ИГМ10", DeviceNameShortener.shortenForTab("ИГМ10"));
        assertEquals("ДМ-1", DeviceNameShortener.shortenForTab("ДМ-1"));
        assertEquals("12345678", DeviceNameShortener.shortenForTab("12345678"));
    }

    @Test
    @DisplayName("Длинные имена сворачиваются: первые три + … + последние два")
    public void longNamesCollapsed() {
        assertEquals("The…66", DeviceNameShortener.shortenForTab("ThermocameraTT5166"));
        assertEquals("The…66", DeviceNameShortener.shortenForTab("ThermocameraTT5166", 8));
        assertEquals("Bin…ra", DeviceNameShortener.shortenForTab("BinderCameraUltra", 8));
        // 9 символов — первый случай превышения
        assertEquals("123…89", DeviceNameShortener.shortenForTab("123456789"));
    }

    @Test
    @DisplayName("null -> пустая строка, пустая строка без изменений")
    public void nullAndEmpty() {
        assertEquals("", DeviceNameShortener.shortenForTab(null));
        assertEquals("", DeviceNameShortener.shortenForTab(null, 8));
        assertEquals("", DeviceNameShortener.shortenForTab(""));
        assertEquals("", DeviceNameShortener.shortenForTab("", 8));
    }

    @Test
    @DisplayName("Персональный лимит: 12 — имя из 12 символов не меняется")
    public void customLimit() {
        assertEquals("123456789ABC", DeviceNameShortener.shortenForTab("123456789ABC", 12));
        assertEquals("123…CD", DeviceNameShortener.shortenForTab("123456789ABCD", 12));
    }

    @Test
    @DisplayName("Лимит меньше 6 не даёт выигрыша по формуле — имя возвращается как есть")
    public void tinyLimitReturnsName() {
        assertEquals("Thermocamera", DeviceNameShortener.shortenForTab("Thermocamera", 4));
        assertEquals("ab", DeviceNameShortener.shortenForTab("ab", 4));
    }

    @Test
    @DisplayName("Ровно на границе: 8 символов не режется, 9 — режется")
    public void boundary() {
        assertEquals("abcdefgh", DeviceNameShortener.shortenForTab("abcdefgh", 8));
        assertEquals("abc…hi", DeviceNameShortener.shortenForTab("abcdefghi", 8));
    }
}
