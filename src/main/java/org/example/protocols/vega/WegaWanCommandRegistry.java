package org.example.protocols.vega;


import java.nio.charset.StandardCharsets;

import lombok.extern.slf4j.Slf4j;
import org.example.protocols.command.SingleCommand;
import org.example.protocols.device.DeviceCommandRegistry;
import org.example.services.pooling.answers.AnswerValues;

@Slf4j
public class WegaWanCommandRegistry extends DeviceCommandRegistry {
    @Override
    protected void initCommands() {
        commandList.addCommand(createMeasCurrCmd());
        commandList.addCommand(createMeasVoltCmd());
        commandList.addCommand(createGetVoltCmd());
        // Добавление других команд
    }

    private SingleCommand createMeasCurrCmd() {
        return new SingleCommand(
                "MEAS:CURR?",
                "MEAS:CURR? - запрос измеренного значения силы тока.",
                this::parseMeasCurrCmd,
                5000
        );
    }

    private SingleCommand createMeasVoltCmd() {
        return new SingleCommand(
                "MEAS:VOLT?",
                "MEAS:VOLT? - запрос измеренного значения напряжения.",
                this::parseMeasVoltCmd,
                5000
        );
    }

    private SingleCommand createGetVoltCmd() {
        return new SingleCommand(
                "OUTPut?",
                "OUTPut? - запрос заданного напряжения.",
                this::parseGetVoltCmd,
                5000
        );
    }


    private AnswerValues parseMeasCurrCmd(byte[] response) {
        return parseNumericResponse(response, "A", "MEAS:CURR?");
    }

    private AnswerValues parseNumericResponse(byte[] response, String unit, String commandName) {
        log.info("Proceed " + commandName);
        if (response == null) {
            log.warn("Null answer for " + commandName);
            return null;
        }
        if (response.length <= 1 || response.length >= 8) {
            log.warn("Wrong answer length " + response.length);
            return null;
        }
        String text = new String(response, StandardCharsets.US_ASCII);
        if (!text.contains(".")) {
            log.warn("Answer doesnt contain dot " + text);
            return null;
        }
        double value = parseSubResponse(response);
        if (Double.isNaN(value)) {
            value = -2;
        }
        AnswerValues answerValues = new AnswerValues(1);
        answerValues.addValue(value, unit);
        return answerValues;
    }



    private AnswerValues parseMeasVoltCmd(byte[] response) {
        return parseNumericResponse(response, "V", "MEAS:VOLT?");
    }


    private AnswerValues parseGetVoltCmd(byte[] response) {
        log.info("Proceed OUTPut ");
        if (response == null) {
            log.warn("Null answer for OUTPut");
            return null;
        }
        if (response.length <= 1 || response.length >= 6) {
            log.warn("Wrong answer length " + response.length);
            return null;
        }
        if (response[0] != 'O') {
            log.warn("Wrong 'O' position  ");
            return null;
        }
        String rsp = new String(response, StandardCharsets.US_ASCII);
        int outputState;
        if (rsp.contains("OFF")) {
            outputState = 0;
        }
        else if (rsp.contains("ON")) {
            outputState = 1;
        }
        else {
            log.warn("???" + rsp);
            outputState = -2;
        }
        AnswerValues answerValues = new AnswerValues(1);
        answerValues.addValue(outputState, "bool");
        return answerValues;
    }



    // Вынесенные методы для повторного использования
    private double parseSubResponse(byte[] subResponse) {
        if (subResponse == null) {
            return Double.NaN;
        }
        try {
            return Double.parseDouble(new String(subResponse, StandardCharsets.US_ASCII).trim());
        }
        catch (NumberFormatException e) {
            return Double.NaN;
        }
    }



}
