package org.example.services.transport.ble;

import blecore.BleException;
import blecore.ConnInfo;
import blecore.NusConnection;
import blecore.NusListener;
import blecore.ScanDevice;
import lombok.extern.slf4j.Slf4j;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/**
 * Одно BLE-соединение по NUS (Nordic UART) поверх {@link BleTransportService}.
 * Фасад повторяет контракт COM-транспорта {@code KantserBleCommunicationService}:
 * ASCII-команды с CR-терминатором, ответ кадрируется по CR/LF либо по паузе
 * (idle gap), доставка через {@code Consumer}-слушатели.
 * <p>
 * Потоки: события ядра приходят на внутренних потоках ble-core; слушатели
 * вызываются там же — графический код обязан маршалировать в EDT сам.
 * {@link #connectByAddress} блокирует вызывающий поток до готовности NUS
 * (внутри — до 3 попыток ядра) — звать только из фонового потока.
 */
@Slf4j
public class BleLink {

    /** Таймаут ожидания onReady при подключении (3 попытки ядра с паузами). */
    private static final long CONNECT_TIMEOUT_MS = 45_000;
    /** Таймаут одной блокирующей записи NUS. */
    private static final long WRITE_TIMEOUT_MS = 2000;
    private static final long IDLE_FLUSH_MS = 280;
    private static final long MULTILINE_IDLE_FLUSH_MS = 800;

    private final BleTransportService transport;
    private final ScheduledExecutorService idleTimer =
            Executors.newSingleThreadScheduledExecutor(r -> {
                Thread t = new Thread(r, "BleLink-IdleFlush");
                t.setDaemon(true);
                return t;
            });

    private volatile NusConnection connection;
    private volatile String deviceId = "";
    private volatile String deviceAddress = "";
    private volatile String deviceName = "";
    private volatile boolean connected = false;
    private volatile boolean closed = false;
    private volatile boolean multilineMode = false;
    private volatile String lastError = null;
    private CountDownLatch readyLatch;

    private final ByteArrayOutputStream rxBuffer = new ByteArrayOutputStream();
    private final List<Consumer<String>> responseListeners = new CopyOnWriteArrayList<>();
    private final List<Consumer<byte[]>> dataListeners = new CopyOnWriteArrayList<>();
    private volatile Consumer<String> connectionStatusListener;

    public BleLink(BleTransportService transport) {
        this.transport = transport;
    }

    // --- подключение --------------------------------------------------------

    /**
     * Подключается к устройству из последнего скана по MAC-адресу.
     * Блокирует до onReady или ошибки. {@code false} — текст ошибки в {@link #getLastError()}.
     */
    public boolean connectByAddress(String address, long timeoutMs) {
        ScanDevice device = transport.findByAddress(address);
        if (device == null) {
            lastError = "устройство " + address + " не найдено — сначала выполните поиск BLE-устройств";
            return false;
        }
        return connect(device.id(), timeoutMs);
    }

    /**
     * Подключается по id устройства из скана. Блокирует до onReady или ошибки.
     * Готовность NUS: connect → дерево GATT → подписка TX (внутри ядра — до 3 попыток).
     */
    public boolean connect(String id, long timeoutMs) {
        disconnectInternal(false);
        closed = false;
        lastError = null;
        deviceId = id == null ? "" : id;
        readyLatch = new CountDownLatch(1);
        final CountDownLatch latch = readyLatch;
        notifyStatus("CONNECTING:" + (deviceAddress.isEmpty() ? deviceId : deviceAddress));

        try {
            connection = transport.openNus(deviceId, new LinkListener());
        } catch (RuntimeException e) {
            lastError = e.getMessage();
            log.error("BLE: не удалось начать подключение к {}: {}", deviceId, e.getMessage());
            notifyStatus("DISCONNECTED");
            return false;
        }

        try {
            if (!latch.await(Math.max(1000, timeoutMs), TimeUnit.MILLISECONDS)) {
                lastError = "устройство не ответило за " + timeoutMs + " мс";
                log.warn("BLE: таймаут подключения к {}", deviceId);
                disconnect();
                return false;
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            lastError = "подключение прервано";
            disconnect();
            return false;
        }
        return connected;
    }

    /** MAC-адрес устройства (заполняется при connectByAddress / успешном линке). */
    public String getDeviceAddress() {
        return deviceAddress;
    }

    public void setDeviceAddress(String address) {
        this.deviceAddress = address == null ? "" : address;
    }

    public void setDeviceName(String name) {
        this.deviceName = name == null ? "" : name;
    }

    public String getDeviceName() {
        return deviceName;
    }

    /** Последняя ошибка подключения/отправки (null — ошибок нет). */
    public String getLastError() {
        return lastError;
    }

    /** Краткая сводка по линку для UI: адрес · MTU · bond. */
    public String getLinkSummary() {
        NusConnection conn = connection;
        if (conn == null) {
            return deviceAddress;
        }
        try {
            ConnInfo info = conn.connInfo();
            String mtu = info.mtu() > 0 ? String.valueOf(info.mtu()) : "n/a";
            return info.address().isEmpty() ? deviceAddress : info.address()
                    + " · MTU " + mtu + (info.bonded() ? " · bonded" : "");
        } catch (RuntimeException e) {
            return deviceAddress;
        }
    }

    // --- приём/отправка -----------------------------------------------------

    /** Ответ, кадрированный в строку (как у COM-транспорта). */
    public void addResponseListener(Consumer<String> listener) {
        responseListeners.add(listener);
    }

    public void removeResponseListener(Consumer<String> listener) {
        responseListeners.remove(listener);
    }

    /** Сырые кадры (байты без CR/LF) — для протокольных коллекционеров. */
    public void addDataListener(Consumer<byte[]> listener) {
        dataListeners.add(listener);
    }

    public void removeDataListener(Consumer<byte[]> listener) {
        dataListeners.remove(listener);
    }

    /** Статусные сообщения: "CONNECTING:…", "CONNECTED:…", "LINKLOST", "DISCONNECTED". */
    public void setConnectionStatusListener(Consumer<String> listener) {
        this.connectionStatusListener = listener;
    }

    /**
     * Когда включено, CR/LF не завершают кадр — блок выдаётся целиком после паузы
     * (для многострочных ответов вида HELP).
     */
    public void setMultilineMode(boolean multilineMode) {
        boolean wasMultiline = this.multilineMode;
        this.multilineMode = multilineMode;
        if (wasMultiline && !multilineMode) {
            synchronized (rxBuffer) {
                if (rxBuffer.size() > 0) {
                    flushBuffer();
                }
            }
        }
    }

    /** Отправляет ASCII-команду, добавляя CR-терминатор. */
    public void sendCommand(String cmd) {
        if (cmd == null || cmd.isEmpty()) {
            return;
        }
        String frame = cmd.endsWith("\r") ? cmd : cmd + "\r";
        sendRaw(frame.getBytes(StandardCharsets.US_ASCII));
    }

    /**
     * Отправляет сырой кадр. При необходимости режет на части по MTU-3
     * (ядро не чанкует, а запись больше MTU молча теряется на WinRT).
     */
    public void sendRaw(byte[] payload) {
        NusConnection conn = connection;
        if (conn == null || !conn.isReady()) {
            log.warn("BLE: отправка при неготовом NUS-соединении, кадр отброшен");
            return;
        }
        int chunkLimit = mtuLimit(conn);
        try {
            if (payload.length <= chunkLimit) {
                conn.sendAndWait(payload, WRITE_TIMEOUT_MS);
            } else {
                int offset = 0;
                while (offset < payload.length) {
                    int len = Math.min(chunkLimit, payload.length - offset);
                    byte[] chunk = new byte[len];
                    System.arraycopy(payload, offset, chunk, 0, len);
                    conn.sendAndWait(chunk, WRITE_TIMEOUT_MS);
                    offset += len;
                }
            }
            log.info("BLE TX ({} байт): {}", payload.length,
                    new String(payload, StandardCharsets.ISO_8859_1).trim());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            lastError = "отправка прервана";
        } catch (BleException | IllegalStateException e) {
            lastError = e.getMessage();
            log.warn("BLE: ошибка отправки ({} байт): {}", payload.length, e.getMessage());
        }
    }

    /** Лимит одного NUS-письма: MTU-3 (ATT header), при неизвестном MTU — 20 байт. */
    private static int mtuLimit(NusConnection conn) {
        try {
            ConnInfo info = conn.connInfo();
            if (info != null && info.mtu() > 3) {
                return info.mtu() - 3;
            }
        } catch (RuntimeException ignored) {
            // сессия закрыта/линк умер — отправка всё равно упадёт ниже
        }
        return 20;
    }

    public boolean isConnected() {
        NusConnection conn = connection;
        return connected && conn != null && conn.isConnected();
    }

    // --- отключение ---------------------------------------------------------

    /** Закрывает соединение. Идемпотентен. */
    public void disconnect() {
        disconnectInternal(true);
    }

    private void disconnectInternal(boolean notify) {
        closed = true;
        connected = false;
        NusConnection conn = connection;
        connection = null;
        if (conn != null) {
            try {
                conn.close();
            } catch (RuntimeException e) {
                log.warn("BLE: ошибка закрытия NUS-соединения: {}", e.getMessage());
            }
        }
        synchronized (rxBuffer) {
            rxBuffer.reset();
        }
        CountDownLatch latch = readyLatch;
        if (latch != null) {
            latch.countDown(); // разбудить ждущий connect()
        }
        if (notify) {
            notifyStatus("DISCONNECTED");
        }
    }

    private void notifyStatus(String status) {
        Consumer<String> listener = connectionStatusListener;
        if (listener != null) {
            try {
                listener.accept(status);
            } catch (RuntimeException e) {
                log.warn("BLE: ошибка в connectionStatusListener: {}", e.getMessage());
            }
        }
    }

    // --- разбор кадров ------------------------------------------------------

    private void onReceive(byte[] data) {
        if (data == null || data.length == 0) {
            return;
        }
        synchronized (rxBuffer) {
            if (rxBuffer.size() > 4096) {
                rxBuffer.reset();
                log.warn("BLE: переполнение RX-буфера, сброс");
            }
            rxBuffer.write(data, 0, data.length);
            if (!multilineMode && containsLineBreak(data)) {
                flushBuffer();
            } else {
                scheduleFlush(multilineMode ? MULTILINE_IDLE_FLUSH_MS : IDLE_FLUSH_MS);
            }
        }
    }

    private static boolean containsLineBreak(byte[] data) {
        for (byte b : data) {
            if (b == '\r' || b == '\n') {
                return true;
            }
        }
        return false;
    }

    private volatile ScheduledFuture<?> pendingFlush;

    private ScheduledFuture<?> scheduleFlush(long delayMs) {
        ScheduledFuture<?> previous = pendingFlush;
        if (previous != null) {
            previous.cancel(false);
        }
        if (delayMs <= 0) {
            flushBuffer();
            return null;
        }
        ScheduledFuture<?> scheduled = idleTimer.schedule(this::flushBuffer, delayMs,
                TimeUnit.MILLISECONDS);
        pendingFlush = scheduled;
        return scheduled;
    }

    /** Выдаёт накопленный кадр слушателям (строка и сырые байты). */
    private void flushBuffer() {
        byte[] data;
        synchronized (rxBuffer) {
            data = rxBuffer.toByteArray();
            rxBuffer.reset();
        }
        if (data.length == 0) {
            return;
        }
        for (Consumer<byte[]> listener : dataListeners) {
            try {
                listener.accept(data);
            } catch (RuntimeException ex) {
                log.warn("BLE: ошибка в dataListener: {}", ex.getMessage());
            }
        }
        if (responseListeners.isEmpty()) {
            return;
        }
        String text = new String(data, StandardCharsets.ISO_8859_1)
                .replace("\r\n", "\n")
                .replace('\r', '\n');
        if (!multilineMode) {
            int end = text.length();
            while (end > 0 && (text.charAt(end - 1) == '\n')) {
                end--;
            }
            text = end > 0 ? text.substring(0, end) : "";
        } else {
            text = text.trim();
        }
        if (text.isEmpty()) {
            return;
        }
        String preview = text.length() > 120 ? text.substring(0, 120) + "…" : text.replace('\n', '|');
        log.info("BLE RX: {}", preview);
        for (Consumer<String> listener : responseListeners) {
            try {
                listener.accept(text);
            } catch (RuntimeException ex) {
                log.warn("BLE: ошибка в responseListener: {}", ex.getMessage());
            }
        }
    }

    // --- слушатель ядра -----------------------------------------------------

    private final class LinkListener implements NusListener {
        @Override
        public void onConnecting() {
            log.info("BLE: подключение к {}…", deviceId);
        }

        @Override
        public void onStage(String message) {
            log.debug("BLE: {}", message);
        }

        @Override
        public void onConnected() {
            log.info("BLE: линк установлен ({}), настройка NUS…", deviceId);
            try {
                ConnInfo info = connection != null ? connection.connInfo() : null;
                if (info != null && !info.address().isEmpty()) {
                    deviceAddress = info.address();
                }
            } catch (RuntimeException ignored) {
                // info может быть недоступен до полной настройки
            }
        }

        @Override
        public void onReady() {
            connected = true;
            CountDownLatch latch = readyLatch;
            if (latch != null) {
                latch.countDown();
            }
            log.info("BLE: NUS готов ({} {})", deviceName, deviceAddress);
            notifyStatus("CONNECTED:" + (deviceAddress.isEmpty() ? deviceId : deviceAddress));
        }

        @Override
        public void onReceive(byte[] data, boolean truncated, boolean indicating) {
            if (truncated) {
                log.warn("BLE: уведомление обрезано (>512 байт)");
            }
            BleLink.this.onReceive(data);
        }

        @Override
        public void onSent() {
            // подтверждения записи обрабатывает sendAndWait
        }

        @Override
        public void onSendFailed(BleException error) {
            lastError = error.getMessage();
            log.warn("BLE: запись не прошла: {}", error.getMessage());
        }

        @Override
        public void onLinkLost() {
            connected = false;
            log.warn("BLE: линк потерян ({}), Windows может восстановить", deviceId);
            notifyStatus("LINKLOST");
        }

        @Override
        public void onError(BleException error) {
            lastError = error.getMessage();
            log.warn("BLE: ошибка соединения: {}", error.getMessage());
            if (readyLatch != null && readyLatch.getCount() > 0) {
                readyLatch.countDown(); // разбудить connect() с ошибкой
            }
        }

        @Override
        public void onClosed() {
            boolean wasConnected = connected;
            connected = false;
            log.info("BLE: соединение закрыто ({})", deviceId);
            if (!closed && wasConnected) {
                // закрытие инициировано ядром (ошибка открытия после ready)
                notifyStatus("DISCONNECTED");
            }
        }
    }
}
