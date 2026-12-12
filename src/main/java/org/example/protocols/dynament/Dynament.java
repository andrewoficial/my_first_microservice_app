package org.example.protocols.dynament;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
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
public class Dynament implements SomeDevice, ProtocolComPort, NonAscii {
    @Getter
    private final ComConnectParameters comParameters = new ComConnectParameters(); // Типовые параметры связи для прибора
    private final SerialPort comPort;
    @Getter
    private final DataBitsList defaultDataBit = DataBitsList.B8;
    @Getter
    private final ParityList defaultParity= ParityList.P_NO;
    @Getter
    private final BaudRatesList defaultBaudRate = BaudRatesList.B38400;
    @Getter
    private final StopBitsList defaultStopBit = StopBitsList.S1;

    private final DeviceCommandListClass commands;
    private final DynamentCommandRegistry commandRegistry;

    private volatile byte[] lastAnswerBytes = new byte[1];
    private StringBuilder lastAnswer = new StringBuilder();
    private AnswerValues answerValues = null;
    private int received = 0;

    private String cmdToSend;
    private int expectedBytes = 0;

    private String devIdent = "DYNAMENT";
    private byte[] rawCmd = null;

    private static final int[] BAUDRATES = {38400, 50, 75, 110, 150, 300, 600, 1200, 2400, 4800, 9600, 19200, 57600, 115200};

    public Dynament() {
        log.info("Создан объект протокола DYNAMENT эмуляция");
        this.comPort = null;
        this.commandRegistry = new DynamentCommandRegistry();
        this.commands = commandRegistry.getCommandList();
    }

    public Dynament(SerialPort port) {
        log.info("Создан объект протокола DYNAMENT");
        this.comPort = port;
        this.commandRegistry = new DynamentCommandRegistry();
        this.commands = commandRegistry.getCommandList();
        comParameters.setDataBits(defaultDataBit);
        comParameters.setParity(defaultParity);
        comParameters.setBaudRate(defaultBaudRate);
        comParameters.setStopBits(defaultStopBit);
        comParameters.setStringEndian(StringEndianList.NO);
        comParameters.setMillisLimit(600); // Timeout from Python
        comParameters.setMillisReadLimit(300);
        comParameters.setRepeatWaitTime(800);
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
            expectedBytes = commands.getExpectedBytes(str.split(" ")[0]); // Ignore params for expected
            cmdToSend = str;
        }
    }

    /**
     * Returns the list of byte arrays to send for the command.
     * For simple reads, one array; for sets, multiple (WR then DAT).
     */
    public List<byte[]> getBytesToSend() {
        if (cmdToSend == null) {
            return new ArrayList<>();
        }
        String[] parts = cmdToSend.split("\\s+");
        String cmdName = parts[0];
        List<byte[]> bytesList = new ArrayList<>();

        if ("getConc".equals(cmdName)) {
            bytesList.add(commandRegistry.buildReadCommand(0x01));
        }
        else if ("getVersion".equals(cmdName)) {
            bytesList.add(commandRegistry.buildReadCommand(0x06));
        }
        else if ("setZero".equals(cmdName)) {
            bytesList.add(commandRegistry.buildWriteCommand(0x02, true));
            bytesList.add(commandRegistry.buildDataFrame(new byte[0]));
        }
        else if ("setConc".equals(cmdName)) {
            if (parts.length < 2) {
                throw new IllegalArgumentException("Value required for setConc");
            }
            float value;
            try {
                value = Float.parseFloat(parts[1]);
            }
            catch (NumberFormatException e) {
                throw new IllegalArgumentException("Invalid value for setConc");
            }
            ByteBuffer bb = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putFloat(value);
            byte[] valueBytes = bb.array();
            bytesList.add(commandRegistry.buildWriteCommand(0x03, true));
            bytesList.add(commandRegistry.buildDataFrame(valueBytes));
        }
        else if ("searchBaudrate".equals(cmdName)) {
            // Search is handled separately
            searchBaudrate();
            return new ArrayList<>();
        }
        return bytesList;
    }

    /**
     * Searches for the working baudrate by trying each one.
     * Sets the comPort baudrate if found.
     * @return found baudrate or -1 if not found
     */
    public int searchBaudrate() {
        byte[] requestWithoutCs = new byte[]{0x10, 0x13, 0x01, 0x10, 0x1F};
        byte[] checksum = commandRegistry.calculateChecksum(requestWithoutCs);
        byte[] request = new byte[requestWithoutCs.length + 2];
        System.arraycopy(requestWithoutCs, 0, request, 0, requestWithoutCs.length);
        System.arraycopy(checksum, 0, request, requestWithoutCs.length, 2);

        int originalBaud = comPort.getBaudRate();
        for (int baud : BAUDRATES) {
            comPort.setBaudRate(baud);
            // Flush or wait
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
                log.info("[dynament:baud] " + baud + ": tx=[" + MyUtilities.bytesToHexString(request)
                        + "] rx(" + read + ")=[" + MyUtilities.bytesToHexString(response) + "]");
                //boolean success = commandRegistry.getCommandList().getCommand()response);
                boolean success = true;
                if (success) {
                    log.info("Found baudrate: " + baud);
                    return baud;
                }
            }
            else {
                log.info("[dynament:baud] " + baud + ": tx=[" + MyUtilities.bytesToHexString(request) + "] нет ответа");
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
            if (rawCmd == null) {
                log.warn("RAW command is null");
            }
            else {
                log.info("Отправленная команда RAW: " + MyUtilities.bytesToHexString(rawCmd));
            }
            log.info("Полученный ответ: " + MyUtilities.bytesToHexString(lastAnswerBytes));
            boolean isKnown = false;
            HashMap <String, SingleCommand> commandsList = commands.getCommandPool();
            SingleCommand foundetCommand = null;

            // Идентифицируем команду по реально отправленным байтам (rawCmd), а не по строке cmdToSend.
            // Для setZero/setConc rawCmd = WR + DAT, а baseBody = только WR, поэтому это префиксное сравнение.
            if (rawCmd != null) {
                for (SingleCommand value : commandsList.values()) {
                    if (MyUtilities.compare(value.getBaseBody(), rawCmd, 0, false)) {
                        log.info("Found command pattern for command [" + value.getMapKey() + "]");
                        isKnown = true;
                        foundetCommand = value;
                        break;
                    }
                }
            }
            if (isKnown) {
                answerValues = foundetCommand.getResult(lastAnswerBytes);
                if (answerValues != null) {
                    for (int i = 0; i < answerValues.getValues().length; i++) {
                        lastAnswer.append(answerValues.getValues()[i]);
                        lastAnswer.append("\t");
                    }
                }
                else {
                    lastAnswer.append(new String(MyUtilities.bytesToHexString(lastAnswerBytes)));
                    log.info("DYNAMENT Cant create answers obj (unknown command)");
                }
            }
            else {
                lastAnswer.append(new String(MyUtilities.bytesToHexString(lastAnswerBytes)));
                log.info("DYNAMENT Cant create answers obj (unknown command)");
            }
        }
        else {
            log.info("DYNAMENT empty received");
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
