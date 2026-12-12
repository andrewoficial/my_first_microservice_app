package org.example.services.connectionPool;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.withSettings;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import com.fazecast.jSerialComm.SerialPort;
import org.example.core.MainLeftPanelState;
import org.example.core.MainLeftPanelStateCollection;
import org.example.protocols.device.Answerable;
import org.example.protocols.device.NonAscii;
import org.example.protocols.device.SomeDevice;
import org.example.services.DeviceAnswer;
import org.example.services.loggers.PoolLogger;
import org.example.services.pooling.answers.AnswerStorage;
import org.example.services.pooling.answers.AnswerValues;
import org.example.services.pooling.behavior.algorythms.serial.ComRule;
import org.example.services.properties.MyProperties;
import org.example.services.utilites.MyUtilities;
import org.example.transport.serial.StringEndianList;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;

/**
 * Дополнительные сценарии для {@link ComDataCollector},
     собранные из очереди в docs/todo.md (архив: docs/backlog-details.md) (п. 1.2/5).
 * Production-код не меняется: найденные особенности лишь фиксируются тестами.
 */
class ComDataCollectorAdditionalTest {
    private static final double D_12_34 = 12.34;
    private static final double D_1eneg8 = 1e-8;
    private static final double D_1eneg9 = 1e-9;
    private static final double D_61_0 = 61.0;
    private static final double D_neg55_29782432 = -55.29782432;
    private static final int N_10 = 10;
    private static final int N_1000 = 1000;
    private static final int N_11 = 11;
    private static final int N_12 = 12;
    private static final int N_200 = 200;
    private static final int N_4 = 4;
    private static final int N_70 = 70;
    private static final int N_72 = 72;
    private static final int N_H03 = 0x03;

    private static final int CLIENT_ID = 1001;

    private MainLeftPanelStateCollection state;
    private AnswerStorage storage;
    private SerialPort port;
    private AnyPoolService parent;
    private MockedStatic<MyProperties> propertiesMock;
    private MockedStatic<PoolLogger> poolLoggerMock;
    private PoolLogger poolLogger;
    private ComDataCollector collector;

    @BeforeEach
    void setUp() throws Exception {
        state = MainLeftPanelStateCollection.getInstance();
        state.clearCollection();
        state.addPairClientIdTabNumber(CLIENT_ID, 0);
        state.addOrUpdateIdState(CLIENT_ID, new MainLeftPanelState());

        storage = mock(AnswerStorage.class);
        parent = mock(AnyPoolService.class);
        port = mock(SerialPort.class);
        when(port.isOpen()).thenReturn(true);
        when(port.openPort(anyInt())).thenReturn(true);
        when(port.openPort()).thenReturn(true);
        when(port.bytesAvailable()).thenReturn(0);
        when(port.getSystemPortName()).thenReturn("COM_ADDITIONAL");
        when(port.getLastErrorCode()).thenReturn(0);
        when(port.getPortLocation()).thenReturn("test-location");
        when(port.getVendorID()).thenReturn(0);

        // MyProperties.getInstance() в обычном JUnit-контексте возвращает null.
        MyProperties properties = mock(MyProperties.class);
        when(properties.isCsvLogState()).thenReturn(false);
        when(properties.isDbgLogState()).thenReturn(false);
        when(properties.getNeedSyncSavingAnswer()).thenReturn(false);
        propertiesMock = mockStatic(MyProperties.class);
        propertiesMock.when(MyProperties::getInstance).thenReturn(properties);

        poolLogger = mock(PoolLogger.class);
        poolLoggerMock = mockStatic(PoolLogger.class);
        poolLoggerMock.when(PoolLogger::getInstance).thenReturn(poolLogger);

        collector = new ComDataCollector(state, "DEMO_PROTOCOL", "", "getTemp",
                port, N_200, false, CLIENT_ID, parent, storage);
    }

    @AfterEach
    void tearDown() {
        if (collector != null) {
            collector.shutdown();
        }
        state.clearCollection();
        poolLoggerMock.close();
        propertiesMock.close();
    }

    // ---------- конструктор / sendOnce ----------

    @Test
    @DisplayName("Конструктор настраивает порт и создаёт одного клиента")
    void constructorConfiguresPortAndRegistersClient() {
        verify(port).setComPortParameters(anyInt(), anyInt(), anyInt(), anyInt());
        verify(port).openPort(anyInt());
        assertEquals(1, collector.getClientsCount());
        assertTrue(collector.containClientId(CLIENT_ID));
        assertEquals(CLIENT_ID, collector.getCurrentDirection().get());
        assertSame(port, collector.getComPort());
        assertNotNull(collector.getSerialPortDataListener());
    }

    @Test
    @DisplayName("Null-параметр конструктора оставляет коллектор неинициализированным")
    void constructorWithNullLeavesCollectorUninitialized() throws Exception {
        ComDataCollector broken = new ComDataCollector(null, "DEMO_PROTOCOL", "", "getTemp",
                port, N_200, false, CLIENT_ID, parent, storage);
        assertNull(broken.getComPort());
        assertEquals(0, broken.getClientsCount());
        assertDoesNotThrow(broken::shutdown);
    }

    @Test
    @DisplayName("ASCII-команда пишется в порт вместе с окончанием строки")
    void sendOnceWritesAsciiCommandWithEnding() {
        collector.sendOnce("PR", "MEAS", CLIENT_ID, false);
        verify(port).writeBytes(any(byte[].class), anyInt());
        // busy сбрасывается только обработчиком данных/flopBusyFlag, а не самой отправкой.
        assertTrue(collector.getComDataCollectorBusy().get());
        assertTrue(collector.getComDataCollectorWaitingForAnswer().get());
    }

    @Test
    @DisplayName("Пустая команда не уходит в порт и сбрасывает busy")
    void sendOnceIgnoresEmptyCommand() {
        collector.sendOnce("PR", "", CLIENT_ID, false);
        verify(port, never()).writeBytes(any(byte[].class), anyInt());
        assertFalse(collector.getComDataCollectorBusy().get());
    }

    @Test
    @DisplayName("Внешний вызов sendOnce отклоняет неизвестный clientId")
    void externalSendOnceRejectsUnknownClient() {
        collector.sendOnce("", "MEAS", CLIENT_ID + 1, false);
        verify(port, never()).writeBytes(any(byte[].class), anyInt());
    }

    @Test
    @DisplayName("Внутренний вызов sendOnce для неизвестного clientId не падает")
    void internalSendOnceWithUnknownClientDoesNotThrow() {
        assertDoesNotThrow(() -> collector.sendOnce("", "MEAS", CLIENT_ID + 1, true));
        verify(port).writeBytes(any(byte[].class), anyInt());
    }

    @Test
    @DisplayName("Ответ размечается отправленной командой, а не текущим текстом GUI")
    void answerUsesActuallySentCommand() throws Exception {
        collector.sendOnce("", "F", CLIENT_ID, false);
        // Пользователь начал править поле, пока ответ ещё в пути.
        state.setCommandToSend(CLIENT_ID, "FULU");

        DeviceAnswer answer = (DeviceAnswer) readField(collector, "deviceAnswer");
        assertEquals("F", answer.getRequestSendString());
    }

    @Test
    @DisplayName("Для не-ASCII протокола отправляется raw-команда из состояния")
    void sendOnceUsesRawCommandForNonAsciiDevice() throws Exception {
        state.setRawCommand(CLIENT_ID, new byte[] {0x01, N_H03, 0x00, 0x02});
        ComDataCollector hexCollector = new ComDataCollector(state, "SIMPLE_HEX", "", "RAW",
                port, N_200, false, CLIENT_ID, parent, storage);

        hexCollector.sendOnce("", "RAW", CLIENT_ID, false);

        verify(port).writeBytes(any(byte[].class), eq(N_4));
        assertTrue(readDevice(hexCollector) instanceof NonAscii);
        hexCollector.shutdown();
    }

    // ---------- новый контракт (TODO п.6) ----------

    @Test
    @DisplayName("Режим контракта: по умолчанию NEW, неизвестное значение LEGACY")
    void contractModeResolution() {
        String key = "elephant.protocol.contract";
        String previous = System.getProperty(key);
        try {
            System.clearProperty(key);
            assertEquals(ComDataCollector.ProtocolContractMode.NEW,
                    ComDataCollector.resolveProtocolContractMode());
            System.setProperty(key, "compare");
            assertEquals(ComDataCollector.ProtocolContractMode.COMPARE,
                    ComDataCollector.resolveProtocolContractMode());
            System.setProperty(key, "NEW");
            assertEquals(ComDataCollector.ProtocolContractMode.NEW,
                    ComDataCollector.resolveProtocolContractMode());
            System.setProperty(key, "nonsense");
            assertEquals(ComDataCollector.ProtocolContractMode.LEGACY,
                    ComDataCollector.resolveProtocolContractMode());
        }
        finally {
            if (previous == null) {
                System.clearProperty(key);
            }
            else {
                System.setProperty(key, previous);
            }
        }
    }

    @Test
    @DisplayName("NEW: BKM4-команда A? уходит кадром каталога &A?")
    void newContractSendsCatalogFrameForBkm4() throws Exception {
        String key = "elephant.protocol.contract";
        String previous = System.getProperty(key);
        System.setProperty(key, "NEW");
        ComDataCollector bkm = null;
        try {
            bkm = new ComDataCollector(state, "BKM4_DEVICE", "", "A?",
                    port, N_200, false, CLIENT_ID, parent, storage);
            bkm.sendOnce("", "A?", CLIENT_ID, false);

            ArgumentCaptor<byte[]> captor = ArgumentCaptor.forClass(byte[].class);
            verify(port).writeBytes(captor.capture(), anyInt());
            assertEquals("&A?\r", new String(captor.getValue(), StandardCharsets.US_ASCII));
        }
        finally {
            if (bkm != null) {
                bkm.shutdown();
            }
            if (previous == null) {
                System.clearProperty(key);
            }
            else {
                System.setProperty(key, previous);
            }
        }
    }

    @Test
    @DisplayName("saveReceivedByEvent разбирает ответ командой, которая была отправлена")
    void responseParsesActuallySentCommand() throws Exception {
        SomeDevice device = mock(SomeDevice.class);
        when(device.getStrEndian()).thenReturn(new byte[] {'\r'});
        when(device.isASCII()).thenReturn(true);
        setField(collector, "device", device);
        setField(collector, "deviceAnswer",
                new DeviceAnswer(java.time.LocalDateTime.now(), "F", CLIENT_ID));
        state.setCommandToSend(CLIENT_ID, "FULU");

        collector.saveReceivedByEvent("answer".getBytes(StandardCharsets.US_ASCII),
                true, System.currentTimeMillis());

        verify(device).setCmdToSend("F");
    }

    @Test
    @DisplayName("NEW: Sens_Mipex2 берёт значения из каталога, даже если legacy-парсер молчит")
    void mipex2UsesCatalogDecode() throws Exception {
        String key = "elephant.protocol.contract";
        String previous = System.getProperty(key);
        System.setProperty(key, "NEW");
        ComDataCollector mipex = null;
        try {
            mipex = new ComDataCollector(state, "Sens_Mipex2", "", "F",
                    port, N_200, false, CLIENT_ID, parent, storage);

            SomeDevice device = mock(SomeDevice.class);
            when(device.getStrEndian()).thenReturn(new byte[] {'\r'});
            when(device.isASCII()).thenReturn(true);
            when(device.getAnswer()).thenReturn("legacy");
            when(device.getValues()).thenReturn(null);
            setField(mipex, "device", device);
            setField(mipex, "deviceAnswer",
                    new DeviceAnswer(java.time.LocalDateTime.now(), "F", CLIENT_ID));

            byte[] frame = mipexFFrame();
            mipex.saveReceivedByEvent(frame, true, System.currentTimeMillis());

            ArgumentCaptor<DeviceAnswer> saved = ArgumentCaptor.forClass(DeviceAnswer.class);
            verify(storage).addAnswer(saved.capture());
            AnswerValues values = saved.getValue().getAnswerReceivedValues();
            assertNotNull(values);
            assertEquals(N_11, values.getCounter());
            assertEquals(D_neg55_29782432, values.getValues()[0], D_1eneg8);
            assertEquals(" °C", values.getUnits()[0]);
            assertEquals(" St", values.getUnits()[1]);
            assertTrue(saved.getValue().getAnswerReceivedString().startsWith("-55.3\t"));
        }
        finally {
            if (mipex != null) {
                mipex.shutdown();
            }
            if (previous == null) {
                System.clearProperty(key);
            }
            else {
                System.setProperty(key, previous);
            }
        }
    }

    @Test
    @DisplayName("NEW: BKM-4 берёт значение из каталога, даже если legacy-парсер молчит")
    void bkm4UsesCatalogDecode() throws Exception {
        String key = "elephant.protocol.contract";
        String previous = System.getProperty(key);
        System.setProperty(key, "NEW");
        ComDataCollector bkm = null;
        try {
            bkm = new ComDataCollector(state, "BKM4_DEVICE", "", "A?",
                    port, N_200, false, CLIENT_ID, parent, storage);

            SomeDevice device = mock(SomeDevice.class);
            when(device.getStrEndian()).thenReturn(new byte[] {'\r'});
            when(device.isASCII()).thenReturn(true);
            when(device.getAnswer()).thenReturn("legacy");
            when(device.getValues()).thenReturn(null);
            setField(bkm, "device", device);

            setField(bkm, "deviceAnswer",
                    new DeviceAnswer(java.time.LocalDateTime.now(), "A?", CLIENT_ID));
            bkm.saveReceivedByEvent("@A1\r".getBytes(StandardCharsets.US_ASCII),
                    true, System.currentTimeMillis());

            // Реальный БКМ-4 отвечает с пробелами вместо нулей: @F   61.
            setField(bkm, "deviceAnswer",
                    new DeviceAnswer(java.time.LocalDateTime.now(), "F?", CLIENT_ID));
            bkm.saveReceivedByEvent("@F   61\r".getBytes(StandardCharsets.US_ASCII),
                    true, System.currentTimeMillis());

            ArgumentCaptor<DeviceAnswer> saved = ArgumentCaptor.forClass(DeviceAnswer.class);
            verify(storage, times(2)).addAnswer(saved.capture());
            AnswerValues mode = saved.getAllValues().get(0).getAnswerReceivedValues();
            assertNotNull(mode);
            assertEquals(1, mode.getCounter());
            assertEquals(1.0, mode.getValues()[0], D_1eneg9);
            assertEquals("Режим", mode.getUnits()[0]);
            assertEquals("1.0\t", saved.getAllValues().get(0).getAnswerReceivedString());

            AnswerValues flow = saved.getAllValues().get(1).getAnswerReceivedValues();
            assertNotNull(flow);
            assertEquals(1, flow.getCounter());
            assertEquals(D_61_0, flow.getValues()[0], D_1eneg9);
            assertEquals("мл/мин", flow.getUnits()[0]);
            assertEquals("61.0\t", saved.getAllValues().get(1).getAnswerReceivedString());
        }
        finally {
            if (bkm != null) {
                bkm.shutdown();
            }
            if (previous == null) {
                System.clearProperty(key);
            }
            else {
                System.setProperty(key, previous);
            }
        }
    }

    @Test
    @DisplayName("NEW: OWON берёт число из каталога, а текстовый *IDN? оставляет на legacy")
    void owonUsesCatalogDecode() throws Exception {
        String key = "elephant.protocol.contract";
        String previous = System.getProperty(key);
        System.setProperty(key, "NEW");
        ComDataCollector owon = null;
        try {
            owon = new ComDataCollector(state, "OWON_SPE3051", "", "MEAS:VOLT?",
                    port, N_200, false, CLIENT_ID, parent, storage);

            SomeDevice device = mock(SomeDevice.class);
            when(device.getStrEndian()).thenReturn(new byte[] {'\r', '\n'});
            when(device.isASCII()).thenReturn(true);
            when(device.getAnswer()).thenReturn("legacy");
            when(device.getValues()).thenReturn(null);
            setField(owon, "device", device);

            setField(owon, "deviceAnswer",
                    new DeviceAnswer(java.time.LocalDateTime.now(), "MEAS:VOLT?", CLIENT_ID));
            owon.saveReceivedByEvent("12.340\r\n".getBytes(StandardCharsets.US_ASCII),
                    true, System.currentTimeMillis());

            ArgumentCaptor<DeviceAnswer> saved = ArgumentCaptor.forClass(DeviceAnswer.class);
            verify(storage).addAnswer(saved.capture());
            AnswerValues voltage = saved.getValue().getAnswerReceivedValues();
            assertNotNull(voltage);
            assertEquals(1, voltage.getCounter());
            assertEquals(D_12_34, voltage.getValues()[0], D_1eneg9);
            assertEquals("V", voltage.getUnits()[0]);
            assertEquals("12.34\t", saved.getValue().getAnswerReceivedString());

            // *IDN? — текстовый канал: каталог вернёт null, значения остаются legacy.
            AnswerValues idnLegacy = new AnswerValues(N_4);
            idnLegacy.addValue(0, "OWON");
            idnLegacy.addValue(0, "SPE3051");
            idnLegacy.addValue(0, "123");
            idnLegacy.addValue(0, "FV:1.0");
            when(device.getValues()).thenReturn(idnLegacy);
            when(device.getAnswer()).thenReturn("OWON,SPE3051,123,FV:1.0");
            setField(owon, "deviceAnswer",
                    new DeviceAnswer(java.time.LocalDateTime.now(), "*IDN?", CLIENT_ID));
            owon.saveReceivedByEvent("OWON,SPE3051,123,FV:1.0\r\n".getBytes(StandardCharsets.US_ASCII),
                    true, System.currentTimeMillis());

            ArgumentCaptor<DeviceAnswer> savedBoth = ArgumentCaptor.forClass(DeviceAnswer.class);
            verify(storage, times(2)).addAnswer(savedBoth.capture());
            assertSame(idnLegacy, savedBoth.getAllValues().get(1).getAnswerReceivedValues());
            assertEquals("OWON,SPE3051,123,FV:1.0",
                    savedBoth.getAllValues().get(1).getAnswerReceivedString());
        }
        finally {
            if (owon != null) {
                owon.shutdown();
            }
            if (previous == null) {
                System.clearProperty(key);
            }
            else {
                System.setProperty(key, previous);
            }
        }
    }

    @Test
    @DisplayName("NEW: FEE-плата — совпавший FPWR? берётся из каталога, MMESU откатывается на legacy")
    void feeBoardCatalogDecodeGuard() throws Exception {
        String key = "elephant.protocol.contract";
        String previous = System.getProperty(key);
        System.setProperty(key, "NEW");
        ComDataCollector fee = null;
        try {
            fee = new ComDataCollector(state, "ARD_FEE_BRD_METER", "", "FPWR?",
                    port, N_200, false, CLIENT_ID, parent, storage);

            SomeDevice device = mock(SomeDevice.class);
            when(device.getStrEndian()).thenReturn(new byte[] {'\r'});
            when(device.isASCII()).thenReturn(true);
            when(device.getAnswer()).thenReturn("legacy");
            setField(fee, "device", device);

            AnswerValues legacyPower = new AnswerValues(1);
            legacyPower.addValue(0.0, " feePWR");
            when(device.getValues()).thenReturn(legacyPower);
            setField(fee, "deviceAnswer",
                    new DeviceAnswer(java.time.LocalDateTime.now(), "FPWR?", CLIENT_ID));
            fee.saveReceivedByEvent("feePWR: \tOFF\r".getBytes(StandardCharsets.US_ASCII),
                    true, System.currentTimeMillis());

            ArgumentCaptor<DeviceAnswer> saved = ArgumentCaptor.forClass(DeviceAnswer.class);
            verify(storage).addAnswer(saved.capture());
            AnswerValues fromCatalog = saved.getValue().getAnswerReceivedValues();
            assertNotSame(legacyPower, fromCatalog);
            assertEquals(0.0, fromCatalog.getValues()[0], D_1eneg9);
            assertEquals(" feePWR", fromCatalog.getUnits()[0]);
            assertEquals("0.0\t", saved.getValue().getAnswerReceivedString());

            // MMESU — динамический ответ: каталог даёт 1 канал, legacy 12 → fallback.
            AnswerValues legacyMmesu = new AnswerValues(N_12);
            for (int i = 0; i < N_12; i++) {
                legacyMmesu.addValue(i, " u" + i);
            }
            when(device.getValues()).thenReturn(legacyMmesu);
            when(device.getAnswer()).thenReturn("legacy-mmesu");
            setField(fee, "deviceAnswer",
                    new DeviceAnswer(java.time.LocalDateTime.now(), "MMESU", CLIENT_ID));
            fee.saveReceivedByEvent("0.1\tV\t0.2\tmA\r\n".getBytes(StandardCharsets.US_ASCII),
                    true, System.currentTimeMillis());

            ArgumentCaptor<DeviceAnswer> savedBoth = ArgumentCaptor.forClass(DeviceAnswer.class);
            verify(storage, times(2)).addAnswer(savedBoth.capture());
            assertSame(legacyMmesu, savedBoth.getAllValues().get(1).getAnswerReceivedValues());
            assertEquals("legacy-mmesu",
                    savedBoth.getAllValues().get(1).getAnswerReceivedString());
        }
        finally {
            if (fee != null) {
                fee.shutdown();
            }
            if (previous == null) {
                System.clearProperty(key);
            }
            else {
                System.setProperty(key, previous);
            }
        }
    }

    @Test
    @DisplayName("Терминатор из состояния применяется к устройству при создании коллектора")
    void stringEndianFromStateAppliedOnCreate() throws Exception {
        state.setStringEndian(CLIENT_ID, StringEndianList.LF.ordinal());
        ComDataCollector bkm = new ComDataCollector(state, "BKM4_DEVICE", "", "A?",
                port, N_200, false, CLIENT_ID, parent, storage);
        try {
            assertArrayEquals(new byte[] {N_10}, readDevice(bkm).getStrEndian());
        }
        finally {
            bkm.shutdown();
        }
    }

    @Test
    @DisplayName("Смена терминатора на лету доходит до устройства")
    void stringEndianChangedOnFly() throws Exception {
        SomeDevice device = mock(SomeDevice.class);
        setField(collector, "device", device);

        collector.setStringEndian(StringEndianList.CR_LF);

        verify(device).setStrEndian(StringEndianList.CR_LF);
    }

    @Test
    @DisplayName("После смены терминатора следующий кадр уходит с новым окончанием")
    void sendUsesChangedEndian() throws Exception {
        ComDataCollector bkm = new ComDataCollector(state, "BKM4_DEVICE", "", "A?",
                port, N_200, false, CLIENT_ID, parent, storage);
        try {
            bkm.setStringEndian(StringEndianList.CR_LF);
            bkm.sendOnce("", "A?", CLIENT_ID, false);

            ArgumentCaptor<byte[]> captor = ArgumentCaptor.forClass(byte[].class);
            verify(port).writeBytes(captor.capture(), anyInt());
            assertEquals("&A?\r\n", new String(captor.getValue(), StandardCharsets.US_ASCII));
        }
        finally {
            bkm.shutdown();
        }
    }

    @Test
    @DisplayName("NEW: текстовый канал (IGM10 ALMH?) идёт через каталог, строка ответа остаётся legacy")
    void textChannelUsesCatalogDecode() throws Exception {
        String key = "elephant.protocol.contract";
        String previous = System.getProperty(key);
        System.setProperty(key, "NEW");
        ComDataCollector igm = null;
        try {
            igm = new ComDataCollector(state, "IGM10ASCII", "", "ALMH?",
                    port, N_200, false, CLIENT_ID, parent, storage);

            SomeDevice device = mock(SomeDevice.class);
            when(device.getStrEndian()).thenReturn(new byte[] {'\r'});
            when(device.isASCII()).thenReturn(true);
            when(device.getAnswer()).thenReturn("5.229");
            AnswerValues legacy = new AnswerValues(1);
            legacy.addValue(0.0, "5.229\r\n");
            when(device.getValues()).thenReturn(legacy);
            setField(igm, "device", device);

            setField(igm, "deviceAnswer",
                    new DeviceAnswer(java.time.LocalDateTime.now(), "ALMH?", CLIENT_ID));
            igm.saveReceivedByEvent("5.229\r\n".getBytes(StandardCharsets.US_ASCII),
                    true, System.currentTimeMillis());

            ArgumentCaptor<DeviceAnswer> saved = ArgumentCaptor.forClass(DeviceAnswer.class);
            verify(storage).addAnswer(saved.capture());
            AnswerValues values = saved.getValue().getAnswerReceivedValues();
            assertNotSame(legacy, values);
            assertEquals(1, values.getCounter());
            assertEquals(0.0, values.getValues()[0], D_1eneg9);
            assertEquals("5.229\r\n", values.getUnits()[0]);
            assertEquals("5.229", saved.getValue().getAnswerReceivedString());
        }
        finally {
            if (igm != null) {
                igm.shutdown();
            }
            if (previous == null) {
                System.clearProperty(key);
            }
            else {
                System.setProperty(key, previous);
            }
        }
    }

    /** Валидный кадр F: [0]='0', [1..5] температура, 9 полей через '\t', SN, CRC в [70]. */
    private static byte[] mipexFFrame() {
        StringBuilder sb = new StringBuilder();
        sb.append('0').append("03596");
        for (String field : new String[] {"09971", "10253", "11013", "09983", "09983",
            "09983", "00043", "00044", "00010"}) {
            sb.append('\t').append(field);
        }
        sb.append('\t').append("00100395").append('\t');
        byte[] out = Arrays.copyOf(sb.toString().getBytes(StandardCharsets.US_ASCII), N_72);
        out[N_70] = MyUtilities.calculateCRCforF(out);
        return out;
    }

    // ---------- Answerable ----------

    @Test
    @DisplayName("generateAnswerAndSend отправляет ответ, сгенерированный Answerable-устройством")
    void generateAnswerAndSendSendsGeneratedAnswer() throws Exception {
        SomeDevice answerable = mock(SomeDevice.class, withSettings().extraInterfaces(Answerable.class));
        when(((Answerable) answerable).generateAnswer(any(byte[].class)))
                .thenReturn("ANSWER".getBytes(StandardCharsets.US_ASCII));
        when(answerable.getStrEndian()).thenReturn(new byte[] {'\r'});
        when(answerable.isASCII()).thenReturn(true);
        setField(collector, "device", answerable);

        collector.generateAnswerAndSend("REQ".getBytes(StandardCharsets.US_ASCII));

        verify((Answerable) answerable).generateAnswer(any(byte[].class));
        verify(port).writeBytes(any(byte[].class), anyInt());
    }

    @Test
    @DisplayName("generateAnswerAndSend ничего не отправляет, если ответ пустой")
    void generateAnswerAndSendIgnoresEmptyAnswer() throws Exception {
        SomeDevice answerable = mock(SomeDevice.class, withSettings().extraInterfaces(Answerable.class));
        when(((Answerable) answerable).generateAnswer(any(byte[].class))).thenReturn(new byte[0]);
        setField(collector, "device", answerable);

        collector.generateAnswerAndSend("REQ".getBytes(StandardCharsets.US_ASCII));

        verify(port, never()).writeBytes(any(byte[].class), anyInt());
    }

    // ---------- правила ----------

    @Test
    @DisplayName("Ожидающий ответ передаётся в ComRule.processResponse и updateState")
    void saveReceivedByEventAppliesWaitingRule() throws Exception {
        ComRule rule = mock(ComRule.class);
        when(rule.isWaitingForAnswer()).thenReturn(true);
        setField(collector, "currentComRule", rule);
        byte[] answer = "25.6".getBytes(StandardCharsets.US_ASCII);

        collector.saveReceivedByEvent(answer, true, System.currentTimeMillis());

        verify(rule).setWaitingForAnswer(false);
        verify(rule).processResponse(answer);
        verify(rule).updateState();
        // Ранний return правилу: ответ не попадает в общее хранилище.
        verifyNoInteractions(storage);
    }

    // ---------- снимок deviceAnswer (баг №14 исправлен) ----------

    @Test
    @DisplayName("deviceAnswer: sendOnce посреди saveReceivedByEvent не разрывает ответ между объектами")
    void deviceAnswerSnapshotKeepsAnswerConsistent() throws Exception {
        // Баг №14 исправлен: saveReceivedByEvent фиксирует ссылку в локальной переменной,
        // поэтому подмена поля sendOnce посередине метода не делит ответ между объектами.
        DeviceAnswer startedAnswer = new DeviceAnswer(java.time.LocalDateTime.now(), "getTemp", CLIENT_ID);
        setField(collector, "deviceAnswer", startedAnswer);

        SomeDevice device = mock(SomeDevice.class);
        when(device.getStrEndian()).thenReturn(new byte[] {'\r'});
        when(device.isASCII()).thenReturn(true);
        // Точка перезаписи: sendOnce подменяет поле deviceAnswer прямо во время parseData().
        doAnswer(invocation -> {
            collector.sendOnce("PR", "MEAS", CLIENT_ID, false);
            return null;
        }).when(device).parseData();
        setField(collector, "device", device);

        byte[] message = "25.6\r".getBytes(StandardCharsets.US_ASCII);
        collector.saveReceivedByEvent(message, true, System.currentTimeMillis());

        DeviceAnswer afterRace = (DeviceAnswer) readField(collector, "deviceAnswer");
        assertNotSame(startedAnswer, afterRace, "sendOnce должен подменить поле deviceAnswer");

        ArgumentCaptor<DeviceAnswer> saved = ArgumentCaptor.forClass(DeviceAnswer.class);
        verify(storage).addAnswer(saved.capture());
        assertSame(startedAnswer, saved.getValue(), "в storage уходит объект, с которым начали");

        assertArrayEquals(message, startedAnswer.getAnswerReceivedBytes());
        assertEquals("25.6\r", startedAnswer.getAnswerReceivedString());
        assertEquals(CLIENT_ID, startedAnswer.getClientId());

        assertNull(afterRace.getAnswerReceivedBytes(), "новый объект не должен получать чужие байты");
        assertNull(afterRace.getAnswerReceivedString());
    }

    // ---------- saveAndLogSome ----------

    @Test
    @DisplayName("Пустое сообщение не сохраняется")
    void saveReceivedByEventIgnoresEmptyMessage() {
        collector.saveReceivedByEvent(new byte[0], false, System.currentTimeMillis());
        collector.saveReceivedByEvent(null, false, System.currentTimeMillis());
        verifyNoInteractions(storage);
    }

    @Test
    @DisplayName("saveAndLogSome игнорирует null и отрицательный clientId")
    void saveAndLogSomeGuards() throws Exception {
        Method saveAndLogSome = ComDataCollector.class.getDeclaredMethod(
                "saveAndLogSome", DeviceAnswer.class, int.class);
        saveAndLogSome.setAccessible(true);

        saveAndLogSome.invoke(collector, new Object[] {null, CLIENT_ID});
        saveAndLogSome.invoke(collector, new DeviceAnswer(java.time.LocalDateTime.now(), "cmd", -1), -1);

        verifyNoInteractions(storage);
        verifyNoInteractions(poolLogger);
    }

    @Test
    @DisplayName("Ошибка сохранения в storage не вызывает PoolLogger")
    void saveAndLogSomeStopsAfterStorageFailure() throws Exception {
        doThrow(new RuntimeException("storage down")).when(storage).addAnswer(any(DeviceAnswer.class));
        Method saveAndLogSome = ComDataCollector.class.getDeclaredMethod(
                "saveAndLogSome", DeviceAnswer.class, int.class);
        saveAndLogSome.setAccessible(true);

        assertDoesNotThrow(() -> saveAndLogSome.invoke(collector,
                new DeviceAnswer(java.time.LocalDateTime.now(), "cmd", CLIENT_ID), CLIENT_ID));

        verify(storage).addAnswer(any(DeviceAnswer.class));
        verifyNoInteractions(poolLogger);
    }

    @Test
    @DisplayName("saveAndLogSome очищает флаг ожидания ответа")
    void saveAndLogSomeClearsWaitingFlag() throws Exception {
        collector.getComDataCollectorWaitingForAnswer().set(true);
        Method saveAndLogSome = ComDataCollector.class.getDeclaredMethod(
                "saveAndLogSome", DeviceAnswer.class, int.class);
        saveAndLogSome.setAccessible(true);

        saveAndLogSome.invoke(collector,
                new DeviceAnswer(java.time.LocalDateTime.now(), "cmd", CLIENT_ID), CLIENT_ID);

        assertFalse(collector.getComDataCollectorWaitingForAnswer().get());
    }

    // ---------- команды и клиенты ----------

    @Test
    @DisplayName("setTextToSendString меняет префикс/команду и игнорирует пустую команду")
    void setTextToSendStringUpdatesCommand() {
        collector.setTextToSendString(null, "NEW", CLIENT_ID);
        assertEquals("NEW", collector.getTextToSensByTab(CLIENT_ID));

        collector.setTextToSendString("PR", "", CLIENT_ID);
        assertEquals("NEW", collector.getTextToSensByTab(CLIENT_ID), "пустая команда должна игнорироваться");

        collector.setTextToSendString("PR", "NEW2", CLIENT_ID + 1);
        assertEquals("NEW", collector.getTextToSensByTab(CLIENT_ID));
        assertNull(collector.getTextToSensByTab(CLIENT_ID + 1));
    }

    @Test
    @DisplayName("ClientData хранит резервную команду и восстанавливает её")
    void clientDataBackupAndRestoreCommand() throws Exception {
        Object client = clientData(CLIENT_ID);
        Method backup = client.getClass().getDeclaredMethod("backupCurrentCommand");
        Method restore = client.getClass().getDeclaredMethod("restoreMainCommand");
        backup.setAccessible(true);
        restore.setAccessible(true);

        setField(client, "command", "PERMANENT");
        backup.invoke(client);
        setField(client, "command", "RULE_COMMAND");
        restore.invoke(client);

        assertEquals("PERMANENT", readField(client, "command"));
    }

    // ---------- порт ----------

    @Test
    @DisplayName("closePort закрывает открытый порт и сообщает об этом")
    void closePortClosesOpenPort() throws Exception {
        assertTrue(collector.closePort(CLIENT_ID).contains("закрыт"));
        verify(port).removeDataListener();
        verify(port).closePort();
    }

    @Test
    @DisplayName("closePort на уже закрытом порту возвращает другое сообщение")
    void closePortHandlesAlreadyClosedPort() throws Exception {
        when(port.isOpen()).thenReturn(false);
        assertTrue(collector.closePort(CLIENT_ID).contains("уже был закрыт"));
        verify(port, never()).closePort();
    }

    @Test
    @DisplayName("closePort без объекта порта бросает ConnectException")
    void closePortWithoutPortThrows() throws Exception {
        ComDataCollector noPort = new ComDataCollector(state, null, "", "getTemp",
                port, N_200, false, CLIENT_ID, parent, storage);
        assertThrows(java.net.ConnectException.class, () -> noPort.closePort(CLIENT_ID));
    }

    @Test
    @DisplayName("closePort отказывает, когда порт занят другой вкладкой")
    void closePortRejectsNonRootClient() throws Exception {
        collector.addDeviceToService(CLIENT_ID + 1, "", "MEAS", false, true, N_200);
        assertFalse(collector.isRootThread(CLIENT_ID));
        assertThrows(java.net.ConnectException.class, () -> collector.closePort(CLIENT_ID));
        verify(port, never()).closePort();
    }

    @Test
    @DisplayName("reopenPort переоткрывает порт и сообщает об успехе")
    void reopenPortReopensOpenPort() {
        String result = collector.reopenPort(CLIENT_ID, state);
        assertTrue(result.contains("переоткрыт"), result);
        assertTrue(result.contains("успешно"), result);
        verify(port).closePort();
        verify(port).openPort();
    }

    @Test
    @DisplayName("reopenPort открывает закрытый порт")
    void reopenPortOpensClosedPort() {
        when(port.isOpen()).thenReturn(false, true);
        String result = collector.reopenPort(CLIENT_ID, state);
        assertTrue(result.contains("открыт"), result);
        verify(port).openPort();
    }

    @Test
    @DisplayName("reopenPort сообщает об ошибке, когда порт не открылся")
    void reopenPortReportsFailure() {
        when(port.isOpen()).thenReturn(false, false);
        when(port.openPort()).thenReturn(false);
        String result = collector.reopenPort(CLIENT_ID, state);
        assertTrue(result.contains("с ошибкой"), result);
    }

    // ---------- лог файл и буфер ----------

    @Test
    @DisplayName("notifyLogFileStarted вызывается при создании логгера")
    void notifyLogFileStartedOnAddDevice() {
        AtomicInteger notified = new AtomicInteger();
        collector.setLogFileStartedListener(notified::set);

        collector.addDeviceToService(CLIENT_ID + 1, "", "MEAS", true, false, N_200);

        assertEquals(CLIENT_ID + 1, notified.get());
        assertNotNull(collector.getLogger(CLIENT_ID + 1));
    }

    @Test
    @DisplayName("Исключение в колбэке notifyLogFileStarted не распространяется")
    void notifyLogFileStartedSwallowsException() {
        collector.setLogFileStartedListener(id -> {
            throw new RuntimeException("GUI unavailable");
        });
        assertDoesNotThrow(() ->
                collector.addDeviceToService(CLIENT_ID + 1, "", "MEAS", true, false, N_200));
    }

    @Test
    @DisplayName("Переполнение буфера приёма сбрасывает его и не сохраняет ответ")
    void handleDataAvailableEventDropsOversizedMessage() throws Exception {
        // 3 чтения по 1000 байт > sizeLimit=2048 → буфер сбрасывается.
        when(port.bytesAvailable()).thenReturn(N_1000, N_1000, N_1000, 0);
        when(port.readBytes(any(byte[].class), anyInt())).thenAnswer(inv -> {
            byte[] buffer = inv.getArgument(0);
            int length = inv.getArgument(1);
            java.util.Arrays.fill(buffer, 0, Math.min(length, buffer.length), (byte) 'A');
            return Math.min(length, buffer.length);
        });
        SomeDevice device = mock(SomeDevice.class);
        when(device.getMillisReadLimit()).thenReturn(0);
        setField(collector, "device", device);

        collector.handleDataAvailableEvent();

        assertTrue(((java.util.Queue<?>) readField(collector, "incomingMessages")).isEmpty(),
                "переполненное сообщение не должно попасть в очередь");
        assertFalse(collector.getComDataCollectorBusy().get());
        verify(port).addDataListener(any());
    }

    @Test
    @DisplayName("shutdown очищает клиентов и закрывает порт")
    void shutdownClearsClientsAndClosesPort() {
        collector.addDeviceToService(CLIENT_ID + 1, "", "MEAS", false, false, N_200);
        collector.shutdown();

        assertFalse(collector.isAlive());
        assertTrue(collector.isEmpty());
        verify(port).closePort();
    }

    @Test
    @DisplayName("hex-дамп отправленных байтов сопоставляется с командой каталога (Dynament COM9, 2026-12-07)")
    void resolveCatalogCommandIdByHexFrame() {
        org.example.plugins.api.DeviceCatalog dynament =
                org.example.protocols.BuiltInCatalogFactory.catalog("Sens_Dynament");
        assertNotNull(dynament);

        // Реальные кадры из лога сеанса 2026-12-07 23:06 (COM9).
        assertEquals("getVersion", ComDataCollector.resolveCatalogCommandIdByFrame(dynament,
                ComDataCollector.parseHexFrame("10 13 06 10 1F 00 58")));
        assertEquals("getConc", ComDataCollector.resolveCatalogCommandIdByFrame(dynament,
                ComDataCollector.parseHexFrame("10 13 01 10 1F 00 53")));
        assertEquals("setZero", ComDataCollector.resolveCatalogCommandIdByFrame(dynament,
                ComDataCollector.parseHexFrame("10 15 E5 A2 02 10 1F 01 DD 10 1A 00 10 1F 00 59")));

        // setConc шлётся со значением — без аргумента кадр не сопоставляется.
        assertNull(ComDataCollector.resolveCatalogCommandIdByFrame(dynament,
                ComDataCollector.parseHexFrame("10 15 E5 A2 03 10 1F 01 DE 10 1A 04 00 00 80 3F 10 1F 01 1C")));

        // Текстовые команды и некорректный hex не распознаются как кадр.
        assertNull(ComDataCollector.parseHexFrame("getVersion"));
        assertNull(ComDataCollector.parseHexFrame("F"));
        assertNull(ComDataCollector.parseHexFrame("10 13 ZZ"));
    }

    // ---------- helpers ----------

    private SomeDevice readDevice(ComDataCollector target) throws Exception {
        return (SomeDevice) readField(target, "device");
    }

    private Object clientData(int id) throws Exception {
        @SuppressWarnings("unchecked")
        Map<Integer, Object> map = (Map<Integer, Object>) readField(collector, "clientsMap");
        Object client = map.get(id);
        assertNotNull(client);
        return client;
    }

    private static void setField(Object target, String name, Object value) throws Exception {
        Field field = field(target.getClass(), name);
        field.set(target, value);
    }

    private static Object readField(Object target, String name) throws Exception {
        return field(target.getClass(), name).get(target);
    }

    private static Field field(Class<?> type, String name) throws Exception {
        while (type != null) {
            try {
                Field field = type.getDeclaredField(name);
                field.setAccessible(true);
                return field;
            }
            catch (NoSuchFieldException ignored) {
                type = type.getSuperclass();
            }
        }
        throw new NoSuchFieldException(name);
    }
}
