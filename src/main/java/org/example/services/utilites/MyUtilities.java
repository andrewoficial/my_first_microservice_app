package org.example.services.utilites;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.Date;

import com.fazecast.jSerialComm.SerialPort;
import org.example.protocols.BuiltInProtocolFactory;
import org.example.protocols.demo.DEMO_PROTOCOL;
import org.example.protocols.device.SomeDevice;
import org.example.services.pooling.answers.AnswerStorage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class MyUtilities {

    private MyUtilities() {
    }

    /**
     * Разбор hex-строки в байты: разделители (пробелы, запятые, точки с запятой,
     * подчёркивания) игнорируются; пустая строка → пустой массив; нечётная длина
     * или не-hex-символы → {@link IllegalArgumentException}. Общий для эмуляторов
     * BeLead/Testa (ручной ввод кадров).
     */
    public static byte[] parseHex(String text) {
        String cleaned = text == null ? "" : text.replaceAll("[\s,;_]", "");
        if (cleaned.isEmpty()) {
            return new byte[0];
        }
        if ((cleaned.length() & 1) != 0 || !cleaned.matches("[0-9a-fA-F]+")) {
            throw new IllegalArgumentException("только hex-цифры, чётное число");
        }
        byte[] result = new byte[cleaned.length() / 2];
        for (int i = 0; i < result.length; i++) {
            result[i] = (byte) Integer.parseInt(cleaned.substring(i * 2, i * 2 + 2), 16);
        }
        return result;
    }
    private static final int N_HF = 0xFF;
    private static final int N_HFFF = 0xFFFF;
    private static final int N_10 = 10;
    private static final int N_12 = 12;
    private static final int N_14 = 14;
    private static final int N_16 = 16;
    private static final int N_18 = 18;
    private static final int N_24 = 24;
    private static final int N_30 = 30;
    private static final int N_36 = 36;
    private static final int N_42 = 42;
    private static final int N_47 = 47;
    private static final int N_48 = 48;
    private static final int N_54 = 54;
    private static final int N_57 = 57;
    private static final int N_6 = 6;
    private static final int N_60 = 60;
    private static final int N_69 = 69;
    private static final int N_70 = 70;
    private static final int N_72 = 72;
    private static final int N_8 = 8;
    private static final int N_9 = 9;
    private static final int N_H09 = 0x09;
    private static final int N_H0e = 0x0E;

    private static final Logger log = LoggerFactory.getLogger(MyUtilities.class);

    public static String separator = ";";
    public static String dotOrPoint = ",";
    public static final DateTimeFormatter CUSTOM_FORMATTER = DateTimeFormatter.ofPattern("yyyy.MM.dd HH:mm:ss.SSS");
    public static final DateTimeFormatter CUSTOM_FORMATTER_FILES = DateTimeFormatter.ofPattern("yyyy.MM.dd" +
        " HH.mm.ss.SSS");
    public static final DateTimeFormatter CUSTOM_FORMATTER_CSV = DateTimeFormatter.ofPattern("yyyy.MM.dd" +
        MyUtilities.separator + "HH:mm:ss.SSS");
    public static final int[] CRC16_TABLE = {
        0x0000, 0x1021, 0x2042, 0x3063, 0x4084, 0x50A5, 0x60C6, 0x70E7,
        0x8108, 0x9129, 0xA14A, 0xB16B, 0xC18C, 0xD1AD, 0xE1CE, 0xF1EF,
        0x1231, 0x0210, 0x3273, 0x2252, 0x52B5, 0x4294, 0x72F7, 0x62D6,
        0x9339, 0x8318, 0xB37B, 0xA35A, 0xD3BD, 0xC39C, 0xF3FF, 0xE3DE,
        0x2462, 0x3443, 0x0420, 0x1401, 0x64E6, 0x74C7, 0x44A4, 0x5485,
        0xA56A, 0xB54B, 0x8528, 0x9509, 0xE5EE, 0xF5CF, 0xC5AC, 0xD58D,
        0x3653, 0x2672, 0x1611, 0x0630, 0x76D7, 0x66F6, 0x5695, 0x46B4,
        0xB75B, 0xA77A, 0x9719, 0x8738, 0xF7DF, 0xE7FE, 0xD79D, 0xC7BC,
        0x48C4, 0x58E5, 0x6886, 0x78A7, 0x0840, 0x1861, 0x2802, 0x3823,
        0xC9CC, 0xD9ED, 0xE98E, 0xF9AF, 0x8948, 0x9969, 0xA90A, 0xB92B,
        0x5AF5, 0x4AD4, 0x7AB7, 0x6A96, 0x1A71, 0x0A50, 0x3A33, 0x2A12,
        0xDBFD, 0xCBDC, 0xFBBF, 0xEB9E, 0x9B79, 0x8B58, 0xBB3B, 0xAB1A,
        0x6CA6, 0x7C87, 0x4CE4, 0x5CC5, 0x2C22, 0x3C03, 0x0C60, 0x1C41,
        0xEDAE, 0xFD8F, 0xCDEC, 0xDDCD, 0xAD2A, 0xBD0B, 0x8D68, 0x9D49,
        0x7E97, 0x6EB6, 0x5ED5, 0x4EF4, 0x3E13, 0x2E32, 0x1E51, 0x0E70,
        0xFF9F, 0xEFBE, 0xDFDD, 0xCFFC, 0xBF1B, 0xAF3A, 0x9F59, 0x8F78,
        0x9188, 0x81A9, 0xB1CA, 0xA1EB, 0xD10C, 0xC12D, 0xF14E, 0xE16F,
        0x1080, 0x00A1, 0x30C2, 0x20E3, 0x5004, 0x4025, 0x7046, 0x6067,
        0x83B9, 0x9398, 0xA3FB, 0xB3DA, 0xC33D, 0xD31C, 0xE37F, 0xF35E,
        0x02B1, 0x1290, 0x22F3, 0x32D2, 0x4235, 0x5214, 0x6277, 0x7256,
        0xB5EA, 0xA5CB, 0x95A8, 0x8589, 0xF56E, 0xE54F, 0xD52C, 0xC50D,
        0x34E2, 0x24C3, 0x14A0, 0x0481, 0x7466, 0x6447, 0x5424, 0x4405,
        0xA7DB, 0xB7FA, 0x8799, 0x97B8, 0xE75F, 0xF77E, 0xC71D, 0xD73C,
        0x26D3, 0x36F2, 0x0691, 0x16B0, 0x6657, 0x7676, 0x4615, 0x5634,
        0xD94C, 0xC96D, 0xF90E, 0xE92F, 0x99C8, 0x89E9, 0xB98A, 0xA9AB,
        0x5844, 0x4865, 0x7806, 0x6827, 0x18C0, 0x08E1, 0x3882, 0x28A3,
        0xCB7D, 0xDB5C, 0xEB3F, 0xFB1E, 0x8BF9, 0x9BD8, 0xABBB, 0xBB9A,
        0x4A75, 0x5A54, 0x6A37, 0x7A16, 0x0AF1, 0x1AD0, 0x2AB3, 0x3A92,
        0xFD2E, 0xED0F, 0xDD6C, 0xCD4D, 0xBDAA, 0xAD8B, 0x9DE8, 0x8DC9,
        0x7C26, 0x6C07, 0x5C64, 0x4C45, 0x3CA2, 0x2C83, 0x1CE0, 0x0CC1,
        0xEF1F, 0xFF3E, 0xCF5D, 0xDF7C, 0xAF9B, 0xBFBA, 0x8FD9, 0x9FF8,
        0x6E17, 0x7E36, 0x4E55, 0x5E74, 0x2E93, 0x3EB2, 0x0ED1, 0x1EF0
    };

    // === VERY SIMILAR: Two createDeviceByProtocol methods ===
    // answerStorage — привязка «серийник → вкладка» для парсеров (DI-шов 2);
    // null допустим: каталог команд/типовые параметры работают без хранилища.
    public static SomeDevice createDeviceByProtocol(String protocolId, SerialPort comPort,
                                                     AnswerStorage answerStorage) {
        if (protocolId != null && protocolId.endsWith("-YAML")) {
            // YAML-плагин: свой SomeDevice поверх манифеста (plugins/*.yaml)
            return org.example.protocols.manifest.YamlProtocolRegistry
                    .createDevice(protocolId, comPort);
        }
        if (protocolId != null && protocolId.endsWith("-JAR")) {
            // jar-плагин: SomeDevice поверх DeviceCatalog из карточки
            return org.example.protocols.manifest.CatalogDevice.CatalogDevices
                    .create(protocolId, comPort);
        }
        SomeDevice device = BuiltInProtocolFactory.create(protocolId, comPort, answerStorage);
        return device == null ? new DEMO_PROTOCOL(comPort) : device;
    }

    /** Legacy-вызов без хранилища: привязка «серийник → вкладка» не пишется. */
    public static SomeDevice createDeviceByProtocol(String protocolId, SerialPort comPort) {
        return createDeviceByProtocol(protocolId, comPort, null);
    }

    public static SomeDevice createDeviceByProtocol(String protocolId,
                                                     AnswerStorage answerStorage) {
        if (protocolId == null || protocolId.isBlank()) {
            return new DEMO_PROTOCOL();
        }
        SomeDevice device = BuiltInProtocolFactory.create(protocolId, null, answerStorage);
        return device == null ? new DEMO_PROTOCOL() : device;
    }

    /** Legacy-вызов без порта и хранилища: каталог команд работает без привязки вкладок. */
    public static SomeDevice createDeviceByProtocol(String protocolId) {
        return createDeviceByProtocol(protocolId, (AnswerStorage) null);
    }

    // === BYTE COMPARISON ===
    public static boolean compare(byte[] reference, byte[] inCommand, int startPosition, boolean exactMatch) {
        if (reference == null || inCommand == null) {
            log.warn("Reference or inCommand is null");
            return false;
        }

        if (startPosition < 0 || startPosition >= inCommand.length || startPosition >= reference.length) {
            log.warn("Start position is out of range");
            return false;
        }

        if (exactMatch && reference.length != inCommand.length) {
            log.warn("Exact match required, but lengths do not match");
            return false;
        }

        if (reference.length > inCommand.length - startPosition) {
            log.warn("Reference is longer than available data in inCommand");
            return false;
        }

        for (int i = 0; i < reference.length; i++) {
            if (reference[i] != inCommand[startPosition + i]) {
                return false;
            }
        }

        return true;
    }

    // === VERY SIMILAR: CRC calculation methods ===
    public static int calculateCRC16_GPS(byte[] data) {
        int crc = N_HFFF;
        for (byte b : data) {
            int index = (crc >> N_8) ^ (b & N_HF);
            crc = (crc << N_8) ^ MyUtilities.CRC16_TABLE[index];
            crc &= N_HFFF;
        }

        return crc;
    }

    public static byte calculateCRCforF(byte[] responseArray) {
        byte crcVar = responseArray[1];
        if (responseArray.length < N_70) return 0;
        for (int i = 2; i < N_70; i++) {
            crcVar ^= responseArray[i];
        }
        return crcVar;
    }

    public static byte calculateCRCforFdocumentation(byte[] responseArray) {
        if (responseArray.length < N_70) return 0;

        byte crcVar = 0;

        for (int i = 1; i < N_70; i++) {
            if (responseArray[i] == N_H0e || responseArray[i] == N_H09 && i == N_69) {
                continue;
            }
            crcVar ^= responseArray[i];
        }

        return crcVar;
    }

    // === VERY SIMILAR: F structure check methods ===
    public static boolean checkStructureForF(byte[] responseArray) {
        int limit = N_72;
        if (responseArray.length <= limit) {
            System.out.println("Ошибка: Минимальная длина " + limit + " символов, получено: " + responseArray.length);
            return false;
        }

        if (responseArray[0] != N_14) {
            System.out.println("Ошибка: Ожидаемый маркер (14) отсутствует в начале посылки.");
            return false;
        }

        int[] tabIndices = {N_6, N_12, N_18, N_24, N_30, N_36, N_42, N_48, N_54, N_60, N_69};
        for (int index : tabIndices) {
            if (responseArray[index] != N_9) {
                System.out.println("Ошибка: Отсутствует ожидаемая табуляция (9) в позиции " + index);
                return false;
            }
        }

        byte calculatedCRC = calculateCRCforF(responseArray);
        byte calculatedCRCdocumentation = calculateCRCforFdocumentation(responseArray);
        boolean isOkCRC = calculatedCRC == responseArray[N_70];
        boolean isOkCRCdocumentation = calculatedCRCdocumentation == responseArray[N_70];

        if (!isOkCRC && !isOkCRCdocumentation) {
            System.out.println("Ошибка: CRC не совпадает. "
                    + "Рассчитанный CRC: " + calculatedCRC
                    + ", Рассчитанный CRC по документации: " + calculatedCRCdocumentation
                    + ", Принятый CRC: " + responseArray[N_70]);
            return false;
        }

        return true;
    }

    public static boolean checkStructureForArduinoBadVLTanswer(byte[] responseArray) {
        int limit = N_72;
        if (responseArray.length <= limit) {
            System.out.println("Ошибка: Минимальная длина " + limit + " символов, получено: " + responseArray.length);
            return false;
        }

        if (responseArray[0] != N_14) {
            System.out.println("Ошибка: Ожидаемый маркер (14) отсутствует в начале посылки.");
            return false;
        }

        int[] tabIndices = {N_6, N_12, N_18, N_24, N_30};
        for (int index : tabIndices) {
            if (responseArray[index] != N_9) {
                System.out.println("Ошибка: Отсутствует ожидаемая табуляция (9) в позиции " + index);
                return false;
            }
        }

        return true;
    }

    public static String changeToNeedSeparator(double value) {
        String str = Double.toString(value);
        return str.replaceAll("[.,]", MyUtilities.dotOrPoint);
    }

    public static String removeComWord(String arg) {
        if (arg == null || arg.length() < 1) {
            return "null";
        }
        if (arg.indexOf("(CO") > 0) {
            return arg.substring(0, arg.indexOf("(CO"));
        }
        else {
            return arg;
        }

    }

    // === DATE UTILITIES ===
    public static Date convertToLocalDateViaMilisecond(LocalDateTime dateToConvert) {
        return java.util.Date
                .from(dateToConvert.atZone(ZoneId.systemDefault())
                        .toInstant());
    }

    // === VERY SIMILAR: Number validation methods ===
    public static boolean containAsciiDot(byte[] stringArray) {
        for (byte b : stringArray) {
            if (b == '.') {
                return true;
            }
        }
        return false;
    }
    public static boolean isCorrectNumberWithDot(byte[] stringArray) {
        boolean isOk = containAsciiDot(stringArray);

        if (isOk) {
            for (byte b : stringArray) {
                if (b == 0) {
                    log.warn("Error in isCorrectNumberWithDot. Found 0x00");
                    isOk = false;
                }
            }
        }
        else {
            log.warn("Error in isCorrectNumberWithDot. Dot not found.");
        }
        return isOk;
    }

    public static boolean isCorrectNumberF(byte[] stringArray) {
        boolean isOk = true;
        if (stringArray.length < 2) {
            isOk = false;
            log.warn("In isCorrectNumberF received too short array");
        }
        if (isOk) {
            for (byte b : stringArray) {
                if (b < N_47 || b > N_57) {
                    //log.warn("Error in isCorrectNumberF. b < 47 || b > 57");
                    isOk = false;
                    break;
                }
            }
        }
        return isOk;
    }

    public static boolean isCorrectNumberFExceptMinus(byte[] stringArray) {
        for (int i = 0; i < stringArray.length; i++) {
            if (i == 0) {
                if (!(stringArray[i] >= '0' &&
                        stringArray[i] <= '9') &&
                        stringArray[i] != '-') {
                    System.out.println("Error in isCorrectNumberFExceptMinus. b < 47 || b > 57");
                    return false;
                }
            }
            else {
                if (!(stringArray[i] >= '0' &&
                        stringArray[i] <= '9')) {
                    System.out.println("Error in isCorrectNumberFExceptMinus. b < 47 || b > 57");
                    return false;
                }
            }
        }
        return true;
    }

    // === VERY SIMILAR: ASCII digit parsing ===
    public static long parseAsciiDigits(byte[] response, int start, int length) {
        if (response == null || start + length > response.length) {
            log.warn("parseAsciiDigits: invalid range");
            return 0;
        }
        byte[] sub = Arrays.copyOfRange(response, start, start + length);
        boolean negative = false;
        long value = 0;

        for (int i = 0; i < sub.length; i++) {
            byte b = sub[i];
            if (b == '-' && i == 0) {
                negative = true;
                continue;
            }
            if (b >= '0' && b <= '9') {
                value = value * N_10 + (b - '0');
            }
            else {
                log.warn("parseAsciiDigits: non-digit at pos " + (start + i));
                return 0;
            }
        }
        return negative ? -value : value;
    }

    public static double parseAsciiField(byte[] response, int start, int length, double divisor) {
        long raw = parseAsciiDigits(response, start, length);
        return raw / divisor;
    }

    public static Double parseAsciiFieldChecked(byte[] response, int start, int length, double divisor) {
        if (response == null || start + length > response.length) {
            return null;
        }
        boolean negative = false;
        long value = 0;
        for (int i = start; i < start + length; i++) {
            byte b = response[i];
            if (b == '-' && i == start) {
                negative = true;
                continue;
            }
            if (b >= '0' && b <= '9') {
                value = value * N_10 + (b - '0');
            }
            else {
                return null;
            }
        }
        return (negative ? -value : value) / divisor;
    }

    // === VERY SIMILAR: Byte / String / Hex conversion helpers ===
    public static String bytesToHexString(byte[] bytes) {
        if (bytes == null) return  null;
        StringBuilder sb = new StringBuilder();
        for (byte b : bytes) {
            sb.append(String.format("%02X ", b & N_HF));

        }
        return sb.toString().trim();
    }

    public static byte[] hexStringToBytes(String hexString) {
        hexString = hexString.trim();
        if (hexString.isEmpty()) {
            return new byte[0];
        }
        String[] hexValues = hexString.split(" ");
        byte[] result = new byte[hexValues.length];
        for (int i = 0; i < hexValues.length; i++) {
            result[i] = (byte) Integer.parseInt(hexValues[i], N_16);
        }
        return result;
    }

    public static byte[] strToByte(String str, char endian) {
        return org.example.core.utilites.AsciiBytes.strToByte(str, endian);
    }

    // === MISC ===
    public static String getCubicUnits(int num) {
        String unitStr;
        switch (num) {
            case 0:
                unitStr = "ppm";
                break;
            case 1:
                unitStr = "probably lel";
                break;
            case 2:
                unitStr = "vol%";
                break;
            default:
                unitStr = "unknown(" + num + ")";
                break;
        }
        return unitStr;
    }

    public static Double getAnyNumber(String str) {
        if (str == null || str.isEmpty()) {
            return -1.0;
        }

        boolean pointFound = false;
        StringBuilder numberBuilder = new StringBuilder();

        for (char c : str.toCharArray()) {
            if (Character.isDigit(c)) {
                numberBuilder.append(c);
            }
            else if (c == '.' && !pointFound) {
                pointFound = true;
                numberBuilder.append(c);
            }
            else if (pointFound) {
                // После первой точки любой нецифровой символ (включая вторую точку) — конец числа
                break;
            }
            // нецифровые символы до первой точки просто игнорируются (как и раньше)
        }

        if (numberBuilder.length() == 0) {
            return -1.0;
        }

        String result = numberBuilder.toString();
        if (result.endsWith(".")) {
            result = result.substring(0, result.length() - 1);
        }

        if (result.isEmpty()) {
            return -1.0;
        }

        return Double.parseDouble(result);
    }
}
