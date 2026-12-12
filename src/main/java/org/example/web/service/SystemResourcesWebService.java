package org.example.web.service;

import java.lang.management.ManagementFactory;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import org.springframework.stereotype.Service;

/**
 * Снимок «Ресурсы системы» для веб-дубля окна DebugWindow: инфо о среде,
 * память JVM, потоки, загрузка CPU процесса.
 */
@Service
public class SystemResourcesWebService {

    /** Перевод доли загрузки (0..1) в проценты. */
    private static final double PERCENT = 100.0;

    public record ThreadRow(String name, String state) {
    }

    public record ResourceStatus(
            String user, String os, String javaVersion, String javaHome,
            int processors, long maxMemory, long allocatedMemory,
            long usedMemory, long freeMemory,
            double processCpuLoadPercent, int liveThreads, long uptimeMs,
            List<ThreadRow> threads) {
    }

    public ResourceStatus snapshot() {
        Runtime runtime = Runtime.getRuntime();
        long max = runtime.maxMemory();
        long allocated = runtime.totalMemory();
        long free = runtime.freeMemory();

        com.sun.management.OperatingSystemMXBean osBean =
                (com.sun.management.OperatingSystemMXBean)
                        ManagementFactory.getOperatingSystemMXBean();
        double cpu = osBean.getProcessCpuLoad() * PERCENT;

        List<ThreadRow> threads = new ArrayList<>();
        for (Thread thread : Thread.getAllStackTraces().keySet()) {
            threads.add(new ThreadRow(thread.getName(), thread.getState().name()));
        }
        threads.sort(Comparator.comparing(ThreadRow::name));

        return new ResourceStatus(
                System.getProperty("user.name"),
                System.getProperty("os.name") + " " + System.getProperty("os.arch"),
                System.getProperty("java.version"),
                System.getProperty("java.home"),
                runtime.availableProcessors(),
                max, allocated, allocated - free, free,
                cpu < 0 ? -1 : cpu,
                threads.size(),
                ManagementFactory.getRuntimeMXBean().getUptime(),
                threads);
    }
}
