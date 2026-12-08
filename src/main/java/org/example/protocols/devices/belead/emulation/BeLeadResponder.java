package org.example.protocols.devices.belead.emulation;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;

/**
 * Ответы BeLead-датчика на кадры хоста.
 *
 * <p>Запрос: {@code A5 CMD id <8 байт данных> 10 1F <4 полубайта CS>}.
 * Ответ данных: {@code A5 1A len payload 10 1F <2 байта CS>}.
 * Ответ на запись: {@code A5 16 10 1F <2 байта CS>} (ACK) или
 * {@code A5 19 code 10 1F <2 байта CS>} (NAK).
 *
 * <p>Ответ {@code getAllData} по умолчанию содержит 20 байт payload — как у
 * реального прибора (полный кадр 27 байт): версия, статус, концентрация,
 * температура, два сигнала и поглощение. Для проверки парсера можно включить
 * 32-байтный payload (кадр 39 байт), который ждёт реестр команд.
 *
 * <p>Данные экранируются DLE-стаффингом: байт {@code 0x10} передаётся как
 * {@code 10 10}, а контрольная сумма считается по уже экранированным байтам.
 * Длина в заголовке — логическая (до стаффинга), как у Dynament.
 */
public class BeLeadResponder {

    public static final int START = 0xA5;
    public static final int RD = 0x13;
    public static final int WR = 0x15;
    public static final int ACK = 0x16;
    public static final int NAK = 0x19;
    public static final int DAT = 0x1A;
    public static final int DLE = 0x10;
    public static final int EOF = 0x1F;

    /** Payload getAllData реального прибора (полный кадр 27 байт). */
    public static final int REAL_ALL_DATA_PAYLOAD_LENGTH = 20;
    /** Расширенный payload getAllData (полный кадр 39 байт, как ждёт реестр). */
    public static final int ALL_DATA_PAYLOAD_LENGTH = 32;
    /** Payload getSimpleData: четыре float. */
    public static final int SIMPLE_DATA_PAYLOAD_LENGTH = 16;
    /** Payload команды 13 05 (утилита SomeProgramm): 48 байт, DAT-кадр 55. */
    public static final int LIVE_FRAME_PAYLOAD_LENGTH = 48;
    /** Payload команды 13 12 (чтение конфигурации): struct SensorConfig — 146 байт. */
    public static final int CONFIG_PAYLOAD_LENGTH = 146;

    private static final int ID_ALL_DATA = 0x01;
    private static final int ID_SET_ZERO = 0x02;
    private static final int ID_SET_CONC = 0x03;
    private static final int ID_READ_LIVE = 0x05;
    private static final int ID_SIMPLE_DATA = 0x06;
    private static final int ID_SEARCH_BAUDRATE = 0x13;
    /** Официальная утилита SomeProgramm: вход в конфиг-режим (ожидает ACK). */
    private static final int ID_CONFIG_ENTER = 0x10;
    /** Официальная утилита: выход из конфиг-режима (ожидает ACK). */
    private static final int ID_CONFIG_EXIT = 0x11;
    /** Официальная утилита: чтение конфигурации — DAT 153 байта (payload 146). */
    private static final int ID_CONFIG_READ = 0x12;

    private final BeLeadEmulator emulator;

    private volatile byte[] manualResponse;

    public BeLeadResponder(BeLeadEmulator emulator) {
        this.emulator = emulator;
    }

    /** Ручной ответ (hex) вместо сгенерированного. Null — обычный режим. */
    public void setManualResponse(byte[] manualResponse) {
        this.manualResponse = manualResponse == null ? null : manualResponse.clone();
    }

    public byte[] process(byte[] request) {
        byte[] manual = manualResponse;
        if (manual != null) {
            return manual.clone();
        }
        if (request == null || request.length < 3 || u(request[0]) != START) {
            return nak(1);
        }
        int type = u(request[1]);
        int id = u(request[2]);

        if (type == RD) {
            if (id == ID_ALL_DATA || id == ID_SEARCH_BAUDRATE) {
                return dataFrame(buildAllDataPayload());
            }
            if (id == ID_READ_LIVE) {
                return dataFrame(buildLiveDataTablePayload());
            }
            if (id == ID_SIMPLE_DATA) {
                return dataFrame(buildSimpleDataPayload());
            }
            if (id == ID_CONFIG_ENTER || id == ID_CONFIG_EXIT) {
                return controlFrame(ACK, null);
            }
            if (id == ID_CONFIG_READ) {
                return dataFrame(buildConfigPayload());
            }
            return nak(1);
        }
        if (type == WR) {
            if (id == ID_SET_ZERO) {
                emulator.setLastSpanCalibrationPpm(Float.NaN);
                // Симуляция физики: после нуля датчик показывает 0.
                emulator.setConcentrationPpm(0f);
                return writeReply();
            }
            if (id == ID_SET_CONC) {
                Float value = decodeSpanPpm(request);
                if (value != null) {
                    emulator.setLastSpanCalibrationPpm(value);
                    // Симуляция физики: после калибровки датчик показывает
                    // концентрацию поданного газа.
                    emulator.setConcentrationPpm(value);
                }
                return writeReply();
            }
            return nak(1);
        }
        return nak(1);
    }

    /** Человекочитаемое имя запроса для лога панели. */
    public String describeRequest(byte[] request) {
        if (request == null || request.length < 3 || u(request[0]) != START) {
            return "неизвестный кадр";
        }
        int type = u(request[1]);
        int id = u(request[2]);
        if (type == RD && (id == ID_ALL_DATA || id == ID_SEARCH_BAUDRATE)) {
            return "getAllData";
        }
        if (type == RD && id == ID_SIMPLE_DATA) {
            return "getSimpleData";
        }
        if (type == RD && id == ID_READ_LIVE) {
            return "readLive (0x05, утилита SomeProgramm)";
        }
        if (type == RD && id == ID_CONFIG_ENTER) {
            return "configMode enter (0x10)";
        }
        if (type == RD && id == ID_CONFIG_EXIT) {
            return "configMode exit (0x11)";
        }
        if (type == RD && id == ID_CONFIG_READ) {
            return "readConfig (0x12, DAT 153)";
        }
        if (type == WR && id == ID_SET_ZERO) {
            return "setZero";
        }
        if (type == WR && id == ID_SET_CONC) {
            Float value = decodeSpanPpm(request);
            return "setConc " + (value == null ? "?" : String.format(java.util.Locale.US,
                    "%.4f", value));
        }
        return String.format(java.util.Locale.US, "cmd=0x%02X id=0x%02X", type, id);
    }

    /**
     * Достаёт float из запроса setConc. Поддерживает оба варианта:
     * полубайтовое расширение (как в реестре команд) и сырые 4 байта.
     */
    public static Float decodeSpanPpm(byte[] request) {
        if (request == null || request.length < 11) {
            return null;
        }
        boolean nibbleExpanded = true;
        for (int i = 3; i <= 10; i++) {
            if (u(request[i]) > 0x0F) {
                nibbleExpanded = false;
                break;
            }
        }
        if (nibbleExpanded) {
            byte[] raw = new byte[4];
            for (int i = 0; i < 4; i++) {
                raw[i] = (byte) ((u(request[3 + i * 2]) << 4) | u(request[3 + i * 2 + 1]));
            }
            float value = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN).getFloat();
            if (Float.isFinite(value)) {
                return value;
            }
        }
        byte[] raw = Arrays.copyOfRange(request, 3, 7);
        float value = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN).getFloat();
        return Float.isFinite(value) ? value : null;
    }

    public byte[] buildAllDataPayload() {
        byte[] payload = new byte[emulator.getAllDataPayloadLength()];
        payload[0] = (byte) emulator.getFirmwareMajor();
        payload[1] = (byte) emulator.getFirmwareMinor();
        int status = emulator.getStatusWord();
        payload[2] = (byte) ((status >> 8) & 0xFF);
        payload[3] = (byte) (status & 0xFF);
        putFloat(payload, 4, emulator.getConcentrationPpm());
        putFloat(payload, 8, emulator.getTemperatureC());
        putShort(payload, 12, emulator.getDetectorSignal());
        putShort(payload, 14, emulator.getReferenceSignal());
        putFloat(payload, 16, emulator.getAbsorbance());
        return payload;
    }

    public byte[] buildSimpleDataPayload() {
        byte[] payload = new byte[SIMPLE_DATA_PAYLOAD_LENGTH];
        putFloat(payload, 0, emulator.getConcentrationPpm());
        putFloat(payload, 4, emulator.getTemperatureC());
        putFloat(payload, 8, emulator.getSimpleHumidityPercent());
        putFloat(payload, 12, emulator.getAbsorbance());
        return payload;
    }

    /**
     * Payload команды {@code 13 05} — опрос живых данных официальной утилитой
     * SomeProgramm. Раскладка снята с декомпилированного парсера утилиты
     * (DAT-кадр 55 байт, DATA_LEN = 0x30 = 48), little-endian:
     * Status u32, Concentration/Temp/Humidity/Fa f32, Main/Ref/MainMin/MainMax/
     * RefMin/RefMax u16, четыре байта Num, резерв до 48.
     */
    public byte[] buildLiveDataTablePayload() {
        byte[] payload = new byte[LIVE_FRAME_PAYLOAD_LENGTH];
        int status = emulator.getStatusWord();
        payload[0] = (byte) (status & 0xFF);
        payload[1] = (byte) ((status >> 8) & 0xFF);
        payload[2] = (byte) ((status >> 16) & 0xFF);
        payload[3] = (byte) ((status >> 24) & 0xFF);
        putFloat(payload, 4, emulator.getConcentrationPpm());
        putFloat(payload, 8, emulator.getTemperatureC());
        putFloat(payload, 12, emulator.getSimpleHumidityPercent());
        putFloat(payload, 16, emulator.getAbsorbance());
        int main = emulator.getDetectorSignal() & 0xFFFF;
        int ref = emulator.getReferenceSignal() & 0xFFFF;
        putShort(payload, 20, main);
        putShort(payload, 22, ref);
        putShort(payload, 24, main - 100);
        putShort(payload, 26, main + 100);
        putShort(payload, 28, ref - 100);
        putShort(payload, 30, ref + 100);
        payload[32] = 10;
        payload[33] = 10;
        payload[34] = 10;
        payload[35] = 10;
        return payload;
    }

    /**
     * Payload команды {@code 13 12} — чтение конфигурации для SomeProgramm:
     * 146 байт, байт-в-байт структура {@code SensorConfig} из декомпилированной
     * утилиты (DAT-кадр 153 байта, DATA_LEN = 0x92). fireware ≥ 150 обязателен:
     * утилита иначе отказывается писать конфиг («软件版本不匹配»).
     */
    public byte[] buildConfigPayload() {
        byte[] payload = new byte[CONFIG_PAYLOAD_LENGTH];
        ByteBuffer buffer = ByteBuffer.wrap(payload).order(ByteOrder.LITTLE_ENDIAN);
        buffer.putInt(0, 500418);              // SensorNumber (золотой датчик)
        buffer.putShort(4, (short) 30);        // SensorID
        int gas = emulator.getGasType();
        buffer.putShort(6, (short) (0x0100 | (gas & 0xFF))); // GasType (lo) + DacOutRange 5.0 В (hi)
        buffer.putInt(8, 0);                   // DacConfig: одна сегментная кривая
        putFloat(payload, 12, 0f);             // DacOffset
        putFloat(payload, 16, 0.4f);           // DacZero
        putFloat(payload, 20, 2.0f);           // DacFsd
        buffer.putInt(24, 1000);               // DiConRange, индекс 0
        putFloat(payload, 28, 0f);             // RsvU32_1 (float)
        buffer.putInt(32, 0);                  // RsvU32_2
        applyGasCoefficients(payload, gas);
        putFloat(payload, 84, 0f);             // Zero
        putFloat(payload, 88, 298.15f);        // TcalZero
        putFloat(payload, 92, spanLowGas(gas));
        putFloat(payload, 96, spanLow(gas));
        putFloat(payload, 100, 298.15f);       // TcalLow
        putFloat(payload, 104, spanMiddleGas(gas));
        putFloat(payload, 108, spanMiddle(gas));
        putFloat(payload, 112, 298.15f);       // TcalMiddle
        putFloat(payload, 116, spanHighGas(gas));
        putFloat(payload, 120, spanHigh(gas));
        putFloat(payload, 124, 312.486f);      // TcalHigh
        buffer.putInt(128, 194);               // Uptime
        buffer.putInt(132, 200);               // fireware — утилита требует >= 150
        buffer.putInt(136, 38400);             // baudRate
        buffer.putShort(140, (short) 100);     // delaymS
        buffer.putShort(142, (short) 0);       // dataOutType: passive
        buffer.putShort(144, (short) 1);       // dataOutCycle
        return payload;
    }

    /**
     * Заводские наборы коэффициентов — те же, что зашиты в официальной утилите
     * (comboHcGasSelect): CH4 / C3H8 / C4H10. Пишутся в поля aLow..nHigh.
     */
    private void applyGasCoefficients(byte[] payload, int gas) {
        float aLow, aMiddle, aHigh, nLow, nMiddle, nHigh;
        switch (gas) {
            case 2 -> { // C3H8 (пропан)
                aLow = 0.47618f; aMiddle = 0.33868f; aHigh = 0.33868f;
                nLow = 1.01605f; nMiddle = 0.54432f; nHigh = 0.54432f;
            }
            case 3 -> { // C4H10 (бутан) — средняя/верхняя точки утилитой не заданы
                aLow = 0.47618f; aMiddle = 0f; aHigh = 0f;
                nLow = 1.01605f; nMiddle = 0f; nHigh = 0f;
            }
            default -> { // CH4 (метан)
                aLow = 0.33371f; aMiddle = 0.20981f; aHigh = 0.01399f;
                nLow = 0.83751f; nMiddle = 0.71463f; nHigh = 0.48781f;
            }
        }
        putFloat(payload, 36, aLow);
        putFloat(payload, 40, aMiddle);
        putFloat(payload, 44, aHigh);
        putFloat(payload, 48, nLow);
        putFloat(payload, 52, nMiddle);
        putFloat(payload, 56, nHigh);
    }

    private static float spanLowGas(int gas) {
        return switch (gas) {
            case 2 -> 5f;    // пропан
            case 3 -> 5f;    // бутан
            default -> 3.5f; // метан
        };
    }

    private static float spanLow(int gas) {
        return switch (gas) {
            case 2 -> 0.29707f;
            case 3 -> 0.29707f;
            default -> 0.1159074f;
        };
    }

    private static float spanMiddleGas(int gas) {
        return gas == 1 ? 10f : 0f;
    }

    private static float spanMiddle(int gas) {
        return gas == 1 ? 0.19895f : 0f;
    }

    private static float spanHighGas(int gas) {
        return switch (gas) {
            case 2 -> 20f;
            case 3 -> 20f;
            default -> 20f;
        };
    }

    private static float spanHigh(int gas) {
        return switch (gas) {
            case 2 -> 0.47186f;
            case 3 -> 0.47186f;
            default -> 3.11992f;
        };
    }

    public byte[] dataFrame(byte[] payload) {
        byte[] wirePayload = emulator.isDleStuffing() ? escape(payload) : payload;
        byte[] frame = new byte[3 + wirePayload.length + 2 + 2];
        frame[0] = (byte) START;
        frame[1] = (byte) DAT;
        // Длина в заголовке — логическая, до стаффинга.
        frame[2] = (byte) payload.length;
        System.arraycopy(wirePayload, 0, frame, 3, wirePayload.length);
        frame[3 + wirePayload.length] = (byte) DLE;
        frame[4 + wirePayload.length] = (byte) EOF;
        int checksum = checksum(frame, frame.length - 2);
        frame[frame.length - 2] = (byte) ((checksum >> 8) & 0xFF);
        frame[frame.length - 1] = (byte) (checksum & 0xFF);
        return frame;
    }

    /** DLE-стаффинг: каждый байт {@code 0x10} превращается в {@code 10 10}. */
    public static byte[] escape(byte[] data) {
        int extra = 0;
        for (byte value : data) {
            if (u(value) == DLE) {
                extra++;
            }
        }
        if (extra == 0) {
            return data.clone();
        }
        byte[] escaped = new byte[data.length + extra];
        int index = 0;
        for (byte value : data) {
            escaped[index++] = value;
            if (u(value) == DLE) {
                escaped[index++] = value;
            }
        }
        return escaped;
    }

    private byte[] writeReply() {
        if (emulator.getWriteResponse() == BeLeadEmulator.WriteResponse.ACK) {
            return controlFrame(ACK, null);
        }
        return nak(emulator.getNakCode());
    }

    private byte[] nak(int code) {
        return controlFrame(NAK, code);
    }

    private byte[] controlFrame(int type, Integer code) {
        byte[] frame = new byte[6 + (code == null ? 0 : 1)];
        frame[0] = (byte) START;
        frame[1] = (byte) type;
        int index = 2;
        if (code != null) {
            frame[index++] = (byte) (code & 0xFF);
        }
        frame[index++] = (byte) DLE;
        frame[index] = (byte) EOF;
        int checksum = checksum(frame, frame.length - 2);
        frame[frame.length - 2] = (byte) ((checksum >> 8) & 0xFF);
        frame[frame.length - 1] = (byte) (checksum & 0xFF);
        return frame;
    }

    private static int checksum(byte[] frame, int length) {
        int sum = 0;
        for (int i = 0; i < length; i++) {
            sum += u(frame[i]);
        }
        return sum & 0xFFFF;
    }

    private static void putFloat(byte[] target, int offset, float value) {
        int bits = Float.floatToIntBits(value);
        target[offset] = (byte) (bits & 0xFF);
        target[offset + 1] = (byte) ((bits >> 8) & 0xFF);
        target[offset + 2] = (byte) ((bits >> 16) & 0xFF);
        target[offset + 3] = (byte) ((bits >> 24) & 0xFF);
    }

    private static void putShort(byte[] target, int offset, int value) {
        target[offset] = (byte) (value & 0xFF);
        target[offset + 1] = (byte) ((value >> 8) & 0xFF);
    }

    private static int u(byte value) {
        return value & 0xFF;
    }
}
