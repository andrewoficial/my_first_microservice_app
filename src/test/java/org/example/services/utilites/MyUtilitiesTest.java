package org.example.services.utilites;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.entry;
import static org.assertj.core.api.Assertions.within;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Date;

import com.fazecast.jSerialComm.SerialPort;
import org.example.protocols.BuiltInProtocolFactory;
import org.example.protocols.ProtocolEntry;
import org.example.protocols.demo.DEMO_PROTOCOL;
import org.example.protocols.device.SomeDevice;
import org.example.services.utilites.MyUtilities;
import org.example.services.pooling.answers.AnswerStorage;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.nio.file.Files;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

@DisplayName("MyUtilities tests")
class MyUtilitiesTest {
    private static final double D_0_001 = 0.001;
    private static final double D_100_0 = 100.0;
    private static final double D_12_0 = 12.0;
    private static final double D_12_3 = 12.3;
    private static final double D_12_34 = 12.34;
    private static final double D_3_14 = 3.14;
    private static final int N_H1 = 0x1F;
    private static final int N_HFFF = 0xFFFF;
    private static final int N_10 = 10;
    private static final int N_12 = 12;
    private static final int N_123 = 123;
    private static final int N_14 = 14;
    private static final int N_18 = 18;
    private static final int N_2023 = 2023;
    private static final int N_24 = 24;
    private static final int N_3 = 3;
    private static final int N_30 = 30;
    private static final int N_36 = 36;
    private static final int N_4 = 4;
    private static final int N_42 = 42;
    private static final int N_48 = 48;
    private static final int N_5 = 5;
    private static final int N_54 = 54;
    private static final int N_6 = 6;
    private static final int N_60 = 60;
    private static final int N_69 = 69;
    private static final int N_70 = 70;
    private static final int N_73 = 73;
    private static final int N_9 = 9;
    private static final int N_H03 = 0x03;
    private static final int N_H05 = 0x05;
    private static final int N_H09 = 0x09;
    private static final int N_H0e = 0x0E;
    private static final int N_H31 = 0x31;
    private static final int N_H32 = 0x32;
    private static final int N_H33 = 0x33;
    private static final int N_H34 = 0x34;
    private static final int N_H5349 = 0x5349;
    private static final int N_HAB = 0xAB;
    private static final int N_neg42 = -42;

    // ---- createDeviceByProtocol (with SerialPort) ----
    @Nested
    @DisplayName("createDeviceByProtocol with SerialPort")
    class CreateDeviceWithPort {

        @Test
        @DisplayName("Should return correct device for each known protocol")
        void shouldReturnCorrectDeviceForEachProtocol() {
            for (ProtocolEntry entry : BuiltInProtocolFactory.entries()) {
                if (entry.id().endsWith("-YAML") || entry.id().endsWith("-JAR")) {
                    continue; // внешние протоколы покрыты отдельными тестами
                }
                SomeDevice device = MyUtilities.createDeviceByProtocol(entry.id(), (SerialPort) null);
                assertThat(device).isNotNull();

                String className = device.getClass().getSimpleName().toUpperCase();
                String protocolWithoutSens = entry.id().replace("Sens_", "");
                //ToDo ужесточать
                String protocolWithoutSensUpper = entry.id().replace("Sens_", "").toUpperCase();
                String protocolNoUnderscores = protocolWithoutSens.replace("_", "");
                String protocolNoUnderscoresUpper = protocolWithoutSens.replace("_", "").toUpperCase();
                // суффикс происхождения (-Native/-JAR/-YAML) не входит в имя класса
                String baseId = protocolNoUnderscores.split("-")[0];

                assertThat(className)
                        .satisfiesAnyOf(
                                c -> assertThat(c).contains(protocolNoUnderscores),
                                c -> assertThat(c).contains(protocolWithoutSensUpper),
                                c -> assertThat(c).contains(protocolWithoutSens),
                                c -> assertThat(c).contains(protocolNoUnderscoresUpper),
                                c -> assertThat(c).contains(baseId)
                    );
            }
        }

        @Test
        @DisplayName("Should return DEMO_PROTOCOL for null protocol")
        void shouldReturnDemoForNullProtocol() {
            assertThat(MyUtilities.createDeviceByProtocol(null, (SerialPort) null))
                    .isInstanceOf(DEMO_PROTOCOL.class);
        }

        @Test
        @DisplayName("Should handle all enum constants without exception")
        void shouldNotThrowForAllEnumConstants() {
            assertThatCode(() -> {
                for (ProtocolEntry entry : BuiltInProtocolFactory.entries()) {
                    if (entry.id().endsWith("-YAML") || entry.id().endsWith("-JAR")) {
                        continue; // внешние протоколы покрыты отдельными тестами
                    }
                    MyUtilities.createDeviceByProtocol(entry.id(), (SerialPort) null);
                }
            }).doesNotThrowAnyException();
        }
    }

    // ---- createDeviceByProtocol (without SerialPort) ----
    @Nested
    @DisplayName("createDeviceByProtocol without port")
    class CreateDeviceWithoutPort {

        @Test
        @DisplayName("Should return correct device for each protocol")
        void shouldReturnCorrectDevice() {
            for (ProtocolEntry entry : BuiltInProtocolFactory.entries()) {
                if (entry.id().endsWith("-YAML") || entry.id().endsWith("-JAR")) {
                    continue; // внешние протоколы покрыты отдельными тестами
                }
                SomeDevice device = MyUtilities.createDeviceByProtocol(entry.id());
                assertThat(device).isNotNull();
            }
        }

        @Test
        @DisplayName("Should return DEMO_PROTOCOL for null")
        void shouldReturnDemoForNull() {
            assertThat(MyUtilities.createDeviceByProtocol(null))
                    .isInstanceOf(DEMO_PROTOCOL.class);
        }
    }

    // ---- compare ----
    @Nested
    @DisplayName("compare")
    class Compare {

        private final byte[] reference = {0x01, 0x02, 0x03};
        private final byte[] same = {0x01, 0x02, 0x03, 0x04};

        @Test
        @DisplayName("Should return true when arrays match from start position")
        void exactMatchFromStart() {
            assertThat(MyUtilities.compare(reference, reference, 0, true)).isTrue();
        }

        @Test
        @DisplayName("Should return false if reference is null")
        void nullReference() {
            assertThat(MyUtilities.compare(null, same, 0, false)).isFalse();
        }

        @Test
        @DisplayName("Should return false if inCommand is null")
        void nullInCommand() {
            assertThat(MyUtilities.compare(reference, null, 0, false)).isFalse();
        }

        @Test
        @DisplayName("Should return false if startPosition out of range")
        void startPositionOutOfRange() {
            assertThat(MyUtilities.compare(reference, same, N_10, false)).isFalse();
        }

        @Test
        @DisplayName("Should return false if exactMatch but lengths differ")
        void exactMatchLengthMismatch() {
            assertThat(MyUtilities.compare(reference, same, 0, true)).isFalse();
        }

        @Test
        @DisplayName("Should return true for partial match when not exact")
        void partialMatch() {
            assertThat(MyUtilities.compare(reference, same, 0, false)).isTrue();
        }

        @Test
        @DisplayName("Should return false if reference longer than remaining data")
        void referenceTooLong() {
            assertThat(MyUtilities.compare(new byte[] {1,2,N_3,N_4}, new byte[] {1,2}, 0, false)).isFalse();
        }

        @Test
        @DisplayName("Should handle startPosition in the middle")
        void startPositionMiddle() {
            byte[] data = {0x00, 0x01, 0x02, N_H03};
            assertThat(MyUtilities.compare(reference, data, 1, false)).isTrue();
        }
    }

    // ---- CRC calculations ----
    @Nested
    @DisplayName("CRC calculations")
    class CrcCalculations {

        @Test
        @DisplayName("calculateCRC16_GPS with known vector")
        void crc16GpsKnownVector() {
            byte[] data = {N_H31, N_H32, N_H33, N_H34}; // "1234"
            int crc = MyUtilities.calculateCRC16_GPS(data);
            // Корректное значение CRC16/CCITT-FALSE для "1234"
            assertThat(crc).isEqualTo(N_H5349);
        }

        @Test
        @DisplayName("calculateCRC16_GPS empty array returns 0xFFFF?")
        void crc16GpsEmpty() {
            int crc = MyUtilities.calculateCRC16_GPS(new byte[0]);
            // Ожидаем начальное значение 0xFFFF, обработанное циклом 0 раз
            assertThat(crc).isEqualTo(N_HFFF);
        }

        @Test
        @DisplayName("calculateCRCforF with length >= 70")
        void crcForFNormal() {
            byte[] arr = new byte[N_70];
            arr[1] = 0x01; // начальное crcVar
            for (int i = 2; i < N_70; i++) arr[i] = (byte) i;
            byte crc = MyUtilities.calculateCRCforF(arr);
            // Ручной расчёт XOR: 0x01 ^ все байты 2..69
            byte expected = 0x01;
            for (int i = 2; i < N_70; i++) expected ^= (byte) i;
            assertThat(crc).isEqualTo(expected);
        }

        @Test
        @DisplayName("calculateCRCforF with length < 70 returns 0")
        void crcForFShortArray() {
            byte[] arr = new byte[N_10];
            arr[1] = N_H05;
            assertThat(MyUtilities.calculateCRCforF(arr)).isEqualTo((byte)0);
        }

        @Test
        @DisplayName("calculateCRCforFdocumentation normal")
        void crcForFDocNormal() {
            byte[] arr = new byte[N_70];
            // зададим случайные значения, но исключим 0x0E и 0x09 на последней позиции
            for (int i = 1; i < N_70; i++) arr[i] = (byte) (i + 1);
            arr[N_69] = N_H09; // этот должен быть пропущен
            byte crc = MyUtilities.calculateCRCforFdocumentation(arr);
            // Вычисляем ожидаемый XOR: байты 1..68 (исключая 0x0E), а 69 пропускаем
            byte expected = 0;
            for (int i = 1; i < N_70; i++) {
                if (arr[i] == N_H0e || (arr[i] == N_H09 && i == N_69)) continue;
                expected ^= arr[i];
            }
            assertThat(crc).isEqualTo(expected);
        }

        @Test
        @DisplayName("calculateCRCforFdocumentation short array")
        void crcForFDocShort() {
            assertThat(MyUtilities.calculateCRCforFdocumentation(new byte[N_10])).isEqualTo((byte)0);
        }
    }

    // ---- Structure checks ----
    @Nested
    @DisplayName("Structure checks (F-protocol)")
    class StructureChecks {

        @Test
        @DisplayName("checkStructureForF valid array passes")
        void validFStructure() {
            byte[] arr = new byte[N_73];
            arr[0] = N_14; // маркер
            int[] tabs = {N_6,N_12,N_18,N_24,N_30,N_36,N_42,N_48,N_54,N_60,N_69};
            for (int pos : tabs) arr[pos] = N_9;
            // CRC сделаем совпадающим с расчётным
            arr[N_70] = MyUtilities.calculateCRCforF(arr);
            assertThat(MyUtilities.checkStructureForF(arr)).isTrue();
        }

        @Test
        @DisplayName("checkStructureForF too short array")
        void tooShortFStructure() {
            byte[] arr = new byte[N_70]; // length <= 72
            assertThat(MyUtilities.checkStructureForF(arr)).isFalse();
        }

        @Test
        @DisplayName("checkStructureForF missing marker")
        void missingMarker() {
            byte[] arr = new byte[N_73];
            arr[0] = 0; // не 14
            assertThat(MyUtilities.checkStructureForF(arr)).isFalse();
        }

        @Test
        @DisplayName("checkStructureForF missing tab")
        void missingTab() {
            byte[] arr = new byte[N_73];
            arr[0] = N_14;
            // все табы кроме одного
            int[] tabs = {N_6,N_12,N_18,N_24,N_30,N_36,N_42,N_48,N_54,N_60,N_69};
            for (int pos : tabs) arr[pos] = N_9;
            arr[N_12] = 0; // ломаем табуляцию
            assertThat(MyUtilities.checkStructureForF(arr)).isFalse();
        }

        @Test
        @DisplayName("checkStructureForF invalid CRC")
        void invalidCrc() {
            byte[] arr = new byte[N_73];
            arr[0] = N_14;
            int[] tabs = {N_6,N_12,N_18,N_24,N_30,N_36,N_42,N_48,N_54,N_60,N_69};
            for (int pos : tabs) arr[pos] = N_9;
            arr[N_70] = N_5; // неверный CRC
            assertThat(MyUtilities.checkStructureForF(arr)).isFalse();
        }

        @Test
        @DisplayName("checkStructureForArduinoBadVLTanswer valid")
        void validArduinoBadVlt() {
            byte[] arr = new byte[N_73];
            arr[0] = N_14;
            int[] tabs = {N_6,N_12,N_18,N_24,N_30};
            for (int pos : tabs) arr[pos] = N_9;
            assertThat(MyUtilities.checkStructureForArduinoBadVLTanswer(arr)).isTrue();
        }

        @Test
        @DisplayName("checkStructureForArduinoBadVLTanswer missing marker")
        void arduinoMissingMarker() {
            byte[] arr = new byte[N_73];
            arr[0] = 0;
            assertThat(MyUtilities.checkStructureForArduinoBadVLTanswer(arr)).isFalse();
        }

        @Test
        @DisplayName("checkStructureForArduinoBadVLTanswer: короткая посылка")
        void arduinoTooShort() {
            byte[] arr = new byte[72]; // ровно limit — не проходит
            assertThat(MyUtilities.checkStructureForArduinoBadVLTanswer(arr)).isFalse();
        }

        @Test
        @DisplayName("checkStructureForArduinoBadVLTanswer: нет табуляции в позиции")
        void arduinoMissingTab() {
            for (int tab : new int[]{N_6, N_12, N_18, N_24, N_30}) {
                byte[] arr = new byte[N_73];
                arr[0] = N_14;
                int[] tabs = {N_6, N_12, N_18, N_24, N_30};
                for (int pos : tabs) {
                    if (pos != tab) {
                        arr[pos] = N_9;
                    }
                }
                assertThat(MyUtilities.checkStructureForArduinoBadVLTanswer(arr))
                        .as("позиция %d", tab).isFalse();
            }
        }
    }

    // ---- parseAsciiFieldChecked ----

    @Test
    @DisplayName("parseAsciiFieldChecked: null и выход за границы дают null")
    void parseAsciiFieldCheckedGuards() {
        assertThat(MyUtilities.parseAsciiFieldChecked(null, 0, 4, 1.0)).isNull();
        byte[] arr = new byte[6];
        assertThat(MyUtilities.parseAsciiFieldChecked(arr, 3, 4, 1.0)).isNull();
        for (int i = 0; i < arr.length; i++) {
            arr[i] = '0'; // ASCII-цифры
        }
        assertThat(MyUtilities.parseAsciiFieldChecked(arr, 0, 6, 10.0)).isEqualTo(0.0);
        // минус в первой позиции
        for (int i = 0; i < arr.length; i++) {
            arr[i] = '0';
        }
        arr[0] = '-';
        assertThat(MyUtilities.parseAsciiFieldChecked(arr, 0, 6, 1.0)).isEqualTo(0.0);
        // нецифровой байт вне первой позиции → null
        arr[0] = '1';
        arr[3] = 5;
        assertThat(MyUtilities.parseAsciiFieldChecked(arr, 0, 6, 1.0)).isNull();
        // не-ASCII во второй позиции → null
        arr[3] = '5';
        assertThat(MyUtilities.parseAsciiFieldChecked(arr, 0, 2, 1.0)).isEqualTo(10.0);
        // минус не в первой позиции — нецифровой байт
        arr[0] = '5';
        arr[1] = '-';
        assertThat(MyUtilities.parseAsciiFieldChecked(arr, 0, 2, 1.0)).isNull();
        // минус в первой позиции + цифры → отрицательное
        byte[] signed = {'-', '0', '5'};
        assertThat(MyUtilities.parseAsciiFieldChecked(signed, 0, 3, 1.0)).isEqualTo(-5.0);
    }

    // ---- compare ----

    @Test
    @DisplayName("compare: несовпадение байта, точная и неточная длина")
    void compareBranches() {
        byte[] reference = {'A', 'B', 'C'};
        byte[] command = {'X', 'A', 'B', 'C', 'Y'};
        // байт не совпал
        assertThat(MyUtilities.compare(new byte[]{'A', 'Z'}, command, 1, false)).isFalse();
        // совпадение в середине без exactMatch
        assertThat(MyUtilities.compare(reference, command, 1, false)).isTrue();
        // длина reference больше доступного хвоста
        assertThat(MyUtilities.compare(reference, command, 3, false)).isFalse();
        assertThat(MyUtilities.compare(reference, command, -1, false)).isFalse();
        // точный матч длины
        assertThat(MyUtilities.compare(reference, command, 1, true)).isFalse();
    }

    @Test
    @DisplayName("getAnyNumber: строки, из которых нельзя собрать число")
    void getAnyNumberUnparseable() {
        assertThat(MyUtilities.getAnyNumber("..")).isEqualTo(-1.0);
        assertThat(MyUtilities.getAnyNumber("abc")).isEqualTo(-1.0);
    }

    // ---- createDeviceByProtocol / compare / removeComWord / числа ----

    @Test
    @DisplayName("createDeviceByProtocol: null/пустой/неизвестный id → демо-прибор")
    void createDeviceByProtocolFallbacks() {
        assertNotNull(MyUtilities.createDeviceByProtocol((String) null));
        assertNotNull(MyUtilities.createDeviceByProtocol(""));
        assertNotNull(MyUtilities.createDeviceByProtocol("NO_SUCH_PROTOCOL_XYZ"));
    }

    @Test
    @DisplayName("createDeviceByProtocol: -JAR протокол из внешних каталогов")
    void createDeviceByProtocolJar() {
        org.example.protocols.manifest.CatalogDevice.CatalogDevices.reset();
        org.example.protocols.manifest.CatalogDevice.CatalogDevices.register(
                "TEST-JAR",
                port -> new org.example.protocols.manifest.CatalogDevice(
                        port,
                        org.example.protocols.BuiltInCatalogFactory.catalog("FVD1-Native"),
                        org.example.transport.serial.StringEndianList.CR_LF));

        var device = MyUtilities.createDeviceByProtocol(
                "TEST-JAR", (SerialPort) null, (org.example.services.pooling.answers.AnswerStorage) null);
        assertNotNull(device);
        assertTrue(device.isASCII());
    }

    @Test
    @DisplayName("createDeviceByProtocol: -YAML протокол из реестра")
    void createDeviceByProtocolYaml() throws Exception {
        var tempDir = java.nio.file.Files.createTempDirectory("yaml-test");
        java.nio.file.Files.writeString(tempDir.resolve("test-plugin.yaml"),
                """
                plugin:
                  id: TESTDEV
                  title: тест
                transport:
                  type: serial
                  baud: 9600
                commands:
                  - id: getValue
                    title: Значение
                    send: "@RDV"
                    answer: '@RAV (\\d+)'
                """, StandardCharsets.UTF_8);
                org.example.protocols.manifest.YamlProtocolRegistry.scan(tempDir);

        var device = MyUtilities.createDeviceByProtocol("TESTDEV-YAML", (SerialPort) null, (AnswerStorage) null);
        assertNotNull(device);
        assertTrue(device.isASCII());
        assertArrayEquals(new byte[]{13, 10}, device.getStrEndian());
    }

    @Test
    @DisplayName("compare: null-массивы и выходы за границы")
    void compareNullAndRanges() {
        byte[] reference = {'A', 'B', 'C'};
        byte[] command = {'A', 'B', 'C'};
        assertThat(MyUtilities.compare(null, command, 0, false)).isFalse();
        assertThat(MyUtilities.compare(reference, null, 0, false)).isFalse();
        assertThat(MyUtilities.compare(reference, command, 3, false)).isFalse();
        assertThat(MyUtilities.compare(new byte[]{'A', 'B', 'C', 'D'}, command, 0, true)).isFalse();
    }

    @Test
    @DisplayName("checkStructureForF: короткая посылка и пропущенная табуляция")
    void checkStructureForFGuards() {
        assertThat(MyUtilities.checkStructureForF(new byte[72])).isFalse();
        byte[] arr = new byte[73];
        arr[0] = 14;
        assertThat(MyUtilities.checkStructureForF(arr)).isFalse();
    }

        @Test
        @DisplayName("checkStructureForF: CRC по модели и по документации совпадает")
        void checkStructureForFCrcMatches() throws Exception {
            byte[] arr = new byte[73];
            arr[0] = 14;
            for (int pos : new int[]{6, 12, 18, 24, 30, 36, 42, 48, 54, 60, 69}) {
                arr[pos] = 9;
            }
            var calcModel = MyUtilities.class.getDeclaredMethod("calculateCRCforF", byte[].class);
            calcModel.setAccessible(true);
            var calcDoc = MyUtilities.class.getDeclaredMethod("calculateCRCforFdocumentation", byte[].class);
            calcDoc.setAccessible(true);
            arr[70] = (byte) calcModel.invoke(null, arr);
            assertThat(MyUtilities.checkStructureForF(arr)).isTrue();
            // исход, где совпадает только документационный CRC
            byte[] arr2 = new byte[73];
            arr2[0] = 14;
            for (int pos : new int[]{6, 12, 18, 24, 30, 36, 42, 48, 54, 60, 69}) {
                arr2[pos] = 9;
            }
            arr2[70] = (byte) calcDoc.invoke(null, arr2);
            assertThat(MyUtilities.checkStructureForF(arr2)).isTrue();
        }

        @Test
        @DisplayName("checkStructureForF: неверный CRC")
        void checkStructureForFCrcMismatch() throws Exception {
            byte[] arr = new byte[73];
            arr[0] = 14;
            for (int pos : new int[]{6, 12, 18, 24, 30, 36, 42, 48, 54, 60, 69}) {
                arr[pos] = 9;
            }
            var calc = MyUtilities.class.getDeclaredMethod("calculateCRCforF", byte[].class);
            calc.setAccessible(true);
            byte crc = (byte) calc.invoke(null, arr);
            arr[70] = (byte) (crc + 1); // гарантированный промах
            assertThat(MyUtilities.checkStructureForF(arr)).isFalse();
        }

    @Test
    @DisplayName("removeComWord: null/пустая/с (CO)/без (CO)")
    void removeComWordCases() {
        assertEquals("null", MyUtilities.removeComWord(null));
        assertEquals("null", MyUtilities.removeComWord(""));
        assertTrue(MyUtilities.removeComWord("12.3 (CO meter)").startsWith("12.3 "));
        assertEquals("12.3", MyUtilities.removeComWord("12.3"));
    }

    @Test
    @DisplayName("isCorrectNumberF: короткий массив и недопустимый байт")
    void isCorrectNumberFGuards() {
        assertThat(MyUtilities.isCorrectNumberF(new byte[]{'1'})).isFalse();
        assertThat(MyUtilities.isCorrectNumberF(new byte[]{'1', 'X'})).isFalse();
        assertThat(MyUtilities.isCorrectNumberF(new byte[]{'1', '2'})).isTrue();
    }

    @Test
    @DisplayName("isCorrectNumberFExceptMinus: минус не в первой позиции")
    void isCorrectNumberFExceptMinusMidMinus() {
        assertThat(MyUtilities.isCorrectNumberFExceptMinus(new byte[]{'1', '-'})).isFalse();
    }

    @Test
    @DisplayName("parseAsciiDigits: null/выход за границы/минус/нецифровой")
    void parseAsciiDigitsGuards() {
        assertEquals(0, MyUtilities.parseAsciiDigits(null, 0, 2));
        assertEquals(0, MyUtilities.parseAsciiDigits(new byte[3], 2, 4));
        byte[] arr = {'-', '1', '2'};
        assertEquals(-12, MyUtilities.parseAsciiDigits(arr, 0, 3));
        byte[] bad = {'1', '-', '2'};
        assertEquals(0, MyUtilities.parseAsciiDigits(bad, 0, 3));
        byte[] badAscii = {'1', 'A', '2'};
        assertEquals(0, MyUtilities.parseAsciiDigits(badAscii, 0, 3));
        byte[] minusStart = {'-', '5'};
        assertEquals(-5, MyUtilities.parseAsciiDigits(minusStart, 0, 2));
        byte[] digits = {'4', '2'};
        assertEquals(42, MyUtilities.parseAsciiDigits(digits, 0, 2));
        byte[] loneMinus = {'-'};
        assertEquals(0, MyUtilities.parseAsciiDigits(loneMinus, 0, 1));
    }

    @Test
    @DisplayName("getAnyNumber: точка внутри числа, мусор после")
    void getAnyNumberMoreBranches() {
        assertEquals(1.2, MyUtilities.getAnyNumber("1.2.3"));
        assertEquals(12.3, MyUtilities.getAnyNumber("12.3x45"));
        assertEquals(-1.0, MyUtilities.getAnyNumber("."));
        assertEquals(-1.0, MyUtilities.getAnyNumber("-"));
        assertEquals(-1.0, MyUtilities.getAnyNumber("."));
        assertEquals(-1.0, MyUtilities.getAnyNumber(".."));
        assertEquals(-1.0, MyUtilities.getAnyNumber((String) null));
        assertThat(MyUtilities.isCorrectNumberF(new byte[]{'1', 5})).isFalse(); // байт < 47
        assertThat(MyUtilities.isCorrectNumberFExceptMinus(new byte[]{5, '1'})).isFalse();
        assertThat(MyUtilities.isCorrectNumberFExceptMinus(new byte[]{'-'})).isTrue();
        assertThat(MyUtilities.isCorrectNumberFExceptMinus(new byte[]{})).isTrue();
        assertThat(MyUtilities.isCorrectNumberFExceptMinus(new byte[]{'+', '1'})).isFalse();
        assertEquals(1.0, MyUtilities.getAnyNumber("a1b"));
    }

    // ---- parseHex (общий для эмуляторов BeLead/Testa) ----

    @Test
    @DisplayName("parseHex: пары, регистр, разделители")
    void parseHexBasics() {
        assertArrayEquals(new byte[]{(byte) 0xA5, 0x13}, MyUtilities.parseHex("A513"));
        assertArrayEquals(new byte[]{0x3C, (byte) 0xAB}, MyUtilities.parseHex("3cab"));
        byte[] expected = {0x10, 0x1F, 0x02};
        assertArrayEquals(expected, MyUtilities.parseHex("10 1F 02"));
        assertArrayEquals(expected, MyUtilities.parseHex("10,1F;02_"));
        assertEquals(0, MyUtilities.parseHex(null).length);
        assertEquals(0, MyUtilities.parseHex("  ").length);
    }

    @Test
    @DisplayName("parseHex: ошибки — нечётная длина и не-hex")
    void parseHexErrors2() {
        assertThrows(IllegalArgumentException.class, () -> MyUtilities.parseHex("A5131"));
        assertThrows(IllegalArgumentException.class, () -> MyUtilities.parseHex("ZZ"));
    }

    @Test
    @DisplayName("утилитный класс не создаётся напрямую")
    void isCorrectNumberFExceptMinusBadFirstChar() {
        assertThat(MyUtilities.isCorrectNumberFExceptMinus(new byte[]{'X', '1'})).isFalse();
        assertThat(MyUtilities.isCorrectNumberFExceptMinus(new byte[]{'-', '1'})).isTrue();
        assertThat(MyUtilities.isCorrectNumberFExceptMinus(new byte[]{'5', '5'})).isTrue();
    }

    @Test
    @DisplayName("утилитный класс не создаётся напрямую")
    void constructorIsPrivate() throws Exception {
        var ctor = MyUtilities.class.getDeclaredConstructor();
        assertTrue(java.lang.reflect.Modifier.isPrivate(ctor.getModifiers()));
        ctor.setAccessible(true);
        assertNotNull(ctor.newInstance());
    }

    // ---- Number validation ----
    @Nested
    @DisplayName("Number validation")
    class NumberValidation {

        @Test
        @DisplayName("containAsciiDot returns true for dot present")
        void containDotTrue() {
            assertThat(MyUtilities.containAsciiDot(new byte[] {'1', '.', '2'})).isTrue();
        }

        @Test
        @DisplayName("containAsciiDot returns false if no dot")
        void containDotFalse() {
            assertThat(MyUtilities.containAsciiDot(new byte[] {'1', '2'})).isFalse();
        }

        @Test
        @DisplayName("containAsciiDot empty array returns false")
        void containDotEmpty() {
            assertThat(MyUtilities.containAsciiDot(new byte[0])).isFalse();
        }

        @Test
        @DisplayName("isCorrectNumberWithDot valid")
        void validWithDot() {
            assertThat(MyUtilities.isCorrectNumberWithDot(new byte[] {'1', '.', '2'})).isTrue();
        }

        @Test
        @DisplayName("isCorrectNumberWithDot fails if contains 0x00")
        void containsNullByte() {
            assertThat(MyUtilities.isCorrectNumberWithDot(new byte[] {'1', '.', 0x00})).isFalse();
        }

        @Test
        @DisplayName("isCorrectNumberWithDot fails if no dot")
        void noDot() {
            assertThat(MyUtilities.isCorrectNumberWithDot(new byte[] {'1', '2'})).isFalse();
        }

        @Test
        @DisplayName("isCorrectNumberF valid digits")
        void validF() {
            assertThat(MyUtilities.isCorrectNumberF(new byte[] {'0', '9'})).isTrue();
        }

        @Test
        @DisplayName("isCorrectNumberF too short")
        void tooShortF() {
            assertThat(MyUtilities.isCorrectNumberF(new byte[] {'1'})).isFalse();
        }

        @Test
        @DisplayName("isCorrectNumberF non-digit fails")
        void nonDigitF() {
            assertThat(MyUtilities.isCorrectNumberF(new byte[] {'1', 'A'})).isFalse();
        }

        @Test
        @DisplayName("isCorrectNumberFExceptMinus allows minus at start")
        void exceptMinusValid() {
            assertThat(MyUtilities.isCorrectNumberFExceptMinus(new byte[] {'-', '1', '2'})).isTrue();
        }

        @Test
        @DisplayName("isCorrectNumberFExceptMinus disallows minus elsewhere")
        void exceptMinusInvalidPosition() {
            assertThat(MyUtilities.isCorrectNumberFExceptMinus(new byte[] {'1', '-', '2'})).isFalse();
        }

        @Test
        @DisplayName("isCorrectNumberFExceptMinus empty array considered ok? (цикл не выполнится)")
        void exceptMinusEmpty() {
            // Пустой массив: цикл не выполнится, isOk останется true
            assertThat(MyUtilities.isCorrectNumberFExceptMinus(new byte[0])).isTrue();
        }
    }

    // ---- ASCII digit parsing ----
    @Nested
    @DisplayName("ASCII digit parsing")
    class AsciiParsing {

        @Test
        @DisplayName("parseAsciiDigits positive number")
        void parsePositive() {
            byte[] data = {'1', '2', '3'};
            long val = MyUtilities.parseAsciiDigits(data, 0, N_3);
            assertThat(val).isEqualTo(N_123);
        }

        @Test
        @DisplayName("parseAsciiDigits negative number")
        void parseNegative() {
            byte[] data = {'-', '4', '2'};
            long val = MyUtilities.parseAsciiDigits(data, 0, N_3);
            assertThat(val).isEqualTo(N_neg42);
        }

        @Test
        @DisplayName("parseAsciiDigits invalid range returns 0")
        void invalidRange() {
            byte[] data = {'1', '2'};
            long val = MyUtilities.parseAsciiDigits(data, 0, N_10);
            assertThat(val).isEqualTo(0);
        }

        @Test
        @DisplayName("parseAsciiDigits non-digit returns 0")
        void nonDigit() {
            byte[] data = {'1', 'A'};
            long val = MyUtilities.parseAsciiDigits(data, 0, 2);
            assertThat(val).isEqualTo(0);
        }

        @Test
        @DisplayName("parseAsciiField divides correctly")
        void parseField() {
            byte[] data = {'1', '2', '3', '4'};
            double result = MyUtilities.parseAsciiField(data, 0, N_4, D_100_0);
            assertThat(result).isCloseTo(D_12_34, within(D_0_001));
        }
    }

    // ---- Byte/String/Hex conversions ----
    @Nested
    @DisplayName("Byte-String-Hex conversions")
    class Conversion {

        @Test
        @DisplayName("bytesToHexString null returns null")
        void bytesToHexNull() {
            assertThat(MyUtilities.bytesToHexString(null)).isNull();
        }

        @Test
        @DisplayName("bytesToHexString empty returns empty string")
        void bytesToHexEmpty() {
            assertThat(MyUtilities.bytesToHexString(new byte[0])).isEmpty();
        }

        @Test
        @DisplayName("bytesToHexString and hexStringToBytes roundtrip")
        void roundtripHex() {
            byte[] original = {N_H1, (byte)N_HAB, 0x00};
            String hex = MyUtilities.bytesToHexString(original);
            byte[] converted = MyUtilities.hexStringToBytes(hex);
            assertThat(converted).containsExactly(original);
        }

        @Test
        @DisplayName("hexStringToBytes empty string returns empty array")
        void hexEmpty() {
            assertThat(MyUtilities.hexStringToBytes("")).isEmpty();
        }

        @Test
        @DisplayName("strToByte with endian")
        void strToByteWithEndian() {
            byte[] result = MyUtilities.strToByte("AB", '\n');
            assertThat(result).containsExactly((byte)'A', (byte)'B', (byte)'\n');
        }

        @Test
        @DisplayName("strToByte without endian")
        void strToByteNoEndian() {
            byte[] result = MyUtilities.strToByte("AB", (char)0);
            assertThat(result).containsExactly((byte)'A', (byte)'B');
        }

        @Test
        @DisplayName("strToByte null returns null")
        void strToByteNull() {
            assertThat(MyUtilities.strToByte(null, 'x')).isNull();
        }

        @Test
        @DisplayName("strToByte empty string returns null")
        void strToByteEmpty() {
            assertThat(MyUtilities.strToByte("", 'x')).isNull();
        }
    }

    // ---- Date conversion ----
    @Test
    @DisplayName("convertToLocalDateViaMilisecond should convert correctly")
    void dateConversion() {
        LocalDateTime ldt = LocalDateTime.of(N_2023, N_5, N_10, N_12, N_30);
        Date date = MyUtilities.convertToLocalDateViaMilisecond(ldt);
        assertThat(date).isNotNull();
        // проверяем, что год совпадает (с учетом временной зоны)
        LocalDateTime converted = date.toInstant().atZone(ZoneId.systemDefault()).toLocalDateTime();
        assertThat(converted).isEqualTo(ldt);
    }

    // ---- changeToNeedSeparator ----
    @Test
    @DisplayName("changeToNeedSeparator replaces dots with configured separator")
    void changeSeparator() {
        String orig = MyUtilities.dotOrPoint;
        MyUtilities.dotOrPoint = ",";
        assertThat(MyUtilities.changeToNeedSeparator(D_3_14)).isEqualTo("3,14");
        MyUtilities.dotOrPoint = ";";
        assertThat(MyUtilities.changeToNeedSeparator(D_3_14)).isEqualTo("3;14");
        MyUtilities.dotOrPoint = orig; // cleanup
    }

    // ---- removeComWord ----
    @ParameterizedTest
    @CsvSource({
        "'test', 'test'",
        "'Arduino Uno(COM-23)', 'Arduino Uno'",
        "null, 'null'"
    })
    @DisplayName("removeComWord removes (COM...)")
    void removeComWord(String input, String expected) {
        assertThat(MyUtilities.removeComWord(input)).isEqualTo(expected);
    }

    @Test
    @DisplayName("removeComWord returns null string for null object")
    void removeComWordNullReturnsSpace() {
        assertThat(MyUtilities.removeComWord(null)).isEqualTo("null");
    }

    // ---- getCubicUnits ----
    @ParameterizedTest
    @CsvSource({
        "0, ppm",
        "1, probably lel",
        "2, vol%",
        "99, unknown(99)"
    })
    void getCubicUnits(int num, String unit) {
        assertThat(MyUtilities.getCubicUnits(num)).isEqualTo(unit);
    }

    // ---- getAnyNumber ----
    @Nested
    @DisplayName("getAnyNumber")
    class GetAnyNumber {

        @Test
        @DisplayName("Extracts number from string with letters")
        void extractFromMixed() {
            assertThat(MyUtilities.getAnyNumber("abc12.3def")).isEqualTo(D_12_3);
        }

        @Test
        @DisplayName("Returns -1 for empty or null")
        void emptyOrNull() {
            assertThat(MyUtilities.getAnyNumber(null)).isEqualTo(-1.0);
            assertThat(MyUtilities.getAnyNumber("")).isEqualTo(-1.0);
        }

        @Test
        @DisplayName("Handles multiple dots, takes first")
        void multipleDots() {
            assertThat(MyUtilities.getAnyNumber("12.34.56")).isEqualTo(D_12_34);
        }

        @Test
        @DisplayName("Trailing dot handled")
        void trailingDot() {
            assertThat(MyUtilities.getAnyNumber("12.")).isEqualTo(D_12_0);
        }

        @Test
        @DisplayName("Only dot returns -1")
        void onlyDot() {
            assertThat(MyUtilities.getAnyNumber(".")).isEqualTo(-1.0);
        }

        @Test
        @DisplayName("No digits returns -1")
        void noDigits() {
            assertThat(MyUtilities.getAnyNumber("abc")).isEqualTo(-1.0);
        }
    }
}
