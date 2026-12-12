package org.example.protocols.erstevak;


import com.fazecast.jSerialComm.SerialPort;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;
import org.example.protocols.connect.ComConnectParameters;
import org.example.protocols.device.DeviceCommandListClass;
import org.example.protocols.device.ProtocolComPort;
import org.example.protocols.device.SlaveAddressable;
import org.example.protocols.device.SomeDevice;
import org.example.protocols.device.TemplatedAscii;
import org.example.services.pooling.answers.AnswerValues;
import org.example.transport.serial.*;

@Slf4j
public class ERSTEVAK_MTP4D implements SomeDevice, ProtocolComPort, TemplatedAscii, SlaveAddressable {
    @Getter
    private final ComConnectParameters comParameters = new ComConnectParameters(); // Типовые параметры связи для прибора
    private final SerialPort comPort;
    @Getter
    private final DataBitsList defaultDataBit = DataBitsList.B8;
    @Getter
    private final ParityList defaultParity= ParityList.P_EV;
    @Getter
    private final BaudRatesList defaultBaudRate = BaudRatesList.B9600;
    @Getter
    private final StopBitsList defaultStopBit = StopBitsList.S1;



    private final DeviceCommandListClass commands;
    private final ErstevakMtp4dCommandRegistry commandRegistry;

    private volatile byte [] lastAnswerBytes = new byte[1];
    private StringBuilder lastAnswer = new StringBuilder();
    private AnswerValues answerValues = null;
    private int received = 0;

    private String cmdToSend;
    private int expectedBytes = 0;
    private int slaveAddress = 1; // Сетевой адрес для адресного префикса (формат 3 цифры)

    private String devIdent = "ERSTEVAK_MTP4D";

    public ERSTEVAK_MTP4D() {
        log.info("Создан объект протокола ERSTEVAK_MTP4D эмуляция");
        this.comPort = null;
        this.commandRegistry = new ErstevakMtp4dCommandRegistry();
        this.commands = commandRegistry.getCommandList();
    }

    public ERSTEVAK_MTP4D(SerialPort port) {
        log.info("Создан объект протокола ERSTEVAK_MTP4D");
        this.comPort = port;
        this.commandRegistry = new ErstevakMtp4dCommandRegistry();
        this.commands = commandRegistry.getCommandList();
        comParameters.setDataBits(defaultDataBit);
        comParameters.setParity(defaultParity);
        comParameters.setBaudRate(defaultBaudRate);
        comParameters.setStopBits(defaultStopBit);
        comParameters.setStringEndian(StringEndianList.CR);
        comParameters.setMillisLimit(300);
        comParameters.setRepeatWaitTime(100);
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
            //Адрес сетевого прибора — первые 3 цифры. Дополняем ведущими нулями,
            //чтобы "5M^" превратилось в "005M^".
            String normalized = normalizeAddressPrefix(str);
            //Получает количесвто одидаемых байт
            expectedBytes = commands.getExpectedBytes(normalized); //ToDo распространить на сотальные девайсы
            cmdToSend = normalized;
        }
    }

    @Override
    public void setSlaveAddress(int address) {
        this.slaveAddress = address;
    }

    public int getSlaveAddress() {
        return this.slaveAddress;
    }

    /**
     * Дополняет ведущий числовой адрес до 3 цифр: {@code 5M^ -> 005M^}, {@code 001M^ -> 001M^}.
     * Если команда идёт без адреса ({@code M^}) — возвращает как есть.
     */
    private static String normalizeAddressPrefix(String command) {
        int digits = 0;
        while (digits < command.length() && Character.isDigit(command.charAt(digits))) {
            digits++;
        }
        if (digits == 0 || digits >= 3) {
            return command;
        }
        StringBuilder sb = new StringBuilder(3 + command.length());
        for (int i = digits; i < 3; i++) {
            sb.append('0');
        }
        return sb.append(command).toString();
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
        //System.out.println("ERSTEVAK_MTP4D run parse");
        if (lastAnswerBytes != null && lastAnswerBytes.length > 0) {
            lastAnswer.setLength(0); //Очистка строкового представления ответа
            if (commands.isKnownCommand(cmdToSend)) { //Проверка наличия команды в реестре команд
                answerValues = commands.getCommand(cmdToSend).getResult(lastAnswerBytes); //Получение значений в ответе
                if (answerValues != null) {
                    for (int i = 0; i < answerValues.getValues().length; i++) {
                        lastAnswer.append(answerValues.getValues()[i]);
                        lastAnswer.append(" ");
                        lastAnswer.append(answerValues.getUnits()[i]);
                        lastAnswer.append("  ");
                    }
                }
                else {
                    for (byte lastAnswerByte : lastAnswerBytes) {
                        lastAnswer.append((char) lastAnswerByte);
                    }
                    log.info("ERSTEVAK_MTP4D Cant create answers obj (error in answer)");
                }
            }
            else {
                for (byte lastAnswerByte : lastAnswerBytes) {
                    lastAnswer.append((char) lastAnswerByte);
                }
                log.info("ERSTEVAK_MTP4D Cant create answers obj (unknown command)");
            }
        }
        else {
            log.info("ERSTEVAK_MTP4D empty received");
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
