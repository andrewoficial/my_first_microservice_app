package org.example.gui.plugins.manifest;

import java.nio.charset.StandardCharsets;
import java.util.function.Consumer;

import com.fazecast.jSerialComm.SerialPort;
import com.fazecast.jSerialComm.SerialPortDataListener;
import com.fazecast.jSerialComm.SerialPortEvent;

/**
 * Line-based COM-линк для манифест-плагинов: отправка «строка + терминатор»,
 * разбор ответов по строкам. Терминатор берётся из манифеста
 * (у БКМ-4 — CR, у STU MCPS — CRLF), поэтому один линк обслуживает любые
 * текстовые протоколы.
 */
final class ManifestSerialLink {

    /** Скорость по умолчанию, если манифест/вызов не задал свою. */
    private static final int DEFAULT_BAUD = 9600;
    /** Стандартные параметры линии 8N1. */
    private static final int DEFAULT_DATA_BITS = 8;
    /** Таймаут чтения из порта, мс. */
    private static final int READ_TIMEOUT_MS = 100;
    /** Ограничение буфера приёма и объём, сохраняемый при очистке. */
    private static final int BUFFER_MAX = 2048;
    private static final int BUFFER_KEEP = 512;

    private SerialPort port;
    private Consumer<String> onLine;
    private String terminator = "\r";
    private final StringBuilder buffer = new StringBuilder(256);

    void setTerminator(String terminator) {
        if (terminator != null && !terminator.isEmpty()) {
            this.terminator = terminator;
        }
    }

    void setOnLine(Consumer<String> onLine) {
        this.onLine = onLine;
    }

    boolean open(String portName, int baud) {
        close();
        port = SerialPort.getCommPort(portName);
        port.setBaudRate(baud > 0 ? baud : DEFAULT_BAUD);
        port.setNumDataBits(DEFAULT_DATA_BITS);
        port.setNumStopBits(SerialPort.ONE_STOP_BIT);
        port.setParity(SerialPort.NO_PARITY);
        port.setComPortTimeouts(SerialPort.TIMEOUT_READ_SEMI_BLOCKING, READ_TIMEOUT_MS, 0);
        if (!port.openPort()) {
            port = null;
            return false;
        }
        port.addDataListener(new SerialPortDataListener() {
            @Override
            public int getListeningEvents() {
                return SerialPort.LISTENING_EVENT_DATA_AVAILABLE;
            }

            @Override
            public void serialEvent(SerialPortEvent event) {
                if (event.getEventType() != SerialPort.LISTENING_EVENT_DATA_AVAILABLE
                        || port == null) {
                    return;
                }
                byte[] data = new byte[port.bytesAvailable()];
                int read = port.readBytes(data, data.length);
                if (read > 0) {
                    handleIncoming(new String(data, 0, read, StandardCharsets.US_ASCII));
                }
            }
        });
        return true;
    }

    /** Отправка строки: терминатор из манифеста добавляется автоматически. */
    void send(String line) {
        if (port != null && port.isOpen() && line != null) {
            byte[] bytes = (line + terminator).getBytes(StandardCharsets.US_ASCII);
            port.writeBytes(bytes, bytes.length);
        }
    }

    private void handleIncoming(String chunk) {
        buffer.append(chunk);
        int index;
        while ((index = buffer.indexOf(terminator)) >= 0) {
            String line = buffer.substring(0, index).trim();
            buffer.delete(0, index + terminator.length());
            if (!line.isEmpty() && onLine != null) {
                onLine.accept(line);
            }
        }
        if (buffer.length() > BUFFER_MAX) {
            buffer.delete(0, buffer.length() - BUFFER_KEEP);
        }
    }

    boolean isConnected() {
        return port != null && port.isOpen();
    }

    void close() {
        if (port != null) {
            port.removeDataListener();
            port.closePort();
            port = null;
        }
        buffer.setLength(0);
    }
}
