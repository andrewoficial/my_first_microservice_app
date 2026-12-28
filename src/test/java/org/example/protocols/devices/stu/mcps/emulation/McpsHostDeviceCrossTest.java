package org.example.protocols.devices.stu.mcps.emulation;

import com.fazecast.jSerialComm.SerialPort;
import org.example.protocols.devices.stu.mcps.AsyncLogger;
import org.example.protocols.devices.stu.mcps.control.McpsCommunicationService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Кросс-тест «хост ↔ прибор» через виртуальный нуль-модем, без COM-порта:
 * то, что {@link McpsCommunicationService} пишет в порт, попадает в
 * {@link McpsDeviceModel}; то, что модель отвечает, — приходит хосту.
 * Обе стороны протокола должны соглашаться: команды хоста валидны для модели,
 * ответы модели удовлетворяют ожиданиям хоста (OK, префиксы).
 */
class McpsHostDeviceCrossTest {

    private McpsCommunicationService host;
    private McpsDeviceModel device;

    @BeforeEach
    void setUp() throws Exception {
        device = new McpsDeviceModel();
        host = new McpsCommunicationService(mock(AsyncLogger.class));
        setField(host, "connected", true);
        setField(host, "serialPort", virtualNullModem());
        startSenderThread();
    }

    private void startSenderThread() throws Exception {
        Method method = McpsCommunicationService.class.getDeclaredMethod("startSenderThread");
        method.setAccessible(true);
        method.invoke(host);
    }

    @AfterEach
    void tearDown() {
        host.shutdown();
        device.shutdown();
    }

    /**
     * Нуль-модем: writeBytes хоста (команда + CR/LF) → model.respond;
     * ответ модели → handleIncoming хоста.
     */
    private SerialPort virtualNullModem() {
        SerialPort port = mock(SerialPort.class);
        when(port.isOpen()).thenReturn(true);
        when(port.writeBytes(any(byte[].class), anyInt())).thenAnswer(inv -> {
            byte[] bytes = inv.getArgument(0);
            String line = new String(bytes, StandardCharsets.US_ASCII).trim();
            String response = device.respond(line);
            if (response != null) {
                feedHost((response + "\r\n").getBytes(StandardCharsets.US_ASCII));
            }
            return bytes.length;
        });
        return port;
    }

    private void feedHost(byte[] data) throws Exception {
        Method method = McpsCommunicationService.class
                .getDeclaredMethod("handleIncoming", byte[].class);
        method.setAccessible(true);
        method.invoke(host, data);
    }

    private void setField(Object target, String name, Object value) throws Exception {
        Field field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        field.set(target, value);
    }

    // ------------------------------------------------------------------
    // Сценарии
    // ------------------------------------------------------------------

    @Test
    @DisplayName("sync-запись выхода: хост ждёт @WR01 OK, модель отвечает — обе стороны согласны")
    void syncWriteAgrees() {
        assertTrue(host.writeOutputSync(1, true, 0, 2000), "модель должна ответить @WR01 OK");
        assertTrue(device.isChannelOn(1), "модель включила канал");
    }

    @Test
    @DisplayName("импульс: sync-запись проходит, модель гасит канал по длительности")
    void pulseTurnsOffOnDeviceSide() throws Exception {
        assertTrue(host.writeOutputSync(2, true, 80, 2000));
        assertTrue(device.isChannelOn(2));

        Thread.sleep(200);
        assertFalse(device.isChannelOn(2), "модель должна погасить импульс сама");
    }

    @Test
    @DisplayName("чтение выхода: ответ модели @RA0x 1 синхронизируется с состоянием после @WR")
    void readOutputAgreesWithState() throws Exception {
        host.writeOutput(3, true, 0);

        CountDownLatch received = new CountDownLatch(1);
        host.addResponseListener(line -> {
            if (line.startsWith("@RA03") && line.contains("1")) {
                received.countDown();
            }
        });
        host.readOutput(3);
        assertTrue(received.await(2, TimeUnit.SECONDS),
                "модель должна ответить @RA03 1 на включённый канал");
    }

    @Test
    @DisplayName("чтение режима и портов: команды хоста валидны для модели")
    void readModeAndPortsAgree() throws Exception {
        CountDownLatch all = new CountDownLatch(3);
        host.addResponseListener(line -> {
            if (line.startsWith("@RAMD") || line.startsWith("@RAIN") || line.startsWith("@RAOU")) {
                all.countDown();
            }
        });
        host.readMode();
        host.readAllInputs();
        host.readAllOutputs();
        assertTrue(all.await(2, TimeUnit.SECONDS));
    }

    @Test
    @DisplayName("синхронный импульс по длительности: @WR01 1,60 OK, затем автогашение")
    void syncPulseThenAutoOff() throws Exception {
        assertTrue(host.writeOutputSync(1, true, 60, 2000));
        assertTrue(device.isChannelOn(1));

        Thread.sleep(200);
        assertFalse(device.isChannelOn(1));
    }
}
