package org.example.protocols.spbstu.fvd1;

import java.nio.charset.StandardCharsets;
import java.util.Map;

import lombok.extern.slf4j.Slf4j;
import org.example.protocols.command.ArgumentDescriptor;
import org.example.protocols.command.CommandType;
import org.example.protocols.command.SingleCommand;
import org.example.protocols.device.DeviceCommandRegistry;
import org.example.services.pooling.answers.AnswerValues;

/**
 * Реестр команд FVD-1 — генератор высоковольтных импульсов (прошивка SPBSTU,
 * тот же @-формат, что у SPbSTuMcps). Источник: docs/devices/
 * «FVD-1_Протокол ASCII» (RS-485, 9600 8N1, постфикс CRLF).
 *
 * <p>13 команд документа: 5 чтений (@RDMD/@RDUH/@RDUL/@RDTH/@RDTL →
 * @RAUH/@RAUL/@RATH/@RATL с int) и 8 записей (@WRUH/@WRUL/@WRTH/@WRTL/@WRTP
 * с int → OK; @ST1P/@STNP/@STOP без параметров → OK).
 *
 * <p>Замечание документа: в примере ответа на RDTL напечатано @RATH —
 * вероятная опечатка; парсер принимает и @RATL (по документу), и @RATH
 * (как реально отвечает прибор).
 */
@Slf4j
public class Fvd1CommandRegistry extends DeviceCommandRegistry {

    @Override
    protected void initCommands() {
        commandList.addCommand(createGetModeCommand());
        commandList.addCommand(createGetCommand("getUh", "@RDUH",
                "Амплитуда высоковольтного импульса, В", "@RDUH", "@RAUH"));
        commandList.addCommand(createGetCommand("getUl", "@RDUL",
                "Напряжение удержания, В", "@RDUL", "@RAUL"));
        commandList.addCommand(createGetCommand("getTh", "@RDTH",
                "Длительность высоковольтного импульса, мкс", "@RDTH", "@RATH"));
        commandList.addCommand(createGetTlCommand());
        commandList.addCommand(createSetIntCommand("setUh", "@WRUH",
                "Амплитуда высоковольтного импульса, В", "@WRUH"));
        commandList.addCommand(createSetIntCommand("setUl", "@WRUL",
                "Напряжение удержания, В", "@WRUL"));
        commandList.addCommand(createSetIntCommand("setTh", "@WRTH",
                "Длительность высоковольтного импульса, мкс", "@WRTH"));
        commandList.addCommand(createSetIntCommand("setTl", "@WRTL",
                "Длительность напряжения удержания, мкс", "@WRTL"));
        commandList.addCommand(createSetIntCommand("setTp", "@WRTP",
                "Период генерации импульсов, мс", "@WRTP"));
        commandList.addCommand(createActionCommand("singlePulse", "@ST1P",
                "Запуск одиночного импульса", "@ST1P"));
        commandList.addCommand(createActionCommand("startSequence", "@STNP",
                "Запуск последовательности импульсов", "@STNP"));
        commandList.addCommand(createActionCommand("stop", "@STOP",
                "Останов генерации импульсов", "@STOP"));
    }

    // ------------------------------------------------------------------
    // Чтения
    // ------------------------------------------------------------------

    private SingleCommand createGetModeCommand() {
        return new SingleCommand(
                "getMode",
                "Режим работы (Manual / Auto)",
                "@RDMD",
                null,
                args -> "@RDMD".getBytes(StandardCharsets.US_ASCII),
                this::parseGetModeResponse,
                20,
                CommandType.ASCII
        );
    }

    private SingleCommand createGetCommand(String name, String mapKey,
                                           String description, String request,
                                           String answerPrefix) {
        return new SingleCommand(
                name,
                description,
                mapKey,
                null,
                args -> request.getBytes(StandardCharsets.US_ASCII),
                response -> parseIntResponse(response, answerPrefix, request),
                20,
                CommandType.ASCII
        );
    }

    /** RDTL: в примере документа опечатка (@RATH) — принимаем оба варианта ответа. */
    private SingleCommand createGetTlCommand() {
        return new SingleCommand(
                "getTl",
                "Длительность напряжения удержания, мкс",
                "@RDTL",
                null,
                args -> "@RDTL".getBytes(StandardCharsets.US_ASCII),
                response -> {
                    AnswerValues values = parseIntResponse(response, "@RATL", "@RDTL");
                    if (values == null) {
                        values = parseIntResponse(response, "@RATH", "@RDTL");
                    }
                    return values;
                },
                20,
                CommandType.ASCII
        );
    }

    // ------------------------------------------------------------------
    // Записи
    // ------------------------------------------------------------------

    private SingleCommand createSetIntCommand(String name, String mapKey,
                                              String description, String request) {
        SingleCommand command = new SingleCommand(
                name,
                description,
                mapKey,
                null,
                args -> {
                    int value = (int) Math.round(number(args, "value", 0));
                    return (request + " " + value).getBytes(StandardCharsets.US_ASCII);
                },
                response -> parseOkResponse(response, request),
                20,
                CommandType.ASCII
        );
        command.addArgument(new ArgumentDescriptor(
                "value",
                Integer.class,
                0,
                val -> ((Number) val).intValue() >= 0
        ));
        return command;
    }

    private SingleCommand createActionCommand(String name, String mapKey,
                                              String description, String request) {
        return new SingleCommand(
                name,
                description,
                mapKey,
                null,
                args -> request.getBytes(StandardCharsets.US_ASCII),
                response -> parseOkResponse(response, request),
                20,
                CommandType.ASCII
        );
    }

    // ------------------------------------------------------------------
    // Парсеры ответов
    // ------------------------------------------------------------------

    private AnswerValues parseGetModeResponse(byte[] response) {
        String s = text(response);
        if (s == null) {
            return null;
        }
        String mode;
        if (s.startsWith("@RAMD ")) {
            mode = s.substring(6);
        } else if (s.startsWith("@RDMD ")) {
            mode = s.substring(6);
        } else {
            log.info("Unexpected response for getMode: " + s);
            return null;
        }
        double val = "Auto".equals(mode) ? 1.0 : 0.0;
        AnswerValues av = new AnswerValues(1);
        av.addValue(val, mode);
        return av;
    }

    /** Целочисленный ответ: {@code @RAxx <int>} → значение + единица из запроса. */
    private AnswerValues parseIntResponse(byte[] response, String answerPrefix,
                                          String requestName) {
        String s = text(response);
        if (s == null) {
            return null;
        }
        if (!s.startsWith(answerPrefix + " ")) {
            log.info("Unexpected response for " + requestName + ": " + s);
            return null;
        }
        try {
            int value = Integer.parseInt(s.substring(answerPrefix.length() + 1).trim());
            AnswerValues av = new AnswerValues(1);
            av.addValue(value, unitFor(requestName));
            return av;
        } catch (NumberFormatException e) {
            log.info("Non-numeric response for " + requestName + ": " + s);
            return null;
        }
    }

    /** Подтверждение записи/действия: {@code @<запрос> OK} → 1.0 "OK". */
    private AnswerValues parseOkResponse(byte[] response, String request) {
        String s = text(response);
        if (s == null) {
            return null;
        }
        if (s.equals(request + " OK")) {
            AnswerValues av = new AnswerValues(1);
            av.addValue(1.0, "OK");
            return av;
        }
        log.info("Unexpected response for " + request + ": " + s);
        return null;
    }

    private static String unitFor(String requestName) {
        if (requestName.contains("Uh") || requestName.contains("Ul")) {
            return " В";
        }
        return " мкс";
    }

    private static String text(byte[] response) {
        if (response == null) {
            return null;
        }
        return new String(response, StandardCharsets.US_ASCII).trim();
    }

    private static double number(Map<String, Object> args, String key, double defaultValue) {
        Object value = args.get(key);
        if (value == null) {
            return defaultValue;
        }
        if (value instanceof Number n) {
            return n.doubleValue();
        }
        try {
            return Double.parseDouble(String.valueOf(value));
        } catch (NumberFormatException e) {
            return defaultValue;
        }
    }
}
