package org.example.protocols.mipex;

import static org.example.services.utilites.MyUtilities.*;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;

import lombok.extern.slf4j.Slf4j;
import org.example.protocols.command.ArgumentDescriptor;
import org.example.protocols.command.CommandType;
import org.example.protocols.command.SingleCommand;
import org.example.protocols.device.DeviceCommandRegistry;
import org.example.protocols.mipex.parsers.ZERO2Parser;
import org.example.services.pooling.answers.AnswerStorage;
import org.example.services.pooling.answers.AnswerValues;

@Slf4j
public class Mipex2CommandRegistry extends DeviceCommandRegistry {
    private final ZERO2Parser fuluParser = new ZERO2Parser();

    public Mipex2CommandRegistry() {
        this(null);
    }

    /**
     * @param answerStorage привязка «серийник → вкладка»; null — не пишется (тесты)
     */
    public Mipex2CommandRegistry(AnswerStorage answerStorage) {
        super(answerStorage);
    }

    @Override
    protected void initCommands() {
        commandList.addCommand(createFCommand());
        commandList.addCommand(createFuluCommand());
        commandList.addCommand(createSetConcCommand());
        commandList.addCommand(createSrevCommand());
        commandList.addCommand(createSralCommand());
        commandList.addCommand(createIdCommand());
        commandList.addCommand(createCcsCommand());
        commandList.addCommand(createCksCommand());
    }

    private SingleCommand createFCommand() {
        return new SingleCommand(
            "F",
            "Получение текущих значенией",
            this::parseFResponse,
            74
        );
    }

    private SingleCommand createFuluCommand() {
        return new SingleCommand(
                "ZERO2",
                "Установка нуля",
                this::parseFULUResponse,
                50
        );
    }


    private AnswerValues parseFULUResponse(byte[] response) {
        log.info("[mipex2:parse] ZERO2 -> parseFULUResponse, len={}", response.length);
        return this.fuluParser.parseZero2Response(response);
    }

    private SingleCommand createSetConcCommand() {
        byte[] baseBody = "CALB 0000".getBytes();
        ZERO2Parser parser = new ZERO2Parser();
        SingleCommand command = new SingleCommand(
                "CALB ",
                "CALB 0225 - Установка 2.25 VOL",
                "setConc",
                baseBody, // Dynamic
                args -> {
                    Float value = (Float) args.getOrDefault("value", 0.0f);
                    // Добавляем префикс "CALB "
                    return buildCommand("CALB", value).getBytes();
                },
                this::parseCalbResponse,
                60,
                CommandType.BINARY
        );
        command.addArgument(new ArgumentDescriptor(
                "value",
                Float.class,
                2.2f,
                val -> (Float) val >= 0
        ));
        return command;
    }

    /**
     * Формат ответа сенсора на CALB: эхо команды + « OK» либо « FAULT»
     * (реальный случай COM9 2026-12-07 23:47: «CALB 0220 FAULT» — сенсор
     * отказал в калибровке при C1=0). FAULT — отрицательное значение.
     */
    private AnswerValues parseCalbResponse(byte[] response) {
        log.info("[mipex2:parse] CALB -> len={}", response.length);
        String text = new String(response, StandardCharsets.US_ASCII).trim();
        AnswerValues answerValues = new AnswerValues(1);
        if (text.endsWith("OK")) {
            answerValues.addValue(1.0, "Result");
        }
        else if (text.endsWith("FAULT")) {
            answerValues.addValue(-1.0, "Fault");
        }
        else {
            log.warn("[mipex2:parse] CALB неожиданный ответ [{}]", text);
            return null;
        }
        return answerValues;
    }

    // ------------------------------------------------------------------
    // Команды опроса, обнаруженные на живом сенсоре (COM9, 2026-12-07 23:44)
    // ------------------------------------------------------------------

    /** SREV? — версия прошивки, ответ текстом: 'MIPEX-2_25.6'. */
    private SingleCommand createSrevCommand() {
        return new SingleCommand(
                "SREV?",
                "SREV? - Версия прошивки",
                r -> parseTextResponse(r, "SREV?"),
                14
        );
    }

    /** SRAL? — серийный номер, ответ 8 цифр: '00799369'. */
    private SingleCommand createSralCommand() {
        return new SingleCommand(
                "SRAL?",
                "SRAL? - Серийный номер",
                this::parseSralResponse,
                10
        );
    }

    /** ID? — идентификация: '02111 00746362 11 MIPEX-2_25.6T67'.
     * Раскладывается в 4 поля: артикул MIPEX-02-B-C-D (4-я цифра = целевой газ:
     * 1=CH4, 2=C3H8/CmHn, 3=CO2, 4=CH4/CH4+C2H6), SN, RX-код (11 = CH4 0..5% об.), версия. */
    private SingleCommand createIdCommand() {
        return new SingleCommand(
                "ID?",
                "ID? - Артикул (4-я цифра = газ), SN, RX-код, версия",
                this::parseIdResponse,
                32
        );
    }

    private AnswerValues parseIdResponse(byte[] response) {
        log.info("[mipex2:parse] ID? -> len={}", response.length);
        String[] parts = new String(response, StandardCharsets.US_ASCII).trim().split("\\s+");
        if (parts.length < 4) {
            log.warn("[mipex2:parse] ID? ожидалось 4 поля, получено {}", parts.length);
            return null;
        }
        try {
            AnswerValues answerValues = new AnswerValues(4);
            // Артикул и версия — коды, оставляем текстом (ведущие нули артикула значимы)
            answerValues.addValue(0.0, parts[0]);
            answerValues.addValue(Double.parseDouble(parts[1]), "SN");
            answerValues.addValue(Double.parseDouble(parts[2]), "RX");
            answerValues.addValue(0.0, String.join(" ",
                    Arrays.copyOfRange(parts, 3, parts.length)));
            return answerValues;
        }
        catch (NumberFormatException e) {
            log.warn("[mipex2:parse] ID? нечисловые SN/RX [{}]", Arrays.toString(parts));
            return null;
        }
    }

    /** CCS — Conc Celsius Status: '00000 00026\t00010'. */
    private SingleCommand createCcsCommand() {
        return new SingleCommand(
                "CCS",
                "CCS - Conc, Celsius, Status",
                this::parseCcsResponse,
                19
        );
    }

    /** CKS — Conc Kelvin Status: '00000 00299\t00000'. */
    private SingleCommand createCksCommand() {
        return new SingleCommand(
                "CKS",
                "CKS - Conc, Kelvin, Status",
                this::parseCksResponse,
                19
        );
    }

    /** Текстовый ответ до CR — значение в units, value = 0 (канал каталога текстовый). */
    private AnswerValues parseTextResponse(byte[] response, String marker) {
        log.info("[mipex2:parse] {} -> len={}", marker, response.length);
        String text = new String(response, StandardCharsets.US_ASCII).trim();
        if (text.isEmpty()) {
            log.warn("[mipex2:parse] {} пустой ответ", marker);
            return null;
        }
        AnswerValues answerValues = new AnswerValues(1);
        answerValues.addValue(0.0, text);
        return answerValues;
    }

    private AnswerValues parseSralResponse(byte[] response) {
        log.info("[mipex2:parse] SRAL? -> len={}", response.length);
        String text = new String(response, StandardCharsets.US_ASCII).trim();
        try {
            AnswerValues answerValues = new AnswerValues(1);
            answerValues.addValue(Double.parseDouble(text), "SN");
            return answerValues;
        }
        catch (NumberFormatException e) {
            log.warn("[mipex2:parse] SRAL? не число [{}]", text);
            return null;
        }
    }

    /** Три числа через пробел/табуляцию: '00000 00026\t00010'. */
    private AnswerValues parseTripleResponse(byte[] response, String marker,
                                             String unit1, String unit2, String unit3) {
        log.info("[mipex2:parse] {} -> len={}", marker, response.length);
        String[] parts = new String(response, StandardCharsets.US_ASCII).trim().split("[\\s\\t]+");
        if (parts.length != 3) {
            log.warn("[mipex2:parse] {} ожидалось 3 поля, получено {}", marker, parts.length);
            return null;
        }
        try {
            AnswerValues answerValues = new AnswerValues(3);
            answerValues.addValue(Double.parseDouble(parts[0]), unit1);
            answerValues.addValue(Double.parseDouble(parts[1]), unit2);
            answerValues.addValue(Double.parseDouble(parts[2]), unit3);
            return answerValues;
        }
        catch (NumberFormatException e) {
            log.warn("[mipex2:parse] {} нечисловые поля [{}]", marker, Arrays.toString(parts));
            return null;
        }
    }

    private AnswerValues parseCcsResponse(byte[] response) {
        // Имена полей подтверждены оператором (сеанс COM9 2026-12-07):
        // CCS = Concentration / CelsiusDegree / SensorStatus
        return parseTripleResponse(response, "CCS", "Concentration", "CelsiusDegree", "SensorStatus");
    }

    private AnswerValues parseCksResponse(byte[] response) {
        // CKS = Conc / KelvinDegree / SensorStatus
        return parseTripleResponse(response, "CKS", "Conc", "KelvinDegree", "SensorStatus");
    }

    public String buildCommand(String body, double value) {
        // Умножаем на 100 и преобразуем в целое число
        int intValue = (int) Math.round(value * 100);

        // Форматируем в 4-значное число с ведущими нулями
        String formatted = String.format("%04d", intValue);

        // Добавляем префикс "CALB "
        return body + " " + formatted;
    }

    private AnswerValues parseFResponse(byte[] response) {
        AnswerValues answerValues = null;
        log.info("[mipex2:parse] F -> parseFResponse, len={}", response.length);
        String example = "02750\t07518\t00023\t00323\t08614\t01695\t06353\t03314\t03314\t00001\t08500012\t0x0D";

        // CRC лежит в [70], поэтому 68/69/70-байтные обрезки не должны доходить до чтения.
        if (response.length >= 71) {
            if (response[70] != calculateCRCforF(response)) {
                System.out.println("ERROR CRC for F");
                System.out.println("Expected CRC " + calculateCRCforF(response) + " received " + response[70]);
                return null;

            }
            double value = 0.0;
            double serialNumber = 0.0;
            answerValues = new AnswerValues(11);
            //===================================================1...6==============Term================================
            // Term (1-6) with special polynomial
            if (isCorrectNumberF(Arrays.copyOfRange(response, 1, 6))) {
                long raw = parseAsciiDigits(response, 1, 5);
                value = (raw * raw * -0.00000002) - (raw * 0.0412) + 93.116;
                answerValues.addValue(value, " °C");
            }
            else {
                System.out.println("Wrong isCorrectNumberF position " + Arrays.toString(Arrays.copyOfRange(response, 1, 6)));
                answerValues.addValue(-99.99, " °C(ERR)");
                return null;
            }

            //===================================================7...12==============St=================================
            value = 0.0;

            byte[]  subResponse = Arrays.copyOfRange(response, 7, 12);
            if (isCorrectNumberF(subResponse)) {
                boolean success = true;
                // Преобразуем байты ASCII-чисел вручную
                for (int i = 0; i < subResponse.length; i++) {
                    byte b = subResponse[i];
                    // Проверяем, что символ – цифра
                    if (b >= '0' && b <= '9') {
                        value = value * 10 + (b - '0');
                    }
                    else {
                        success = false;
                        break;
                    }
                }

                // Применяем десятичный порядок для получения числа в формате 123.45
                if (success) {
                    answerValues.addValue(value, " St");
                }
                else {
                    answerValues.addValue(-88.88, " 1(ERR)");
                    return null;
                }
            }
            else {
                System.out.println("Wrong isCorrectNumberF position (1)" + Arrays.toString(subResponse));
                answerValues.addValue(-99.99, " 1(ERR)");
                return null;
            }
            //===================================================13...18==============Us================================
            value = 0.0;

            subResponse = Arrays.copyOfRange(response, 13, 18);
            if (isCorrectNumberF(subResponse)) {
                boolean success = true;
                for (int i = 0; i < subResponse.length; i++) {
                    byte b = subResponse[i];
                    if (b >= '0' && b <= '9') {
                        value = value * 10 + (b - '0');
                    }
                    else {
                        success = false;
                        break;
                    }
                }
                if (success) {
                    answerValues.addValue(value, " Us");
                }
                else {
                    answerValues.addValue(-88.88, " 2(ERR)");
                    return null;
                }
            }
            else {
                System.out.println("isCorrectNumberF found error in position (2)" + Arrays.toString(subResponse));
                answerValues.addValue(-99.99, " 2(ERR)");
                return null;
            }
            //===================================================19...24==============Uref==============================
            value = 0.0;

            subResponse = Arrays.copyOfRange(response, 19, 24);
            if (isCorrectNumberF(subResponse)) {
                boolean success = true;
                for (int i = 0; i < subResponse.length; i++) {
                    byte b = subResponse[i];
                    if (b >= '0' && b <= '9') {
                        value = value * 10 + (b - '0');
                    }
                    else {
                        success = false;
                        break;
                    }
                }
                if (success) {
                    answerValues.addValue(value, " Uref");
                }
                else {
                    answerValues.addValue(-88.88, " 3(ERR)");
                    return null;
                }
            }
            else {
                System.out.println("isCorrectNumberF found error in position (3)" + Arrays.toString(subResponse));
                answerValues.addValue(-99.99, " 3(ERR)");
                return null;
            }
            //===================================================25...30==============Stz0==============================
            value = 0.0;

            subResponse = Arrays.copyOfRange(response, 25, 30);  //Сила тока шунт один до полинома
            if (isCorrectNumberF(subResponse)) {
                boolean success = true;
                for (int i = 0; i < subResponse.length; i++) {
                    byte b = subResponse[i];
                    if (b >= '0' && b <= '9') {
                        value = value * 10 + (b - '0');
                    }
                    else {
                        success = false;
                        break;
                    }
                }
                if (success) {
                    answerValues.addValue(value, " Stz0");
                }
                else {
                    answerValues.addValue(-88.88, " 4(ERR)");
                    return null;
                }
            }
            else {
                System.out.println("isCorrectNumberF found error in position (4)" + Arrays.toString(subResponse));
                answerValues.addValue(-99.99, " 4(ERR)");
                return null;
            }
            //===================================================31...36==============Stz===============================
            value = 0.0;

            subResponse = Arrays.copyOfRange(response, 31, 36);  //Сила тока шунт два до полинома
            if (isCorrectNumberF(subResponse)) {
                boolean success = true;
                for (int i = 0; i < subResponse.length; i++) {
                    byte b = subResponse[i];
                    if (b >= '0' && b <= '9') {
                        value = value * 10 + (b - '0');
                    }
                    else {
                        success = false;
                        break;
                    }
                }
                if (success) {
                    answerValues.addValue(value, " Stz");
                }
                else {
                    answerValues.addValue(-88.88, " 5(ERR)");
                    return null;
                }
            }
            else {
                System.out.println("isCorrectNumberF found error in position (5)" + Arrays.toString(subResponse));
                answerValues.addValue(-99.99, " 5(ERR)");
                return null;
            }
            //===================================================37...42==============Stzkt=============================
            value = 0.0;

            subResponse = Arrays.copyOfRange(response, 37, 42);  //Сила тока шунт один после полинома
            if (isCorrectNumberF(subResponse)) {
                boolean success = true;
                for (int i = 0; i < subResponse.length; i++) {
                    byte b = subResponse[i];
                    if (b >= '0' && b <= '9') {
                        value = value * 10 + (b - '0');
                    }
                    else {
                        success = false;
                        break;
                    }
                }
                if (success) {
                    answerValues.addValue(value, " Stzkt");
                }
                else {
                    answerValues.addValue(-88.88, " 6(ERR)");
                    return null;
                }

            }
            else {
                System.out.println("isCorrectNumberF found error in position (6)" + Arrays.toString(subResponse));
                answerValues.addValue(-99.99, " 6(ERR)");
                return null;
            }
            //===================================================43...48==============C0================================
            value = 0.0;

            subResponse = Arrays.copyOfRange(response, 43, 48);  //Сила тока шунт два после полинома
            if (isCorrectNumberFExceptMinus(subResponse)) {
                boolean success = true;
                for (int i = 0; i < subResponse.length; i++) {
                    byte b = subResponse[i];
                    if (b >= '0' && b <= '9') {
                        value = value * 10 + (b - '0');
                    }
                    else {
                        success = false;
                        break;
                    }
                }
                if (success) {
                    answerValues.addValue(value, " Конц. заводск. калибровка (C0)");
                }
                else {
                    answerValues.addValue(-88.88, " 7(ERR)");
                    return null;
                }
            }
            else {
                System.out.println("isCorrectNumberF found error in position (7)" + Arrays.toString(subResponse));
                answerValues.addValue(-99.99, " 7(ERR)");
                return null;
            }
            //===================================================49...54==============C1================================
            value = 0.0;

            subResponse = Arrays.copyOfRange(response, 49, 54);  //Сила тока выбранный результат (ардуиной)
            if (isCorrectNumberFExceptMinus(subResponse)) {
                boolean success = true;
                for (int i = 0; i < subResponse.length; i++) {
                    byte b = subResponse[i];
                    if (b >= '0' && b <= '9') {
                        value = value * 10 + (b - '0');
                    }
                    else {
                        success = false;
                        break;
                    }
                }
                if (success) {
                    answerValues.addValue(value, " Конц. пользов. калибровка (C1)");
                }
                else {
                    answerValues.addValue(-88.88, " 7(ERR)");
                    return null;
                }
            }
            else {
                System.out.println("isCorrectNumberF found error in position (8)" + Arrays.toString(subResponse));
                answerValues.addValue(-99.99, " 8(ERR)");
                return null;
            }
            //===================================================55...60==============C1================================
            value = 0.0;

            subResponse = Arrays.copyOfRange(response, 55, 60);  //Статус
            if (isCorrectNumberF(subResponse)) {
                boolean success = true;
                for (int i = 0; i < subResponse.length; i++) {
                    byte b = subResponse[i];
                    if (b >= '0' && b <= '9') {
                        value = value * 10 + (b - '0');
                    }
                    else {
                        success = false;
                        break;
                    }
                }
                if (success) {
                    answerValues.addValue(value, " Статус");
                }
                else {
                    answerValues.addValue(-88.88, " 9(ERR)");
                    return null;
                }
            }
            else {
                System.out.println("isCorrectNumberF found error in position (9)" + Arrays.toString(subResponse));
                answerValues.addValue(-99.99, " 9(ERR)");
                return null;
            }
            //===================================================61...69==============SN================================
            value = 0.0;

            subResponse = Arrays.copyOfRange(response, 61, 69);  //Серийный номер
            if (isCorrectNumberF(subResponse)) {
                boolean isNegative = false;
                boolean success = true;
                // Преобразуем байты ASCII-чисел вручную
                for (int i = 0; i < subResponse.length; i++) {
                    byte b = subResponse[i];
                    if (b == '-' && i == 0) {
                        isNegative = true;
                        continue;
                    }
                    // Проверяем, что символ – цифра
                    if (b >= '0' && b <= '9') {
                        serialNumber = serialNumber * 10 + (b - '0');
                    }
                    else {
                        serialNumber = 0.0;
                        success = false;
                        break;
                    }

                }
                value = 0.0;

                // Применяем десятичный порядок для получения числа в формате 123.45
                if (success) {
                    //stat /= 1000.0; // Сдвигаем запятую на два знака влево



                    serialNumber = isNegative ? - serialNumber : serialNumber; // Применяем знак
                    answerValues.addValue(serialNumber, " SN");
                    if (answerStorage != null && answerStorage.getTabByIdent(String.valueOf(serialNumber)) != null) {
                        answerValues.setDirection(answerStorage.getTabByIdent(String.valueOf(serialNumber)));
                    }
                    //System.out.println(termBM);
                }
                else {
                    answerValues.addValue(-88.88, " SN (ERR)");
                    return null;
                }
            }
            else {
                System.out.println("Wrong isCorrectNumberF position (serialNumber)" + Arrays.toString(subResponse));
                answerValues.addValue(-99.99, " SN (ERR)");
                return null;
            }
            value = 0.0;
            return answerValues;
        }
        else {
            System.out.println("Wrong answer length " + response.length);
            for (byte b : response) {
                System.out.print(b + " ");
            }
            System.out.println();
            return null;
        }
    }





}
