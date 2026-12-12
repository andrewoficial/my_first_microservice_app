package org.example.protocols.devices.belead.control;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

import com.fazecast.jSerialComm.SerialPort;
import lombok.extern.slf4j.Slf4j;

/**
 * Хост-сторона протокола BeLead для панели управления: открывает COM,
 * отправляет кадры реестра и собирает ответы датчика (DAT произвольной длины
 * и короткие ACK/NAK).
 *
 * <p>Сборка ответа: если в буфере {@code A5 1A <len>} — ждём ровно
 * {@code 3 + len + 4} байт; если {@code A5 16}/<code>A5 19</code> — ждём
 * 6 байт (формат ACK/NAK нашего стека и датчика BLDM).
 */
@Slf4j
public final class BeLeadHostService {

    public static final int DEFAULT_BAUD = 38400;

    private static final int READ_TIMEOUT_MS = 50;

    private SerialPort port;
    private volatile boolean running = false;
    private Thread readerThread;
    private final List<Byte> rxBuffer = new java.util.ArrayList<>(4096);

    private final List<Consumer<byte[]>> frameListeners = new CopyOnWriteArrayList<>();
    private final List<Consumer<String>> logListeners = new CopyOnWriteArrayList<>();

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
            log.error("BeLeadHost: не удалось открыть порт {}", portName);
            return false;
        }
        port.setBaudRate(baud);
        port.setNumDataBits(8);
        port.setNumStopBits(SerialPort.ONE_STOP_BIT);
        port.setParity(SerialPort.NO_PARITY);

        synchronized (rxBuffer) {
            rxBuffer.clear();
        }
        running = true;
        Thread thread = new Thread(this::readLoop, "BeLeadHost-Reader");
        thread.setDaemon(true);
        readerThread = thread;
        thread.start();
        log.info("BeLeadHost: порт открыт {} @ {} 8N1", portName, baud);
        emitLog("Порт открыт: " + portName + " @ " + baud + " 8N1");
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
        synchronized (rxBuffer) {
            rxBuffer.clear();
        }
    }

    public synchronized boolean send(byte[] frame) {
        SerialPort current = port;
        if (current == null || !current.isOpen()) {
            return false;
        }
        boolean ok = current.writeBytes(frame, frame.length) >= 0;
        if (!ok) {
            log.warn("BeLeadHost: ошибка записи {} байт", frame.length);
        }
        return ok;
    }

    public void addFrameListener(Consumer<byte[]> listener) {
        frameListeners.add(listener);
    }

    public void removeFrameListener(Consumer<byte[]> listener) {
        frameListeners.remove(listener);
    }

    public void addLogListener(Consumer<String> listener) {
        logListeners.add(listener);
    }

    public void removeLogListener(Consumer<String> listener) {
        logListeners.remove(listener);
    }

    private void readLoop() {
        Thread self = Thread.currentThread();
        SerialPort myPort = port;
        byte[] chunk = new byte[512];
        while (running && readerThread == self && myPort != null && myPort.isOpen()) {
            try {
                int read = myPort.readBytes(chunk, chunk.length);
                if (read > 0) {
                    append(chunk, read);
                    drain();
                }
            }
            catch (Exception e) {
                if (running && readerThread == self) {
                    log.error("BeLeadHost read error", e);
                }
            }
        }
    }

    private void append(byte[] chunk, int length) {
        synchronized (rxBuffer) {
            for (int i = 0; i < length; i++) {
                rxBuffer.add(chunk[i]);
            }
        }
    }

    private void drain() {
        while (true) {
            byte[] frame = tryExtract();
            if (frame == null) {
                return;
            }
            emit(frame);
        }
    }

    /**
     * Вырезает один полный ответ из буфера или возвращает null.
     * DAT: длина известна из заголовка; ACK/NAK: 6 байт (терпим и 3-байтовый NAK).
     */
    private byte[] tryExtract() {
        synchronized (rxBuffer) {
            while (!rxBuffer.isEmpty() && (rxBuffer.get(0) & 0xFF) != 0xA5) {
                rxBuffer.remove(0);
            }
            if (rxBuffer.size() < 3 || (rxBuffer.get(0) & 0xFF) != 0xA5) {
                return null;
            }
            int type = rxBuffer.get(1) & 0xFF;
            if (type == 0x1A) {
                int payloadLen = rxBuffer.get(2) & 0xFF;
                int total = 3 + payloadLen + 4;
                if (rxBuffer.size() < total) {
                    return null;
                }
                return cut(total);
            }
            if (type == 0x16 || type == 0x19) {
                int total = Math.min(rxBuffer.size(), 6);
                if (type == 0x19 && rxBuffer.size() >= 3 && rxBuffer.get(2) != 0x10) {
                    total = 3; // короткий NAK: A5 19 code
                }
                return cut(total);
            }
            rxBuffer.remove(0);
            return null;
        }
    }

    private byte[] cut(int total) {
        byte[] out = new byte[total];
        synchronized (rxBuffer) {
            for (int i = 0; i < total; i++) {
                out[i] = rxBuffer.get(i);
            }
            for (int i = 0; i < total; i++) {
                rxBuffer.remove(0);
            }
        }
        return out;
    }

    private void emit(byte[] frame) {
        String hex = toHex(frame);
        log.info("BeLeadHost RX: {}", hex);
        emitLog("← " + hex);
        for (Consumer<byte[]> listener : frameListeners) {
            try {
                listener.accept(frame.clone());
            }
            catch (Exception ex) {
                log.warn("BeLeadHost frame listener error: {}", ex.getMessage());
            }
        }
    }

    private void emitLog(String line) {
        for (Consumer<String> listener : logListeners) {
            try {
                listener.accept(line);
            }
            catch (Exception ex) {
                log.warn("BeLeadHost log listener error: {}", ex.getMessage());
            }
        }
    }

    private static String toHex(byte[] bytes) {
        StringBuilder sb = new StringBuilder();
        for (byte b : bytes) {
            if (sb.length() > 0) {
                sb.append(' ');
            }
            sb.append(String.format("%02X", b));
        }
        return sb.toString();
    }
}
