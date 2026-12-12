package org.example.core.curve;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.nio.charset.StandardCharsets;
import java.text.DecimalFormatSymbols;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Queue;

import com.fazecast.jSerialComm.SerialPort;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Текущий обмен Curve Handler с ECT TC290. */
class CurveDeviceCommanderCharacterizationTest {
    private static final double POINT_VOLTS = 1.5;
    private static final double POINT_KELVIN = 100.25;
    private static final double READ_VOLTS = 1.25;
    private static final double READ_KELVIN = 100.5;
    private static final int ADDRESS = 21;
    private static final int EMPTY_ADDRESS = 4;
    private static final int LIST_SLOTS = 64;
    private static final int LAST_SLOT_INDEX = 63;
    private static final int STANDARD_SLOT = 20;
    private static final int USER_SLOT = 21;
    private static final int BAD_SLOT = 22;
    private static final int KEPT_CURVES = 3;
    private static final int APPENDED_POINTS = 3;
    private static final int SET_POINT = 325;
    private static final int LOW_LIMIT = 10;
    private static final int HIGH_LIMIT = 800;
    private static final int BREAKPOINTS = 160;
    private static final int PROGRESS_FIRST = 49;
    private static final int PROGRESS_MID = 99;
    private static final int PROGRESS_DONE = 100;

    private static final String ACCEPTED_ID =
            "ECT,MODEL290,SN2307,Ver1.01/ECT,MODEL2901,SN1234,Ver1.00";

    @Test
    @DisplayName("закрытый порт: пинг текстом, список null, запись отказывается")
    void closedPortRefusesTraffic() throws Exception {
        CurveDeviceCommander commander = new CurveDeviceCommander(closedPort());

        assertEquals("Порт не инициализирован", commander.pingDevice());
        assertNull(commander.getListOfCurvesInDevice(progress -> {
        }));
        CurveData curve = consistentCurve(POINT_VOLTS, POINT_KELVIN);
        Exception ex = assertThrows(Exception.class,
                () -> commander.writeCurveToDevice(curve, ADDRESS, progress -> {
                }));
        assertEquals("Порт не инициализирован", ex.getMessage());
        assertFalse(commander.isInSendingProcess());
        assertEquals(1, curve.getCurvePoints().size());
    }

    @Test
    @DisplayName("*IDN? уходит с CR и принимается только склеенная пара идентификаторов")
    void pingAcceptsOnlyJoinedIdentity() throws Exception {
        ScriptedPort port = new ScriptedPort();
        port.respond(ACCEPTED_ID + "\r");
        CurveDeviceCommander commander = new CurveDeviceCommander(port.port);

        assertEquals("Прибор обнаружен", commander.pingDevice());
        assertEquals("*IDN?\r", port.written.get(0));

        port.written.clear();
        port.respond(ACCEPTED_ID.toLowerCase(Locale.ROOT));
        assertEquals("Прибор обнаружен", commander.pingDevice());

        port.respond("ECT,MODEL290,SN2307,Ver1.01");
        assertEquals(" Прибор не обнаружен (неверный ответ)", commander.pingDevice());

        port.respond(ACCEPTED_ID.replace(",", ", "));
        assertEquals("Прибор обнаружен", commander.pingDevice());

        port.respond("\r\n");
        assertEquals("Нет ответа от прибора", commander.pingDevice());
    }

    @Test
    @DisplayName("ошибка writeBytes на пинге возвращается текстом, список обрывается в null")
    void writeFailureSurfacedAsTextOrNull() throws Exception {
        SerialPort port = mock(SerialPort.class);
        when(port.isOpen()).thenReturn(true);
        when(port.writeBytes(any(byte[].class), anyInt())).thenThrow(new RuntimeException("down"));
        CurveDeviceCommander commander = new CurveDeviceCommander(port);

        assertTrue(commander.pingDevice().startsWith("Ошибка 002. Команда не отправлена."));
        assertNull(commander.getListOfCurvesInDevice(progress -> {
        }));
    }

    @Test
    @DisplayName("список CRVHDR? 1..64: пустой серийник и битый формат пропускаются, плюс срезается")
    void curveListKeepsCurrentParsing() throws Exception {
        ScriptedPort port = new ScriptedPort();
        for (int slot = 1; slot <= LIST_SLOTS; slot++) {
            String answer = "Name,,2,0,1";
            if (slot == 1) {
                answer = "GD97,G20109,2,325.0000,1";
            }
            else if (slot == 2) {
                answer = "too-short";
            }
            else if (slot == STANDARD_SLOT) {
                answer = "STD,SN20,2,10.9,0";
            }
            else if (slot == USER_SLOT) {
                answer = "USR,SN21,2,+800.9000,1";
            }
            else if (slot == BAD_SLOT) {
                answer = "USR,SN22,99,10,1";
            }
            port.respond(answer + "\r");
        }
        List<Integer> progress = new ArrayList<>();
        CurveDeviceCommander commander = new CurveDeviceCommander(port.port);

        List<CurveMetaData> curves = commander.getListOfCurvesInDevice(progress::add);

        assertEquals(LIST_SLOTS, port.written.size());
        assertEquals("CRVHDR? 1\r", port.written.get(0));
        assertEquals("CRVHDR? 64\r", port.written.get(LAST_SLOT_INDEX));
        assertEquals(KEPT_CURVES, curves.size());

        CurveMetaData first = curves.get(0);
        assertEquals("GD97", first.getSensorModel());
        assertEquals("G20109", first.getSerialNumber());
        assertEquals(CurveDataTypes.V_V_K, first.getDataFormat());
        assertEquals(SET_POINT, first.getSetPointLimit());
        assertEquals(1, first.getNumberInDeviceMemory());
        assertEquals(Boolean.FALSE, first.getIsUserCurve());

        CurveMetaData standard = curves.get(1);
        assertEquals(STANDARD_SLOT, standard.getNumberInDeviceMemory());
        assertEquals(LOW_LIMIT, standard.getSetPointLimit());
        assertEquals(Boolean.FALSE, standard.getIsUserCurve());

        CurveMetaData user = curves.get(2);
        assertEquals(USER_SLOT, user.getNumberInDeviceMemory());
        assertEquals(HIGH_LIMIT, user.getSetPointLimit());
        assertEquals("1", user.getTemperatureCoefficient());
        assertEquals(Boolean.TRUE, user.getIsUserCurve());
        assertFalse(progress.isEmpty());
    }

    @Test
    @DisplayName("чтение CRVPT?: точный нулевой маркер не входит в точки, 0.0,0.0 входит и останавливает")
    void readCurveEndMarkers() throws Exception {
        ScriptedPort exact = new ScriptedPort();
        exact.respond("1.25000,100.5000\r");
        exact.respond("oops");
        exact.respond("0.000000,0.000000");
        CurveDeviceCommander commander = new CurveDeviceCommander(exact.port);
        List<Integer> progress = new ArrayList<>();

        List<Map.Entry<Double, Double>> points =
                commander.readCurveFromDevice(ADDRESS, progress::add);

        assertEquals(List.of("CRVPT? 21,1\r", "CRVPT? 21,2\r", "CRVPT? 21,3\r"), exact.written);
        assertEquals(1, points.size());
        assertEquals(READ_VOLTS, points.get(0).getKey());
        assertEquals(READ_KELVIN, points.get(0).getValue());
        assertEquals(List.of(0), progress);

        ScriptedPort numericZero = new ScriptedPort();
        numericZero.respond("0.0,0.0");
        List<Map.Entry<Double, Double>> withZero =
                new CurveDeviceCommander(numericZero.port).readCurveFromDevice(ADDRESS, value -> {
                });
        assertEquals(1, withZero.size());
        assertEquals(0.0, withZero.get(0).getKey());
        assertEquals(0.0, withZero.get(0).getValue());
    }

    @Test
    @DisplayName("запись: точки с LF и точкой, заголовок в локали JVM и коэффициентом 1, список мутирует")
    void writeAppendsTerminatorAndUsesSplitLineEndings() throws Exception {
        ScriptedPort port = new ScriptedPort();
        CurveDeviceCommander commander = new CurveDeviceCommander(port.port);
        CurveData curve = consistentCurve(POINT_VOLTS, POINT_KELVIN);
        List<Map.Entry<Double, Double>> live = curve.getCurvePoints();
        List<Integer> progress = new ArrayList<>();

        commander.writeCurveToDevice(curve, ADDRESS, value -> {
            assertTrue(commander.isInSendingProcess());
            progress.add(value);
        });

        assertFalse(commander.isInSendingProcess());
        assertEquals(List.of(PROGRESS_FIRST, PROGRESS_MID, PROGRESS_DONE), progress);
        assertEquals(2, live.size());
        assertEquals(0.0, live.get(1).getKey());
        assertEquals(0.0, live.get(1).getValue());

        char decimal = DecimalFormatSymbols.getInstance().getDecimalSeparator();
        assertEquals(List.of(
                "CRVPT 21,1,1.50000,100.2500\n",
                "CRVPT 21,2,0.00000,0.0000\n",
                "CRVHDR 21,GD97-BPI,G20109,2,325" + decimal + "000,1\n"), port.written);
        assertTrue(port.written.get(0).contains("1.50000"));

        commander.writeCurveToDevice(curve, ADDRESS, value -> {
        });
        assertEquals(APPENDED_POINTS, live.size());
        assertEquals(0.0, live.get(2).getKey());
    }

    @Test
    @DisplayName("SLEEP, WAKEUP и STATE? уходят с LF; состояние читается по коду")
    void sleepWakeAndState() throws Exception {
        ScriptedPort port = new ScriptedPort();
        port.respond("");
        port.respond("");
        port.respond("2\r\n");
        CurveDeviceCommander commander = new CurveDeviceCommander(port.port);

        commander.sendSleep();
        commander.sendWakeUp();
        assertEquals(StateWords.RNG, commander.getState());
        assertEquals(List.of("SLEEP\n", "WAKEUP\n", "STATE?\n"), port.written);
    }

    @Test
    @DisplayName("пустой ответ чтения — пустой список, а не исключение")
    void emptyReadReturnsNoPoints() throws Exception {
        ScriptedPort port = new ScriptedPort();
        List<Map.Entry<Double, Double>> points =
                new CurveDeviceCommander(port.port).readCurveFromDevice(EMPTY_ADDRESS, value -> {
                });

        assertTrue(points.isEmpty());
        assertEquals("CRVPT? 4,1\r", port.written.get(0));
    }

    private static SerialPort closedPort() {
        SerialPort port = mock(SerialPort.class);
        when(port.isOpen()).thenReturn(false);
        return port;
    }

    private static CurveData consistentCurve(double volts, double kelvin) {
        CurveMetaData meta = new CurveMetaData();
        meta.setSensorModel("GD97-BPI");
        meta.setSerialNumber("G20109");
        meta.setDataFormat(CurveDataTypes.V_V_K);
        meta.setSetPointLimit(SET_POINT);
        meta.setNumberOfBreakpoints(BREAKPOINTS);
        CurveData curve = new CurveData();
        curve.setCurveMetaData(meta);
        curve.addCurvePoint(volts, kelvin);
        return curve;
    }

    /**
     * Порт отдаёт очередной ответ после writeBytes и съедает его первым readBytes,
     * как буфер jSerialComm. Лишние readBytes в цикле командира буфер не затирают.
     */
    private static final class ScriptedPort {
        private final SerialPort port = mock(SerialPort.class);
        private final Queue<byte[]> script = new ArrayDeque<>();
        private final List<String> written = new ArrayList<>();
        private byte[] pending;
        private int offset;

        private ScriptedPort() throws Exception {
            when(port.isOpen()).thenReturn(true);
            when(port.writeBytes(any(byte[].class), anyInt())).thenAnswer(invocation -> {
                byte[] data = invocation.getArgument(0);
                int length = invocation.getArgument(1);
                written.add(new String(data, 0, length, StandardCharsets.US_ASCII));
                byte[] next = script.poll();
                pending = next == null ? new byte[0] : next;
                offset = 0;
                return length;
            });
            when(port.bytesAvailable()).thenAnswer(invocation ->
                    pending == null ? 0 : pending.length - offset);
            when(port.readBytes(any(byte[].class), anyInt())).thenAnswer(invocation -> {
                byte[] buffer = invocation.getArgument(0);
                int requested = invocation.getArgument(1);
                if (pending == null || offset >= pending.length) {
                    return 0;
                }
                int count = Math.min(requested, pending.length - offset);
                System.arraycopy(pending, offset, buffer, 0, count);
                offset += count;
                return count;
            });
        }

        private void respond(String text) {
            script.add(text.getBytes(StandardCharsets.US_ASCII));
        }
    }
}
