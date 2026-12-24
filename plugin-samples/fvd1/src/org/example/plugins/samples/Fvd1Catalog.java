package org.example.plugins.samples;

import org.example.plugins.api.ChannelSpec;
import org.example.plugins.api.CommandSpec;
import org.example.plugins.api.Codec;
import org.example.plugins.api.DeviceCatalog;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Плагин FVD-1 — генератор высоковольтных импульсов (прошивка SPBSTU).
 *
 * <p>Протокол: docs/devices «FVD-1_Протокол ASCII» — RS-485 9600 8N1,
 * постфикс CRLF добавляет транспорт слона (13 команд):
 * <ul>
 *   <li>чтения: {@code @RDMD/@RDUH/@RDUL/@RDTH/@RDTL} →
 *       {@code @RAMD Manual|Auto}, {@code @RAUH/@RAUL/@RATH/@RATL <int>};</li>
 *   <li>записи: {@code @WRUH/@WRUL/@WRTH/@WRTL/@WRTP <int>} → {@code @WRxx OK};</li>
 *   <li>действия: {@code @ST1P/@STNP/@STOP} → {@code @STxx OK}.</li>
 * </ul>
 *
 * <p>Замечание документа: в примере ответа на RDTL напечатан @RATH — вероятная
 * опечатка; кодек принимает оба варианта ответа.
 */
public class Fvd1Catalog implements DeviceCatalog {

    private static final long TIMEOUT_MS = 400;

    @Override
    public String id() {
        return "FVD1";
    }

    @Override
    public boolean usesCatalogDecode() {
        return true;
    }

    @Override
    public List<CommandSpec> commands() {
        List<CommandSpec> list = new ArrayList<>();
        String[] ids = {"getMode", "getUh", "getUl", "getTh", "getTl",
                "setUh", "setUl", "setTh", "setTl", "setTp",
                "singlePulse", "startSequence", "stop"};
        for (String id : ids) {
            list.add(new CommandSpec(id, title(id), TIMEOUT_MS));
        }
        return list;
    }

    private static String title(String id) {
        switch (id) {
            case "getMode": return "Режим работы (Manual / Auto)";
            case "getUh": return "Амплитуда ВВ-импульса, В";
            case "getUl": return "Напряжение удержания, В";
            case "getTh": return "Длительность ВВ-импульса, мкс";
            case "getTl": return "Длительность напряжения удержания, мкс";
            case "setUh": return "Задать амплитуду, В";
            case "setUl": return "Задать напряжение удержания, В";
            case "setTh": return "Задать длительность импульса, мкс";
            case "setTl": return "Задать длительность удержания, мкс";
            case "setTp": return "Задать период генерации, мс";
            case "singlePulse": return "Запуск одиночного импульса";
            case "startSequence": return "Запуск последовательности импульсов";
            case "stop": return "Останов генерации импульсов";
            default: return id;
        }
    }

    @Override
    public List<ChannelSpec> channels() {
        List<ChannelSpec> list = new ArrayList<>();
        list.add(new ChannelSpec("mode", "Режим", "", false));
        list.add(new ChannelSpec("uh", "Амплитуда", "В", true));
        list.add(new ChannelSpec("ul", "Напряжение удержания", "В", true));
        list.add(new ChannelSpec("th", "Длительность импульса", "мкс", true));
        list.add(new ChannelSpec("tl", "Длительность удержания", "мкс", true));
        return list;
    }

    @Override
    public Codec codec() {
        return new Fvd1Codec();
    }

    /** Кодек FVD-1: кадры ASCII, ответ {@code @RAxx <int>} / {@code @WRxx OK}. */
    public static class Fvd1Codec implements Codec {

        @Override
        public byte[] encode(String commandId, List<String> arguments) {
            if (arguments == null || arguments.isEmpty()
                    || arguments.get(0) == null || arguments.get(0).isBlank()) {
                switch (commandId) {
                    case "getMode": return ascii("@RDMD");
                    case "getUh": return ascii("@RDUH");
                    case "getUl": return ascii("@RDUL");
                    case "getTh": return ascii("@RDTH");
                    case "getTl": return ascii("@RDTL");
                    case "singlePulse": return ascii("@ST1P");
                    case "startSequence": return ascii("@STNP");
                    case "stop": return ascii("@STOP");
                    default: throw new IllegalArgumentException(
                            "команда " + commandId + " требует аргумент");
                }
            }
            switch (commandId) {
                case "setUh": return ascii("@WRUH " + arguments.get(0).trim());
                case "setUl": return ascii("@WRUL " + arguments.get(0).trim());
                case "setTh": return ascii("@WRTH " + arguments.get(0).trim());
                case "setTl": return ascii("@WRTL " + arguments.get(0).trim());
                case "setTp": return ascii("@WRTP " + arguments.get(0).trim());
                default: return ascii(commandId);
            }
        }

        /** Команда каталога -> префикс ответа на проводе. */
        private static String wirePrefix(String commandId) {
            switch (commandId) {
                case "setUh": return "@WRUH";
                case "setUl": return "@WRUL";
                case "setTh": return "@WRTH";
                case "setTl": return "@WRTL";
                case "setTp": return "@WRTP";
                case "singlePulse": return "@ST1P";
                case "startSequence": return "@STNP";
                case "stop": return "@STOP";
                default: return commandId;
            }
        }

        @Override
        public Map<String, Object> decode(String commandId, byte[] answer) {
            String text = text(answer);
            if (text.isEmpty()) {
                return Map.of();
            }
            switch (commandId) {
                case "getMode":
                    if (text.startsWith("@RAMD ")) {
                        return Map.of("mode", text.substring(6).trim());
                    }
                    if (text.startsWith("@RDMD ")) {
                        return Map.of("mode", text.substring(6).trim());
                    }
                    return Map.of();
                case "getUh":
                    return intChannel(text, "@RAUH", "uh");
                case "getUl":
                    return intChannel(text, "@RAUL", "ul");
                case "getTh":
                    return intChannel(text, "@RATH", "th");
                case "getTl":
                    // опечатка документа: пример ответа напечатан @RATH — принимаем оба
                    Map<String, Object> byDoc = intChannel(text, "@RATL", "tl");
                    if (!byDoc.isEmpty()) {
                        return byDoc;
                    }
                    return intChannel(text, "@RATH", "tl");
                default:
                    // подтверждения записей и действий: @WRxx OK / @STxx OK
                    if (text.equals(wirePrefix(commandId) + " OK")) {
                        return Map.of("ok", 1);
                    }
                    return Map.of();
            }
        }

        private static Map<String, Object> intChannel(String text, String prefix, String channel) {
            if (!text.startsWith(prefix + " ")) {
                return Map.of();
            }
            try {
                int value = Integer.parseInt(text.substring(prefix.length() + 1).trim());
                return Map.of(channel, (double) value);
            } catch (NumberFormatException e) {
                return Map.of();
            }
        }

        private static String text(byte[] answer) {
            if (answer == null) {
                return "";
            }
            return new String(answer, StandardCharsets.US_ASCII)
                    .replace("\r", " ").replace("\n", " ").trim();
        }

        private static byte[] ascii(String s) {
            return s.getBytes(StandardCharsets.US_ASCII);
        }
    }
}
