package org.example.core.curve;

import com.fazecast.jSerialComm.SerialPort;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.text.DecimalFormatSymbols;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Queue;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Фиксирует текущий обмен Curve Handler с ECT TC290. Поведение не «исправляется»:
 * им пользуется заказчик, а живого прибора в этих тестах нет.
 */
class CurveDeviceCommanderCharacterizationTest {

    private static final String ACCEPTED_ID =
            "ECT,MODEL290,SN2307,Ver1.01/ECT,MODEL2901,SN1234,Ver1.00";

    @Test
    @DisplayName("закрытый порт: пинг текстом, список null, запись отказывается")
    void closedPortRefusesTraffic() throws Exception {
        CurveDeviceCommander commander = new CurveDeviceCommander(closedPort());

        assertEquals("Порт не инициализирован", commander.pingDevice());
        assertNull(commander.getListOfCurvesInDevice(progress -> {
        }));
        CurveData curve = consistentCurve(1.5, 100.25);
        Exception ex = assertThrows(Exception.class,
                () -> commander.writeCurveToDevice(curve, 21, progress -> {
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
        for (int slot = 1; slot <= 64; slot++) {
            String answer = "Name,,2,0,1";
            if (slot == 1) {
                answer = "GD97,G20109,2,325.0000,1";
            } else if (slot == 2) {
                answer = "too-short";
            } else if (slot == 20) {
                answer = "STD,SN20,2,10.9,0";
            } else if (slot == 21) {
                answer = "USR,SN21,2,+800.9000,1";
            } else if (slot == 22) {
                answer = "USR,SN22,99,10,1";
            }
            port.respond(answer + "\r");
        }
        List<Integer> progress = new ArrayList<>();
        CurveDeviceCommander commander = new CurveDeviceCommander(port.port);

        List<CurveMetaData> curves = commander.getListOfCurvesInDevice(progress::add);

        assertEquals(64, port.written.size());
        assertEquals("CRVHDR? 1\r", port.written.get(0));
        assertEquals("CRVHDR? 64\r", port.written.get(63));
        assertEquals(3, curves.size());

        CurveMetaData first = curves.get(0);
        assertEquals("GD97", first.getSensorModel());
        assertEquals("G20109", first.getSerialNumber());
        assertEquals(CurveDataTypes.V_V_K, first.getDataFormat());
        assertEquals(325, first.getSetPointLimit());
        assertEquals(1, first.getNumberInDeviceMemory());
        assertEquals(Boolean.FALSE, first.getIsUserCurve());

        CurveMetaData standard = curves.get(1);
        assertEquals(20, standard.getNumberInDeviceMemory());
        assertEquals(10, standard.getSetPointLimit());
        assertEquals(Boolean.FALSE, standard.getIsUserCurve());

        CurveMetaData user = curves.get(2);
        assertEquals(21, user.getNumberInDeviceMemory());
        assertEquals(800, user.getSetPointLimit());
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
                commander.readCurveFromDevice(21, progress::add);

        assertEquals(List.of("CRVPT? 21,1\r", "CRVPT? 21,2\r", "CRVPT? 21,3\r"), exact.written);
        assertEquals(1, points.size());
        assertEquals(1.25, points.get(0).getKey());
        assertEquals(100.5, points.get(0).getValue());
        assertEquals(List.of(0), progress);

        ScriptedPort numericZero = new ScriptedPort();
        numericZero.respond("0.0,0.0");
        List<Map.Entry<Double, Double>> withZero =
                new CurveDeviceCommander(numericZero.port).readCurveFromDevice(21, value -> {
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
        CurveData curve = consistentCurve(1.5, 100.25);
        List<Map.Entry<Double, Double>> live = curve.getCurvePoints();
        List<Integer> progress = new ArrayList<>();

        commander.writeCurveToDevice(curve, 21, value -> {
            assertTrue(commander.isInSendingProcess());
            progress.add(value);
        });

        assertFalse(commander.isInSendingProcess());
        assertEquals(List.of(49, 99, 100), progress);
        assertEquals(2, live.size());
        assertEquals(0.0, live.get(1).getKey());
        assertEquals(0.0, live.get(1).getValue());

        char decimal = DecimalFormatSymbols.getInstance().getDecimalSeparator();
        assertEquals(List.of(
                "CRVPT 21,1,1.50000,100.2500\n",
                "CRVPT 21,2,0.00000,0.0000\n",
                "CRVHDR 21,GD97-BPI,G20109,2,325" + decimal + "000,1\n"), port.written);
        assertTrue(port.written.get(0).contains("1.50000"));

        commander.writeCurveToDevice(curve, 21, value -> {
        });
        assertEquals(3, live.size());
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
                new CurveDeviceCommander(port.port).readCurveFromDevice(4, value -> {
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
        meta.setSetPointLimit(325);
        meta.setNumberOfBreakpoints(160);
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
