package org.example.services.utilites;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.example.core.utilites.DeviceNameShortener;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Тесты сервиса сокращения имён приборов для вывода во вкладки.
 * Данные хранятся длинными (до 50), при выводе длинное имя сворачивается
 * в «первые три + … + последние два». Лимит вывода — v2-настройка tabNameLimit.
 */
public class DeviceNameShortenerTest {
    private static final int N_12 = 12;
    private static final int N_4 = 4;
    private static final int N_8 = 8;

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
        assertEquals("The…66", DeviceNameShortener.shortenForTab("ThermocameraTT5166", N_8));
        assertEquals("Bin…ra", DeviceNameShortener.shortenForTab("BinderCameraUltra", N_8));
        // 9 символов — первый случай превышения
        assertEquals("123…89", DeviceNameShortener.shortenForTab("123456789"));
    }

    @Test
    @DisplayName("null -> пустая строка, пустая строка без изменений")
    public void nullAndEmpty() {
        assertEquals("", DeviceNameShortener.shortenForTab(null));
        assertEquals("", DeviceNameShortener.shortenForTab(null, N_8));
        assertEquals("", DeviceNameShortener.shortenForTab(""));
        assertEquals("", DeviceNameShortener.shortenForTab("", N_8));
    }

    @Test
    @DisplayName("Персональный лимит: 12 — имя из 12 символов не меняется")
    public void customLimit() {
        assertEquals("123456789ABC", DeviceNameShortener.shortenForTab("123456789ABC", N_12));
        assertEquals("123…CD", DeviceNameShortener.shortenForTab("123456789ABCD", N_12));
    }

    @Test
    @DisplayName("Лимит меньше 6 не даёт выигрыша по формуле — имя возвращается как есть")
    public void tinyLimitReturnsName() {
        assertEquals("Thermocamera", DeviceNameShortener.shortenForTab("Thermocamera", N_4));
        assertEquals("ab", DeviceNameShortener.shortenForTab("ab", N_4));
    }

    @Test
    @DisplayName("Ровно на границе: 8 символов не режется, 9 — режется")
    public void boundary() {
        assertEquals("abcdefgh", DeviceNameShortener.shortenForTab("abcdefgh", N_8));
        assertEquals("abc…hi", DeviceNameShortener.shortenForTab("abcdefghi", N_8));
    }
}
