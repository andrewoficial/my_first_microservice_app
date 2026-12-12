package org.example.protocols.devices.belead.emulation;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

import com.fazecast.jSerialComm.SerialPort;
import lombok.extern.slf4j.Slf4j;
import org.example.services.utilites.MyUtilities;

/**
 * COM-транспорт эмулятора BeLead (бинарный протокол, 38400 8N1).
 *
 * <p>Читает кадры запросов через {@link BeLeadRequestAssembler}, передаёт их
 * {@link BeLeadResponder} и отправляет ответ байтами без текстовых окончаний.
 */
@Slf4j
public final class BeLeadEmulationService {

    public static final int DEFAULT_BAUD = 38400;

    private static final int READ_TIMEOUT_MS = 50;

    private final BeLeadResponder responder;
    private final BeLeadRequestAssembler assembler = new BeLeadRequestAssembler();

    private SerialPort port;
    private volatile boolean running = false;
    private Thread readerThread;

    private final List<Consumer<String>> logListeners = new CopyOnWriteArrayList<>();
    private final List<Consumer<byte[]>> requestListeners = new CopyOnWriteArrayList<>();
    private final List<Consumer<byte[]>> responseListeners = new CopyOnWriteArrayList<>();

    public BeLeadEmulationService(BeLeadResponder responder) {
        this.responder = responder;
    }

    public synchronized boolean openPort(String portName, int baudRate) {
        if (port != null && port.isOpen()) {
            closePort();
        }
        int baud = baudRate > 0 ? baudRate : DEFAULT_BAUD;

        port = SerialPort.getCommPort(portName);
        port.setBaudRate(baud);
        port.setNumDataBits(8);
        port.setNumStopBits(SerialPort.ONE_STOP_BIT);
        port.setParity(SerialPort.NO_PARITY);
        port.setFlowControl(SerialPort.FLOW_CONTROL_DISABLED);
        port.setComPortTimeouts(SerialPort.TIMEOUT_READ_SEMI_BLOCKING, READ_TIMEOUT_MS, 0);

        if (!port.openPort()) {
            log.error("BeLeadEmu: не удалось открыть порт {}", portName);
            return false;
        }
        // На Windows настройки иногда сбрасываются после openPort().
        port.setBaudRate(baud);
        port.setNumDataBits(8);
        port.setNumStopBits(SerialPort.ONE_STOP_BIT);
        port.setParity(SerialPort.NO_PARITY);

        assembler.reset();
        running = true;
        startReader();
        log.info("BeLeadEmu: порт открыт {} @ {} 8N1", portName, baud);
        return true;
    }

    public boolean isConnected() {
        return running && port != null && port.isOpen();
    }

    public synchronized void closePort() {
        running = false;
        readerThread = null;
        if (port != null && port.isOpen()) {
            port.closePort();
        }
        port = null;
        assembler.reset();
    }

    public void addLogListener(Consumer<String> listener) {
        logListeners.add(listener);
    }

    public void removeLogListener(Consumer<String> listener) {
        logListeners.remove(listener);
    }

    public void addRequestListener(Consumer<byte[]> listener) {
        requestListeners.add(listener);
    }

    public void removeRequestListener(Consumer<byte[]> listener) {
        requestListeners.remove(listener);
    }

    public void addResponseListener(Consumer<byte[]> listener) {
        responseListeners.add(listener);
    }

    public void removeResponseListener(Consumer<byte[]> listener) {
        responseListeners.remove(listener);
    }

    private void startReader() {
        Thread thread = new Thread(this::readLoop, "BeLeadEmu-Reader");
        thread.setDaemon(true);
        readerThread = thread;
        thread.start();
    }

    private void readLoop() {
        Thread self = Thread.currentThread();
        SerialPort myPort = port;
        byte[] chunk = new byte[256];
        while (running && readerThread == self && myPort != null && myPort.isOpen()) {
            try {
                int read = myPort.readBytes(chunk, chunk.length);
                if (read <= 0) {
                    continue;
                }
                for (byte[] frame : assembler.feed(copyOf(chunk, read))) {
                    handleFrame(frame);
                }
            }
            catch (Exception e) {
                if (running && readerThread == self) {
                    log.error("BeLeadEmu read error", e);
                }
            }
        }
    }

    private void handleFrame(byte[] request) {
        String hexRequest = MyUtilities.bytesToHexString(request);
        log.info("BeLeadEmu RX: {}", hexRequest);
        notifyBytes(requestListeners, request, "request listener");
        emitLog("→ " + responder.describeRequest(request) + "  |  " + hexRequest);

        byte[] response = responder.process(request);
        if (response == null || response.length == 0) {
            return;
        }
        SerialPort current = port;
        if (current != null && current.isOpen()) {
            current.writeBytes(response, response.length);
        }
        String hexResponse = MyUtilities.bytesToHexString(response);
        log.info("BeLeadEmu TX: {}", hexResponse);
        notifyBytes(responseListeners, response, "response listener");
        emitLog("← " + hexResponse);
    }

    private void emitLog(String line) {
        for (Consumer<String> listener : logListeners) {
            try {
                listener.accept(line);
            }
            catch (Exception ex) {
                log.warn("BeLeadEmu log listener error: {}", ex.getMessage());
            }
        }
    }

    private void notifyBytes(List<Consumer<byte[]>> listeners, byte[] data, String name) {
        for (Consumer<byte[]> listener : listeners) {
            try {
                listener.accept(data.clone());
            }
            catch (Exception ex) {
                log.warn("BeLeadEmu {} error: {}", name, ex.getMessage());
            }
        }
    }

    private static byte[] copyOf(byte[] source, int length) {
        byte[] result = new byte[length];
        System.arraycopy(source, 0, result, 0, length);
        return result;
    }
}
