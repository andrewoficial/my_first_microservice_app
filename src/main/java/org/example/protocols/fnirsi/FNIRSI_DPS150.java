package org.example.protocols.fnirsi;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;

import com.fazecast.jSerialComm.SerialPort;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;
import org.example.protocols.command.SingleCommand;
import org.example.protocols.connect.ComConnectParameters;
import org.example.protocols.device.DeviceCommandListClass;
import org.example.protocols.device.NonAscii;
import org.example.protocols.device.ProtocolComPort;
import org.example.protocols.device.SomeDevice;
import org.example.services.pooling.answers.AnswerValues;
import org.example.services.utilites.MyUtilities;
import org.example.transport.serial.*;

@Slf4j
public class FNIRSI_DPS150 implements SomeDevice, NonAscii, ProtocolComPort {
    @Getter
    private final ComConnectParameters comParameters = new ComConnectParameters(); // Типовые параметры связи для прибора
    private final SerialPort comPort;
    @Getter
    private final DataBitsList defaultDataBit = DataBitsList.B8;
    @Getter
    private final ParityList defaultParity = ParityList.P_NO;
    @Getter
    private final BaudRatesList defaultBaudRate = BaudRatesList.B115200; // Подтверждено логами, но можно использовать search
    @Getter
    private final StopBitsList defaultStopBit = StopBitsList.S1;

    private final DeviceCommandListClass commands;
    private final FnirsiDps150CommandRegistry commandRegistry;

    private volatile byte[] lastAnswerBytes = new byte[1];
    private StringBuilder lastAnswer = new StringBuilder();
    private AnswerValues answerValues = null;
    private int received = 0;

    private String cmdToSend;
    private int expectedBytes = 0;

    private String devIdent = "FNIRSI_DPS150";
    private byte[] rawCmd = null;

    private static final int[] BAUDRATES = {9600, 19200, 38400, 57600, 115200};

    public FNIRSI_DPS150() {
        log.info("Создан объект протокола FNIRSI_DPS150 эмуляция");
        this.comPort = null;
        this.commandRegistry = new FnirsiDps150CommandRegistry();
        this.commands = commandRegistry.getCommandList();
    }

    public FNIRSI_DPS150(SerialPort port) {
        log.info("Создан объект протокола FNIRSI_DPS150");
        this.comPort = port;
        this.commandRegistry = new FnirsiDps150CommandRegistry();
        this.commands = commandRegistry.getCommandList();
        comParameters.setDataBits(defaultDataBit);
        comParameters.setParity(defaultParity);
        comParameters.setBaudRate(defaultBaudRate);
        comParameters.setStopBits(defaultStopBit);
        comParameters.setStringEndian(StringEndianList.CR);
        comParameters.setMillisLimit(3000);
        comParameters.setRepeatWaitTime(250);
        this.enable();
    }

    @Override
    public DeviceCommandListClass getCommandListClass() {
        return this.commands;
    }

    @Override
    public void setCmdToSend(String str) {
        if (str == null || str.isEmpty()) {
            expectedBytes = 500;
            cmdToSend = null;
        }
        else {
            expectedBytes = commands.getExpectedBytes(str.split(" ")[0]);
            cmdToSend = str;
        }
    }

    public List<byte[]> getBytesToSend() {
        if (cmdToSend == null) {
            return new ArrayList<>();
        }
        String[] parts = cmdToSend.split("\\s+");
        String cmdName = parts[0];
        List<byte[]> bytesList = new ArrayList<>();

        if ("getModel".equals(cmdName)) {
            bytesList.add(commandRegistry.buildReadCommand(FnirsiDps150CommandRegistry.TYPE_DEV_MODEL));
        }
        else if ("getSwVersion".equals(cmdName)) {
            bytesList.add(commandRegistry.buildReadCommand(FnirsiDps150CommandRegistry.TYPE_SW_VERSION));
        }
        else if ("getHwVersion".equals(cmdName)) {
            bytesList.add(commandRegistry.buildReadCommand(FnirsiDps150CommandRegistry.TYPE_HW_VERSION));
        }
        else if ("getVin".equals(cmdName)) {
            bytesList.add(commandRegistry.buildReadCommand(FnirsiDps150CommandRegistry.TYPE_DEV_VIN));
        }
        else if ("getLimitVout".equals(cmdName)) {
            bytesList.add(commandRegistry.buildReadCommand(FnirsiDps150CommandRegistry.TYPE_VOUT_LIMIT));
        }
        else if ("getLimitCurrent".equals(cmdName)) {
            bytesList.add(commandRegistry.buildReadCommand(FnirsiDps150CommandRegistry.TYPE_IOUT_LIMIT));
        }
        else if ("getPower".equals(cmdName)) {
            bytesList.add(commandRegistry.buildReadCommand(FnirsiDps150CommandRegistry.TYPE_POWER));
        }
        else if ("getTemp".equals(cmdName)) {
            bytesList.add(commandRegistry.buildReadCommand(FnirsiDps150CommandRegistry.TYPE_TEMP));
        }
        else if ("getOutput".equals(cmdName)) {
            bytesList.add(commandRegistry.buildReadCommand(FnirsiDps150CommandRegistry.TYPE_DEV_OUTPUT));
        }
        else if ("getBrightness".equals(cmdName)) {
            bytesList.add(commandRegistry.buildReadCommand(FnirsiDps150CommandRegistry.TYPE_BRIGHTNESS));
        }
        else if ("getDump".equals(cmdName)) {
            bytesList.add(commandRegistry.buildReadCommand(FnirsiDps150CommandRegistry.TYPE_DUMP));
        }
        else if ("setVout".equals(cmdName)) {
            if (parts.length < 2) {
                throw new IllegalArgumentException("Value required for setVout");
            }
            float value = Float.parseFloat(parts[1]);
            ByteBuffer bb = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putFloat(value);
            byte[] valueBytes = bb.array();
            bytesList.add(commandRegistry.buildWriteCommand(FnirsiDps150CommandRegistry.TYPE_DEV_VOUT, valueBytes));
        }
        else if ("setIout".equals(cmdName)) {
            if (parts.length < 2) {
                throw new IllegalArgumentException("Value required for setIout");
            }
            float value = Float.parseFloat(parts[1]);
            ByteBuffer bb = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putFloat(value);
            byte[] valueBytes = bb.array();
            bytesList.add(commandRegistry.buildWriteCommand(FnirsiDps150CommandRegistry.TYPE_DEV_IOUT, valueBytes));
        }
        else if ("setOutput".equals(cmdName)) {
            if (parts.length < 2) {
                throw new IllegalArgumentException("Value required for setOutput (0 or 1)");
            }
            byte value = Byte.parseByte(parts[1]);
            byte[] valueBytes = {value};
            bytesList.add(commandRegistry.buildWriteCommand(FnirsiDps150CommandRegistry.TYPE_DEV_OUTPUT, valueBytes));
        }
        else if ("setBrightness".equals(cmdName)) {
            if (parts.length < 2) {
                throw new IllegalArgumentException("Value required for setBrightness (0-14?)");
            }
            byte value = Byte.parseByte(parts[1]);
            byte[] valueBytes = {value};
            bytesList.add(commandRegistry.buildWriteCommand(FnirsiDps150CommandRegistry.TYPE_BRIGHTNESS, valueBytes));
        }
        else if ("searchBaudrate".equals(cmdName)) {
            searchBaudrate();
            return new ArrayList<>();
        }
        return bytesList;
    }

    public int searchBaudrate() {
        byte[] request = commandRegistry.buildReadCommand(FnirsiDps150CommandRegistry.TYPE_DEV_MODEL); // Простой get для теста

        int originalBaud = comPort.getBaudRate();
        for (int baud : BAUDRATES) {
            comPort.setBaudRate(baud);
            try {
                Thread.sleep(100);
            }
            catch (InterruptedException e) {
                // ignore
            }
            comPort.writeBytes(request, request.length);
            byte[] buffer = new byte[100];
            int read = comPort.readBytes(buffer, buffer.length);
            if (read > 0) {
                byte[] response = new byte[read];
                System.arraycopy(buffer, 0, response, 0, read);
                if (commandRegistry.validateChecksum(response)) {
                    log.info("Found baudrate: " + baud);
                    return baud;
                }
            }
        }
        comPort.setBaudRate(originalBaud);
        return -1;
    }

    @Override
    public int getExpectedBytes() {
        return expectedBytes;
    }

    @Override
    public byte[] getStrEndian() {
        return this.comParameters.getStringEndian().getBytes();
    }

    @Override
    public SerialPort getComPort() {
        return this.comPort;
    }

    @Override
    public boolean isKnownCommand() {
        return commands.isKnownCommand(cmdToSend.split(" ")[0]);
    }

    @Override
    public int getReceivedCounter() {
        return received;
    }

    @Override
    public void setReceivedCounter(int cnt) {
        this.received = cnt;
    }

    public void setReceived(String answer) {
        lastAnswerBytes = answer.getBytes();
        this.received = lastAnswerBytes.length;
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

    public boolean enable() {
        return true;
    }

    @Override
    public void parseData() {
        if (lastAnswerBytes != null && lastAnswerBytes.length > 0) {
            lastAnswer.setLength(0);
            String cmdName = cmdToSend != null ? cmdToSend.split(" ")[0] : "";
            boolean isKnown = false;
            log.info("Отправленная команда: " + MyUtilities.bytesToHexString(rawCmd));
            log.info("Полученный ответ: " + MyUtilities.bytesToHexString(lastAnswerBytes));

            HashMap<String, SingleCommand> commandsList = commands.getCommandPool();
            SingleCommand foundetCommand = null;

            byte[] sentPart = new byte[3];
            System.arraycopy(rawCmd, 0, sentPart, 0, 3);

            byte[] commandPart = new byte[3];
            log.info("Определяю команду... ");
            for (SingleCommand value : commandsList.values()) {
                if (value.getBaseBody().length < 3) {
                    log.warn("Пропустил команду " + value.getDescription() + " потому что размер команды менее трёх");
                    continue;
                }
                System.arraycopy(value.getBaseBody(), 0, commandPart, 0, 3);
                if (Arrays.equals(commandPart, sentPart)) {
                    log.info("Found command pattern for command [" + value.getMapKey() + "]");
                    isKnown = true;
                    foundetCommand = value;
                    break;
                }
            }
            if (isKnown) {
                answerValues = foundetCommand.getResult(lastAnswerBytes);
                log.info("Получил результат парсинга [" + answerValues + "]");
                if (answerValues != null) {
                    for (int i = 0; i < answerValues.getValues().length; i++) {
                        lastAnswer.append(String.format("%.4f", answerValues.getValues()[i]));
                        lastAnswer.append("\t");
                        lastAnswer.append(answerValues.getUnits()[i]);
                        lastAnswer.append("\t");
                    }
                    return;
                }
                log.info("Ответ на другую команду или неверный ответ.");
                foundetCommand = commandRegistry.getCommandList().getCommand("backgroundPolling");
                answerValues = foundetCommand.getResult(lastAnswerBytes);
                if (answerValues != null) {
                    for (int i = 0; i < answerValues.getValues().length; i++) {
                        lastAnswer.append(String.format("%.3f", answerValues.getValues()[i]));
                        lastAnswer.append("\t");
                        lastAnswer.append(answerValues.getUnits()[i]);
                        lastAnswer.append("\t");
                    }
                    return;
                }
                lastAnswer.append(new String(MyUtilities.bytesToHexString(lastAnswerBytes)));
                log.info("FNIRSI_DPS150 Cant create answers obj (error in answer)");

            }
            else {
                lastAnswer.setLength(0);
                lastAnswer.append(MyUtilities.bytesToHexString(lastAnswerBytes));
                log.info("FNIRSI_DPS150 Cant create answers obj (unknown command)");
            }
        }
        else {
            log.info("FNIRSI_DPS150: empty received");
        }
    }

    public String getAnswer() {
        if (hasAnswer()) {
            received = 0;
            lastAnswerBytes = null;
            return lastAnswer.toString();
        }
        else {
            return null;
        }
    }

    public boolean hasAnswer() {
        return lastAnswerBytes != null && lastAnswerBytes.length > 0;
    }

    @Override
    public boolean hasValue() {
        return answerValues != null;
    }

    @Override
    public boolean isASCII() {
        return false;
    }

    public AnswerValues getValues() {
        return this.answerValues;
    }

    @Override
    public void setRawCommand(byte[] cmd) {
        this.rawCmd = cmd;
    }
}
