package org.example.services.transport.ble;

import blecore.Adapter;
import blecore.Blecore;
import blecore.LogListener;
import blecore.NusConnection;
import blecore.NusListener;
import blecore.ScanDevice;
import blecore.ScanListener;
import blecore.ScanOptions;
import blecore.ScanSession;
import lombok.extern.slf4j.Slf4j;
import org.example.utilites.properties.MyProperties;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import jakarta.annotation.PreDestroy;

/**
 * Транспортный слой BLE поверх нативного ядра elephant-ble ({@code io.blecore:ble-core},
 * Windows WinRT). Ядро грузится лениво при первом обращении; DLL извлекается из jar
 * в {@code %LOCALAPPDATA%\blecore} силами самого биндинга.
 * <p>
 * Сервис держит не более одного активного скана (результаты дедуплицируются по id
 * устройства) и выдаёт готовые NUS-соединения ({@link BleLink}). Все колбэки ядра
 * приходят на внутренних потоках ble-core — вызывающий код обязан сам маршалировать
 * их в EDT.
 * <p>
 * {@code Blecore} внутри — процессно-глобальная статика JNA: несколько экземпляров
 * этого сервиса безвредны (панельные окна создают его напрямую, минуя Spring).
 */
@Service
@Slf4j
public class BleTransportService {

    /** Nordic UART Service (стандартные UUID, те же, что в ElephantBLE). */
    public static final String NUS_SERVICE_UUID = "6E400001-B5A3-F393-E0A9-E50E24DCCA9E";
    /** UUID RX-характеристики NUS — куда пишем мы. */
    public static final String NUS_RX_UUID = "6E400002-B5A3-F393-E0A9-E50E24DCCA9E";
    /** UUID TX-характеристики NUS — откуда приходят уведомления. */
    public static final String NUS_TX_UUID = "6E400003-B5A3-F393-E0A9-E50E24DCCA9E";

    private volatile Blecore core;
    private volatile String loadFailure;

    /**
     * Состояние ядра процессно-глобально ({@code Blecore} — статика JNA), поэтому
     * дублируется в static-поля: панель настроек и окна, создающие сервис напрямую
     * (минуя Spring), видят одно и то же состояние.
     */
    private static volatile String loadedCoreVersion;
    private static volatile String sharedLoadFailure;

    private ScanSession scanSession;
    private volatile Runnable onScanFinished;
    private final Map<String, ScanDevice> scanResults = new LinkedHashMap<>();
    private final ScheduledExecutorService scanTimer =
            Executors.newSingleThreadScheduledExecutor(r -> {
                Thread t = new Thread(r, "BleScan-Timer");
                t.setDaemon(true);
                return t;
            });
    private ScheduledFuture<?> scanStopTask;

    /** Версия ядра вида "blecore 0.4.0 (backend: winrt)" либо текст ошибки загрузки. */
    public synchronized String version() {
        try {
            return core().version();
        } catch (RuntimeException e) {
            return "недоступно: " + e.getMessage();
        }
    }

    /** Последняя ошибка загрузки нативного ядра (null — загрузки ещё не было/успешна). */
    public String getLoadFailure() {
        return loadFailure;
    }

    /**
     * Состояние ядра без его инициализации — для панели настроек.
     */
    public static String describeCoreState() {
        if (loadedCoreVersion != null) {
            return loadedCoreVersion + " — ядро загружено";
        }
        if (sharedLoadFailure != null) {
            return "ошибка загрузки: " + sharedLoadFailure;
        }
        return "ядро ещё не загружалось (инициализируется при первом обращении)";
    }

    /** Загружено ли нативное ядро в этой сессии (без инициализации). */
    public static boolean isCoreLoaded() {
        return loadedCoreVersion != null;
    }

    /** Мастер-выключатель BLE-стека из настроек («Соединения» → «Инициализировать BLE-стек»). */
    private static boolean isBleStackEnabled() {
        MyProperties properties = MyProperties.getInstance();
        return properties == null || properties.isBleEnabled();
    }

    /** Список Bluetooth-радио системы. Бросает RuntimeException при проблемах загрузки. */
    public synchronized List<Adapter> adapters() {
        return core().adapters();
    }

    /**
     * Ленивая загрузка ядра. Успех запоминается, неудача — тоже (с самодостаточным
     * текстом от биндинга), чтобы повторные вызовы не молчали.
     */
    private synchronized Blecore core() {
        if (core != null) {
            return core;
        }
        if (!isBleStackEnabled()) {
            log.info("BLE: загрузка ядра отклонена — стек отключён в настройках");
            throw new IllegalStateException("BLE-стек отключён в настройках приложения");
        }
        try {
            log.info("BLE: загрузка нативного ядра ble-core…");
            core = Blecore.load();
            loadFailure = null;
            String coreVersion = core.version();
            loadedCoreVersion = coreVersion;
            log.info("BLE: ядро загружено: {}", coreVersion);
            core.setLogListener(new LogListener() {
                @Override
                public void onLog(int level, String message) {
                    // 0=DEBUG..3=ERROR — ядро многословно, в файл уходит только DEBUG-лог
                    log.debug("blecore: {}", message);
                }
            });
            return core;
        } catch (LinkageError | RuntimeException e) {
            // BleException/BleLibraryException — RuntimeException; текст самодостаточный
            loadFailure = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
            sharedLoadFailure = loadFailure;
            log.error("BLE: не удалось загрузить нативное ядро: {}", loadFailure);
            throw e;
        }
    }

    // --- скан ---------------------------------------------------------------

    /** Идёт ли сейчас скан. */
    public synchronized boolean isScanning() {
        return scanSession != null;
    }

    /**
     * Запускает скан с автостопом. {@code onDevice} вызывается на потоке ble-core
     * при каждом найденном устройстве/обновлении RSSI; {@code onFinished} — один раз
     * после автостопа или {@link #stopScan()} (тоже не на EDT).
     * Предыдущий скан при запуске нового останавливается.
     */
    public synchronized void startDeviceScan(int timeoutMs,
                                             java.util.function.Consumer<ScanDevice> onDevice,
                                             Runnable onFinished) {
        stopScanInternal();
        onScanFinished = onFinished;
        scanResults.clear();
        ScanListener listener = new ScanListener() {
            @Override
            public void onFound(ScanDevice device) {
                remember(device);
                if (onDevice != null) {
                    onDevice.accept(device);
                }
            }

            @Override
            public void onRssi(ScanDevice device) {
                remember(device);
                if (onDevice != null) {
                    onDevice.accept(device);
                }
            }
        };
        scanSession = core().startScan(listener,
                new ScanOptions(0, "", List.of(), false, false, timeoutMs, false));
        scanStopTask = scanTimer.schedule(this::finishScan, Math.max(100, timeoutMs) + 250,
                TimeUnit.MILLISECONDS);
        log.info("BLE: скан запущен (автостоп через {} мс)", timeoutMs);
    }

    /** Останавливает активный скан (вызывает onFinished слушателя). Идемпотентен. */
    public synchronized void stopScan() {
        boolean wasActive = stopScanInternal();
        if (wasActive) {
            finishScan();
        }
    }

    /** Результаты текущего/последнего скана (дедуплицированы по id устройства). */
    public synchronized List<ScanDevice> lastResults() {
        return new ArrayList<>(scanResults.values());
    }

    /** Поиск устройства из последнего скана по MAC-адресу. */
    public synchronized ScanDevice findByAddress(String address) {
        if (address == null) {
            return null;
        }
        for (ScanDevice device : scanResults.values()) {
            if (address.equalsIgnoreCase(device.meta().address())) {
                return device;
            }
        }
        return null;
    }

    private void remember(ScanDevice device) {
        scanResults.put(device.id(), device);
    }

    private boolean stopScanInternal() {
        ScanSession session = scanSession;
        scanSession = null;
        cancelTimer();
        if (session == null) {
            return false;
        }
        try {
            session.stop();
        } catch (RuntimeException e) {
            log.warn("BLE: ошибка остановки скана: {}", e.getMessage());
        }
        session.release();
        return true;
    }

    private void finishScan() {
        Runnable notify;
        synchronized (this) {
            if (scanSession == null) {
                return;
            }
            stopScanInternal();
            notify = onScanFinished;
        }
        if (notify != null) {
            try {
                notify.run();
            } catch (RuntimeException e) {
                log.warn("BLE: ошибка в onFinished слушателе: {}", e.getMessage());
            }
        }
    }

    private void cancelTimer() {
        ScheduledFuture<?> task = scanStopTask;
        scanStopTask = null;
        if (task != null) {
            task.cancel(false);
        }
    }

    // --- NUS ----------------------------------------------------------------

    /**
     * Открывает NUS-соединение (connect → дерево GATT → подписка TX).
     * Ретраи открытия — внутри {@link NusConnection}. События — на потоках ядра.
     */
    public NusConnection openNus(String deviceId, NusListener listener) {
        return core().startNus(deviceId, NUS_RX_UUID, NUS_TX_UUID, listener);
    }

    /** Новый неподключённый {@link BleLink} поверх этого транспорта. */
    public BleLink createLink() {
        return new BleLink(this);
    }

    @PreDestroy
    public void shutdown() {
        try {
            stopScan();
        } catch (RuntimeException e) {
            log.warn("BLE: ошибка при остановке скана при завершении: {}", e.getMessage());
        }
    }
}
