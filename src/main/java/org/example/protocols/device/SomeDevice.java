
package org.example.protocols.device;

import com.fazecast.jSerialComm.SerialPort;
import org.example.protocols.connect.ComConnectParameters;
import org.example.services.pooling.answers.AnswerValues;
import org.example.transport.serial.StringEndianList;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public interface SomeDevice {

    static final Logger log = LoggerFactory.getLogger(SomeDevice.class);

    long millisPrev = 1000;

    /** Ожидаемое количество байт ответа по умолчанию. */
    int DEFAULT_EXPECTED_BYTES = 600;

    @Deprecated
    DeviceCommandListClass commandList = null;


    byte [] getStrEndian ();

    /**
     * Параметры COM-соединения, если устройство их хранит.
     * Классы с Lombok-геттером {@code getComParameters()} перекрывают этот default.
     */
    default ComConnectParameters getComParameters() {
        return null;
    }

    /**
     * Сменить терминатор строки на лету, не переоткрывая порт.
     * По умолчанию меняет {@link ComConnectParameters#setStringEndian(StringEndianList)}.
     */
    default void setStrEndian(StringEndianList endian) {
        ComConnectParameters parameters = getComParameters();
        if (parameters != null && endian != null) {
            parameters.setStringEndian(endian);
        }
    }

    SerialPort getComPort ();

    boolean isKnownCommand();

    int getReceivedCounter();

    void setReceivedCounter(int cnt);


    long getMillisLimit();

    int getMillisReadLimit();

    int getMillisWriteLimit();

    long getRepeatWaitTime();

    void setLastAnswer(byte [] ans);

    boolean enable();

    String cmdToSend = "";

    void setCmdToSend(String str);

    DeviceCommandListClass commands = null;

    default DeviceCommandListClass getCommandListClass() {
        return this.commands;
    }

    void parseData();

    boolean hasAnswer();

    String getAnswer();

    boolean hasValue();

    AnswerValues getValues();

    default int getExpectedBytes() {
        return DEFAULT_EXPECTED_BYTES;
    }

    default long getMillisPrev() {
        return millisPrev;
    }

    default boolean isASCII() {
        return true;
    }
}
