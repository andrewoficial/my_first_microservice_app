package org.example.protocols;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.fazecast.jSerialComm.SerialPort;
import org.example.protocols.arduino.ARD_CUR_LOOP_METER;
import org.example.protocols.arduino.ARD_FEE_BRD_METER;
import org.example.protocols.arduino.ARD_MIPEX_EMU;
import org.example.protocols.belead.BeLead;
import org.example.protocols.bkm4.BKM4_DEVICE;
import org.example.protocols.boto.BOTO800_DEVICE;
import org.example.protocols.cubic.Cubic;
import org.example.protocols.demo.DEMO_PROTOCOL;
import org.example.protocols.device.SomeDevice;
import org.example.protocols.dvk.DVK_4RD;
import org.example.protocols.dynament.Dynament;
import org.example.protocols.ecttc290.ECT_TC290;
import org.example.protocols.edwards.EDWARDS_D397_00_000;
import org.example.protocols.erstevak.ERSTEVAK_MTP4D;
import org.example.protocols.espkantser.ESP_KANTSER_BLE_EMU;
import org.example.protocols.fnirsi.FNIRSI_DPS150;
import org.example.protocols.gpstest.GPS_Test;
import org.example.protocols.igm.igm10.ascii.Igm10Ascii;
import org.example.protocols.igm.igm10.modbus.Igm10Modbus;
import org.example.protocols.igm.igm11.modbus.Igm11Modbus;
import org.example.protocols.igm.igm12.modbus.Igm12Modbus;
import org.example.protocols.mgu.usbadcten.MskMguUsbAdc10;
import org.example.protocols.mipex.Mipex2;
import org.example.protocols.mipex.Mipex4;
import org.example.protocols.owon.OWON_SPE3051;
import org.example.protocols.qdl80a.Qdl80aDevice;
import org.example.protocols.simplehex.SimpleHexDevice;
import org.example.protocols.spbstu.fvd1.Fvd1Device;
import org.example.protocols.spbstu.mcps.SPbSTuMcps;
import org.example.protocols.tt5166.TT5166;
import org.example.services.pooling.answers.AnswerStorage;

/**
 * Единственная точка регистрации встроенных протоколов. Список для GUI,
 * индексы конфигурации и создание устройств берутся отсюда; отдельный
 * ручной enum больше не нужен.
 */
public final class BuiltInProtocolFactory {

    private static final Map<String, Factory> FACTORIES = new LinkedHashMap<>();
    private static final List<ProtocolEntry> ENTRIES = new ArrayList<>();

    static {
        register("ARD_FEE_BRD_METER",
                (port, storage) -> port == null
                        ? new ARD_FEE_BRD_METER(storage)
                        : new ARD_FEE_BRD_METER(port, storage));
        register("ARD_MIPEX_EMU",
                (port, storage) -> port == null
                        ? new ARD_MIPEX_EMU(storage)
                        : new ARD_MIPEX_EMU(port, storage));
        register("BKM4_DEVICE",
                (port, storage) -> port == null
                        ? new BKM4_DEVICE()
                        : new BKM4_DEVICE(port));
        register("BOTO800_DEVICE",
                (port, storage) -> port == null
                        ? new BOTO800_DEVICE()
                        : new BOTO800_DEVICE(port));
        register("ARD_CUR_LOOP_METER",
                (port, storage) -> port == null
                        ? new ARD_CUR_LOOP_METER()
                        : new ARD_CUR_LOOP_METER(port));
        register("IGM10ASCII",
                (port, storage) -> port == null
                        ? new Igm10Ascii(storage)
                        : new Igm10Ascii(port, storage));
        register("IGM10MODBUS",
                (port, storage) -> port == null
                        ? new Igm10Modbus()
                        : new Igm10Modbus(port));
        register("IGM11MODBUS",
                (port, storage) -> port == null
                        ? new Igm11Modbus()
                        : new Igm11Modbus(port));
        register("IGM12MODBUS",
                (port, storage) -> port == null
                        ? new Igm12Modbus()
                        : new Igm12Modbus(port));
        register("SPB_STU_MCPS",
                (port, storage) -> port == null
                        ? new SPbSTuMcps()
                        : new SPbSTuMcps(port));
        register("FVD1-Native",
                (port, storage) -> port == null
                        ? new Fvd1Device()
                        : new Fvd1Device(port));
        register("MSK_MGU_UsbAdc10",
                (port, storage) -> port == null
                        ? new MskMguUsbAdc10()
                        : new MskMguUsbAdc10(port));
        register("ERSTEVAK_MTP4D",
                (port, storage) -> port == null
                        ? new ERSTEVAK_MTP4D()
                        : new ERSTEVAK_MTP4D(port));
        register("DEMO_PROTOCOL",
                (port, storage) -> port == null
                        ? new DEMO_PROTOCOL()
                        : new DEMO_PROTOCOL(port));
        register("GPS_Test",
                (port, storage) -> port == null
                        ? new GPS_Test()
                        : new GPS_Test(port));
        register("ECT_TC290",
                (port, storage) -> port == null
                        ? new ECT_TC290()
                        : new ECT_TC290(port));
        register("OWON_SPE3051",
                (port, storage) -> port == null
                        ? new OWON_SPE3051()
                        : new OWON_SPE3051(port));
        register("Sens_DVK_4RD",
                (port, storage) -> port == null
                        ? new DVK_4RD(storage)
                        : new DVK_4RD(port, storage));
        register("Sens_Mipex2",
                (port, storage) -> port == null
                        ? new Mipex2(storage)
                        : new Mipex2(port, storage));
        register("Sens_Mipex4",
                (port, storage) -> port == null
                        ? new Mipex4(storage)
                        : new Mipex4(port, storage));
        register("Sens_Dynament",
                (port, storage) -> port == null
                        ? new Dynament()
                        : new Dynament(port));
        register("Sens_Belead",
                (port, storage) -> port == null
                        ? new BeLead()
                        : new BeLead(port));
        register("Sens_Cubic",
                (port, storage) -> port == null
                        ? new Cubic()
                        : new Cubic(port));
        register("TT5166",
                (port, storage) -> port == null
                        ? new TT5166()
                        : new TT5166(port));
        register("DPS150",
                (port, storage) -> port == null
                        ? new FNIRSI_DPS150()
                        : new FNIRSI_DPS150(port));
        register("QDL80A",
                (port, storage) -> port == null
                        ? new Qdl80aDevice()
                        : new Qdl80aDevice(port));
        register("EDWARDS_D397_00_000",
                (port, storage) -> port == null
                        ? new EDWARDS_D397_00_000()
                        : new EDWARDS_D397_00_000(port));
        register("SIMPLE_HEX",
                (port, storage) -> port == null
                        ? new SimpleHexDevice()
                        : new SimpleHexDevice(port));
        register("ESP_KANTSER_BLE_EMU",
                (port, storage) -> port == null
                        ? new ESP_KANTSER_BLE_EMU()
                        : new ESP_KANTSER_BLE_EMU(port));
    }

    private BuiltInProtocolFactory() {
    }

    public static List<ProtocolEntry> entries() {
        return List.copyOf(ENTRIES);
    }

    public static int size() {
        return ENTRIES.size();
    }

    public static String idAt(int index) {
        return index >= 0 && index < ENTRIES.size() ? ENTRIES.get(index).id() : "";
    }

    public static int indexOf(String protocolId) {
        if (protocolId == null || protocolId.isBlank()) {
            return -1;
        }
        String trimmed = protocolId.trim();
        for (int i = 0; i < ENTRIES.size(); i++) {
            if (ENTRIES.get(i).id().equalsIgnoreCase(trimmed)) {
                return i;
            }
        }
        return -1;
    }

    public static int indexOfStoredName(String protocolId) {
        return indexOf(protocolId);
    }

    public static SomeDevice create(String protocolId, SerialPort port,
                                    AnswerStorage answerStorage) {
        if (protocolId == null) {
            return null;
        }
        Factory factory = FACTORIES.get(protocolId);
        return factory == null ? null : factory.create(port, answerStorage);
    }

    public static SomeDevice createAt(int index, SerialPort port,
                                      AnswerStorage answerStorage) {
        return create(idAt(index), port, answerStorage);
    }

    public static boolean supports(String protocolId) {
        return protocolId != null && FACTORIES.containsKey(protocolId);
    }

    private static void register(String id, Factory factory) {
        ENTRIES.add(new ProtocolEntry(id, id));
        FACTORIES.put(id, factory);
    }

    /**
     * Регистрация внешнего протокола (плагин jar/YAML). Суффикс происхождения
     * обязателен (…-JAR / …-YAML). Переопределение существующих id запрещено:
     * занятый id игнорируется, метод возвращает false.
     */
    public static synchronized boolean registerExternal(String id, ExternalFactory factory) {
        if (id == null || id.isBlank() || FACTORIES.containsKey(id)
                || ENTRIES.stream().anyMatch(e -> id.equals(e.id()))) {
            return false;
        }
        ENTRIES.add(new ProtocolEntry(id, id));
        FACTORIES.put(id, (port, storage) -> factory.create(port));
        return true;
    }

    /** Фабрика внешнего протокола (без AnswerStorage — catalog-only разбор). */
    @FunctionalInterface
    public interface ExternalFactory {
        SomeDevice create(SerialPort port);
    }

    @FunctionalInterface
    private interface Factory {
        SomeDevice create(SerialPort port, AnswerStorage answerStorage);
    }
}
