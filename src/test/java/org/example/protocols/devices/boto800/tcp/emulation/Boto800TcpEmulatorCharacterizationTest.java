package org.example.protocols.devices.boto800.tcp.emulation;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Characterization модели термокамеры BOTO-800 (TCP-эмулятор):
 * «всеядность» адресов, карта регистров, служебные блоки, тик симуляции.
 * Правила зафиксированы как есть — источник: сниффер реального обмена
 * (см. javadoc модели и boto_800_register_map.md).
 */
class Boto800TcpEmulatorCharacterizationTest {

    private final Boto800TcpEmulator emu = new Boto800TcpEmulator();

    // ------------------------------------------------------------------
    // Свежее состояние
    // ------------------------------------------------------------------

    @Test
    @DisplayName("заводское состояние: 25.0 °C / 50 %, питание выключено, масштаб ×10")
    void freshState() {
        assertFalse(emu.isPowerOn());
        assertEquals(250, emu.readRegister(Boto800TcpEmulator.REG_TEMP_PV)); // 25.0 ×10
        assertEquals(250, emu.readRegister(Boto800TcpEmulator.REG_TEMP_SP));
        assertEquals(500, emu.readRegister(Boto800TcpEmulator.REG_HUMI_PV)); // 50 ×10
        assertEquals(25.0, emu.getSetpoint());
        assertEquals(50.0, emu.getHumidity());
        // выход регулятора при выключенном питании — ноль
        assertEquals(0, emu.readRegister(Boto800TcpEmulator.REG_TEMP_MV));
    }

    // ------------------------------------------------------------------
    // Питание и уставка
    // ------------------------------------------------------------------

    @Test
    @DisplayName("REG_SET_MODE 1 → питание включено, 0 → выключено")
    void powerSwitch() {
        emu.writeRegister(Boto800TcpEmulator.REG_SET_MODE, 1);
        assertTrue(emu.isPowerOn());
        emu.writeRegister(Boto800TcpEmulator.REG_SET_MODE, 0);
        assertFalse(emu.isPowerOn());
    }

    @Test
    @DisplayName("запись уставки через регистр меняет модель и читается обратно (×10)")
    void setpointViaRegister() {
        emu.writeRegister(Boto800TcpEmulator.REG_SET_TEMP, 500); // 50.0 °C
        assertEquals(50.0, emu.getSetpoint());
        assertEquals(500, emu.readRegister(Boto800TcpEmulator.REG_SET_TEMP));
        assertEquals(500, emu.readRegister(Boto800TcpEmulator.REG_TEMP_TSP)); // TSP дублирует
    }

    @Test
    @DisplayName("advance: температура ползёт к уставке с перелётом, на полке флуктуация")
    void rampAndShelf() {
        emu.writeRegister(Boto800TcpEmulator.REG_SET_MODE, 1);
        emu.writeRegister(Boto800TcpEmulator.REG_SET_TEMP, 500); // 50 °C, перелёт +2

        double before = emu.getMeasuredTemperature();
        emu.advance(60); // минута симуляции
        double after = emu.getMeasuredTemperature();

        assertTrue(after > before, "температура должна расти к уставке");
        assertTrue(after <= 52.5, "выше цели+перелёта не поднимается, было " + after);

        // выходим на полку: 25→52→50 при 5 °C/мин — нужно ~11 минут симуляции
        for (int i = 0; i < 13; i++) {
            emu.advance(60);
        }
        double shelf = emu.getMeasuredTemperature();
        assertTrue(Math.abs(shelf - 50.0) <= 2.6, "на полке далеко от цели: " + shelf);

        // на полке температура колеблется (флуктуация), а не стоит мёртво
        double prev = shelf;
        boolean changed = false;
        for (int i = 0; i < 5 && !changed; i++) {
            emu.advance(2);
            changed = emu.getMeasuredTemperature() != prev;
            prev = emu.getMeasuredTemperature();
        }
        assertTrue(Math.abs(prev - 50.0) <= 2.6, "колебание ушло от цели: " + prev);
    }

    @Test
    @DisplayName("advance(0) и отрицательный dt — игнорируются")
    void advanceIgnoresNonPositive() {
        double before = emu.getMeasuredTemperature();
        emu.advance(0);
        emu.advance(-5);
        assertEquals(before, emu.getMeasuredTemperature());
    }

    // ------------------------------------------------------------------
    // «Всеядность» адресов и зеркало записей
    // ------------------------------------------------------------------

    @Test
    @DisplayName("неизвестный адрес читается как learnDefault (0), запись попадает в зеркало")
    void omnivorousAddresses() {
        assertEquals(0, emu.readRegister(0x9999));
        emu.writeRegister(0x9999, 123);
        assertEquals(123, emu.readRegister(0x9999));
        assertTrue(emu.writtenRegisters().containsKey(0x9999));
    }

    @Test
    @DisplayName("адреса маскируются до 16 бит")
    void addressesMaskedTo16Bits() {
        emu.writeRegister(0x19999, 7); // 0x19999 & 0xFFFF = 0x9999
        assertEquals(7, emu.readRegister(0x9999));
    }

    @Test
    @DisplayName("writtenRegisters — снимок зеркала")
    void writtenRegistersSnapshot() {
        emu.writeRegister(500, 42);
        Map<Integer, Integer> snapshot = emu.writtenRegisters();
        assertNotNull(snapshot);
        assertEquals(42, snapshot.get(500));
    }

    // ------------------------------------------------------------------
    // Служебные блоки
    // ------------------------------------------------------------------

    @Test
    @DisplayName("0x22C4 — слово состояния пишется и читается")
    void statusWordRegister() {
        emu.writeRegister(Boto800TcpEmulator.REG_BLOCK_22C4, 42);
        assertEquals(42, emu.readRegister(Boto800TcpEmulator.REG_BLOCK_22C4));
    }

    @Test
    @DisplayName("служебные блоки в штатном режиме отдают нули")
    void serviceBlocksAreZero() {
        assertEquals(0, emu.readRegister(Boto800TcpEmulator.REG_BLOCK_22C4 + 1));
        assertEquals(0, emu.readRegister(Boto800TcpEmulator.REG_BLOCK_2304 + 5));
        assertEquals(0, emu.readRegister(Boto800TcpEmulator.REG_BLOCK_157E + 3));
        assertEquals(0, emu.readRegister(Boto800TcpEmulator.REG_SKIP));
        assertEquals(0, emu.readRegister(Boto800TcpEmulator.REG_PROGRAM_NAME_BASE + 7));
    }

    @Test
    @DisplayName("каналы 3..12 без датчиков: −300 минус смещение, в 16-битном виде")
    void monitorChannelsDisabled() {
        assertEquals((-300) & 0xFFFF, emu.readRegister(Boto800TcpEmulator.REG_CHANNEL_3));
        assertEquals((-301) & 0xFFFF, emu.readRegister(Boto800TcpEmulator.REG_CHANNEL_3 + 1));
    }

    @Test
    @DisplayName("сегменты программ: температура сегмента = уставка + номер сегмента")
    void segmentRegisters() {
        // сегмент 2, первое слово блока (idx 0)
        int addr = Boto800TcpEmulator.REG_SEGMENT_BASE + Boto800TcpEmulator.REG_SEGMENT_STRIDE;
        assertEquals(Boto800TcpEmulator.SCALE * 27, emu.readRegister(addr)); // (25+2)×10
        // второе слово сегмента — ноль
        assertEquals(0, emu.readRegister(addr + 1));
    }

    // ------------------------------------------------------------------
    // Записи в модель: зажимы и побочные регистры
    // ------------------------------------------------------------------

    @Test
    @DisplayName("число каналов мониторинга зажимается до 10")
    void channelCountClamped() {
        emu.writeRegister(Boto800TcpEmulator.REG_CHANNEL_COUNT, 15);
        assertEquals(10, emu.readRegister(Boto800TcpEmulator.REG_CHANNEL_COUNT));
    }

    @Test
    @DisplayName("остаток времени сегмента: минуты и секунды не выше 59")
    void remainderClamped() {
        emu.writeRegister(Boto800TcpEmulator.REG_RMN_M, 90);
        assertEquals(59, emu.readRegister(Boto800TcpEmulator.REG_RMN_M));
        emu.writeRegister(Boto800TcpEmulator.REG_RMN_S, 120);
        assertEquals(59, emu.readRegister(Boto800TcpEmulator.REG_RMN_S));
    }

    @Test
    @DisplayName("подсветка, DI-регистры, режим работы — запись попадает в модель")
    void miscRegisters() {
        emu.writeRegister(Boto800TcpEmulator.REG_LIGHT, 1);
        assertTrue(emu.isLightOn());

        emu.writeRegister(Boto800TcpEmulator.REG_DI_1_16, 0x00FF);
        assertEquals(0x00FF, emu.readRegister(Boto800TcpEmulator.REG_DI_1_16));

        emu.writeRegister(Boto800TcpEmulator.REG_DI_17_32, 0x0F00);
        assertEquals(0x0F00, emu.readRegister(Boto800TcpEmulator.REG_DI_17_32));

        emu.writeRegister(Boto800TcpEmulator.REG_OPERATION_MODE, 0);
        assertEquals(0, emu.readRegister(Boto800TcpEmulator.REG_OPERATION_MODE));
    }

    @Test
    @DisplayName("уставка влажности через регистр")
    void humiditySetpointViaRegister() {
        emu.writeRegister(Boto800TcpEmulator.REG_SET_HUMI, 800); // 80 %
        assertEquals(80.0, emu.getHumiditySetpoint());
        assertEquals(800, emu.readRegister(Boto800TcpEmulator.REG_HUMI_SP));
    }

    // ------------------------------------------------------------------
    // Часы
    // ------------------------------------------------------------------

    @Test
    @DisplayName("advance двигает системные и резервные часы")
    void clockMovesOnAdvance() {
        int[] before = emu.getSysTime();
        assertEquals(6, before.length);
        int[] reserveBefore = emu.getReserveTime();

        emu.advance(121); // 2 минуты 1 секунда — секунды точно изменятся

        int[] after = emu.getSysTime();
        assertEquals(6, after.length);
        assertNotEquals(reserveBefore[5], emu.getReserveTime()[5],
                "секунды резервного времени должны измениться за 121 с");
        assertNotEquals(before[5], after[5]);
    }
}
