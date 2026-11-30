/*
Перечень протоколов обмена данными с приборами
 */
package org.example.device;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public enum ProtocolsList {



    ARD_FEE_BRD_METER("ARD_FEE_BRD_METER"),
    ARD_MIPEX_EMU("ARD_MIPEX_EMU"),
    BKM4_DEVICE("BKM4_DEVICE"),
    BOTO800_DEVICE("BOTO800_DEVICE"),
    ARD_CUR_LOOP_METER("ARD_CUR_LOOP_METER"),
    IGM10ASCII("IGM10ASCII"),
    IGM10MODBUS("IGM10MODBUS"),
    IGM11MODBUS("IGM11MODBUS"),
    IGM12MODBUS("IGM12MODBUS"),
    SPB_STU_MCPS("SPB_STU_MCPS"),
    MSK_MGU_UsbAdc10("MSK_MGU_UsbAdc10"),
    ERSTEVAK_MTP4D("ERSTEVAK_MTP4D"),
    DEMO_PROTOCOL("DEMO_PROTOCOL"),
    GPS_Test("GPS_Test"),
    ECT_TC290("ECT_TC290"),//East Changing Technologies
    OWON_SPE3051("OWON_SPE3051"),
    Sens_DVK_4RD("Sens_DVK_4RD"),
    Sens_Mipex2("Sens_Mipex2"),
    Sens_Dynament("Sens_Dynament"),
    Sens_Belead("Sens_Belead"),
    Sens_Cubic("Sens_Cubic"),
    TT5166("TT5166"),
    DPS150("DPS150"),
    QDL80A("QDL80A"),
    EDWARDS_D397_00_000("EDWARDS_D397_00_000"),
    SIMPLE_HEX("SIMPLE_HEX"),
    ESP_KANTSER_BLE_EMU("ESP_KANTSER_BLE_EMU");


    private final String value;
    private static final List<String> VALUES;

    static {
        VALUES = new ArrayList<>();
        for (ProtocolsList someProtocol : ProtocolsList.values()) {
            VALUES.add(someProtocol.value);
        }
    }
    ProtocolsList(String value) {
        this.value = value;
    }

    public String getValue() {
        return value;
    }

    public static List<String> getValues() {
        return Collections.unmodifiableList(VALUES);
    }
    public static String getLikeArray (int number){
        List<String> values = ProtocolsList.getValues();
        return values.get(number);
    }

    public static ProtocolsList getLikeArrayEnum(int number){
        List<String> values = ProtocolsList.getValues();
        return ProtocolsList.valueOf(values.get(number));
    }

    public static int getNumber (ProtocolsList pr){
        if (pr == null) {
            return -1;
        }
        return indexOfStoredName(pr.value);
    }

    /**
     * Индекс протокола по имени из файла настроек.
     * Пустое и неизвестное имя дают -1: номер в списке после удаления протоколов больше не источник правды.
     */
    public static int indexOfStoredName(String name) {
        if (name == null || name.isBlank()) {
            return -1;
        }
        String trimmed = name.trim();
        List<String> values = getValues();
        for (int i = 0; i < values.size(); i++) {
            if (values.get(i).equalsIgnoreCase(trimmed)) {
                return i;
            }
        }
        return -1;
    }


}
