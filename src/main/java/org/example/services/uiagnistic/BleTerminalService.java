package org.example.services.uiagnistic;

import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;

import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.transport.ble.BleLink;
import org.example.transport.ble.BleTransportService;
import org.springframework.stereotype.Service;

/**
 * Серверная сессия ручного NUS-терминала для веба — дубль нижней панели
 * {@code BlueScanWindow}. Держит одно активное {@link BleLink} и складывает
 * входящие кадры в буфер с монотонным {@code seq}: браузер забирает новые
 * строки запросом {@code /api/v1/ble/terminal?since=N} (стиль остальных
 * страниц — поллинг, без WebSocket/SSE).
 *
 * <p>Колбэки ядра приходят на потоках ble-core, поэтому буфер защищён
 * собственной блокировкой, а не EDT/Swing. Подключение выполняется в фоне,
 * чтобы HTTP-запрос не висел 30 секунд.</p>
 *
 * <p>Активное соединение одно на процесс (как и физический адаптер) —
 * это утилита одного оператора, а не многопользовательский сервис.</p>
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class BleTerminalService {

    private static final int CONNECT_TIMEOUT_MS = 30_000;
    private static final int MAX_LINES = 2_000;

    private final BleTransportService bleTransportService;

    private final ExecutorService executor = Executors.newSingleThreadExecutor(r -> {
        Thread thread = new Thread(r, "BleWeb-Connect");
        thread.setDaemon(true);
        return thread;
    });
    private final AtomicLong sequence = new AtomicLong();
    private final Deque<BleLine> lines = new ArrayDeque<>();
    private final List<Consumer<BleLine>> lineListeners = new CopyOnWriteArrayList<>();

    private volatile BleLink link;
    private volatile boolean connecting;
    private volatile String address = "";
    private volatile String summary = "";
    private volatile String lastError;
    /** Поколение соединения: старые колбэки/подключения игнорируются после переподключения. */
    private volatile long generation;

    /** Строка терминала: kind = TX / RX / INFO / ERROR. */
    public record BleLine(long seq, String kind, String text, long epochMs) {
    }

    /** Текущее состояние линка для шапки терминала. */
    public record BleTerminalState(boolean connected, boolean connecting, String address,
                                   String summary, String lastError) {
    }

    /** Ответ на поллинг терминала: состояние + новые строки после {@code since}. */
    public record BleTerminalSnapshot(BleTerminalState state, long lastSeq, List<BleLine> lines) {
    }

    public BleTerminalState state() {
        BleLink current = link;
        boolean connected = current != null && current.isConnected();
        return new BleTerminalState(
                connected,
                connecting,
                address,
                connected ? summary : "",
                lastError);
    }

    public BleTerminalSnapshot snapshot(long since) {
        List<BleLine> fresh = new ArrayList<>();
        long lastSeq;
        synchronized (lines) {
            for (BleLine line : lines) {
                if (line.seq() > since) {
                    fresh.add(line);
                }
            }
            lastSeq = sequence.get();
        }
        return new BleTerminalSnapshot(state(), lastSeq, fresh);
    }

    /**
     * Подписка на новые строки терминала (для Swing-окна: колбэк приходит
     * на потоке, где строка появилась, — GUI сам переключается на EDT).
     */
    public void addLineListener(Consumer<BleLine> listener) {
        if (listener != null) {
            lineListeners.add(listener);
        }
    }

    public void removeLineListener(Consumer<BleLine> listener) {
        lineListeners.remove(listener);
    }

    public synchronized void connect(String deviceAddress) {
        if (deviceAddress == null || deviceAddress.isBlank()) {
            throw new IllegalArgumentException("Не указан адрес BLE-устройства");
        }
        BleLink current = link;
        if (current != null && current.isConnected()) {
            throw new IllegalStateException("Сначала отключите текущее BLE-соединение");
        }
        if (connecting) {
            return;
        }
        connecting = true;
        lastError = null;
        summary = "";
        address = deviceAddress;
        long token = ++generation;
        clearLines();
        append("INFO", "подключение NUS к " + deviceAddress + "…");

        BleLink newLink;
        try {
            newLink = bleTransportService.createLink();
            newLink.setDeviceAddress(deviceAddress);
            newLink.addDataListener(data -> {
                if (token == generation) {
                    append("RX", new String(data, StandardCharsets.ISO_8859_1));
                }
            });
            newLink.setConnectionStatusListener(status -> onStatus(token, status));
            link = newLink;
            executor.submit(() -> runConnect(token, newLink, deviceAddress));
        }
        catch (RuntimeException | LinkageError e) {
            connecting = false;
            lastError = describe(e);
            append("ERROR", "ошибка подключения: " + lastError);
            throw e;
        }
    }

    private void runConnect(long token, BleLink newLink, String deviceAddress) {
        try {
            if (bleTransportService.isScanning()) {
                try {
                    bleTransportService.stopScan();
                }
                catch (RuntimeException e) {
                    log.warn("BLE: не удалось остановить скан перед подключением: {}", e.getMessage());
                }
            }
            boolean connected = newLink.connectByAddress(deviceAddress, CONNECT_TIMEOUT_MS);
            if (token != generation) {
                // Пользователь отключился/переподключился, пока шёл коннект:
                // не оставляем «осиротевший» линк висеть на устройстве.
                closeQuietly(newLink);
                return;
            }
            if (connected) {
                summary = safe(newLink.getLinkSummary());
                append("INFO", "NUS готов: " + summary);
            }
            else {
                lastError = safe(newLink.getLastError());
                append("ERROR", "ошибка подключения: " + lastError);
            }
        }
        catch (Throwable e) {
            if (token != generation) {
                closeQuietly(newLink);
                return;
            }
            lastError = describe(e);
            append("ERROR", "ошибка подключения: " + lastError);
            log.warn("BLE: ошибка подключения из веба", e);
        }
        finally {
            if (token == generation) {
                connecting = false;
            }
        }
    }

    private void closeQuietly(BleLink stale) {
        try {
            stale.disconnect();
        }
        catch (RuntimeException e) {
            log.debug("BLE: не удалось закрыть устаревший линк: {}", e.getMessage());
        }
    }

    private void onStatus(long token, String status) {
        if (token != generation || status == null) {
            return;
        }
        if ("LINKLOST".equals(status)) {
            append("INFO", "линк потерян (Windows может восстановить)…");
        }
        else if ("DISCONNECTED".equals(status)) {
            append("INFO", "соединение закрыто");
        }
    }

    public synchronized void disconnect() {
        generation++;
        BleLink current = link;
        link = null;
        address = "";
        summary = "";
        lastError = null;
        connecting = false;
        if (current != null) {
            current.disconnect();
        }
        append("INFO", "отключено пользователем");
    }

    public void send(String text, boolean appendCr) {
        BleLink current = link;
        if (current == null || !current.isConnected()) {
            throw new IllegalStateException("Нет активного BLE-соединения");
        }
        if (text == null || text.isEmpty()) {
            return;
        }
        if (appendCr) {
            current.sendCommand(text);
        }
        else {
            current.sendRaw(text.getBytes(StandardCharsets.US_ASCII));
        }
        append("TX", text + (appendCr ? " ⏎" : ""));
    }

    public void clear() {
        clearLines();
        append("INFO", "терминал очищен");
    }

    private void clearLines() {
        synchronized (lines) {
            lines.clear();
        }
    }

    private void append(String kind, String text) {
        if (text == null) {
            return;
        }
        BleLine line = new BleLine(sequence.incrementAndGet(), kind, text, System.currentTimeMillis());
        synchronized (lines) {
            lines.addLast(line);
            while (lines.size() > MAX_LINES) {
                lines.removeFirst();
            }
        }
        for (Consumer<BleLine> listener : lineListeners) {
            try {
                listener.accept(line);
            }
            catch (RuntimeException e) {
                log.debug("BLE: слушатель терминала упал: {}", e.getMessage());
            }
        }
    }

    @PreDestroy
    public void shutdown() {
        disconnect();
        executor.shutdownNow();
    }

    private static String safe(String value) {
        return value == null ? "" : value;
    }

    private static String describe(Throwable error) {
        String message = error.getMessage();
        return message == null || message.isBlank() ? error.getClass().getSimpleName() : message;
    }
}
