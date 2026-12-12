package org.example.services.pooling.behavior.sync;

import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.example.services.DeviceAnswer;
import org.example.services.loggers.DeviceLogger;
import org.example.services.loggers.PoolLogger;
import org.example.services.pooling.answers.AnswerStorage;
import org.example.services.properties.MyProperties;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

@Slf4j
@Service
public class AnswerSaverSync {
    private static final int N_1000 = 1000;

    private final ConcurrentMap<Integer, DeviceAnswer> lastAnswers = new ConcurrentHashMap<>();
    private final MyProperties properties;
    private final AnswerStorage answerStorage;
    // private final long MAX_ALLOWED_DIFFERENCE = properties.getSyncSavingAnswerTimerLimitMS(); // Максимальный
    // допустимый разброс
    private long MAX_ALLOWED_DIFFERENCE = 1200; // Максимальный допустимый разброс
    private long SYNC_WINDOW = 950000; // Длительность окна синхронизации

    private long currentSyncStart = System.currentTimeMillis(); // Начало текущего окна

    /** Задача записи: ответ + целевые логеры. */
    private record LogTask(DeviceAnswer answer, PoolLogger poolLogger, DeviceLogger devLogger) {
    }

    /** Очередь на поток-писатель: опрашивающие потоки не ждут файловый I/O. */
    private final LinkedBlockingQueue<LogTask> logQueue = new LinkedBlockingQueue<>();
    private static final long WRITE_THROTTLE_MS = 100;
    private final AtomicBoolean writerStarted = new AtomicBoolean(false);
    private volatile boolean writerRunning = true;
    private volatile Thread writerThread;

    @Autowired
    public AnswerSaverSync(MyProperties properties, AnswerStorage answerStorage) {
        this.properties = properties;
        this.answerStorage = answerStorage;
    }
    public synchronized boolean shouldSaveAnswer(DeviceAnswer answer, int threadId) {
        //log.info("Начинаю принятие решения для threadId: " + threadId);
        SYNC_WINDOW = properties.getSyncSavingAnswerWindowMS();
        MAX_ALLOWED_DIFFERENCE = properties.getSyncSavingAnswerTimerLimitMS();
        long now = System.currentTimeMillis();

        // Проверка начала нового окна синхронизации
        if (now - currentSyncStart > SYNC_WINDOW) {
            log.info("Новое окно синхронизации начато. Сброс старых данных.");
            currentSyncStart = now;
            lastAnswers.clear();
        }

        // Добавление ответа в коллекцию
        lastAnswers.put(threadId, answer);
        //log.info("Обновил значение коллекции lastAnswers для threadId " + threadId);

        long latestTime = answer.getAnswerReceivedTime().toEpochSecond(ZoneOffset.UTC);
        for (Map.Entry<Integer, DeviceAnswer> entry : lastAnswers.entrySet()) {
            if (!entry.getKey().equals(threadId)) {
                long timeDiff = Math.abs(latestTime -
                    entry.getValue().getAnswerReceivedTime().toEpochSecond(ZoneOffset.UTC)) * N_1000;
                // мс
                if (timeDiff > MAX_ALLOWED_DIFFERENCE) {
                    log.info("Ответ отклонен. Разница времени: " + timeDiff + " мс, предел: " + MAX_ALLOWED_DIFFERENCE +
                        " мс.");
                    return false;
                }
            }
        }
        return true;
    }

    public synchronized void addAnswer(DeviceAnswer answer, int threadId) {
        if (shouldSaveAnswer(answer, threadId)) {
            answerStorage.addAnswer(answer); // Хранилище ответов
            //log.info("Ответ сохранен для threadId: " + threadId);
        }
        else {
            //log.info("Ответ от threadId " + threadId + " отклонен.");
        }
    }

    // Рефакторинг по плану из FIXME (Фаза 3, 2026-12-01): файловый I/O вынесен из-под
    // synchronized монитора в отдельный поток-писатель. Опрашивающие потоки только
    // кладут задачу в очередь; писатель батчит и пишет не чаще раза в 100 мс.
    // doLog использует переданный poolLogger (раньше параметр игнорировался —
    // использовался синглтон; вызывающие передают тот же getInstance()).
    public synchronized void doLog(DeviceAnswer answer, int threadId, PoolLogger poolLogger, DeviceLogger devLogger) {
        //log.info("Было принято к рассмотрению логирование ответа от threadId: " + threadId);
        if (shouldSaveAnswer(answer, threadId)) {
            log.info("Ответ принят для логирования от threadId: " + threadId);
            startWriterIfNeeded();
            try {
                logQueue.put(new LogTask(answer, poolLogger, devLogger));
            }
            catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                log.warn("Не удалось поставить ответ в очередь логирования: поток прерван");
            }
        }
        else {
            //log.info("Ответ от threadId " + threadId + " отклонен для логирования.");
        }
    }

    private void startWriterIfNeeded() {
        if (writerStarted.compareAndSet(false, true)) {
            writerThread = new Thread(this::writeLoop, "answer-saver-log-writer");
            writerThread.setDaemon(true);
            writerThread.start();
        }
    }

    private void writeLoop() {
        try {
            while (writerRunning) {
                LogTask first = logQueue.poll(WRITE_THROTTLE_MS, TimeUnit.MILLISECONDS);
                if (first == null) {
                    continue;
                }
                List<LogTask> batch = new ArrayList<>();
                batch.add(first);
                logQueue.drainTo(batch);
                for (LogTask task : batch) {
                    writeTask(task);
                }
                // Троттлинг: партия записана — пауза, чтобы не долбить файловую систему
                Thread.sleep(WRITE_THROTTLE_MS);
            }
        }
        catch (InterruptedException e) {
            Thread.currentThread().interrupt(); // shutdown — остаток допишет flushRemaining
        }
        flushRemaining();
    }

    private void writeTask(LogTask task) {
        try {
            if (task.poolLogger() != null) {
                task.poolLogger().writeLine(task.answer());
            }
            if (task.devLogger() != null) {
                task.devLogger().writeLine(task.answer());
            }
        }
        catch (Exception e) {
            // Писатель не должен умирать от исключения одного логера
            log.warn("Ошибка записи ответа в лог: {}", e.getMessage());
        }
    }

    private void flushRemaining() {
        List<LogTask> rest = new ArrayList<>();
        logQueue.drainTo(rest);
        for (LogTask task : rest) {
            writeTask(task);
        }
    }

    @PreDestroy
    public void shutdownLogWriter() {
        writerRunning = false;
        if (writerThread != null) {
            writerThread.interrupt();
            try {
                writerThread.join(N_1000);
            }
            catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
        flushRemaining();
    }
}
