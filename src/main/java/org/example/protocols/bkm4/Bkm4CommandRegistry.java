package org.example.protocols.bkm4;

import java.nio.charset.StandardCharsets;
import java.util.Locale;

import lombok.extern.slf4j.Slf4j;
import org.example.protocols.command.ArgumentDescriptor;
import org.example.protocols.command.CommandType;
import org.example.protocols.command.SingleCommand;
import org.example.protocols.device.DeviceCommandRegistry;
import org.example.services.pooling.answers.AnswerValues;

/**
 * Command registry for БКМ-4 (блок коммутации, RS-232C, 9600 8N1, CR).
 * Protocol reference: {@code bkm4.md}.
 * <p>
 * Команды — ASCII, начинаются с {@code &}, ответы — с {@code @}, завершаются CR.
 * Все команды возвращают число, которое парсер извлекает из ответа.
 */
@Slf4j
public class Bkm4CommandRegistry extends DeviceCommandRegistry {

    @Override
    protected void initCommands() {
        // Режим работы: &A? / &A0 / &A1 → @A0 / @A1
        commandList.addCommand(createOneDigitCommand("A", "&A? / &A0 (ручн.) / &A1 (внешн.) — режим работы", "Режим", 0, 1, 5));
        // Клапаны: &V? / &V0..&V4 → @V0..@V4
        commandList.addCommand(createOneDigitCommand("V", "&V? / &V0 (все выкл) / &V1..&V4 — газовый клапан", "Клапан", 0, 4, 5));
        // Расход (уставка): &S? / &Sxxxx (0..3000) → @Sxxxx
        commandList.addCommand(createFlowCommand("S", "&S? / &Sxxxx (0..3000) — уставка расхода", "мл/мин", 8, true));
        // Фактический расход: &F? → @Fxxxx (только чтение)
        commandList.addCommand(createFlowCommand("F", "&F? — текущий (фактический) расход", "мл/мин", 8, false));
        // Генерация потока: &G? / &G0 / &G1 → @G0 / @G1
        commandList.addCommand(createOneDigitCommand("G", "&G? / &G0 (выкл) / &G1 (вкл) — генерация потока", "Генерация", 0, 1, 5));
    }

    /**
     * Команда с одним параметром-цифрой: режим A (0..1), клапан V (0..4),
     * генерация G (0..1). Принимает запрос {@code &X?} и установку {@code &Xn}.
     * В GUI появляется поле аргумента; {@code ?} или пустое значение — запрос.
     */
    private SingleCommand createOneDigitCommand(String letter, String description,
                                                String unit, int min, int max, int expectedBytes) {
        String base = "&" + letter;
        SingleCommand command = new SingleCommand(
                letter,
                description,
                letter,
                (base + "?").getBytes(StandardCharsets.US_ASCII),
                args -> {
                    Integer value = parseSetting(args.get("value"));
                    if (value == null) {
                        return (base + "?").getBytes(StandardCharsets.US_ASCII);
                    }
                    return (base + Math.max(min, Math.min(max, value))).getBytes(StandardCharsets.US_ASCII);
                },
                bytes -> parseNumericAnswer(bytes, unit),
                expectedBytes,
                CommandType.ASCII);
        command.addArgument(new ArgumentDescriptor("value", String.class, "?", null));
        return command;
    }

    /**
     * Команда расхода (0..3000 мл/мин): уставка S и факт F.
     * Принимает запрос {@code &X?} и установку {@code &Xxxxx} (4 разряда).
     *
     * @param writable {@code false} для F — только чтение, без поля аргумента
     */
    private SingleCommand createFlowCommand(String letter, String description,
                                            String unit, int expectedBytes, boolean writable) {
        String base = "&" + letter;
        SingleCommand command = new SingleCommand(
                letter,
                description,
                letter,
                (base + "?").getBytes(StandardCharsets.US_ASCII),
                args -> {
                    Integer value = parseSetting(args.get("value"));
                    if (value == null) {
                        return (base + "?").getBytes(StandardCharsets.US_ASCII);
                    }
                    int n = Math.max(0, Math.min(3000, value));
                    return (base + String.format(Locale.US, "%04d", n)).getBytes(StandardCharsets.US_ASCII);
                },
                bytes -> parseNumericAnswer(bytes, unit),
                expectedBytes,
                CommandType.ASCII);
        if (writable) {
            command.addArgument(new ArgumentDescriptor("value", String.class, "?", null));
        }
        return command;
    }

    /**
     * Разбирает значение поля аргумента. {@code null}, пустая строка и {@code ?}
     * означают запрос без установки. Поддерживает Number (из каталога/правил)
     * и строку с запятой или точкой.
     */
    private static Integer parseSetting(Object raw) {
        if (raw == null) {
            return null;
        }
        if (raw instanceof Number number) {
            return number.intValue();
        }
        String text = raw.toString().trim();
        if (text.isEmpty() || "?".equals(text)) {
            return null;
        }
        try {
            return (int) Math.round(Double.parseDouble(text.replace(',', '.')));
        }
        catch (NumberFormatException e) {
            log.warn("BKM-4: не удалось разобрать значение '{}'", text);
            return null;
        }
    }

    /**
     * Извлекает из ответа {@code @X<число><CR>} числовое значение.
     * Обрабатывает и целые (расход), и дробные (фактический расход с флуктуацией).
     */
    private static AnswerValues parseNumericAnswer(byte[] response, String unit) {
        if (response == null || response.length == 0) {
            return null;
        }
        String text = new String(response, StandardCharsets.US_ASCII).trim();
        if (text.toUpperCase(Locale.ROOT).contains("ERROR")) {
            log.info("BKM-4: получен @ERROR: {}", text);
            return null;
        }
        // Оставляем только цифры, минус и десятичную точку
        StringBuilder digits = new StringBuilder();
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (Character.isDigit(c) || c == '-' || c == '.' || c == ',') {
                digits.append(c);
            }
        }
        if (digits.length() == 0) {
            return null;
        }
        try {
            double value = Double.parseDouble(digits.toString().replace(',', '.'));
            AnswerValues av = new AnswerValues(1);
            av.addValue(value, unit);
            return av;
        }
        catch (NumberFormatException e) {
            log.warn("BKM-4: не удалось разобрать ответ '{}'", text);
            return null;
        }
    }
}
