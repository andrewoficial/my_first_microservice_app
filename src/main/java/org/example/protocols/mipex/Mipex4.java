package org.example.protocols.mipex;

import com.fazecast.jSerialComm.SerialPort;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;
import org.example.protocols.connect.ComConnectParameters;
import org.example.protocols.device.DeviceCommandListClass;
import org.example.protocols.device.ProtocolComPort;
import org.example.protocols.device.SomeDevice;
import org.example.protocols.device.TemplatedAscii;
import org.example.services.pooling.answers.AnswerStorage;
import org.example.services.pooling.answers.AnswerValues;
import org.example.services.utilites.MyUtilities;
import org.example.transport.serial.*;

/**
 * MIPEX-4 — тот же проводной ASCII-протокол, что и MIPEX-2: кадры
 * F/SREV?/ID?/SRAL?/CCS/CKS/ZERO2/CALB идентичны байт в байт (проверено на
 * живом сенсоре COM9 2026-12-08: SN 00965865, MIPEX-4_11.9, артикул 04311).
 * Отличается только скорость порта: <b>57600 8N1</b> (у MIPEX-2 — 9600 8E1).
 * Реестр команд и каналы каталога общие с {@link Mipex2}.
 */
@Slf4j
public class Mipex4 implements SomeDevice, TemplatedAscii, ProtocolComPort {
    @Getter
    private final ComConnectParameters comParameters = new ComConnectParameters(); // Типовые параметры связи для прибора
    private final SerialPort comPort;

    @Getter
    private final DataBitsList defaultDataBit = DataBitsList.B8;
    @Getter
    private final ParityList defaultParity = ParityList.P_NO;
    @Getter
    private final BaudRatesList defaultBaudRate = BaudRatesList.B57600;
    @Getter
    private final StopBitsList defaultStopBit = StopBitsList.S1;

    private final DeviceCommandListClass commands;
    private final Mipex2CommandRegistry commandRegistry;

    private volatile byte [] lastAnswerBytes = new byte[1];
    private StringBuilder lastAnswer = new StringBuilder();
    private AnswerValues answerValues = null;
    private int received = 0;

    private String cmdToSend;
    private int expectedBytes = 0;

    private String devIdent = "Mipex4";

    public Mipex4() {
        this((AnswerStorage) null);
    }

    /** @param answerStorage привязка «серийник → вкладка»; null — не пишется (тесты) */
    public Mipex4(AnswerStorage answerStorage) {
        log.info("Создан объект протокола Mipex4 эмуляция");
        this.comPort = null;
        this.commandRegistry = new Mipex2CommandRegistry(answerStorage);
        this.commands = commandRegistry.getCommandList();
    }

    public Mipex4(SerialPort port) {
        this(port, null);
    }

    /** @param answerStorage привязка «серийник → вкладка»; null — не пишется (тесты) */
    public Mipex4(SerialPort port, AnswerStorage answerStorage) {
        log.info("Создан объект протокола Mipex4");
        this.comPort = port;
        this.commandRegistry = new Mipex2CommandRegistry(answerStorage);
        this.commands = commandRegistry.getCommandList();
        comParameters.setDataBits(defaultDataBit);
        comParameters.setParity(defaultParity);
        comParameters.setBaudRate(defaultBaudRate);
        comParameters.setStopBits(defaultStopBit);
        comParameters.setStringEndian(StringEndianList.CR);
        comParameters.setMillisLimit(400);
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
            //Получает количесвто одидаемых байт
            expectedBytes = commands.getExpectedBytes(str);
            cmdToSend = str;
        }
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
        return  commands.isKnownCommand(cmdToSend);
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
            lastAnswer.setLength(0); //Очистка строкового представления ответа
            log.info("[mipex4:raw] rx(" + lastAnswerBytes.length + ")=[" + MyUtilities.bytesToHexString(lastAnswerBytes) + "]");
            if (commands.isKnownCommand(cmdToSend)) { //Проверка наличия команды в реестре команд
                answerValues = commands.getCommand(cmdToSend).getResult(lastAnswerBytes); //Получение значений в ответе
                if (answerValues != null) {
                    for (int i = 0; i < answerValues.getValues().length; i++) { //Преобразование в строковое представление
                        if (i == 0) {
                            double ans = answerValues.getValues()[i] * 100;
                            ans = Math.round(ans) / 100.0;
                            lastAnswer.append(ans);
                            lastAnswer.append("\t");
                        }
                        else {
                            lastAnswer.append(Math.round(answerValues.getValues()[i]));
                            lastAnswer.append("\t");
                        }
                    }
                }
                else {
                    for (byte lastAnswerByte : lastAnswerBytes) {
                        lastAnswer.append((char) lastAnswerByte);
                    }
                    log.info("Mipex4 Cant create answers obj (error in answer)");
                }
            }
            else {
                for (byte lastAnswerByte : lastAnswerBytes) {
                    lastAnswer.append((char) lastAnswerByte);
                }
                // Устаревшие значения прошлой команды не должны прилипать
                // к нераспознанному ответу
                answerValues = null;
                log.info("Mipex4 Cant create answers obj (unknown command)");
            }
        }
        else {
            log.info("Mipex4 empty received");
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

    public AnswerValues getValues() {
        return this.answerValues;
    }
}
