package org.example.services;

import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import lombok.Getter;
import lombok.extern.slf4j.Slf4j;
import org.example.services.properties.MyProperties;
import org.example.services.update.ProgramUpdater;
import org.example.services.update.SourceChangelog;
import org.springframework.stereotype.Service;

/**
 * Тихий фоновый сервис проверки обновлений.
 * <p>
 * Запускается один раз при старте программы ({@link #start()}) в отдельном демон-потоке
 * и никогда не трогает интерфейс сам. Если проверка не удалась (нет сети, битый ответ,
 * неизвестный формат версии) — состояние просто переходит в {@link Status#FAILED},
 * а UI, опрашивающий {@link #hasUpdate()}, не получает никаких изменений.
 * <p>
 * Представление (меню «Справка») опрашивает {@link #getStatus()} / {@link #hasUpdate()}
 * и по наличию обновления само добавляет или убирает красную точку.
 */
@Slf4j
@Service
public class UpdateCheckService {
    private static final long L_60000 = 60000L;

    public enum Status {
        /** Проверка ещё не запускалась или результат неизвестен. */
        IDLE,
        /** Проверка выполняется прямо сейчас. */
        CHECKING,
        /** Проверка успешна, новых версий нет. */
        UP_TO_DATE,
        /** Проверка успешна, найдена более новая версия. */
        UPDATE_AVAILABLE,
        /** Проверка не удалась — интерфейс менять не нужно. */
        FAILED
    }

    /** Минимальный интервал между успешными проверками — 1 час. */
    private static final long MIN_CHECK_INTERVAL_MS = 60L * 60L * 1000L;

    private final MyProperties properties;
    private final ProgramUpdater programUpdater;
    private final AtomicBoolean started = new AtomicBoolean(false);

    @Getter
    private volatile Status status = Status.IDLE;

    /** Самая новая найденная версия (пусто, если обновлений нет). */
    @Getter
    private volatile String latestVersion = "";

    @Getter
    private volatile List<SourceChangelog> changelogs = Collections.emptyList();

    public UpdateCheckService(MyProperties properties, ProgramUpdater programUpdater) {
        this.properties = properties;
        this.programUpdater = programUpdater;
    }

    /**
     * Идемпотентный запуск фоновой проверки. Повторные вызовы игнорируются,
     * пока первая проверка не завершилась.
     */
    public void start() {
        if (!started.compareAndSet(false, true)) {
            return;
        }
        Thread worker = new Thread(() -> runCheck(false), "update-check");
        worker.setDaemon(true);
        worker.start();
    }

    /** Принудительная повторная проверка (например, после действий пользователя). */
    public void refreshAsync() {
        Thread worker = new Thread(() -> runCheck(true), "update-check-refresh");
        worker.setDaemon(true);
        worker.start();
    }

    private void runCheck(boolean force) {
        long now = System.currentTimeMillis();
        if (!force && properties != null) {
            long last = properties.getLastUpdateCheckEpochMs();
            if (last > 0 && now - last < MIN_CHECK_INTERVAL_MS) {
                long leftMin = (MIN_CHECK_INTERVAL_MS - (now - last)) / L_60000;
                log.debug("Проверка обновлений программы пропущена (следующая через ~{} мин)", leftMin);
                // Не оставляем IDLE, иначе UI-индикатор будет вечно ждать результата.
                status = Status.UP_TO_DATE;
                return;
            }
        }

        status = Status.CHECKING;
        try {
            String currentVersion = properties != null ? properties.getVersion() : null;
            if (currentVersion == null || currentVersion.isBlank()) {
                status = Status.FAILED;
                return;
            }

            List<SourceChangelog> result = programUpdater.getChangelogsSince(currentVersion);
            changelogs = result != null ? result : Collections.emptyList();

            boolean anyNewer = false;
            String bestVersion = "";
            for (SourceChangelog cl : changelogs) {
                if (cl != null && cl.hasNewer()) {
                    anyNewer = true;
                    bestVersion = cl.getLatestVersion();
                    break;
                }
            }

            latestVersion = anyNewer ? bestVersion : "";
            status = anyNewer ? Status.UPDATE_AVAILABLE : Status.UP_TO_DATE;
            // Успех = был ответ. Запоминаем время, чтобы не долбить сервер чаще раза в час.
            if (properties != null) {
                properties.setLastUpdateCheckEpochMs(System.currentTimeMillis());
            }
            if (anyNewer) {
                log.info("Найдено обновление программы: {}", bestVersion);
            }
            else {
                log.debug("Обновлений программы не найдено");
            }
        }
        catch (Throwable ex) {
            log.debug("Тихая проверка обновлений не удалась: {}", ex.toString());
            latestVersion = "";
            changelogs = Collections.emptyList();
            status = Status.FAILED;
        }
    }

    /** {@code true} только когда проверка завершилась успешно и есть новая версия. */
    public boolean hasUpdate() {
        return status == Status.UPDATE_AVAILABLE;
    }

    /** Проверка ещё идёт или её результат неизвестен. */
    public boolean isPending() {
        return status == Status.IDLE || status == Status.CHECKING;
    }
}
