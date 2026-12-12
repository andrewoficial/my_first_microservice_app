package org.example.services.uiagnistic;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.List;
import java.util.concurrent.CompletionException;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;

import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.core.utilites.Constants;
import org.example.core.utilites.HexSequence;
import org.example.transport.hid.HidDeviceEntry;
import org.hid4java.HidDevice;
import org.springframework.stereotype.Service;

/**
 * Ручной HID-монитор (HEX-команда → ответ) — общий сценарий для Swing-окна
 * {@code HidDeviceMonitorWindow} и веб-страницы «HID-устройства».
 *
 * <p>Сервис держит одно открытое устройство, разбирает и валидирует HEX,
 * выполняет обмен в фоне и складывает строки TX/RX/INFO/ERROR в буфер с
 * монотонным {@code seq}. Swing подписывается на строки
 * {@link #addLineListener(Consumer)}, веб забирает их поллингом
 * {@link #snapshot(long)} — оба UI получают одинаковую картину.</p>
 *
 * <p>Устройство закрывается только если его открыл сам сервис: если
 * {@link HidDevice} уже был открыт вызывающим кодом, закрытие остаётся на нём.</p>
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class HidMonitorService {
    private static final int N_HF = 0xFF;
    private static final int N_10 = 10;
    private static final int N_16 = 16;
    private static final int N_4 = 4;

    /** hid4java сам добавляет Report ID: максимум 63 байта payload. */
    public static final int PAYLOAD_SIZE = Constants.HidCommunication.HID_PACKET_SIZE - 1;
    private static final int RESPONSE_BUFFER_SIZE = Constants.HidCommunication.HID_PACKET_SIZE;
    private static final int MAX_RESPONSE_BYTES = 4096;
    /** После последнего пакета ждём тишину, чтобы добрать страницы многостраничного ответа. */
    private static final int RESPONSE_QUIET_MS = 200;
    private static final int MAX_TIMEOUT_MS = 30_000;
    private static final int MAX_LINES = 2_000;

    private final HidLifecycleService hidLifecycleService;

    private final ExecutorService executor = Executors.newSingleThreadExecutor(r -> {
        Thread thread = new Thread(r, "HidWeb-Exchange");
        thread.setDaemon(true);
        return thread;
    });
    private final AtomicLong sequence = new AtomicLong();
    private final Deque<Line> lines = new ArrayDeque<>();
    private final List<Consumer<Line>> lineListeners = new CopyOnWriteArrayList<>();

    private volatile HidDevice device;
    private volatile boolean owned;
    private volatile boolean busy;
    private volatile String path = "";
    private volatile String title = "";
    private volatile String lastError;
    private volatile String lastMessage = "";

    /** Строка журнала: kind = TX / RX / INFO / ERROR. */
    public record Line(long seq, String kind, String text, long epochMs) {
    }

    /** Состояние сессии для шапки монитора. */
    public record MonitorState(boolean open, boolean busy, String path, String title,
                               String lastError, String lastMessage) {
    }

    /** Ответ на поллинг: состояние + новые строки после {@code since}. */
    public record Snapshot(MonitorState state, long lastSeq, List<Line> lines) {
    }

    public MonitorState state() {
        HidDevice current = device;
        return new MonitorState(
                current != null && current.isOpen(),
                busy,
                path,
                title,
                lastError,
                lastMessage);
    }

    public Snapshot snapshot(long since) {
        List<Line> fresh = new ArrayList<>();
        long lastSeq;
        synchronized (lines) {
            for (Line line : lines) {
                if (line.seq() > since) {
                    fresh.add(line);
                }
            }
            lastSeq = sequence.get();
        }
        return new Snapshot(state(), lastSeq, fresh);
    }

    public void addLineListener(Consumer<Line> listener) {
        if (listener != null) {
            lineListeners.add(listener);
        }
    }

    public void removeLineListener(Consumer<Line> listener) {
        lineListeners.remove(listener);
    }

    /**
     * Открывает устройство по стабильному пути и начинает сессию монитора.
     * Если уже открыто другое устройство — прежняя сессия закрывается.
     *
     * @throws IllegalArgumentException если устройство не найдено/не открылось
     * @throws IllegalStateException    если идёт обмен
     */
    public synchronized MonitorState open(String devicePath) {
        if (busy) {
            throw new IllegalStateException("Дождитесь завершения обмена");
        }
        HidDevice current = device;
        if (current != null && current.isOpen() && devicePath != null && devicePath.equals(path)) {
            return state();
        }

        HidDeviceEntry entry = hidLifecycleService.findDevice(devicePath);
        HidDevice next = entry.getDevice();
        boolean wasOpen = next.isOpen();
        if (!wasOpen && !next.open()) {
            throw new IllegalArgumentException("Не удалось открыть устройство: "
                    + safe(next.getLastErrorMessage()));
        }

        closeInternal();
        device = next;
        owned = !wasOpen;
        path = next.getPath();
        title = title(next);
        lastError = null;
        lastMessage = "";
        append("INFO", "открыт " + title);
        return state();
    }

    /** Закрывает сессию (устройство — только если его открыл сервис). */
    public synchronized MonitorState close() {
        if (busy) {
            throw new IllegalStateException("Дождитесь завершения обмена");
        }
        closeInternal();
        append("INFO", "устройство закрыто");
        return state();
    }

    /**
     * Разбирает HEX, отправляет кадр и асинхронно собирает ответ.
     * Прогресс/результат появляются в общем журнале строк.
     *
     * @throws IllegalArgumentException некорректный HEX/Report ID/таймаут
     * @throws IllegalStateException    устройство не открыто или обмен уже идёт
     */
    public void send(String hexText, boolean firstByteReportId, String reportIdText,
                     boolean padToPacket, String timeoutText) {
        byte[] raw = HexSequence.parse(hexText);
        if (raw.length == 0) {
            throw new IllegalArgumentException("Введите HEX-последовательность.");
        }

        final byte reportId;
        final byte[] payload;
        if (firstByteReportId) {
            reportId = raw[0];
            payload = Arrays.copyOfRange(raw, 1, raw.length);
        }
        else {
            reportId = parseReportId(reportIdText);
            payload = raw;
        }
        if (payload.length == 0) {
            throw new IllegalArgumentException("После Report ID нужен хотя бы один байт payload.");
        }
        if (payload.length > PAYLOAD_SIZE) {
            throw new IllegalArgumentException("Слишком длинная команда: " + payload.length
                    + " байт, максимум " + PAYLOAD_SIZE + " (Report ID передаётся отдельно)");
        }
        final int timeoutMs = parseTimeout(timeoutText);
        final byte[] outgoing = padToPacket && payload.length < PAYLOAD_SIZE
                ? Arrays.copyOf(payload, PAYLOAD_SIZE)
                : payload;

        HidDevice current;
        synchronized (this) {
            current = device;
            if (current == null || !current.isOpen()) {
                throw new IllegalStateException("HID-устройство не открыто");
            }
            if (busy) {
                throw new IllegalStateException("Дождитесь завершения обмена");
            }
            busy = true;
            lastError = null;
            lastMessage = "Отправка...";
        }

        String reportText = String.format("%02X", reportId & N_HF);
        log.info("HID TX {}:{} report=0x{} bytes={} timeout={}ms firstByteReportId={} pad={}",
                String.format("%04X", current.getVendorId()),
                String.format("%04X", current.getProductId()),
                reportText, outgoing.length, timeoutMs, firstByteReportId, padToPacket);
        log.trace("HID TX payload: {}", HexSequence.format(outgoing, outgoing.length));
        append("TX", "report=0x" + reportText + ", " + outgoing.length + " байт\n"
                + HexSequence.format(outgoing, outgoing.length));

        executor.submit(() -> exchange(current, reportId, outgoing, timeoutMs, reportText));
    }

    public void clear() {
        synchronized (lines) {
            lines.clear();
        }
        append("INFO", "журнал очищен");
    }

    private void exchange(HidDevice current, byte reportId, byte[] outgoing,
                          int timeoutMs, String reportText) {
        try {
            int written = current.write(outgoing, outgoing.length, reportId);
            log.trace("HID write done: report=0x{} bytes={} written={}",
                    reportText, outgoing.length, written);
            if (written < 1) {
                throw new IOException("Ошибка записи: " + safe(current.getLastErrorMessage()));
            }

            ByteArrayOutputStream data = new ByteArrayOutputStream();
            int packets = 0;
            long deadline = System.currentTimeMillis() + timeoutMs;
            long lastDataAt = 0;
            while (System.currentTimeMillis() < deadline && data.size() < MAX_RESPONSE_BYTES) {
                byte[] buffer = new byte[RESPONSE_BUFFER_SIZE];
                long remaining = Math.max(1, deadline - System.currentTimeMillis());
                int read = current.read(buffer, (int) Math.min(RESPONSE_QUIET_MS, remaining));
                if (read < 0) {
                    throw new IOException("Ошибка чтения: " + safe(current.getLastErrorMessage()));
                }
                if (read == 0) {
                    if (packets > 0 && System.currentTimeMillis() - lastDataAt >= RESPONSE_QUIET_MS) {
                        break;
                    }
                    sleepQuiet();
                    continue;
                }
                data.write(buffer, 0, read);
                packets++;
                lastDataAt = System.currentTimeMillis();
            }

            byte[] response = data.toByteArray();
            if (response.length == 0) {
                log.info("HID RX empty: written={} timeout={}ms", written, timeoutMs);
                lastMessage = "Команда отправлена, ответа нет";
                append("RX", "ответа нет (0 байт, записано " + written + ")");
            }
            else {
                log.info("HID RX: {} packet(s), {} bytes", packets, response.length);
                log.trace("HID RX payload: {}", HexSequence.format(response, response.length));
                lastMessage = "Получено " + response.length + " байт";
                append("RX", packets + " пакет(ов), " + response.length + " байт\n"
                        + HexSequence.format(response, response.length));
            }
        }
        catch (Throwable error) {
            lastError = describeError(error);
            lastMessage = "Ошибка обмена: " + error.getClass().getSimpleName();
            append("ERROR", "Ошибка обмена с HID-устройством\n" + lastError);
            log.error("HID exchange failed: report=0x{} bytes={} timeout={}ms",
                    reportText, outgoing.length, timeoutMs, error);
        }
        finally {
            busy = false;
        }
    }

    private static void sleepQuiet() {
        try {
            Thread.sleep(N_10);
        }
        catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private void closeInternal() {
        HidDevice current = device;
        boolean wasOwned = owned;
        device = null;
        owned = false;
        path = "";
        title = "";
        lastError = null;
        lastMessage = "";
        if (current != null && wasOwned && current.isOpen()) {
            current.close();
        }
    }

    private void append(String kind, String text) {
        if (text == null) {
            return;
        }
        Line line = new Line(sequence.incrementAndGet(), kind, text, System.currentTimeMillis());
        synchronized (lines) {
            lines.addLast(line);
            while (lines.size() > MAX_LINES) {
                lines.removeFirst();
            }
        }
        for (Consumer<Line> listener : lineListeners) {
            try {
                listener.accept(line);
            }
            catch (RuntimeException e) {
                log.debug("HID: слушатель журнала упал: {}", e.getMessage());
            }
        }
    }

    @PreDestroy
    public void shutdown() {
        executor.shutdownNow();
        synchronized (this) {
            closeInternal();
        }
    }

    static byte parseReportId(String text) {
        String normalized = text == null ? "" : text.trim().replace("0x", "").replace("0X", "");
        if (normalized.isEmpty()) {
            return 0;
        }
        int value;
        try {
            value = Integer.parseInt(normalized, N_16);
        }
        catch (NumberFormatException e) {
            throw new IllegalArgumentException("Report ID должен быть HEX-числом от 00 до FF.");
        }
        if (value < 0 || value > N_HF) {
            throw new IllegalArgumentException("Report ID должен быть от 00 до FF.");
        }
        return (byte) value;
    }

    static int parseTimeout(String text) {
        int value;
        try {
            value = Integer.parseInt(text == null ? "" : text.trim());
        }
        catch (NumberFormatException e) {
            throw new IllegalArgumentException("Таймаут должен быть целым числом миллисекунд.");
        }
        if (value < 1 || value > MAX_TIMEOUT_MS) {
            throw new IllegalArgumentException("Таймаут должен быть от 1 до " + MAX_TIMEOUT_MS + " мс.");
        }
        return value;
    }

    static String describeError(Throwable error) {
        StringBuilder text = new StringBuilder();
        Throwable current = rootCause(error);
        int depth = 0;
        while (current != null && depth < N_4) {
            text.append(depth == 0 ? "Причина: " : "\n  Вызвано: ")
                    .append(current.getClass().getName());
            String message = current.getMessage();
            if (message != null && !message.isBlank()) {
                text.append(": ").append(message);
            }
            current = current.getCause();
            depth++;
        }
        if (error instanceof NoClassDefFoundError || error instanceof ClassNotFoundException) {
            text.append("\nПодсказка: класс не найден — вероятно, сборка устарела. ")
                    .append("Пересоберите проект (mvn clean compile / Build Project).");
        }
        return text.toString();
    }

    private static Throwable rootCause(Throwable error) {
        Throwable cause = error;
        while (cause != null && cause.getCause() != null
                && (cause instanceof InvocationTargetException
                    || cause instanceof CompletionException)) {
            cause = cause.getCause();
        }
        return cause != null ? cause : error;
    }

    private static String title(HidDevice device) {
        return String.format("%04X:%04X  %s",
                device.getVendorId(), device.getProductId(), safe(device.getProduct()));
    }

    private static String safe(String value) {
        return value == null || value.isBlank() ? "—" : value;
    }
}
