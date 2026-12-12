package org.example.protocols.spbstu.mcps;

import java.nio.charset.StandardCharsets;
import java.util.Map;

import lombok.extern.slf4j.Slf4j;
import org.example.protocols.command.ArgumentDescriptor;
import org.example.protocols.command.CommandType;
import org.example.protocols.command.SingleCommand;
import org.example.protocols.device.DeviceCommandRegistry;
import org.example.services.pooling.answers.AnswerValues;

@Slf4j
public class SPbSTuMcpsCommandRegistry extends DeviceCommandRegistry {

    @Override
    protected void initCommands() {
        commandList.addCommand(createGetModeCommand());
        commandList.addCommand(createGetInputCommand());
        commandList.addCommand(createGetOutputCommand());
        commandList.addCommand(createGetAllInputsCommand());
        commandList.addCommand(createGetAllOutputsCommand());
        commandList.addCommand(createSetOutputCommand());
    }

    private SingleCommand createGetModeCommand() {
        return new SingleCommand(
                "getMode",
                "Режим работы (ручной / автоматический)",
                "getMode",
                null,
                args -> "@RDMD".getBytes(StandardCharsets.US_ASCII),
                this::parseGetModeResponse,
                20,
                CommandType.ASCII
        );
    }

    private SingleCommand createGetInputCommand() {
        SingleCommand command = new SingleCommand(
                "getInput",
                "Состояние входа IN [01-15]",
                "getInput",
                null,
                args -> String.format("@RI%02d", channel(args, "channel", 1))
                        .getBytes(StandardCharsets.US_ASCII),
                this::parseGetInputResponse,
                15,
                CommandType.ASCII
        );
        command.addArgument(new ArgumentDescriptor(
                "channel",
                Float.class,
                1.0f,
                val -> inRange(val, 1, 15)
        ));
        return command;
    }

    private SingleCommand createGetOutputCommand() {
        SingleCommand command = new SingleCommand(
                "getOutput",
                "Состояние выхода OUT [01-15]",
                "getOutput",
                null,
                args -> String.format("@RO%02d", channel(args, "channel", 1))
                        .getBytes(StandardCharsets.US_ASCII),
                this::parseGetOutputResponse,
                15,
                CommandType.ASCII
        );
        command.addArgument(new ArgumentDescriptor(
                "channel",
                Float.class,
                1.0f,
                val -> inRange(val, 1, 15)
        ));
        return command;
    }

    private SingleCommand createGetAllInputsCommand() {
        return new SingleCommand(
                "getAllInputs",
                "Состояние всех входов IN",
                "getAllInputs",
                null,
                args -> "@RPIN".getBytes(StandardCharsets.US_ASCII),
                this::parseGetAllInputsResponse,
                25,
                CommandType.ASCII
        );
    }

    private SingleCommand createGetAllOutputsCommand() {
        return new SingleCommand(
                "getAllOutputs",
                "Состояние всех выходов OUT",
                "getAllOutputs",
                null,
                args -> "@RPOU".getBytes(StandardCharsets.US_ASCII),
                this::parseGetAllOutputsResponse,
                25,
                CommandType.ASCII
        );
    }

    private SingleCommand createSetOutputCommand() {
        SingleCommand command = new SingleCommand(
                "setOutput",
                "Задать выход OUT [01-15] [0/1] [,time 0-65535 if 1]",
                "setOutput",
                null,
                args -> {
                    int ch = channel(args, "channel", 1);
                    int b = (int) Math.round(number(args, "b", 0));
                    int time = (int) Math.round(number(args, "time", 0));
                    if (b == 0) {
                        return String.format("@WR%02d %d", ch, b).getBytes(StandardCharsets.US_ASCII);
                    }
                    return String.format("@WR%02d %d,%d", ch, b, time)
                            .getBytes(StandardCharsets.US_ASCII);
                },
                this::parseSetOutputResponse,
                15,
                CommandType.ASCII
        );
        command.addArgument(new ArgumentDescriptor(
                "channel",
                Float.class,
                1.0f,
                val -> inRange(val, 1, 15)
        ));
        command.addArgument(new ArgumentDescriptor(
                "b",
                Float.class,
                0.0f,
                val -> inRange(val, 0, 1)
        ));
        command.addArgument(new ArgumentDescriptor(
                "time",
                Float.class,
                0.0f,
                val -> inRange(val, 0, 65535)
        ));
        return command;
    }

    // =====================================================================
    // Числовые аргументы: Number/String, значения по умолчанию для build(Map.of())
    // =====================================================================

    private static int channel(Map<String, Object> args, String key, int defaultValue) {
        return (int) Math.round(number(args, key, defaultValue));
    }

    private static double number(Map<String, Object> args, String key, double defaultValue) {
        Object value = args.get(key);
        if (value == null) {
            return defaultValue;
        }
        if (value instanceof Number n) {
            return n.doubleValue();
        }
        String text = String.valueOf(value).trim().replace(',', '.');
        try {
            return Double.parseDouble(text);
        }
        catch (NumberFormatException e) {
            throw new IllegalArgumentException("Invalid value for " + key + ": " + value);
        }
    }

    private static boolean inRange(Object value, double min, double max) {
        if (value == null) {
            return false;
        }
        double number;
        if (value instanceof Number n) {
            number = n.doubleValue();
        }
        else if (value instanceof String s) {
            try {
                number = Double.parseDouble(s.trim().replace(',', '.'));
            }
            catch (NumberFormatException e) {
                return false;
            }
        }
        else {
            return false;
        }
        return number >= min && number <= max;
    }

    private static String text(byte[] response) {
        if (response == null) {
            return null;
        }
        return new String(response, StandardCharsets.US_ASCII).trim();
    }

    // =====================================================================
    // Парсеры: принимают как формат ответа @RA..., так и эхо собственных команд @RI/@RO/@RP...
    // =====================================================================

    private AnswerValues parseGetModeResponse(byte[] response) {
        String s = text(response);
        if (s == null) {
            return null;
        }
        String mode;
        if (s.startsWith("@RAMD ")) {
            mode = s.substring(6);
        }
        else if (s.startsWith("@RDMD ")) {
            mode = s.substring(6);
        }
        else {
            log.info("Unexpected response for getMode: " + s);
            return null;
        }
        double val = "Auto".equals(mode) ? 1.0 : 0.0;
        AnswerValues av = new AnswerValues(1);
        av.addValue(val, mode);
        return av;
    }

    private AnswerValues parseGetInputResponse(byte[] response) {
        return parseChannelResponse(response, "@RI", "getInput");
    }

    private AnswerValues parseGetOutputResponse(byte[] response) {
        return parseChannelResponse(response, "@RO", "getOutput");
    }

    private AnswerValues parseChannelResponse(byte[] response, String ownPrefix, String label) {
        String s = text(response);
        if (s == null) {
            return null;
        }
        boolean knownPrefix = s.startsWith(ownPrefix) || s.startsWith("@RA");
        if (knownPrefix && s.length() >= 7 && s.charAt(5) == ' ') {
            String b = s.substring(6);
            if ("0".equals(b) || "1".equals(b)) {
                double val = Double.parseDouble(b);
                AnswerValues av = new AnswerValues(1);
                av.addValue(val, b);
                return av;
            }
        }
        log.info("Unexpected response for " + label + ": " + s);
        return null;
    }

    private AnswerValues parseGetAllInputsResponse(byte[] response) {
        return parseAllChannels(response, "@RAIN ", "@RPIN ", "getAllInputs");
    }

    private AnswerValues parseGetAllOutputsResponse(byte[] response) {
        return parseAllChannels(response, "@RAOU ", "@RPOU ", "getAllOutputs");
    }

    private AnswerValues parseAllChannels(byte[] response, String responsePrefix,
                                          String ownPrefix, String label) {
        String s = text(response);
        if (s == null) {
            return null;
        }
        if ((s.startsWith(responsePrefix) || s.startsWith(ownPrefix)) && s.length() >= 21) {
            String bits = s.substring(6, 21);
            if (bits.matches("[01]{15}")) {
                AnswerValues av = new AnswerValues(1);
                av.addValue(0.0, bits);
                return av;
            }
        }
        log.info("Unexpected response for " + label + ": " + s);
        return null;
    }

    private AnswerValues parseSetOutputResponse(byte[] response) {
        String s = text(response);
        if (s == null) {
            return null;
        }
        if (s.endsWith(" OK") && s.startsWith("@WR")) {
            AnswerValues av = new AnswerValues(1);
            av.addValue(1.0, "OK");
            return av;
        }
        log.info("Unexpected response for setOutput: " + s);
        return null;
    }
}
