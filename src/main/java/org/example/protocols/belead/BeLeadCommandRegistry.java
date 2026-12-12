package org.example.protocols.belead;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.*;

import lombok.extern.slf4j.Slf4j;
import org.example.protocols.command.ArgumentDescriptor;
import org.example.protocols.command.CommandType;
import org.example.protocols.command.SingleCommand;
import org.example.protocols.device.DeviceCommandRegistry;
import org.example.services.pooling.answers.AnswerValues;
import org.example.services.utilites.MyUtilities;

@Slf4j
public class BeLeadCommandRegistry extends DeviceCommandRegistry {
    private static final byte START = (byte) 0xA5;
    private static final byte RD = 0x13;
    private static final byte WR = 0x15;
    private static final byte ACK = 0x16;
    private static final byte NAK = 0x19;
    private static final byte DAT = 0x1A;
    private static final byte DLE = 0x10;
    private static final byte EOF = 0x1F;

    private final Map<Integer, String> statusFlags = new HashMap<>();

    public BeLeadCommandRegistry() {
        initStatusFlags();
    }

    private void initStatusFlags() {
        // Assuming similar flags as Dynament; adjust if specific flags are known for BeLead
        statusFlags.put(0x0001, "Signal Timeout");
        statusFlags.put(0x0004, "Signal Noise");
        statusFlags.put(0x0040, "Detector Low");
        statusFlags.put(0x0080, "Reference Low");
        statusFlags.put(0x0800, "Voltage Monitor Error");
        statusFlags.put(0x1000, "Config Checksum Error");
        statusFlags.put(0x2000, "Private Checksum Error");
        statusFlags.put(0x4000, "User EEPROM Checksum Error");
        statusFlags.put(0x8000, "Program Checksum Error");
    }

    @Override
    protected void initCommands() {
        commandList.addCommand(createGetAllDataCommand());
        commandList.addCommand(createGetSimpleDataCommand());
        commandList.addCommand(createReadLiveCommand());
        commandList.addCommand(createReadConfigCommand());
        commandList.addCommand(createConfigModeCommand("configEnter", (byte) 0x10,
                "configEnter - Вход в конфиг-режим (официальная утилита)"));
        commandList.addCommand(createConfigModeCommand("configExit", (byte) 0x11,
                "configExit - Выход из конфиг-режима (официальная утилита)"));
        commandList.addCommand(createSetZeroCommand());
        commandList.addCommand(createSetConcCommand());
    }

    /** Живые данные официальной утилиты (DAT 55, payload 48, little-endian). */
    private SingleCommand createReadLiveCommand() {
        byte[] baseBody = buildReadCommand((byte) 0x05, null);
        return new SingleCommand(
                "readLive",
                "readLive - Живые данные утилиты SomeProgramm (статус, конц., T, RH, Fa, каналы)",
                "readLive",
                baseBody,
                args -> baseBody,
                this::parseLiveResponse,
                55,
                CommandType.BINARY
        );
    }

    /** Чтение конфигурации (DAT 153, payload 146 = struct SensorConfig). */
    private SingleCommand createReadConfigCommand() {
        byte[] baseBody = buildReadCommand((byte) 0x12, null);
        return new SingleCommand(
                "readConfig",
                "readConfig - Прочитать конфигурацию сенсора (146 байт SensorConfig)",
                "readConfig",
                baseBody,
                args -> baseBody,
                this::parseConfigResponse,
                153,
                CommandType.BINARY
        );
    }

    private SingleCommand createConfigModeCommand(String name, byte id, String description) {
        byte[] baseBody = buildReadCommand(id, null);
        return new SingleCommand(
                name,
                description,
                name,
                baseBody,
                args -> baseBody,
                this::parseAckNakResponse,
                6,
                CommandType.BINARY
        );
    }

    private SingleCommand createGetAllDataCommand() {
        byte[] baseBody = buildReadCommand((byte) 0x01, null); // Исправлено: 0x01 вместо 0x13
        SingleCommand command = new SingleCommand(
                "getAllData",
                "getAllData - Получить все измеренные данные",
                "getAllData",
                baseBody,
                args -> baseBody, // No args
                this::parseDataResponse,
                39, // Исправлено: 39 байт для ответа со всеми данными
                CommandType.BINARY
        );
        return command;
    }

    private SingleCommand createGetSimpleDataCommand() {
        byte[] baseBody = buildReadCommand((byte) 0x06, null);
        SingleCommand command = new SingleCommand(
                "getSimpleData",
                "getSimpleData - Получить упрощенные измеренные данные",
                "getSimpleData",
                baseBody,
                args -> baseBody, // No args
                this::parseSimpleDataResponse,
                23, // Исправлено: 23 байта для ответа с простыми данными
                CommandType.BINARY
        );
        return command;
    }

    private SingleCommand createSetZeroCommand() {
        byte[] baseBody = buildWriteCommand((byte) 0x02, null);
        SingleCommand command = new SingleCommand(
                "setZero",
                "setZero - Установить калибровку нуля",
                "setZero",
                baseBody,
                args -> baseBody,
                this::parseAckNakResponse,
                6,
                CommandType.BINARY
        );
        return command;
    }

    private SingleCommand createSetConcCommand() {
        byte[] baseBody = buildWriteCommand((byte) 0x03, null);
        SingleCommand command = new SingleCommand(
                "setConc",
                "setConc [value] - Установить калибровку span",
                "setConc",
                baseBody,
                args -> {
                    Float value = (Float) args.getOrDefault("value", 0.0f);
                    ByteBuffer bb = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putFloat(value);
                    byte[] valueBytes = bb.array();

                    // Преобразуем 4 байта в 8 байтов (каждый байт разбивается на два)
                    byte[] expandedValue = new byte[8];
                    for (int i = 0; i < 4; i++) {
                        expandedValue[i * 2] = (byte) ((valueBytes[i] >> 4) & 0x0F);
                        expandedValue[i * 2 + 1] = (byte) (valueBytes[i] & 0x0F);
                    }

                    return buildWriteCommand((byte) 0x03, expandedValue);
                },
                this::parseAckNakResponse,
                6,
                CommandType.BINARY
        );
        command.addArgument(new ArgumentDescriptor(
                "value",
                Float.class,
                0.0f,
                val -> (Float) val >= 0
        ));
        return command;
    }

    public byte[] buildReadCommand(byte variableId, byte[] data) {
        log.info("Return buildReadCommand body " + MyUtilities.bytesToHexString(buildCommand(RD, variableId, data, true)));
        return buildCommand(RD, variableId, data, true);
    }

    public byte[] buildWriteCommand(byte variableId, byte[] data) {
        log.info("Return buildWriteCommand body " + MyUtilities.bytesToHexString(buildCommand(WR, variableId, data, true)));
        return buildCommand(WR, variableId, data, true);
    }

    private byte[] buildCommand(byte cmd, byte variableId, byte[] data, boolean isHostSend) {
        byte[] payload = new byte[9];
        payload[0] = variableId;
        if (data != null) {
            if (data.length > 8) {
                throw new IllegalArgumentException("Data exceeds 8 bytes for payload");
            }
            System.arraycopy(data, 0, payload, 1, data.length);
        }
        byte[] frame = new byte[13];
        frame[0] = START;
        frame[1] = cmd;
        System.arraycopy(payload, 0, frame, 2, 9);
        frame[11] = DLE;
        frame[12] = EOF;
        byte[] cs = calculateChecksum(frame, isHostSend);
        log.info("Return buildCommand body " + MyUtilities.bytesToHexString(concatenate(frame, cs)));
        return concatenate(frame, cs);
    }

    private byte[] calculateChecksum(byte[] data, boolean isHostSend) {
        int sum = 0;
        for (byte b : data) {
            sum += b & 0xFF;
        }
        if (isHostSend) {
            // Для отправки: представляем 16-битную сумму как 4 байта (каждый полубайт становится байтом)
            byte[] checksumBytes = new byte[4];
            checksumBytes[0] = (byte) ((sum >> 12) & 0x0F);
            checksumBytes[1] = (byte) ((sum >> 8) & 0x0F);
            checksumBytes[2] = (byte) ((sum >> 4) & 0x0F);
            checksumBytes[3] = (byte) (sum & 0x0F);
            return checksumBytes;
        }
        else {
            // Для приема: возвращаем 2 байта (старший и младший) в big-endian порядке
            return new byte[] { (byte) (sum >> 8), (byte) (sum & 0xFF) };
        }
    }

    private AnswerValues parseSimpleDataResponse(byte[] response) {
            AnswerValues answerValues = new AnswerValues(4); // concentration, temperature, humidity, absorbance

            if (response.length < 23) {
                log.warn("BELEAD: Слишком короткий ответ для SimpleDataResponse. Длина: " + response.length);
                return null;
            }

            if (response[0] != START || response[1] != DAT) {
                log.warn("BELEAD: Некорректный заголовок пакета (START DAT) в SimpleDataResponse");
                return null;
            }

            if (!validateChecksum(response, false)) {
                log.warn("BELEAD: Ошибка контрольной суммы в SimpleDataResponse");
            }

            int dataLength = Byte.toUnsignedInt(response[2]);
            if (dataLength != 16) {
                log.warn("BELEAD: Неожиданная длина данных в SimpleDataResponse: " + dataLength);
                return null;
            }

            byte[] frame = normalizeDataFrame(response, dataLength);
            if (frame == null) {
                log.warn("BELEAD: Некорректная длина кадра SimpleDataResponse");
                return null;
            }

            // Извлекаем 16 байт данных (4 float значения)
            byte[] data = Arrays.copyOfRange(frame, 3, 3 + dataLength);

            // Парсим концентрацию (байты 0-3)
            float concentration = ByteBuffer.wrap(Arrays.copyOfRange(data, 0, 4))
                    .order(ByteOrder.LITTLE_ENDIAN).getFloat();
            answerValues.addValue(concentration, "Концентрация (ppm)");

            // Парсим температуру (байты 4-7)
            float temperature = ByteBuffer.wrap(Arrays.copyOfRange(data, 4, 8))
                    .order(ByteOrder.LITTLE_ENDIAN).getFloat();
            answerValues.addValue(temperature, "Температура (°C)");

            // Парсим влажность (байты 8-11)
            float humidity = ByteBuffer.wrap(Arrays.copyOfRange(data, 8, 12))
                    .order(ByteOrder.LITTLE_ENDIAN).getFloat();
            answerValues.addValue(humidity, "Влажность (% RH)");

            // Парсим поглощение (байты 12-15)
            float absorbance = ByteBuffer.wrap(Arrays.copyOfRange(data, 12, 16))
                    .order(ByteOrder.LITTLE_ENDIAN).getFloat();
            answerValues.addValue(absorbance, "Поглощение");

            return answerValues;
    }

    private AnswerValues parseDataResponse(byte[] response) {
        // Assuming similar structure to Dynament; adjust based on actual Table 1 if available
        AnswerValues answerValues = new AnswerValues(7); // version, status, concentration, temperature, detector_signal, reference_signal, absorbance

        if (response.length < 27) {
            log.warn("BELEAD: Слишком короткий ответ DataResponse");
            return null;
        }

        if (response[0] != START || response[1] != DAT) {
            log.warn("BELEAD: Некорректный заголовок пакета (START DAT) DataResponse");
            return null;
        }

        if (!validateChecksum(response, false)) {
            log.warn("BELEAD: Ошибка контрольной суммы DataResponse");
        }

        // Assuming no length byte, payload starts at index 2, length variable
        // But to match Dynament, assume length at [2], payload from 3
        int dataLength = Byte.toUnsignedInt(response[2]);
        if (dataLength < 20) {
            log.warn("BELEAD: Недостаточная длина данных для парсинга DataResponse");
            return null;
        }

        byte[] frame = normalizeDataFrame(response, dataLength);
        if (frame == null) {
            log.warn("BELEAD: Несоответствие длины данных в DataResponse");
            return null;
        }

        byte[] payload = Arrays.copyOfRange(frame, 3, 3 + dataLength);

        String version = Byte.toUnsignedInt(payload[0]) + "." + Byte.toUnsignedInt(payload[1]);
        answerValues.addValue(Double.parseDouble(version), "Версия прошивки");

        byte[] statusBytes = {payload[2], payload[3]};
        String status = parseStatusFlags(statusBytes);
        answerValues.addValue(0.0, status);

        float concentration = ByteBuffer.wrap(Arrays.copyOfRange(payload, 4, 8)).order(ByteOrder.LITTLE_ENDIAN).getFloat();
        answerValues.addValue(concentration, "Концентрация (ppm)");

        float temperature = ByteBuffer.wrap(Arrays.copyOfRange(payload, 8, 12)).order(ByteOrder.LITTLE_ENDIAN).getFloat();
        answerValues.addValue(temperature, "Температура");

        int detectorSignal = ByteBuffer.wrap(Arrays.copyOfRange(payload, 12, 14)).order(ByteOrder.LITTLE_ENDIAN).getShort() & 0xFFFF;
        answerValues.addValue(detectorSignal, "Detector Signal");

        int referenceSignal = ByteBuffer.wrap(Arrays.copyOfRange(payload, 14, 16)).order(ByteOrder.LITTLE_ENDIAN).getShort() & 0xFFFF;
        answerValues.addValue(referenceSignal, "Reference Signal");

        float absorbance = ByteBuffer.wrap(Arrays.copyOfRange(payload, 16, 20)).order(ByteOrder.LITTLE_ENDIAN).getFloat();
        answerValues.addValue(absorbance, "Absorbance");

        // If humidity is included, add here if known

        return answerValues;
    }

    /**
     * Живые данные официальной утилиты (DAT 55, DATA_LEN=48), little-endian.
     * Раскладка снята с декомпилированного таймера утилиты: Status u32,
     * Conc/Temp/RH/Fa f32, Main/Ref/MainMin/MainMax/RefMin/RefMax u16.
     */
    private AnswerValues parseLiveResponse(byte[] response) {
        if (response.length < 55) {
            log.warn("BELEAD: Слишком короткий ответ для LiveResponse. Длина: " + response.length);
            return null;
        }
        if (response[0] != START || response[1] != DAT) {
            log.warn("BELEAD: Некорректный заголовок пакета (START DAT) в LiveResponse");
            return null;
        }
        int dataLength = Byte.toUnsignedInt(response[2]);
        if (dataLength != 48) {
            log.warn("BELEAD: Неожиданная длина данных в LiveResponse: " + dataLength);
            return null;
        }
        byte[] frame = normalizeDataFrame(response, dataLength);
        if (frame == null) {
            log.warn("BELEAD: Некорректная длина кадра LiveResponse");
            return null;
        }
        validateChecksum(frame, false);

        ByteBuffer data = ByteBuffer.wrap(frame).order(ByteOrder.LITTLE_ENDIAN);
        AnswerValues answerValues = new AnswerValues(11);
        answerValues.addValue(data.getInt(3) & 0xFFFFFFFFL, "Статус");
        answerValues.addValue(data.getFloat(7), "Концентрация (ppm)");
        answerValues.addValue(data.getFloat(11), "Температура (°C)");
        answerValues.addValue(data.getFloat(15), "Влажность (% RH)");
        answerValues.addValue(data.getFloat(19), "Поглощение");
        answerValues.addValue(data.getShort(23) & 0xFFFF, "Main канал");
        answerValues.addValue(data.getShort(25) & 0xFFFF, "Ref канал");
        answerValues.addValue(data.getShort(27) & 0xFFFF, "Main минимум");
        answerValues.addValue(data.getShort(29) & 0xFFFF, "Main максимум");
        answerValues.addValue(data.getShort(31) & 0xFFFF, "Ref минимум");
        answerValues.addValue(data.getShort(33) & 0xFFFF, "Ref максимум");
        return answerValues;
    }

    /**
     * Конфигурация сенсора (DAT 153, DATA_LEN=146) — struct SensorConfig из
     * официальной утилиты, little-endian. Порядок полей см. docs/devices/belead-protocol.md.
     */
    private AnswerValues parseConfigResponse(byte[] response) {
        if (response.length < 153) {
            log.warn("BELEAD: Слишком короткий ответ для ConfigResponse. Длина: " + response.length);
            return null;
        }
        if (response[0] != START || response[1] != DAT) {
            log.warn("BELEAD: Некорректный заголовок пакета (START DAT) в ConfigResponse");
            return null;
        }
        int dataLength = Byte.toUnsignedInt(response[2]);
        if (dataLength != 146) {
            log.warn("BELEAD: Неожиданная длина данных в ConfigResponse: " + dataLength);
            return null;
        }
        byte[] frame = normalizeDataFrame(response, dataLength);
        if (frame == null) {
            log.warn("BELEAD: Некорректная длина кадра ConfigResponse");
            return null;
        }
        if (!validateChecksum(frame, false)) {
            log.warn("BELEAD: Ошибка контрольной суммы в ConfigResponse");
            return null;
        }

        ByteBuffer data = ByteBuffer.wrap(frame).order(ByteOrder.LITTLE_ENDIAN);
        AnswerValues answerValues = new AnswerValues(40);
        answerValues.addValue(data.getInt(3) & 0xFFFFFFFFL, "Серийный номер");
        answerValues.addValue(data.getShort(7) & 0xFFFF, "SensorID");
        answerValues.addValue(data.getShort(9) & 0xFF, "Тип газа (1 CH4, 2 C3H8, 3 C4H10)");
        answerValues.addValue((data.getShort(9) >> 8) & 0xFF, "DAC выход (код)");
        answerValues.addValue(data.getInt(11) & 0xFFFFFFFFL, "Режим DAC");
        answerValues.addValue(data.getFloat(15), "DacOffset");
        answerValues.addValue(data.getFloat(19), "DacZero");
        answerValues.addValue(data.getFloat(23), "DacFsd");
        answerValues.addValue(data.getInt(27) & 0xFFFFFFFFL, "Диапазон цифр. выхода");
        answerValues.addValue(data.getFloat(31), "RsvU32_1");
        answerValues.addValue(data.getInt(35) & 0xFFFFFFFFL, "RsvU32_2");
        answerValues.addValue(data.getFloat(39), "aLow");
        answerValues.addValue(data.getFloat(43), "aMiddle");
        answerValues.addValue(data.getFloat(47), "aHigh");
        answerValues.addValue(data.getFloat(51), "nLow");
        answerValues.addValue(data.getFloat(55), "nMiddle");
        answerValues.addValue(data.getFloat(59), "nHigh");
        answerValues.addValue(data.getFloat(63), "alphaPos");
        answerValues.addValue(data.getFloat(67), "alphaNeg");
        answerValues.addValue(data.getFloat(71), "betaPos");
        answerValues.addValue(data.getFloat(75), "betaNeg");
        answerValues.addValue(data.getFloat(79), "kRH");
        answerValues.addValue(data.getFloat(83), "lRH");
        answerValues.addValue(data.getFloat(87), "Zero");
        answerValues.addValue(data.getFloat(91), "TcalZero");
        answerValues.addValue(data.getFloat(95), "SpanLowGas");
        answerValues.addValue(data.getFloat(99), "SpanLow (коэфф.)");
        answerValues.addValue(data.getFloat(103), "TcalLow");
        answerValues.addValue(data.getFloat(107), "SpanMiddleGas");
        answerValues.addValue(data.getFloat(111), "SpanMiddle (коэфф.)");
        answerValues.addValue(data.getFloat(115), "TcalMiddle");
        answerValues.addValue(data.getFloat(119), "SpanHighGas");
        answerValues.addValue(data.getFloat(123), "SpanHigh (коэфф.)");
        answerValues.addValue(data.getFloat(127), "TcalHigh");
        answerValues.addValue(data.getInt(131) & 0xFFFFFFFFL, "Uptime (с)");
        answerValues.addValue(data.getInt(135) & 0xFFFFFFFFL, "Прошивка");
        answerValues.addValue(data.getInt(139) & 0xFFFFFFFFL, "Baudrate сенсора");
        answerValues.addValue(data.getShort(143) & 0xFFFF, "delaymS");
        answerValues.addValue(data.getShort(145) & 0xFFFF, "Режим вывода данных");
        answerValues.addValue(data.getShort(147) & 0xFFFF, "Период вывода (с)");
        return answerValues;
    }

    private AnswerValues parseAckNakResponse(byte[] response) {
        AnswerValues answerValues = new AnswerValues(1); // success/failure

        if (response.length == 0) {
            log.warn("BELEAD: Пустой ответ от устройства");
            answerValues.addValue(-1.0, "Ошибка: Пустой ответ");
            return answerValues;
        }

        if (response[0] != START) {
            log.warn("BELEAD: Отсутствует START в начале ответа");
            answerValues.addValue(-1.0, "Ошибка: Некорректный заголовок");
            return answerValues;
        }

        byte responseType = response[1];
        if (responseType == ACK) {
            answerValues.addValue(1.0, "Успех");
        }
        else if (responseType == NAK) {
            int errorCode = (response.length > 2) ? Byte.toUnsignedInt(response[2]) : -1;
            answerValues.addValue(-1.0, "Ошибка: NAK, код " + errorCode);
        }
        else {
            answerValues.addValue(-1.0, "Ошибка: Неожиданный тип ответа 0x" + Integer.toHexString(Byte.toUnsignedInt(responseType)));
        }

        return answerValues;
    }

    /**
     * Приводит кадр данных к логическому виду. Если на линии больше байт, чем
     * {@code 3 + dataLength + 4}, значит прибор применил DLE-стаффинг
     * ({@code 0x10} → {@code 10 10}) — распаковываем только область payload,
     * не трогая заголовок и контрольную сумму.
     *
     * @return кадр ровно {@code 3 + dataLength + 4} байт или null
     */
    private byte[] normalizeDataFrame(byte[] response, int dataLength) {
        int expected = 3 + dataLength + 4;
        if (response.length < expected) {
            return null;
        }
        byte[] frame = response.length == expected ? response : unescapeFrame(response);
        return frame.length < expected ? null : frame;
    }

    /**
     * Распаковывает DLE-стаффинг в payload. Заголовок ({@code A5 1A len})
     * и хвост ({@code 10 1F CS CS}) остаются как есть: иначе байт длины
     * {@code 0x10} можно спутать с экранированным байтом данных.
     */
    private static byte[] unescapeFrame(byte[] frame) {
        ByteArrayOutputStream out = new ByteArrayOutputStream(frame.length);
        int header = Math.min(3, frame.length);
        out.write(frame, 0, header);
        int index = header;
        while (index < frame.length - 1) {
            int current = Byte.toUnsignedInt(frame[index]);
            int next = Byte.toUnsignedInt(frame[index + 1]);
            if (current == Byte.toUnsignedInt(DLE) && next == Byte.toUnsignedInt(DLE)) {
                out.write(DLE);
                index += 2;
                continue;
            }
            if (current == Byte.toUnsignedInt(DLE) && next == Byte.toUnsignedInt(EOF)) {
                break;
            }
            out.write(frame, index, 1);
            index++;
        }
        out.write(frame, index, frame.length - index);
        return out.toByteArray();
    }

    private String parseStatusFlags(byte[] statusBytes) {
        int statusWord = ((Byte.toUnsignedInt(statusBytes[0]) << 8) | Byte.toUnsignedInt(statusBytes[1]));
        StringBuilder activeFlags = new StringBuilder();
        for (Map.Entry<Integer, String> entry : statusFlags.entrySet()) {
            if ((statusWord & entry.getKey()) != 0) {
                if (activeFlags.length() > 0) {
                    activeFlags.append(", ");
                }
                activeFlags.append(entry.getValue());
            }
        }
        return activeFlags.length() > 0 ? activeFlags.toString() : "No active flags";
    }

    private boolean validateChecksum(byte[] response, boolean isHostSend) {
        int checkLength = isHostSend ? 4 : 2;
        if (response.length < checkLength) {
            log.info("Для проверки передана неполная посылка. Ожидалось не менее " + checkLength + " принято " + response.length);
            return false;
        }
        long calculated = 0;
        for (int i = 0; i < response.length - checkLength; i++) {
            calculated += Byte.toUnsignedLong(response[i]);
        }
        long received = 0;
        for (int i = 0; i < checkLength; i++) {
            received = (received << 8) | Byte.toUnsignedLong(response[response.length - checkLength + i]);
        }
        if (isHostSend) {
            calculated &= 0xFFFFFFFFL;
        }
        else {
            calculated &= 0xFFFF;
            received &= 0xFFFF;
        }
        log.info("received crc: " + received + " calculated crc: " + calculated);
        return calculated == received;
    }

    private byte[] concatenate(byte[]... arrays) {
        int totalLength = Arrays.stream(arrays).mapToInt(arr -> arr.length).sum();
        byte[] result = new byte[totalLength];
        int offset = 0;
        for (byte[] array : arrays) {
            System.arraycopy(array, 0, result, offset, array.length);
            offset += array.length;
        }
        return result;
    }
}
