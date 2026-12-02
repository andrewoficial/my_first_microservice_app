package org.example.protocols.devices.emulation;

import org.example.protocols.ethernet.binder.BinderCommandRegistry;
import org.example.protocols.boto.BotoModbusUtil;
import org.example.protocols.devices.binder.camera.emulation.BinderEmulator;
import org.example.protocols.devices.binder.camera.emulation.BinderServerService;
import org.example.protocols.devices.qidian.qdl80a.emulation.ModbusResponder;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.OutputStream;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Characterization «ядра» GUI-эмуляторов без сокетов, COM-портов и записи файлов:
 * QDL80A ModbusResponder (чистая логика регистров) и Binder TCP-сервер (приватные
 * разборщики кадров вызываются отражением, ответ пишется в ByteArrayOutputStream).
 */
class GuiEmulatorCoreCharacterizationTest {

    private BinderEmulator emulator;
    private BinderServerService service;
    private ByteArrayOutputStream out;

    @BeforeEach
    void setUp() {
        emulator = new BinderEmulator();
        emulator.setFluctuationAmpDeg(0);
        service = new BinderServerService(emulator);
        service.trace().setTerminalEcho(false).setLogEnabled(false).setFileEnabled(false);
        out = new ByteArrayOutputStream();
    }

    @AfterEach
    void tearDown() {
        service.trace().close();
    }

    private static Object invoke(Object target, String name, Class<?>[] types, Object... args)
            throws Exception {
        Method m = target.getClass().getDeclaredMethod(name, types);
        m.setAccessible(true);
        return m.invoke(target, args);
    }

    private static void setField(Object target, String name, Object value) throws Exception {
        java.lang.reflect.Field f = target.getClass().getDeclaredField(name);
        f.setAccessible(true);
        f.set(target, value);
    }

    private static void handle(BinderServerService server, byte[] frame, ByteArrayOutputStream out)
            throws Exception {
        invoke(server, "handleFrame", new Class<?>[]{byte[].class, OutputStream.class, int.class},
                (Object) frame, out, 1);
    }

    private static byte[] rtu(int slave, byte[] pdu) {
        byte[] body = new byte[1 + pdu.length];
        body[0] = (byte) slave;
        System.arraycopy(pdu, 0, body, 1, pdu.length);
        int crc = BinderCommandRegistry.crc16Modbus(body, body.length);
        byte[] frame = Arrays.copyOf(body, body.length + 2);
        frame[frame.length - 2] = (byte) crc;
        frame[frame.length - 1] = (byte) (crc >>> 8);
        return frame;
    }

    private static byte[] mbap(int txId, int slave, byte[] pdu) {
        int length = 1 + pdu.length;
        byte[] frame = new byte[6 + length];
        frame[0] = (byte) (txId >>> 8);
        frame[1] = (byte) txId;
        frame[4] = (byte) (length >>> 8);
        frame[5] = (byte) length;
        frame[6] = (byte) slave;
        System.arraycopy(pdu, 0, frame, 7, pdu.length);
        return frame;
    }

    private static byte[] readRequest(int slave, int start, int quantity) {
        return BotoModbusUtil.appendCrc(new byte[]{
                (byte) slave, 0x03, (byte) (start >>> 8), (byte) start,
                (byte) (quantity >>> 8), (byte) quantity});
    }

    private static byte[] writeSingle(int slave, int register, int value) {
        return BotoModbusUtil.appendCrc(new byte[]{
                (byte) slave, 0x06, (byte) (register >>> 8), (byte) register,
                (byte) (value >>> 8), (byte) value});
    }

    private static byte[] writeMultiple(int slave, int start, int quantity, int... values) {
        byte[] body = new byte[7 + 2 * values.length];
        body[0] = (byte) slave;
        body[1] = 0x10;
        body[2] = (byte) (start >>> 8);
        body[3] = (byte) start;
        body[4] = (byte) (quantity >>> 8);
        body[5] = (byte) quantity;
        body[6] = (byte) (2 * values.length);
        for (int i = 0; i < values.length; i++) {
            body[7 + 2 * i] = (byte) (values[i] >>> 8);
            body[8 + 2 * i] = (byte) values[i];
        }
        return BotoModbusUtil.appendCrc(body);
    }

    private static int reg(byte[] response, int index) {
        return ((response[3 + 2 * index] & 0xFF) << 8) | (response[4 + 2 * index] & 0xFF);
    }

    private static void assertException(byte[] response, int code) {
        assertNotNull(response);
        assertEquals(5, response.length);
        assertEquals(0x80, response[1] & 0x80);
        assertEquals(code, response[2] & 0xFF);
        assertTrue(BotoModbusUtil.validateCrc(response));
    }

    // ─── QDL80A ModbusResponder ─────────────────────────────────────────────

    @Test
    @DisplayName("QDL80A: начальные регистры и строковые представление скорости/чётности")
    void qdlInitialStateAndStringHelpers() throws Exception {
        ModbusResponder responder = new ModbusResponder();

        assertEquals(1, responder.getAddress());
        assertEquals(3, responder.getBaudRateCode());
        assertEquals(1, responder.getUnitCode());
        assertEquals(1, responder.getDecimalPoints());
        assertEquals(0, responder.getZeroOffset());
        assertEquals(0, responder.getParity());
        assertEquals("9600", responder.getBaudRateString());
        assertEquals("None (N)", responder.getParityString());

        String[] bauds = {"1200", "2400", "4800", "9600", "19200", "38400", "57600", "115200"};
        for (int i = 0; i < bauds.length; i++) {
            responder.setBaudRateCode(i);
            assertEquals(bauds[i], responder.getBaudRateString());
        }
        String[] parities = {"None (N)", "Odd (O)", "Even (E)"};
        for (int i = 0; i < parities.length; i++) {
            responder.setParity(i);
            assertEquals(parities[i], responder.getParityString());
        }
        setField(responder, "baudRateCode", 99);
        assertEquals("unknown", responder.getBaudRateString());
    }

    @Test
    @DisplayName("QDL80A: публичные сеттеры валидируют диапазоны")
    void qdlSetterValidation() {
        ModbusResponder responder = new ModbusResponder();

        responder.setAddress(17);
        responder.setPv(-321);
        responder.setUnitCode(2);
        responder.setZeroOffset(-12);
        assertEquals(17, responder.getAddress());
        assertEquals(2, responder.getUnitCode());
        assertEquals(-12, responder.getZeroOffset());

        assertThrows(IllegalArgumentException.class, () -> responder.setAddress(0));
        assertThrows(IllegalArgumentException.class, () -> responder.setAddress(256));
        assertThrows(IllegalArgumentException.class, () -> responder.setBaudRateCode(-1));
        assertThrows(IllegalArgumentException.class, () -> responder.setBaudRateCode(8));
        assertThrows(IllegalArgumentException.class, () -> responder.setZeroOffset(-32769));
        assertThrows(IllegalArgumentException.class, () -> responder.setZeroOffset(32768));
        assertThrows(IllegalArgumentException.class, () -> responder.setParity(-1));
        assertThrows(IllegalArgumentException.class, () -> responder.setParity(3));
    }

    @Test
    @DisplayName("QDL80A: чтение регистров и плавающего значения 0x0016/0x0017")
    void qdlReadRegistersAndFloat() {
        ModbusResponder responder = new ModbusResponder();
        responder.setPv(1234);
        responder.setDecimalPoints(2);
        responder.setUnitCode(2);

        byte[] response = responder.processRequest(readRequest(1, 0, 6));

        assertNotNull(response);
        assertEquals(17, response.length);
        assertTrue(BotoModbusUtil.validateCrc(response));
        assertEquals(1, reg(response, 0));
        assertEquals(3, reg(response, 1));
        assertEquals(2, reg(response, 2));
        assertEquals(2, reg(response, 3));
        assertEquals(1234, reg(response, 4));
        assertEquals(0, reg(response, 5));

        byte[] floatResponse = responder.processRequest(readRequest(1, 0x0016, 2));
        int bits = (reg(floatResponse, 0) << 16) | reg(floatResponse, 1);
        assertEquals(12.34f, Float.intBitsToFloat(bits), 0.0001f);
    }

    @Test
    @DisplayName("QDL80A: кривая 0x04, широкий адрес и границы количества регистров")
    void qdlReadFunctionFourAndQuantityGuards() {
        ModbusResponder responder = new ModbusResponder();
        responder.setAddress(7);

        byte[] fallback = BotoModbusUtil.appendCrc(new byte[]{7, 0x04, 0, 0, 0, 1});
        assertNotNull(responder.processRequest(fallback));

        assertException(responder.processRequest(readRequest(7, 0, 0)), 3);
        assertException(responder.processRequest(readRequest(7, 0, 126)), 3);
    }

    @Test
    @DisplayName("QDL80A: короткий кадр, плохая CRC, чужой адрес и broadcast")
    void qdlRequestGuards() {
        ModbusResponder responder = new ModbusResponder();

        assertNull(responder.processRequest(new byte[]{1, 0x03, 0}));
        byte[] badCrc = readRequest(1, 0, 1);
        badCrc[2] ^= 0x01;
        assertNull(responder.processRequest(badCrc));
        assertNull(responder.processRequest(readRequest(2, 0, 1)));

        assertNotNull(responder.processRequest(readRequest(0, 0, 1)));
        byte[] unknown = BotoModbusUtil.appendCrc(new byte[]{1, 0x08, 0, 0, 0, 0, 0, 0});
        assertException(responder.processRequest(unknown), 1);
    }

    @Test
    @DisplayName("QDL80A: запись одного регистра, сброс и illegal data address/value")
    void qdlWriteSingleRegister() {
        ModbusResponder responder = new ModbusResponder();

        byte[] baud = responder.processRequest(writeSingle(1, 0x0001, 7));
        assertNotNull(baud);
        assertEquals(8, baud.length);
        assertEquals(7, responder.getBaudRateCode());

        assertNotNull(responder.processRequest(writeSingle(1, 0x000C, 0xFFF6)));
        // Баг №36 исправлен: zeroOffset возвращается как знаковый
        assertEquals(-10, responder.getZeroOffset());
        assertEquals(0xFFF6, reg(responder.processRequest(readRequest(1, 0x000C, 1)), 0));
        assertNotNull(responder.processRequest(writeSingle(1, 0x0025, 2)));
        assertEquals(2, responder.getParity());
        assertNotNull(responder.processRequest(writeSingle(1, 0x000F, 1))); // save — эхо

        assertException(responder.processRequest(writeSingle(1, 0x0002, 1)), 2);
        assertException(responder.processRequest(writeSingle(1, 0x0016, 1)), 2);
        assertException(responder.processRequest(writeSingle(1, 0x0000, 0)), 3);
        assertException(responder.processRequest(writeSingle(1, 0x0001, 8)), 3);
        assertException(responder.processRequest(writeSingle(1, 0x0025, 3)), 3);

        assertNotNull(responder.processRequest(writeSingle(1, 0x0000, 9)));
        assertEquals(9, responder.getAddress());
        assertNotNull(responder.processRequest(writeSingle(9, 0x0010, 0)));
        assertEquals(1, responder.getAddress());
        assertEquals(3, responder.getBaudRateCode());
        assertEquals(1, responder.getUnitCode());
        assertEquals(1, responder.getDecimalPoints());
        assertEquals(0, responder.getZeroOffset());
        assertEquals(0, responder.getParity());
    }

    @Test
    @DisplayName("QDL80A: запись нескольких регистров, обычные и ошибочные ветки")
    void qdlWriteMultipleRegisters() {
        ModbusResponder responder = new ModbusResponder();

        byte[] ack = responder.processRequest(writeMultiple(1, 0x000C, 1, -5));
        assertNotNull(ack);
        assertEquals(8, ack.length);
        assertEquals(0x10, ack[1] & 0xFF);
        assertEquals(-5, responder.getZeroOffset());

        byte[] read = responder.processRequest(readRequest(1, 0x000C, 1));
        assertEquals(0xFFFB, reg(read, 0));

        byte[] badCount = writeMultiple(1, 0x000C, 2, 1);
        assertException(responder.processRequest(badCount), 3);
        assertException(responder.processRequest(writeMultiple(1, 0x0002, 1, 7)), 2);
        assertException(responder.processRequest(writeMultiple(1, 0x0001, 1, 8)), 3);
        assertException(responder.processRequest(writeMultiple(1, 0x0000, 1, 0)), 3);
        assertException(responder.processRequest(writeMultiple(1, 0x0025, 1, 3)), 3);

        assertNotNull(responder.processRequest(writeMultiple(1, 0x000F, 1, 1)));
        assertNotNull(responder.processRequest(writeMultiple(1, 0x0010, 1, 1)));
    }

    @Test
    @DisplayName("QDL80A: некорректные decimalPoints молча обнуляются при расчёте float")
    void qdlFloatDecimalPointsClamp() {
        ModbusResponder responder = new ModbusResponder();
        responder.setPv(-1234);

        responder.setDecimalPoints(9);
        byte[] first = responder.processRequest(readRequest(1, 0x0016, 2));
        assertEquals(-1234f, Float.intBitsToFloat((reg(first, 0) << 16) | reg(first, 1)), 0.001f);

        responder.setDecimalPoints(-1);
        byte[] second = responder.processRequest(readRequest(1, 0x0016, 2));
        assertEquals(-1234f, Float.intBitsToFloat((reg(second, 0) << 16) | reg(second, 1)), 0.001f);
    }

    // ─── BinderEmulator ─────────────────────────────────────────────────────

    @Test
    @DisplayName("Binder: простая термодинамика, перелёт, флуктуация и clamp уставки")
    void binderEmulatorDynamics() {
        assertEquals(25.0, emulator.getSetpoint());
        emulator.setHumidityControl(true);
        assertTrue(emulator.isHumidityControlOn());

        emulator.setRange(-10, 50);
        emulator.setSetpoint(100f);
        assertEquals(50.0, emulator.getSetpoint());
        emulator.advance(0);
        // Баг №38 исправлен: advance(0) «прилипает», если уже в пределах EPS
        assertEquals(50.0, emulator.getMeasuredTemperature(), 0.001);

        emulator.setRampRateDegPerMin(-5);
        emulator.setOvershootDeg(-3);
        emulator.setFluctuationAmpDeg(-1);
        emulator.setFluctuationPeriodSec(0);
        assertEquals(5.0, emulator.getRampRateDegPerMin());
        assertEquals(0.0, emulator.getOvershootDeg());
        assertEquals(0.0, emulator.getFluctuationAmpDeg());
        assertEquals(20.0, emulator.getFluctuationPeriodSec());

        emulator.setRampRateDegPerMin(600);
        emulator.setSetpoint(20f);
        emulator.advance(10);
        assertEquals(20.0, emulator.getMeasuredTemperature(), 0.001);

        emulator.setOvershootDeg(2);
        emulator.setFluctuationAmpDeg(0.5);
        emulator.setFluctuationPeriodSec(10);
        emulator.setSetpoint(40f);
        emulator.advance(1);
        assertTrue(emulator.getMeasuredTemperature() > 20.0);
    }

    // ─── BinderServerService (без сети) ─────────────────────────────────────

    @Test
    @DisplayName("Binder: GetT отвечает плавающей температурой в RTU и MBAP-кадрах")
    void binderGetTemperatureFrames() throws Exception {
        emulator.setOvershootDeg(0);
        emulator.setRampRateDegPerMin(600);
        emulator.setSetpoint(30f);
        emulator.advance(10);
        byte[] pdu = {0x03, 0x11, (byte) 0xA9, 0x00, 0x02};

        handle(service, rtu(1, pdu), out);
        byte[] rtuReply = out.toByteArray();
        assertEquals(9, rtuReply.length);
        assertEquals(0x03, rtuReply[1] & 0xFF);
        assertEquals(0x04, rtuReply[2] & 0xFF);
        assertTrue(BinderCommandRegistry.checkCrc(rtuReply, 7));
        int bits = ((rtuReply[4] & 0xFF))
                | ((rtuReply[3] & 0xFF) << 8)
                | ((rtuReply[6] & 0xFF) << 16)
                | ((rtuReply[5] & 0xFF) << 24);
        assertEquals(30f, Float.intBitsToFloat(bits), 0.001f);

        ByteArrayOutputStream tcpOut = new ByteArrayOutputStream();
        handle(service, mbap(0x1234, 1, pdu), tcpOut);
        byte[] mbapReply = tcpOut.toByteArray();
        assertEquals(13, mbapReply.length);
        assertEquals(0x12, mbapReply[0] & 0xFF);
        assertEquals(0x34, mbapReply[1] & 0xFF);
        assertEquals(7, ((mbapReply[4] & 0xFF) << 8) | (mbapReply[5] & 0xFF));
        assertEquals(1, mbapReply[6] & 0xFF);
        assertEquals(0x03, mbapReply[7] & 0xFF);
    }

    @Test
    @DisplayName("Binder: SetHC/SetT и битовое чтение меняют состояние эмулятора")
    void binderWriteAndBitReadFrames() throws Exception {
        handle(service, rtu(1, new byte[]{0x06, 0x00, 0x03, 0x00, 0x01}), out);
        assertTrue(emulator.isHumidityControlOn());
        assertEquals(8, out.size());
        assertEquals(0x06, out.toByteArray()[1] & 0xFF);

        // Используем реальный формат кадра клиента Binder: SetT (0x10, 0x11A9, 2 regs)
        byte[] setTempPdu = Arrays.copyOfRange(BinderCommandRegistry.buildSetTemperatureFrame(1, 42.5f), 1, 13);
        ByteArrayOutputStream setOut = new ByteArrayOutputStream();
        handle(service, rtu(1, setTempPdu), setOut);
        assertEquals(42.5f, emulator.getSetpoint(), 0.001);
        assertEquals(8, setOut.size());

        ByteArrayOutputStream forceOut = new ByteArrayOutputStream();
        handle(service, rtu(1, new byte[]{0x0F, 1, 2, 3}), forceOut);
        assertEquals(7, forceOut.size());

        ByteArrayOutputStream bitsOut = new ByteArrayOutputStream();
        handle(service, rtu(1, new byte[]{0x01, 0, 0, 0, 8}), bitsOut);
        byte[] bits = bitsOut.toByteArray();
        assertEquals(6, bits.length);
        assertEquals(1, bits[2] & 0xFF);
        assertEquals(0x03, bits[3] & 0x03); // бит готовности + влажность
    }

    @Test
    @DisplayName("Binder: неизвестная функция по политике отвечает исключением или молчит")
    void binderUnknownFunctionPolicy() throws Exception {
        byte[] frame = rtu(1, new byte[]{0x55, 0x00, 0x00});

        service.setAnswerUnknownFunction(false);
        assertFalse(service.isAnswerUnknownFunction());
        handle(service, frame, out);
        assertEquals(0, out.size());

        service.setAnswerUnknownFunction(true);
        handle(service, frame, out);
        byte[] reply = out.toByteArray();
        assertEquals(5, reply.length);
        assertEquals(0xD5, reply[1] & 0xFF);
        assertEquals(0x01, reply[2] & 0xFF);

        service.setIdleTimeoutMs(-7);
        assertEquals(0, service.getIdleTimeoutMs());
        service.setIdleTimeoutMs(500);
        assertEquals(500, service.getIdleTimeoutMs());
    }

    @Test
    @DisplayName("Binder: слушатели логов/подключений и счётчики трассировки")
    void binderListenersAndTraceCounters() throws Exception {
        StringBuilder logs = new StringBuilder();
        StringBuilder traceSink = new StringBuilder();
        List<Boolean> connections = new ArrayList<>();
        service.addLogListener(logs::append);
        service.addLogListener(s -> {
            throw new IllegalStateException("слушатель не должен ронять эмулятор");
        });
        service.addConnectionListener(connections::add);
        service.trace().addListener(traceSink::append);

        invoke(service, "fireLog", new Class<?>[]{String.class}, (Object) "hello");
        invoke(service, "fireConnection", new Class<?>[]{boolean.class}, Boolean.TRUE);
        service.trace().rx(new byte[]{0x01, 0x02}, 0, 2, "#1");
        service.trace().tx(new byte[]{0x03});

        assertTrue(logs.toString().contains("hello"));
        assertEquals(List.of(true), connections);
        assertEquals(2, service.trace().rxBytes());
        assertEquals(1, service.trace().txBytes());
        assertEquals(1, service.trace().rxPackets());
        assertEquals(1, service.trace().txPackets());
        assertTrue(traceSink.toString().contains("01 02"));
        assertEquals("", service.trace().wireFileName());
    }

    @Test
    @DisplayName("Binder: drainPending разбирает несколько кадров и оставляет обрезанный хвост")
    void binderDrainPending() throws Exception {
        byte[] request = rtu(1, new byte[]{0x03, 0x11, (byte) 0xA9, 0x00, 0x02});
        ByteArrayOutputStream pending = new ByteArrayOutputStream();
        pending.write(request);
        pending.write(request);
        Class<?>[] types = {ByteArrayOutputStream.class, OutputStream.class, int.class};

        invoke(service, "drainPending", types, pending, out, 7);

        assertEquals(18, out.size());
        assertEquals(0, pending.size());

        byte[] truncated = Arrays.copyOf(request, request.length - 1);
        ByteArrayOutputStream tail = new ByteArrayOutputStream();
        tail.write(truncated);
        out.reset();
        invoke(service, "drainPending", types, tail, out, 7);
        assertEquals(0, out.size());
        assertEquals(truncated.length, tail.size());
    }
}
