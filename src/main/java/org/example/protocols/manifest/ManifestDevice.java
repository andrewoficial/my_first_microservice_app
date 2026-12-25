package org.example.protocols.manifest;

import com.fazecast.jSerialComm.SerialPort;
import org.example.plugins.api.ChannelSpec;
import org.example.plugins.api.CommandSpec;
import org.example.plugins.api.Codec;
import org.example.plugins.api.DeviceCatalog;
import org.example.protocols.connect.ComConnectParameters;
import org.example.protocols.device.ProtocolComPort;
import org.example.protocols.device.SomeDevice;
import org.example.protocols.device.DeviceCommandListClass;
import org.example.protocols.device.TemplatedAscii;
import org.example.transport.serial.BaudRatesList;
import org.example.transport.serial.DataBitsList;
import org.example.transport.serial.ParityList;
import org.example.transport.serial.StopBitsList;
import org.example.transport.serial.StringEndianList;
import org.example.services.pooling.answers.AnswerValues;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * YAML-протокол как штатный прибор слона: манифест (plugin.yaml / *.yaml в
 * plugins/) превращается в {@link DeviceCatalog} и {@link SomeDevice}.
 *
 * <p>Каталог: команды из секции commands, каналы из channels, кодек —
 * подстановка {аргумента} в шаблон и разбор ответа regex'ом с именованными
 * группами. Прибор: параметры порта из transport (пока serial), терминатор
 * из YAML добавляется транспортом слона.
 *
 * <p>id каталога = {@code <id манифеста>-YAML} — суффикс происхождения
 * обязателен (решение автора: FVD1-Native / FVD1-JAR / FVD1-YAML рядом,
 * без переопределений).
 */
public class ManifestDevice implements SomeDevice, ProtocolComPort, TemplatedAscii {

    private final ManifestSpec spec;
    private final DeviceCatalog catalog;
    private final ComConnectParameters comParameters = new ComConnectParameters();
    private final SerialPort comPort;
    private final byte[] terminator;

    private volatile byte[] lastAnswerBytes = new byte[1];
    private final StringBuilder lastAnswer = new StringBuilder();
    private org.example.services.pooling.answers.AnswerValues answerValues;
    private int received = 0;
    private String cmdToSend;

    public ManifestDevice(SerialPort port, ManifestSpec spec) {
        this.comPort = port;
        this.spec = spec;
        this.catalog = new ManifestCatalogAdapter(spec);
        this.terminator = terminatorBytes(String.valueOf(
                spec.transport().getOrDefault("terminator", "\r\n")));

        Map<String, Object> transport = spec.transport();
        comParameters.setDataBits(DataBitsList.B8);
        comParameters.setParity(ParityList.P_NO);
        comParameters.setStopBits(StopBitsList.S1);
        Object baud = transport.getOrDefault("baud", 9600);
        try {
            comParameters.setBaudRate(BaudRatesList.valueOf("B" + Integer.parseInt(
                    String.valueOf(baud))));
        } catch (RuntimeException e) {
            comParameters.setBaudRate(BaudRatesList.B9600);
        }
        String terminatorStr = String.valueOf(transport.getOrDefault("terminator", "\r\n"));
        comParameters.setStringEndian(terminatorStr.contains("\n")
                ? StringEndianList.CR_LF : StringEndianList.CR);
        Object timeout = transport.getOrDefault("answerTimeout", 1000);
        try {
            comParameters.setMillisLimit(Integer.parseInt(String.valueOf(timeout)));
        } catch (NumberFormatException e) {
            comParameters.setMillisLimit(1000);
        }
    }

    private static byte[] terminatorBytes(String terminator) {
        List<Byte> bytes = new ArrayList<>();
        for (char c : terminator.toCharArray()) {
            bytes.add((byte) c);
        }
        byte[] result = new byte[bytes.size()];
        for (int i = 0; i < result.length; i++) {
            result[i] = bytes.get(i);
        }
        return result;
    }

    public DeviceCatalog catalog() {
        return catalog;
    }

    @Override
    public boolean enable() {
        return true;
    }


    @Override
    public DeviceCommandListClass getCommandListClass() {
        // legacy-список для области подсказок GUI (строится из каталога);
        // NEW-путь разбирает ответы через usesCatalogDecode (catalog())
        return CatalogCommandList.toCommandList(catalog());
    }

    @Override
    public void setCmdToSend(String str) {
        cmdToSend = str;
    }

    @Override
    public int getExpectedBytes() {
        // catalog-only путь: точная длина неизвестна, конвейер ждёт терминатор
        return 500;
    }

    @Override
    public byte[] getStrEndian() {
        return terminator.clone();
    }

    @Override
    public SerialPort getComPort() {
        return comPort;
    }

    @Override
    public boolean isKnownCommand() {
        return true; // catalog-only: разбор всегда через usesCatalogDecode
    }

    @Override
    public int getReceivedCounter() {
        return received;
    }

    @Override
    public void setReceivedCounter(int cnt) {
        received = cnt;
    }

    @Override
    public long getMillisLimit() {
        return comParameters.getMillisLimit();
    }

    @Override
    public int getMillisReadLimit() {
        return comParameters.getMillisReadLimit();
    }

    @Override
    public int getMillisWriteLimit() {
        return comParameters.getMillisWriteLimit();
    }

    @Override
    public long getRepeatWaitTime() {
        return comParameters.getRepeatWaitTime();
    }

    @Override
    public void setLastAnswer(byte[] sb) {
        lastAnswerBytes = sb;
    }

    @Override
    public void parseData() {
        // catalog-only (usesCatalogDecode = true): разбор делает ComDataCollector
        // через codec().decode(); здесь только текстовый fallback для лога
        lastAnswer.setLength(0);
        lastAnswer.append(new String(lastAnswerBytes, StandardCharsets.US_ASCII).trim());
    }

    @Override
    public boolean hasAnswer() {
        return lastAnswerBytes != null && lastAnswerBytes.length > 0;
    }

    @Override
    public String getAnswer() {
        return lastAnswer.toString();
    }

    @Override
    public boolean hasValue() {
        return answerValues != null;
    }

    public AnswerValues getValues() {
        return answerValues;
    }

    @Override
    public boolean isASCII() {
        return true;
    }

    @Override
    public DataBitsList getDefaultDataBit() {
        return comParameters.getDataBits();
    }

    @Override
    public ParityList getDefaultParity() {
        return comParameters.getParity();
    }

    @Override
    public BaudRatesList getDefaultBaudRate() {
        return comParameters.getBaudRate();
    }

    @Override
    public StopBitsList getDefaultStopBit() {
        return comParameters.getStopBits();
    }

    // ------------------------------------------------------------------
    // Каталог поверх манифеста
    // ------------------------------------------------------------------

    /** {@link DeviceCatalog} из YAML-манифеста (команды/каналы/кодек). */
    public static class ManifestCatalogAdapter implements DeviceCatalog {

        private final ManifestSpec spec;
        private final String id;

        public ManifestCatalogAdapter(ManifestSpec spec) {
            this.spec = spec;
            this.id = spec.id() + "-YAML";
        }

        @Override
        public String id() {
            return id;
        }

        @Override
        public boolean usesCatalogDecode() {
            return true;
        }

        @Override
        public List<CommandSpec> commands() {
            List<CommandSpec> list = new ArrayList<>();
            long timeout = timeoutMs();
            for (ManifestSpec.Command command : spec.commands()) {
                list.add(new CommandSpec(command.id(), command.titleOrId(), timeout));
            }
            return list;
        }

        private long timeoutMs() {
            Object timeout = spec.transport().getOrDefault("answerTimeout", 1000);
            try {
                return Long.parseLong(String.valueOf(timeout));
            } catch (NumberFormatException e) {
                return 1000;
            }
        }

        @Override
        public List<ChannelSpec> channels() {
            List<ChannelSpec> list = new ArrayList<>();
            for (ManifestSpec.Channel channel : spec.channels()) {
                list.add(new ChannelSpec(channel.id(), channel.titleOrId(),
                        channel.unit() == null ? "" : channel.unit(), channel.numeric()));
            }
            return list;
        }

        @Override
        public Codec codec() {
            return new ManifestCodec(spec);
        }
    }

    /** Кодек манифеста: шаблон send + ответ regex'ом с именованными группами. */
    public static class ManifestCodec implements Codec {

        private final ManifestSpec spec;

        ManifestCodec(ManifestSpec spec) {
            this.spec = spec;
        }

        @Override
        public byte[] encode(String commandId, List<String> arguments) {
            ManifestSpec.Command command = spec.command(commandId);
            if (command == null) {
                throw new IllegalArgumentException("нет команды " + commandId);
            }
            String send = command.send();
            Matcher placeholder = Pattern.compile("\\{(\\w+)}").matcher(send);
            boolean needsArg = placeholder.find();
            if (needsArg && (arguments == null || arguments.isEmpty()
                    || arguments.get(0) == null || arguments.get(0).isBlank())) {
                throw new IllegalArgumentException(
                        "command " + commandId + " requires an argument");
            }
            if (needsArg) {
                String name = placeholder.group(1);
                send = send.replace("{" + name + "}", arguments.get(0).trim());
            }
            return send.getBytes(StandardCharsets.US_ASCII);
        }

        @Override
        public Map<String, Object> decode(String commandId, byte[] answer) {
            ManifestSpec.Command command = spec.command(commandId);
            if (command == null || command.answerRegex() == null || answer == null) {
                return Map.of();
            }
            String line = new String(answer, StandardCharsets.US_ASCII)
                    .replace("\r", " ").replace("\n", " ").trim();
            // подтверждение записи/действия: шаблон с "OK" вместо {плейсхолдера}
            String okFrame = command.send().replaceAll("\\{\\w+}", "OK");
            if (line.equals(okFrame) || line.equals(okFrame + " OK")
                    || line.equals(command.send() + " OK")) {
                return Map.of("ok", 1);
            }
            Matcher matcher = Pattern.compile(command.answerRegex()).matcher(line);
            if (!matcher.find()) {
                return Map.of();
            }
            Map<String, Object> values = new LinkedHashMap<>();
            for (ManifestSpec.Channel channel : spec.channels()) {
                String[] parts = channel.source().split("\\.", 2);
                if (!commandId.equals(parts[0])) {
                    continue;
                }
                String group = parts[1];
                String raw = group(matcher, group);
                if (raw == null) {
                    continue;
                }
                if (channel.numeric()) {
                    try {
                        values.put(channel.id(), Double.parseDouble(raw.trim()));
                    } catch (NumberFormatException e) {
                        values.put(channel.id(), raw.trim());
                    }
                } else {
                    values.put(channel.id(), raw.trim());
                }
            }
            return values;
        }

        private static String group(Matcher matcher, String name) {
            try {
                return matcher.group(name);
            } catch (IllegalArgumentException e) {
                return null;
            }
        }
    }
}
