package org.example.gui.devices.fnirsi.dps150.emulation;

import org.example.device.protFnirsiDps150.FnirsiDps150CommandRegistry;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * Characterization чистой модели блока питания FNIRSI DPS150: только {@code handle(byte[])}
 * и синхронный {@code advance()}. Ни портов, ни потоков, ни GUI.
 */
class FnirsiDps150EmulatorCharacterizationTest {

    private static final byte START_SEND = (byte) 0xF1;

    @Test
    @DisplayName("handle: null, короткий, чужой и урезанный кадр дают null")
    void handleRejectsMalformedFrames() {
        FnirsiDps150Emulator emulator = new FnirsiDps150Emulator();

        assertNull(emulator.handle(null));
        assertNull(emulator.handle(new byte[]{START_SEND, 0, 0, 0}));
        assertNull(emulator.handle(new byte[]{0x00, 0, 0, 0, 0, 0}));
        // LB=4, но в кадре нет 4 байт данных и контрольного байта
        assertNull(emulator.handle(new byte[]{START_SEND, (byte) 0xA1, 0, 4, 1, 2}));
    }

    @Test
    @DisplayName("Сеттеры обрезают уставки, output нормализуется, яркость 0..14")
    void settersClampValues() {
        FnirsiDps150Emulator emulator = new FnirsiDps150Emulator();

        emulator.setVoutSet(100f);
        assertEquals(30f, emulator.getVoutSet());
        emulator.setVoutSet(-1f);
        assertEquals(0f, emulator.getVoutSet());
        emulator.setIoutSet(100f);
        assertEquals(5f, emulator.getIoutSet());
        emulator.setIoutSet(-1f);
        assertEquals(0f, emulator.getIoutSet());

        emulator.setOutput(42);
        assertEquals(1, emulator.getOutput());
        emulator.setOutput(0);
        assertEquals(0, emulator.getOutput());

        emulator.setBrightness(99);
        assertEquals(14, emulator.getBrightness());
        emulator.setBrightness(-3);
        assertEquals(0, emulator.getBrightness());

        // vin — единственная уставка без клампа
        emulator.setVin(18.5f);
        assertEquals(18.5f, emulator.getVin());
        assertArrayEquals(floatLe(18.5f), payload(emulator.handle(request((byte) 0xA1,
                FnirsiDps150CommandRegistry.TYPE_DEV_VIN, new byte[0]))));
    }

    @Test
    @DisplayName("advance: при выключенном выходе измерение ползёт к нулю, при включённом — к уставке")
    void advanceStepsTowardsSetpoints() {
        FnirsiDps150Emulator emulator = new FnirsiDps150Emulator();
        emulator.setVoutSet(12f);
        emulator.setIoutSet(2f);

        emulator.advance();
        assertEquals(0f, emulator.getMeasuredVout());
        assertEquals(0f, emulator.getMeasuredIout());

        emulator.setOutput(1);
        emulator.advance();
        assertEquals(1.5f, emulator.getMeasuredVout());
        assertEquals(0.3f, emulator.getMeasuredIout());
        emulator.advance();
        assertEquals(3f, emulator.getMeasuredVout());
        assertEquals(0.6f, emulator.getMeasuredIout());

        emulator.setOutput(0);
        emulator.advance();
        assertEquals(1.5f, emulator.getMeasuredVout());
        assertEquals(0.3f, emulator.getMeasuredIout());
    }

    @Test
    @DisplayName("GET: кадр F0 A1 type len data cs, все известные типы и контрольная сумма")
    void handleGetAllKnownTypes() {
        FnirsiDps150Emulator emulator = new FnirsiDps150Emulator();
        byte[] types = {
                FnirsiDps150CommandRegistry.TYPE_DEV_MODEL,
                FnirsiDps150CommandRegistry.TYPE_SW_VERSION,
                FnirsiDps150CommandRegistry.TYPE_HW_VERSION,
                FnirsiDps150CommandRegistry.TYPE_DEV_VIN,
                FnirsiDps150CommandRegistry.TYPE_VOUT_LIMIT,
                FnirsiDps150CommandRegistry.TYPE_IOUT_LIMIT,
                FnirsiDps150CommandRegistry.TYPE_TEMP,
                FnirsiDps150CommandRegistry.TYPE_POWER,
                FnirsiDps150CommandRegistry.TYPE_DEV_OUTPUT,
                FnirsiDps150CommandRegistry.TYPE_BRIGHTNESS,
                FnirsiDps150CommandRegistry.TYPE_DEV_VOUT,
                FnirsiDps150CommandRegistry.TYPE_DEV_IOUT,
                FnirsiDps150CommandRegistry.TYPE_DUMP
        };

        for (byte type : types) {
            byte[] response = emulator.handle(request((byte) 0xA1, type, new byte[0]));
            assertNotNull(response, "type 0x" + Integer.toHexString(type & 0xFF));
            assertEquals((byte) 0xF0, response[0]);
            assertEquals((byte) 0xA1, response[1]);
            assertEquals(type, response[2]);
            int len = response[3] & 0xFF;
            assertEquals(response.length, 5 + len);
            int sum = 0;
            for (int i = 2; i < 4 + len; i++) {
                sum += response[i] & 0xFF;
            }
            assertEquals((byte) (sum % 256), response[4 + len]);
        }

        assertArrayEquals("DPS-150".getBytes(StandardCharsets.US_ASCII),
                payload(emulator.handle(request((byte) 0xA1,
                        FnirsiDps150CommandRegistry.TYPE_DEV_MODEL, new byte[0]))));
        assertArrayEquals(floatLe(30f), payload(emulator.handle(request((byte) 0xA1,
                FnirsiDps150CommandRegistry.TYPE_VOUT_LIMIT, new byte[0]))));
        assertEquals(0x8B, payload(emulator.handle(request((byte) 0xA1,
                FnirsiDps150CommandRegistry.TYPE_DUMP, new byte[0]))).length);
    }

    @Test
    @DisplayName("SET: vout/iout/output/brightness применяются и возвращают свежий GET-ответ")
    void handleSetCommands() {
        FnirsiDps150Emulator emulator = new FnirsiDps150Emulator();

        emulator.handle(request((byte) 0xB1, FnirsiDps150CommandRegistry.TYPE_DEV_VOUT,
                floatLe(12.5f)));
        emulator.handle(request((byte) 0xB1, FnirsiDps150CommandRegistry.TYPE_DEV_IOUT,
                floatLe(2.5f)));
        emulator.handle(request((byte) 0xB1, FnirsiDps150CommandRegistry.TYPE_DEV_OUTPUT,
                new byte[]{1}));
        emulator.handle(request((byte) 0xB1, FnirsiDps150CommandRegistry.TYPE_BRIGHTNESS,
                new byte[]{7}));

        assertEquals(12.5f, emulator.getVoutSet());
        assertEquals(2.5f, emulator.getIoutSet());
        assertEquals(1, emulator.getOutput());
        assertEquals(7, emulator.getBrightness());
        assertArrayEquals(floatLe(12.5f), payload(emulator.handle(request((byte) 0xA1,
                FnirsiDps150CommandRegistry.TYPE_DEV_VOUT, new byte[0]))));
        assertArrayEquals(new byte[]{7}, payload(emulator.handle(request((byte) 0xA1,
                FnirsiDps150CommandRegistry.TYPE_BRIGHTNESS, new byte[0]))));

        // Короткие данные игнорируются, ответ всё равно строится
        emulator.handle(request((byte) 0xB1, FnirsiDps150CommandRegistry.TYPE_DEV_VOUT,
                new byte[]{1, 2}));
        assertEquals(12.5f, emulator.getVoutSet());
    }

    @Test
    @DisplayName("SPECIAL C1 возвращает {1}; неизвестный тип и команда — null")
    void handleSpecialAndUnknown() {
        FnirsiDps150Emulator emulator = new FnirsiDps150Emulator();

        assertArrayEquals(new byte[]{1}, payload(emulator.handle(request((byte) 0xC1,
                (byte) 0x42, new byte[0]))));
        assertNull(emulator.handle(request((byte) 0xA1, (byte) 0x42, new byte[0])));
        assertNull(emulator.handle(request((byte) 0xB2,
                FnirsiDps150CommandRegistry.TYPE_DEV_VOUT, new byte[0])));
    }

    private static byte[] request(byte cmd, byte type, byte[] data) {
        byte[] frame = new byte[5 + data.length];
        frame[0] = START_SEND;
        frame[1] = cmd;
        frame[2] = type;
        frame[3] = (byte) data.length;
        System.arraycopy(data, 0, frame, 4, data.length);
        return frame;
    }

    private static byte[] payload(byte[] response) {
        int len = response[3] & 0xFF;
        byte[] data = new byte[len];
        System.arraycopy(response, 4, data, 0, len);
        return data;
    }

    private static byte[] floatLe(float value) {
        return ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putFloat(value).array();
    }
}
