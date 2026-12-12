package org.example.protocols.boto;

import com.fazecast.jSerialComm.SerialPort;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;
import org.example.protocols.command.SingleCommand;
import org.example.protocols.connect.ComConnectParameters;
import org.example.protocols.device.DeviceCommandListClass;
import org.example.protocols.device.ProtocolComPort;
import org.example.protocols.device.SomeDevice;
import org.example.services.pooling.answers.AnswerValues;
import org.example.transport.serial.*;

/**
 * Термокамера <b>B-TH-800 F</b> — протокол {@code BOTO-800 Modbus}
 * (FW {@code v4.2.4}, программа {@code UApp_boxed.exe}), Modbus RTU, RS-485/RS-232, 9600 8N1.
 *
 * <p>Регистры: 10 (T ×10), 60 (уставка ×10), 63 (вкл/выкл).
 * Карта: {@code boto_800_register_map.md}, разграничение моделей: {@code boto_cameras.md}.
 *
 * <p>Не путать с {@code China Modbus} — протоколом B-TH-120 E
 * ({@code 12/100/105, ×100}, Ethernet нет).
 */
@Slf4j
public class BOTO800_DEVICE implements SomeDevice, ProtocolComPort {
    @Getter
    private final ComConnectParameters comParameters = new ComConnectParameters();
    private final SerialPort comPort;

    @Getter
    private final DataBitsList defaultDataBit = DataBitsList.B8;
    @Getter
    private final ParityList defaultParity = ParityList.P_NO;
    @Getter
    private final BaudRatesList defaultBaudRate = BaudRatesList.B9600;
    @Getter
    private final StopBitsList defaultStopBit = StopBitsList.S1;

    private final DeviceCommandListClass commands;
    private final Boto800CommandRegistry commandRegistry;

    private volatile byte[] lastAnswerBytes = new byte[1];
    private final StringBuilder lastAnswer = new StringBuilder();
    private AnswerValues answerValues = null;
    private int received = 0;
    private String cmdToSend;
    private int expectedBytes = 0;

    public BOTO800_DEVICE() {
        log.info("Создан объект протокола BOTO800_DEVICE эмуляция");
        this.comPort = null;
        this.commandRegistry = new Boto800CommandRegistry();
        this.commands = commandRegistry.getCommandList();
    }

    public BOTO800_DEVICE(SerialPort port) {
        log.info("Создан объект протокола BOTO800_DEVICE");
        this.comPort = port;
        this.commandRegistry = new Boto800CommandRegistry();
        this.commands = commandRegistry.getCommandList();
        comParameters.setDataBits(DataBitsList.B8);
        comParameters.setParity(ParityList.P_NO);
        comParameters.setBaudRate(BaudRatesList.B9600);
        comParameters.setStopBits(StopBitsList.S1);
        comParameters.setStringEndian(StringEndianList.CR);
        comParameters.setMillisLimit(500);
        comParameters.setRepeatWaitTime(200);
        this.enable();
    }

    @Override
    public DeviceCommandListClass getCommandListClass() { return this.commands; }

    @Override
    public void setCmdToSend(String str) {
        if (str == null || str.isEmpty()) { expectedBytes = 500; cmdToSend = null; }
        else { expectedBytes = commands.getExpectedBytes(str); cmdToSend = str; }
    }

    @Override public int getExpectedBytes() { return expectedBytes; }
    @Override public byte[] getStrEndian() { return this.comParameters.getStringEndian().getBytes(); }
    @Override public SerialPort getComPort() { return this.comPort; }
    @Override public int getReceivedCounter() { return received; }
    @Override public void setReceivedCounter(int cnt) { this.received = cnt; }
    @Override public long getMillisLimit() { return comParameters.getMillisLimit(); }
    @Override public int getMillisReadLimit() { return comParameters.getMillisReadLimit(); }
    @Override public int getMillisWriteLimit() { return comParameters.getMillisWriteLimit(); }
    @Override public long getRepeatWaitTime() { return comParameters.getRepeatWaitTime(); }
    @Override public void setLastAnswer(byte[] sb) { lastAnswerBytes = sb; }

    public boolean enable() { return true; }

    @Override
    public void parseData() {
        if (lastAnswerBytes != null && lastAnswerBytes.length > 0) {
            lastAnswer.setLength(0);
            SingleCommand cmd = commands.getCommand(cmdToSend);
            if (cmd != null) {
                answerValues = cmd.getResult(lastAnswerBytes);
                if (answerValues != null) {
                    for (int i = 0; i < answerValues.getValues().length; i++) {
                        lastAnswer.append(answerValues.getValues()[i]).append(" ");
                    }
                }
                else {
                    for (byte b : lastAnswerBytes) lastAnswer.append((char) b);
                    log.warn("BOTO800: parse failed for '{}'", cmdToSend);
                }
            }
            else {
                for (byte b : lastAnswerBytes) lastAnswer.append((char) b);
                log.warn("BOTO800: unknown command '{}'", cmdToSend);
            }
        }
    }

    @Override public boolean isKnownCommand() { return cmdToSend != null && commands.getCommand(cmdToSend) != null; }

    public String getAnswer() {
        if (hasAnswer()) { received = 0; lastAnswerBytes = null; return lastAnswer.toString(); }
        return null;
    }
    public boolean hasAnswer() { return lastAnswerBytes != null && lastAnswerBytes.length > 0; }
    @Override public boolean hasValue() { return answerValues != null; }
    public AnswerValues getValues() { return this.answerValues; }
}
