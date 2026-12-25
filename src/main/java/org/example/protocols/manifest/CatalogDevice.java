package org.example.protocols.manifest;

import com.fazecast.jSerialComm.SerialPort;
import org.example.plugins.api.DeviceCatalog;
import org.example.protocols.connect.ComConnectParameters;
import org.example.protocols.device.DeviceCommandListClass;
import org.example.protocols.device.ProtocolComPort;
import org.example.protocols.device.SomeDevice;
import org.example.protocols.device.TemplatedAscii;
import org.example.transport.serial.BaudRatesList;
import org.example.transport.serial.DataBitsList;
import org.example.transport.serial.ParityList;
import org.example.transport.serial.StopBitsList;
import org.example.transport.serial.StringEndianList;

import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Function;

/**
 * Прибор поверх произвольного внешнего каталога (плагин jar/YAML):
 * кадры собирает/разбирает только {@link DeviceCatalog} (NEW-контракт),
 * терминатор задаётся настройкой вкладки (setStrEndian).
 */
public class CatalogDevice implements SomeDevice, ProtocolComPort, TemplatedAscii {

    private final DeviceCatalog catalog;
    private final ComConnectParameters comParameters = new ComConnectParameters();
    private final SerialPort comPort;
    private volatile byte[] lastAnswerBytes = new byte[1];
    private volatile byte[] endian = new byte[]{13, 10}; // CRLF по умолчанию
    private final StringBuilder lastAnswer = new StringBuilder();
    private org.example.services.pooling.answers.AnswerValues answerValues;
    private int received = 0;
    private String cmdToSend;

    public CatalogDevice(SerialPort port, DeviceCatalog catalog, StringEndianList endian) {
        this.comPort = port;
        this.catalog = catalog;
        comParameters.setDataBits(DataBitsList.B8);
        comParameters.setParity(ParityList.P_NO);
        comParameters.setStopBits(StopBitsList.S1);
        comParameters.setBaudRate(BaudRatesList.B9600);
        comParameters.setStringEndian(endian);
        comParameters.setMillisLimit(1000);
        setStrEndian(endian);
    }

    public DeviceCatalog catalog() {
        return catalog;
    }


    @Override
    public DeviceCommandListClass getCommandListClass() {
        // legacy-список для подсказок GUI (строится из каталога);
        // NEW-путь разбирает ответы через usesCatalogDecode (catalog())
        return CatalogCommandList.toCommandList(catalog());
    }

    @Override
    public void setCmdToSend(String str) {
        cmdToSend = str;
    }

    @Override
    public int getExpectedBytes() {
        return 500; // catalog-only: конвейер ждёт терминатор
    }

    @Override
    public byte[] getStrEndian() {
        return endian.clone();
    }

    @Override
    public void setStrEndian(StringEndianList endianList) {
        if (endianList == StringEndianList.CR) {
            endian = new byte[]{13};
        } else if (endianList == StringEndianList.LF) {
            endian = new byte[]{10};
        } else {
            endian = new byte[]{13, 10};
        }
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
        // catalog-only: разбор в ComDataCollector.decodeCatalogValues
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

    public org.example.services.pooling.answers.AnswerValues getValues() {
        return answerValues;
    }

    @Override
    public boolean isASCII() {
        return true;
    }

    @Override
    public boolean enable() {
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

    /** Фабрика приборов внешнего каталога. */
    public static final class CatalogDevices {
        private static final Map<String, Function<SerialPort, CatalogDevice>> factories =
                new LinkedHashMap<>();

        private CatalogDevices() {
        }

        /** Занятый id игнорируется (без переопределений). */
        public static synchronized void register(String id,
                                                 Function<SerialPort, CatalogDevice> factory) {
            factories.putIfAbsent(id, factory);
        }

        public static synchronized CatalogDevice create(String id, SerialPort port) {
            Function<SerialPort, CatalogDevice> factory = factories.get(id);
            if (factory == null) {
                throw new IllegalArgumentException("внешний протокол не зарегистрирован: " + id);
            }
            return factory.apply(port);
        }

        public static synchronized void reset() {
            factories.clear();
        }
    }
}
