package org.example.protocols;

import com.fazecast.jSerialComm.SerialPort;
import java.util.Map;
import java.util.Set;
import org.example.device.ProtocolsList;
import org.example.device.SomeDevice;
import org.example.protocols.arduino.ARD_CUR_LOOP_METER;
import org.example.protocols.arduino.ARD_FEE_BRD_METER;
import org.example.protocols.arduino.ARD_MIPEX_EMU;
import org.example.protocols.belead.BeLead;
import org.example.protocols.bkm4.BKM4_DEVICE;
import org.example.protocols.boto.BOTO800_DEVICE;
import org.example.protocols.cubic.Cubic;
import org.example.protocols.demo.DEMO_PROTOCOL;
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
import org.example.protocols.owon.OWON_SPE3051;
import org.example.protocols.qdl80a.Qdl80aDevice;
import org.example.protocols.simplehex.SimpleHexDevice;
import org.example.protocols.spbstu.mcps.SPbSTuMcps;
import org.example.protocols.tt5166.TT5166;
import org.example.services.AnswerStorage;

/**
 * Единый реестр встроенных протоколов. В отличие от старого switch,
 * новый прибор регистрируется здесь одной записью, а не правкой нескольких
 * перегрузок {@code MyUtilities}.
 */
public final class BuiltInProtocolFactory {

    private static final Map<ProtocolsList, Factory> FACTORIES = Map.ofEntries(
            entry(ProtocolsList.ARD_FEE_BRD_METER,
                    (port, storage) -> port == null
                            ? new ARD_FEE_BRD_METER(storage)
                            : new ARD_FEE_BRD_METER(port, storage)),
            entry(ProtocolsList.ARD_MIPEX_EMU,
                    (port, storage) -> port == null
                            ? new ARD_MIPEX_EMU(storage)
                            : new ARD_MIPEX_EMU(port, storage)),
            entry(ProtocolsList.ARD_CUR_LOOP_METER,
                    (port, storage) -> port == null
                            ? new ARD_CUR_LOOP_METER()
                            : new ARD_CUR_LOOP_METER(port)),
            entry(ProtocolsList.OWON_SPE3051,
                    (port, storage) -> port == null
                            ? new OWON_SPE3051()
                            : new OWON_SPE3051(port)),
            entry(ProtocolsList.BKM4_DEVICE,
                    (port, storage) -> port == null
                            ? new BKM4_DEVICE()
                            : new BKM4_DEVICE(port)),
            entry(ProtocolsList.IGM10ASCII,
                    (port, storage) -> port == null
                            ? new Igm10Ascii(storage)
                            : new Igm10Ascii(port, storage)),
            entry(ProtocolsList.IGM10MODBUS,
                    (port, storage) -> port == null
                            ? new Igm10Modbus()
                            : new Igm10Modbus(port)),
            entry(ProtocolsList.IGM11MODBUS,
                    (port, storage) -> port == null
                            ? new Igm11Modbus()
                            : new Igm11Modbus(port)),
            entry(ProtocolsList.IGM12MODBUS,
                    (port, storage) -> port == null
                            ? new Igm12Modbus()
                            : new Igm12Modbus(port)),
            entry(ProtocolsList.SPB_STU_MCPS,
                    (port, storage) -> port == null
                            ? new SPbSTuMcps()
                            : new SPbSTuMcps(port)),
            entry(ProtocolsList.MSK_MGU_UsbAdc10,
                    (port, storage) -> port == null
                            ? new MskMguUsbAdc10()
                            : new MskMguUsbAdc10(port)),
            entry(ProtocolsList.ERSTEVAK_MTP4D,
                    (port, storage) -> port == null
                            ? new ERSTEVAK_MTP4D()
                            : new ERSTEVAK_MTP4D(port)),
            entry(ProtocolsList.EDWARDS_D397_00_000,
                    (port, storage) -> port == null
                            ? new EDWARDS_D397_00_000()
                            : new EDWARDS_D397_00_000(port)),
            entry(ProtocolsList.ECT_TC290,
                    (port, storage) -> port == null
                            ? new ECT_TC290()
                            : new ECT_TC290(port)),
            entry(ProtocolsList.DEMO_PROTOCOL,
                    (port, storage) -> port == null
                            ? new DEMO_PROTOCOL()
                            : new DEMO_PROTOCOL(port)),
            entry(ProtocolsList.GPS_Test,
                    (port, storage) -> port == null
                            ? new GPS_Test()
                            : new GPS_Test(port)),
            entry(ProtocolsList.Sens_DVK_4RD,
                    (port, storage) -> port == null
                            ? new DVK_4RD(storage)
                            : new DVK_4RD(port, storage)),
            entry(ProtocolsList.Sens_Dynament,
                    (port, storage) -> port == null
                            ? new Dynament()
                            : new Dynament(port)),
            entry(ProtocolsList.Sens_Cubic,
                    (port, storage) -> port == null
                            ? new Cubic()
                            : new Cubic(port)),
            entry(ProtocolsList.Sens_Belead,
                    (port, storage) -> port == null
                            ? new BeLead()
                            : new BeLead(port)),
            entry(ProtocolsList.Sens_Mipex2,
                    (port, storage) -> port == null
                            ? new Mipex2(storage)
                            : new Mipex2(port, storage)),
            entry(ProtocolsList.TT5166,
                    (port, storage) -> port == null
                            ? new TT5166()
                            : new TT5166(port)),
            entry(ProtocolsList.DPS150,
                    (port, storage) -> port == null
                            ? new FNIRSI_DPS150()
                            : new FNIRSI_DPS150(port)),
            entry(ProtocolsList.QDL80A,
                    (port, storage) -> port == null
                            ? new Qdl80aDevice()
                            : new Qdl80aDevice(port)),
            entry(ProtocolsList.SIMPLE_HEX,
                    (port, storage) -> port == null
                            ? new SimpleHexDevice()
                            : new SimpleHexDevice(port)),
            entry(ProtocolsList.ESP_KANTSER_BLE_EMU,
                    (port, storage) -> port == null
                            ? new ESP_KANTSER_BLE_EMU()
                            : new ESP_KANTSER_BLE_EMU(port)),
            entry(ProtocolsList.BOTO800_DEVICE,
                    (port, storage) -> port == null
                            ? new BOTO800_DEVICE()
                            : new BOTO800_DEVICE(port))
    );

    private BuiltInProtocolFactory() {
    }

    /** {@code null}, если протокол не зарегистрирован. */
    public static SomeDevice create(ProtocolsList protocol, SerialPort port,
                                    AnswerStorage answerStorage) {
        if (protocol == null) {
            return null;
        }
        Factory factory = FACTORIES.get(protocol);
        return factory == null ? null : factory.create(port, answerStorage);
    }

    public static boolean supports(ProtocolsList protocol) {
        return protocol != null && FACTORIES.containsKey(protocol);
    }

    public static Set<ProtocolsList> supported() {
        return FACTORIES.keySet();
    }

    private static Map.Entry<ProtocolsList, Factory> entry(ProtocolsList protocol,
                                                           Factory factory) {
        return Map.entry(protocol, factory);
    }

    @FunctionalInterface
    private interface Factory {
        SomeDevice create(SerialPort port, AnswerStorage answerStorage);
    }
}
