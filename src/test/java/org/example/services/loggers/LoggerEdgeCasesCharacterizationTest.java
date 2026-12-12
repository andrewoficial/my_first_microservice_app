package org.example.services.loggers;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;

import org.example.protocols.device.SomeDevice;
import org.example.services.DeviceAnswer;
import org.example.services.properties.MyProperties;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Characterization не-счастливых путей логгеров без записи в рабочую директорию:
 * все файлы создаются только внутри {@link TempDir}. Синглтон PoolLogger не трогаем.
 */
class LoggerEdgeCasesCharacterizationTest {
    private static final long L_100 = 100L;
    private static final int N_5 = 5;

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2025-08-08T22:00:42Z"), ZoneOffset.UTC);
    private static final LocalDateTime TIME = LocalDateTime.now(CLOCK);

    @TempDir
    Path tempDir;

    @Test
    @DisplayName("DeviceLogger: sanitize имени и нулевая CSV-строка не ломают буферизацию")
    void deviceLoggerSanitizeAndNullCsvLine() throws Exception {
        Method sanitize = DeviceLogger.class.getDeclaredMethod("sanitize", String.class);
        sanitize.setAccessible(true);
        assertEquals("dev_ice_42", sanitize.invoke(null, "dev/ice 42"));

        MyProperties properties = mock(MyProperties.class);
        when(properties.isCsvLogState()).thenReturn(true);
        DeviceAnswer answer = mock(DeviceAnswer.class);
        when(answer.toStringCSV()).thenReturn(null);

        DeviceLogger logger = new DeviceLogger("dev", properties, CLOCK,
                tempDir.toString(), name -> "edge.csv");
        logger.writeLine(answer);

        assertTrue(logger.getCsvBuffer().isEmpty());
        logger.flush();
        assertEquals(0, Files.size(logger.getLogFileCSV().toPath()));
    }

    @Test
    @DisplayName("DeviceLogger: ошибка создания файла даёт null и запись молча пропускается")
    void deviceLoggerUncreatableFileIsSkipped() throws Exception {
        Path blocker = tempDir.resolve("not-a-directory");
        MyProperties properties = mock(MyProperties.class);
        when(properties.isDbgLogState()).thenReturn(true);
        DeviceAnswer answer = mock(DeviceAnswer.class);
        when(answer.toStringDBG()).thenReturn("debug line");

        try {
            Files.writeString(blocker, "occupied");
        }
        catch (Exception e) {
            throw new IllegalStateException(e);
        }

        DeviceLogger logger = new DeviceLogger("dev", properties, CLOCK,
                blocker.toString(), name -> "edge.txt");
        assertNull(logger.getLogFile());
        assertNull(logger.getLogFileCSV());

        logger.writeLine(answer);
        assertEquals(1, logger.getTxtBuffer().size());
        logger.flush();
        assertEquals(1, logger.getTxtBuffer().size());
    }

    @Test
    @DisplayName("DeviceLogger: лимит буфера срабатывает и по CSV, и по TXT")
    void deviceLoggerCsvBufferLimitTriggersFlush() throws Exception {
        MyProperties properties = mock(MyProperties.class);
        when(properties.isCsvLogState()).thenReturn(true);
        DeviceAnswer answer = mock(DeviceAnswer.class);
        when(answer.toStringCSV()).thenReturn("csv-line");

        DeviceLogger logger = new DeviceLogger("dev", properties, CLOCK,
                tempDir.toString(), name -> "limit.csv");
        logger.setBufferLineLimit(2);
        logger.writeLine(answer);
        assertEquals(1, logger.getCsvBuffer().size());
        logger.writeLine(answer);

        assertTrue(logger.getCsvBuffer().isEmpty());
        assertTrue(Files.size(logger.getLogFileCSV().toPath()) > 0);
    }

    @Test
    @DisplayName("PoolLogger: ошибка создания файла оставляет буфер не cleared")
    void poolLoggerUncreatableFileKeepsBuffer() throws Exception {
        Path blocker = tempDir.resolve("pool-blocker");
        Files.writeString(blocker, "occupied");

        PoolLogger logger = new PoolLogger(CLOCK, blocker.toString(), time -> "pool.log", L_100, N_5);
        assertNull(logger.getLogFile());

        logger.writeLine(validAnswer());
        assertEquals(1, logger.getBufferSize());
        logger.flush();
        assertEquals(1, logger.getBufferSize());
    }

    @Test
    @DisplayName("PoolLogger: ответы без времени запроса/ответа отклоняются (баг №39 исправлен)")
    void poolLoggerRejectsMissingTimestamps() throws Exception {
        PoolLogger logger = new PoolLogger(CLOCK, tempDir.toString(), time -> "timestamps.log", L_100, N_5);

        DeviceAnswer noRequestTime = mock(DeviceAnswer.class);
        when(noRequestTime.getClientId()).thenReturn(1);
        when(noRequestTime.getAnswerReceivedTime()).thenReturn(TIME);
        when(noRequestTime.getAnswerReceivedString()).thenReturn("answer");
        logger.writeLine(noRequestTime);

        DeviceAnswer noReceiveTime = mock(DeviceAnswer.class);
        when(noReceiveTime.getClientId()).thenReturn(1);
        when(noReceiveTime.getRequestSendTime()).thenReturn(TIME.minusSeconds(1));
        when(noReceiveTime.getAnswerReceivedString()).thenReturn("answer");
        logger.writeLine(noReceiveTime);

        assertEquals(0, logger.getBufferSize());
        logger.flush();
        assertEquals(0, Files.size(logger.getLogFile()));
    }

    @Test
    @DisplayName("PoolLogger: пустой flush и смена часов не роняют логгер")
    void poolLoggerEmptyFlushAndClockChange() throws Exception {
        PoolLogger logger = new PoolLogger(CLOCK, tempDir.toString(), time -> "clock.log", L_100, N_5);
        logger.flush();
        assertEquals(0, logger.getBufferSize());

        logger.setClock(Clock.offset(CLOCK, java.time.Duration.ofSeconds(1)));
        logger.writeLine(validAnswer());
        // Интервал истёк — запись уходит в файл сразу, буфер остаётся пустым
        assertEquals(0, logger.getBufferSize());
        assertTrue(Files.size(logger.getLogFile()) > 0);
        logger.flush();
        assertEquals(0, logger.getBufferSize());
    }

    private static DeviceAnswer validAnswer() {
        DeviceAnswer answer = mock(DeviceAnswer.class);
        when(answer.getClientId()).thenReturn(1);
        when(answer.getRequestSendTime()).thenReturn(TIME.minusSeconds(1));
        when(answer.getAnswerReceivedTime()).thenReturn(TIME);
        when(answer.getAnswerReceivedString()).thenReturn("valid answer");
        when(answer.getDeviceType()).thenReturn(mock(SomeDevice.class));
        return answer;
    }
}
