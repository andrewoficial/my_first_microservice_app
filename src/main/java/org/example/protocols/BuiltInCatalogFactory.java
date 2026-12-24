package org.example.protocols;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.example.plugins.api.ChannelSpec;
import org.example.plugins.api.DeviceCatalog;
import org.example.protocols.arduino.ArdCurrLoopMeterCommandRegistry;
import org.example.protocols.arduino.ArdFeeBrdMeterCommandRegistry;
import org.example.protocols.arduino.ArdMipexEmuCommandRegistry;
import org.example.protocols.belead.BeLeadCommandRegistry;
import org.example.protocols.bkm4.Bkm4CommandRegistry;
import org.example.protocols.boto.Boto800CommandRegistry;
import org.example.protocols.command.SingleCommand;
import org.example.protocols.cubic.CubicCommandRegistry;
import org.example.protocols.demo.DemoProtocolCommandRegistry;
import org.example.protocols.dvk.Dvk4rdCommandRegistry;
import org.example.protocols.dynament.DynamentCommandRegistry;
import org.example.protocols.ecttc290.EctTc290CommandRegistry;
import org.example.protocols.edwards.EdwardsD397CommandRegistry;
import org.example.protocols.erstevak.ErstevakMtp4dCommandRegistry;
import org.example.protocols.espkantser.EspKantserBleEmuCommandRegistry;
import org.example.protocols.fnirsi.FnirsiDps150CommandRegistry;
import org.example.protocols.gpstest.GpsTestCommandRegistry;
import org.example.protocols.igm.igm10.ascii.Igm10AsciiCommandRegistry;
import org.example.protocols.igm.igm10.modbus.Igm10ModbusCommandRegistry;
import org.example.protocols.igm.igm11.modbus.Igm11ModbusCommandRegistry;
import org.example.protocols.igm.igm12.modbus.Igm12ModbusCommandRegistry;
import org.example.protocols.mgu.usbadcten.MguUsbAdc10CommandRegistry;
import org.example.protocols.mipex.Mipex2CommandRegistry;
import org.example.protocols.owon.OwonSpe3051CommandRegistry;
import org.example.protocols.qdl80a.Qdl80aCommandRegistry;
import org.example.protocols.simplehex.SimpleHexCommandRegistry;
import org.example.protocols.spbstu.fvd1.Fvd1CommandRegistry;
import org.example.protocols.spbstu.mcps.SPbSTuMcpsCommandRegistry;
import org.example.protocols.tt5166.TT5166CommandRegistry;

/**
 * Каталоги встроенных протоколов нового контракта. GUI/правила/график читают
 * команды и каналы без импорта конкретного протокола. Рабочий опрос
 * ({@code ComDataCollector}) использует каталог только для сравнения/переключения
 * по флагу {@code -Delephant.protocol.contract=LEGACY|COMPARE|NEW}; по умолчанию
 * включён {@code NEW} (без каталога — автоматический откат на старый путь).
 */
public final class BuiltInCatalogFactory {

    private static final Map<String, DeviceCatalog> CATALOGS = Map.ofEntries(
            Map.entry("ARD_CUR_LOOP_METER", arduinoCurrentLoop()),
            Map.entry("ARD_FEE_BRD_METER", arduinoFeeBoard()),
            Map.entry("ARD_MIPEX_EMU", arduinoMipex()),
            Map.entry("OWON_SPE3051", owon()),
            Map.entry("BKM4_DEVICE", bkm4()),
            Map.entry("Sens_DVK_4RD", dvk4rd()),
            Map.entry("Sens_Mipex2", mipex2()),
            Map.entry("Sens_Mipex4", mipex4()),
            Map.entry("MSK_MGU_UsbAdc10", mguUsbAdc10()),
            Map.entry("BOTO800_DEVICE", boto800()),
            Map.entry("DEMO_PROTOCOL", demoProtocol()),
            Map.entry("DPS150", dps150()),
            Map.entry("ECT_TC290", ectTc290()),
            Map.entry("EDWARDS_D397_00_000", edwards()),
            Map.entry("ERSTEVAK_MTP4D", erstevakMtp4d()),
            Map.entry("ESP_KANTSER_BLE_EMU", espKantserBleEmu()),
            Map.entry("GPS_Test", gpsTest()),
            Map.entry("IGM10ASCII", igm10Ascii()),
            Map.entry("IGM10MODBUS", igm10Modbus()),
            Map.entry("IGM11MODBUS", igm11Modbus()),
            Map.entry("IGM12MODBUS", igm12Modbus()),
            Map.entry("QDL80A", qdl80a()),
            Map.entry("Sens_Belead", beLead()),
            Map.entry("Sens_Cubic", cubic()),
            Map.entry("Sens_Dynament", dynament()),
            Map.entry("SIMPLE_HEX", simpleHex()),
            Map.entry("SPB_STU_MCPS", spbStuMcps()),
            Map.entry("FVD1-Native", fvd1()),
            Map.entry("TT5166", tt5166())
    );

    /** Каталоги внешних плагинов (jar/YAML), регистрируются при старте. */
    private static final Map<String, DeviceCatalog> EXTERNAL = new LinkedHashMap<>();

    private BuiltInCatalogFactory() {
    }

    /** {@code null}, если протокол не найден. */
    public static DeviceCatalog catalog(String protocolId) {
        if (protocolId == null) {
            return null;
        }
        DeviceCatalog own = CATALOGS.get(protocolId);
        if (own != null) {
            return own;
        }
        return EXTERNAL.get(protocolId);
    }

    public static boolean supports(String protocolId) {
        return protocolId != null
                && (CATALOGS.containsKey(protocolId) || EXTERNAL.containsKey(protocolId));
    }

    public static Set<String> supported() {
        Set<String> all = CATALOGS.keySet();
        for (String id : EXTERNAL.keySet()) {
            if (!all.contains(id)) {
                all = append(all, id);
            }
        }
        return all;
    }

    private static Set<String> append(Set<String> base, String id) {
        java.util.LinkedHashSet<String> merged = new java.util.LinkedHashSet<>(base);
        merged.add(id);
        return merged;
    }

    /**
     * Регистрация каталога внешнего плагина. Переопределение запрещено:
     * занятый id игнорируется, метод возвращает false.
     */
    public static synchronized boolean registerExternal(String id, DeviceCatalog catalog) {
        if (id == null || id.isBlank() || catalog == null
                || CATALOGS.containsKey(id) || EXTERNAL.containsKey(id)) {
            return false;
        }
        EXTERNAL.put(id, catalog);
        return true;
    }

    private static DeviceCatalog arduinoCurrentLoop() {
        List<ChannelSpec> channels = List.of(
                num("g_term", "Температура", " °C"),
                num("g_pres", "Давление", " mmHg"),
                num("g_hydm", "Влажность", " %"),
                num("g_thre_v", "Напряжение", " V"),
                num("g_cur_one", "Ток 1", " "),
                num("g_cur_two", "Ток 2", " "),
                num("g_c_one_poly", "Полином 1", " "),
                num("g_c_two_poly", "Полином 2", " "),
                num("g_curr_res", "Сопротивление", " mA"),
                num("g_stat", "Статус", " "),
                num("g_raw", "Сырое значение", " "),
                num("value", "Значение", "")
        );
        return new LegacyDeviceCatalog("ARD_CUR_LOOP_METER",
                new ArdCurrLoopMeterCommandRegistry(), 1200, channels,
                Map.of("G", List.of("g_term", "g_pres", "g_hydm", "g_thre_v",
                        "g_cur_one", "g_cur_two", "g_c_one_poly", "g_c_two_poly",
                        "g_curr_res", "g_stat", "g_raw")),
                true);
    }

    private static DeviceCatalog arduinoFeeBoard() {
        List<ChannelSpec> channels = List.of(
                num("f_term", "Температура", " °C"),
                num("f_pres", "Давление", " mmHg"),
                num("f_hydm", "Влажность", " %"),
                num("f_thre_v", "Напряжение", " V (pwr)"),
                num("f_cur_one", "Ток 1", " A"),
                num("f_cur_two", "Ток 2", " A"),
                num("f_c_one_poly", "Полином 1", " A"),
                num("f_c_two_poly", "Полином 2", " A"),
                num("f_curr_res", "Сопротивление", " A"),
                num("f_stat", "Статус", " st"),
                num("f_serial", "Серийный номер", " SN"),
                num("conc_fee", "FEE", " FEE"),
                num("conc_cur", "CUR", " CUR mA"),
                num("conc_ter", "TER", " TER °C"),
                num("conc_hud", "HUD", " HUD %"),
                num("conc_prs", "PRS", " PRS"),
                num("conc_pwr", "PWR", " PWR V"),
                num("fee_power", "Питание потребителя", " feePWR"),
                num("version", "Версия ПО", ""),
                num("serial", "Серийный номер", " SN"),
                num("address", "Адрес", " addr"),
                num("value", "Значение", "")
        );
        return new LegacyDeviceCatalog("ARD_FEE_BRD_METER",
                new ArdFeeBrdMeterCommandRegistry(), 450, channels,
                Map.of(
                        "F", List.of("f_term", "f_pres", "f_hydm", "f_thre_v",
                                "f_cur_one", "f_cur_two", "f_c_one_poly", "f_c_two_poly",
                                "f_curr_res", "f_stat", "f_serial"),
                        "CONC?", List.of("conc_fee", "conc_cur", "conc_ter",
                                "conc_hud", "conc_prs", "conc_pwr"),
                        "FPWR?", List.of("fee_power"),
                        "FPWR", List.of("fee_power"),
                        "SREV?", List.of("version"),
                        "SRAL?", List.of("serial"),
                        "%**", List.of("address")
                ),
                true);
    }

    private static DeviceCatalog arduinoMipex() {
        List<ChannelSpec> channels = List.of(
                num("m_term", "Температура", " °C"),
                num("m_st", "St", " St"),
                num("m_us", "Us", " Us"),
                num("m_uref", "Uref", " Uref"),
                num("m_stz0", "Stz0", " Stz0"),
                num("m_stz", "Stz", " Stz"),
                num("m_stzkt", "Stzkt", " Stzkt"),
                num("m_c0", "C0", " C0"),
                num("m_c1", "C1", " C1"),
                num("m_status", "Статус", " st"),
                num("m_serial", "Серийный номер", " SN"),
                num("value", "Значение", "")
        );
        return new LegacyDeviceCatalog("ARD_MIPEX_EMU",
                new ArdMipexEmuCommandRegistry(), 450, channels,
                Map.of("F", List.of("m_term", "m_st", "m_us", "m_uref", "m_stz0",
                        "m_stz", "m_stzkt", "m_c0", "m_c1", "m_status", "m_serial")),
                true);
    }

    private static DeviceCatalog owon() {
        List<ChannelSpec> channels = List.of(
                num("meas_volt", "Измеренное напряжение", "V"),
                num("meas_curr", "Измеренный ток", "A"),
                num("meas_pow", "Измеренная мощность", "W"),
                num("output", "Выход", "bool"),
                num("volt_set", "Уставка напряжения", "V"),
                num("curr_set", "Уставка тока", "A"),
                num("volt_limit", "Предел напряжения", "V"),
                num("curr_limit", "Предел тока", "A"),
                text("idn", "Идентификатор прибора", ""),
                num("value", "Значение", "")
        );
        return new LegacyDeviceCatalog("OWON_SPE3051",
                new OwonSpe3051CommandRegistry(), 1000, channels,
                Map.of(
                        "MEAS:VOLT?", List.of("meas_volt"),
                        "MEAS:CURR?", List.of("meas_curr"),
                        "MEAS:POW?", List.of("meas_pow"),
                        "OUTPut?", List.of("output"),
                        "VOLT?", List.of("volt_set"),
                        "CURR?", List.of("curr_set"),
                        "VOLT:LIM?", List.of("volt_limit"),
                        "CURR:LIM?", List.of("curr_limit"),
                        "*IDN?", List.of("idn")
                ),
                true);
    }

    private static DeviceCatalog bkm4() {
        List<ChannelSpec> channels = List.of(
                num("mode", "Режим работы", "Режим"),
                num("valve", "Газовый клапан", "Клапан"),
                num("flow_set", "Уставка расхода", "мл/мин"),
                num("flow_actual", "Фактический расход", "мл/мин"),
                num("generation", "Генерация потока", "Генерация"),
                num("value", "Значение", "")
        );
        return new LegacyDeviceCatalog("BKM4_DEVICE",
                new Bkm4CommandRegistry(), 450, channels,
                Map.of(
                        "A", List.of("mode"),
                        "V", List.of("valve"),
                        "S", List.of("flow_set"),
                        "F", List.of("flow_actual"),
                        "G", List.of("generation")
                ),
                true);
    }

    private static DeviceCatalog dvk4rd() {
        List<ChannelSpec> channels = new ArrayList<>();
        channels.add(num("dvk_term", "Температура", " °C"));
        channels.add(num("dvk_st", "St", " Units"));
        channels.add(num("dvk_us", "Us", " Units"));
        channels.add(num("dvk_uref", "Напряжение питания (Uref)", " Units"));
        channels.add(num("dvk_stz0", "Stz0 (шунт 1 до полинома)", " Units"));
        channels.add(num("dvk_stz", "Stz (шунт 2 до полинома)", " Units"));
        channels.add(num("dvk_stzkt", "Stzkt (шунт 1 после полинома)", " Units"));
        channels.add(num("dvk_c0", "Конц. заводская (C0)", " Units"));
        channels.add(num("dvk_c1", "Конц. пользовательская (C1)", " C0"));
        channels.add(num("dvk_status", "Статус", " C1"));
        channels.add(num("dvk_serial", "Серийный номер", " SN"));
        for (int i = 1; i <= 14; i++) {
            channels.add(num("dvk_fulu_" + i, "Напряжение канала " + i, " Units"));
        }
        channels.add(num("dvk_fulu_serial", "Серийный номер", " SN"));
        for (int i = 1; i <= 17; i++) {
            channels.add(num("dvk_fuls_" + i, "Отношение сигналов " + i, " Units"));
        }
        channels.add(num("dvk_fuls_serial", "Серийный номер", " SN"));
        channels.add(num("value", "Значение", ""));

        return new LegacyDeviceCatalog("Sens_DVK_4RD",
                new Dvk4rdCommandRegistry(), 450, channels,
                Map.of(
                        "F", List.of("dvk_term", "dvk_st", "dvk_us", "dvk_uref",
                                "dvk_stz0", "dvk_stz", "dvk_stzkt", "dvk_c0", "dvk_c1",
                                "dvk_status", "dvk_serial"),
                        "FULU", List.of("dvk_fulu_1", "dvk_fulu_2", "dvk_fulu_3",
                                "dvk_fulu_4", "dvk_fulu_5", "dvk_fulu_6", "dvk_fulu_7",
                                "dvk_fulu_8", "dvk_fulu_9", "dvk_fulu_10", "dvk_fulu_11",
                                "dvk_fulu_12", "dvk_fulu_13", "dvk_fulu_14", "dvk_fulu_serial"),
                        "FULS", List.of("dvk_fuls_1", "dvk_fuls_2", "dvk_fuls_3",
                                "dvk_fuls_4", "dvk_fuls_5", "dvk_fuls_6", "dvk_fuls_7",
                                "dvk_fuls_8", "dvk_fuls_9", "dvk_fuls_10", "dvk_fuls_11",
                                "dvk_fuls_12", "dvk_fuls_13", "dvk_fuls_14", "dvk_fuls_15",
                                "dvk_fuls_16", "dvk_fuls_17", "dvk_fuls_serial")
                ),
                true);
    }

    private static DeviceCatalog mipex2() {
        return mipexCatalog("Sens_Mipex2");
    }

    /**
     * MIPEX-4 говорит тем же проводным ASCII-протоколом, что и MIPEX-2
     * (кадры идентичны байт в байт, проверено на живом сенсоре COM9
     * 2026-12-08: SN 00965865, MIPEX-4_11.9). Отличается только скорость
     * порта — 57600 8N1 (device shell Mipex4). Каталог и реестр общие.
     */
    private static DeviceCatalog mipex4() {
        return mipexCatalog("Sens_Mipex4");
    }

    private static DeviceCatalog mipexCatalog(String id) {
        List<ChannelSpec> channels = List.of(
                num("mx_term", "Температура", " °C"),
                num("mx_st", "St", " St"),
                num("mx_us", "Us", " Us"),
                num("mx_uref", "Uref", " Uref"),
                num("mx_stz0", "Stz0", " Stz0"),
                num("mx_stz", "Stz", " Stz"),
                num("mx_stzkt", "Stzkt", " Stzkt"),
                num("mx_c0", "Конц. заводская (C0)", " Конц. заводск. калибровка (C0)"),
                num("mx_c1", "Конц. пользовательская (C1)", " Конц. пользов. калибровка (C1)"),
                num("mx_status", "Статус", " Статус"),
                num("mx_serial", "Серийный номер", " SN"),
                num("mx_zero2", "Результат ZERO2", "Result"),
                num("mx_calb", "Результат CALB", "Result"),
                text("mx_srev", "Версия ПО", ""),
                num("mx_sral", "Серийный номер (SRAL)", "SN"),
                text("mx_id_article", "ID Артикул (4-я цифра = газ)", ""),
                num("mx_id_serial", "ID Серийный номер", "SN"),
                num("mx_id_rx", "ID RX-код (газ/диапазон)", "RX"),
                text("mx_id_version", "ID Версия ПО", ""),
                num("mx_ccs_conc", "CCS Концентрация", "Concentration"),
                num("mx_ccs_celsius", "CCS Температура, °C", "CelsiusDegree"),
                num("mx_ccs_status", "CCS Статус сенсора", "SensorStatus"),
                num("mx_cks_conc", "CKS Концентрация", "Conc"),
                num("mx_cks_kelvin", "CKS Температура, K", "KelvinDegree"),
                num("mx_cks_status", "CKS Статус сенсора", "SensorStatus"),
                num("value", "Значение", "")
        );
        return new LegacyDeviceCatalog(id,
                new Mipex2CommandRegistry(), 450, channels,
                Map.of("F", List.of("mx_term", "mx_st", "mx_us", "mx_uref", "mx_stz0",
                        "mx_stz", "mx_stzkt", "mx_c0", "mx_c1", "mx_status", "mx_serial"),
                "ZERO2", List.of("mx_zero2"),
                "setConc", List.of("mx_calb"),
                "SREV?", List.of("mx_srev"),
                "SRAL?", List.of("mx_sral"),
                "ID?", List.of("mx_id_article", "mx_id_serial", "mx_id_rx", "mx_id_version"),
                "CCS", List.of("mx_ccs_conc", "mx_ccs_celsius", "mx_ccs_status"),
                "CKS", List.of("mx_cks_conc", "mx_cks_kelvin", "mx_cks_status")),
                true);
    }

    private static DeviceCatalog mguUsbAdc10() {
        List<ChannelSpec> channels = List.of(
                text("mgu_manufacturer", "Производитель", ""),
                text("mgu_product", "Изделие", ""),
                text("mgu_controller", "Контроллер", ""),
                num("mgu_hw_major", "HW major", ""),
                num("mgu_hw_minor", "HW minor", ""),
                num("mgu_hw_bugfix", "HW bugfix", ""),
                num("mgu_bl_major", "Bootloader major", ""),
                num("mgu_bl_minor", "Bootloader minor", ""),
                num("mgu_bl_bugfix", "Bootloader bugfix", ""),
                num("mgu_fw_major", "FW major", ""),
                num("mgu_fw_minor", "FW minor", ""),
                num("mgu_fw_bugfix", "FW bugfix", ""),
                num("mgu_serial", "Серийный номер", ""),
                num("mgu_gcon_1", "АЦП 1 (калибр.)", "mV"),
                num("mgu_gcon_2", "АЦП 2 (калибр.)", "mV"),
                num("mgu_gcon_3", "АЦП 3 (калибр.)", "mV"),
                num("mgu_gcon_4", "АЦП 4 (калибр.)", "mV"),
                num("mgu_gcon_5", "АЦП 5 (калибр.)", "mV"),
                num("mgu_gcon_6", "АЦП 6 (калибр.)", "mV"),
                num("mgu_gcon_7", "АЦП 7 (калибр.)", "mV"),
                num("mgu_gcon_8", "АЦП 8 (калибр.)", "mV"),
                num("mgu_gcon_9", "АЦП 9 (калибр.)", "mV"),
                num("mgu_gcon_10", "АЦП 10 (калибр.)", "mV"),
                num("mgu_gdta_1", "АЦП 1 (сырое)", "raw"),
                num("mgu_gdta_2", "АЦП 2 (сырое)", "raw"),
                num("mgu_gdta_3", "АЦП 3 (сырое)", "raw"),
                num("mgu_gdta_4", "АЦП 4 (сырое)", "raw"),
                num("mgu_gdta_5", "АЦП 5 (сырое)", "raw"),
                num("mgu_gdta_6", "АЦП 6 (сырое)", "raw"),
                num("mgu_gdta_7", "АЦП 7 (сырое)", "raw"),
                num("mgu_gdta_8", "АЦП 8 (сырое)", "raw"),
                num("mgu_gdta_9", "АЦП 9 (сырое)", "raw"),
                num("mgu_gdta_10", "АЦП 10 (сырое)", "raw"),
                num("value", "Значение", "")
        );
        return new LegacyDeviceCatalog("MSK_MGU_UsbAdc10",
                new MguUsbAdc10CommandRegistry(), 500, channels,
                Map.of(
                        "ginf", List.of("mgu_manufacturer", "mgu_product", "mgu_controller",
                                "mgu_hw_major", "mgu_hw_minor", "mgu_hw_bugfix",
                                "mgu_bl_major", "mgu_bl_minor", "mgu_bl_bugfix",
                                "mgu_fw_major", "mgu_fw_minor", "mgu_fw_bugfix", "mgu_serial"),
                        "gcon", List.of("mgu_gcon_1", "mgu_gcon_2", "mgu_gcon_3", "mgu_gcon_4",
                                "mgu_gcon_5", "mgu_gcon_6", "mgu_gcon_7", "mgu_gcon_8",
                                "mgu_gcon_9", "mgu_gcon_10"),
                        "gdta", List.of("mgu_gdta_1", "mgu_gdta_2", "mgu_gdta_3", "mgu_gdta_4",
                                "mgu_gdta_5", "mgu_gdta_6", "mgu_gdta_7", "mgu_gdta_8",
                                "mgu_gdta_9", "mgu_gdta_10")
                ),
                true);
    }

    private static DeviceCatalog igm10Ascii() {
        List<ChannelSpec> channels = List.of(
                num("igm10a_temp", "Температура (F)", " °C"),
                num("igm10a_field_1", "Поле 1", " Units"),
                num("igm10a_field_2", "Поле 2", " Units"),
                num("igm10a_supply_voltage", "Напряжение питания", " Units"),
                num("igm10a_shunt1_raw", "Ток шунта 1 до полинома", " Units"),
                num("igm10a_shunt2_raw", "Ток шунта 2 до полинома", " Units"),
                num("igm10a_shunt2_poly", "Ток шунта 2 после полинома", " Units"),
                num("igm10a_current_selected", "Выбранный ток", " Units"),
                num("igm10a_c0", "Концентрация C0", " C0"),
                num("igm10a_c1", "Концентрация C1", " C1"),
                num("igm10a_serial", "Серийный номер", " SN"),
                text("igm10a_gas", "Текущий измеряемый газ", ""),
                num("igm10a_term", "Температура (TERM?)", "°С"),
                num("value", "Значение", "")
        );
        return new LegacyDeviceCatalog("IGM10ASCII",
                new Igm10AsciiCommandRegistry(), 750, channels,
                Map.of(
                        "F", List.of("igm10a_temp", "igm10a_field_1", "igm10a_field_2",
                                "igm10a_supply_voltage", "igm10a_shunt1_raw",
                                "igm10a_shunt2_raw", "igm10a_shunt2_poly",
                                "igm10a_current_selected", "igm10a_c0", "igm10a_c1",
                                "igm10a_serial"),
                        "ALMH?", List.of("igm10a_gas"),
                        "TERM?", List.of("igm10a_term")
                ),
                true);
    }

    private static DeviceCatalog igm10Modbus() {
        List<ChannelSpec> channels = List.of(
                num("igm10_conc", "Концентрация", "Unit "),
                num("igm10_status", "Статус", "OK"),
                text("igm10_version", "Версия ПО", ""),
                text("igm10_serial", "Серийный номер", ""),
                num("igm10_gas_range", "Диапазон газа", "Range"),
                num("igm10_gas_decimals", "Десятичные знаки", "Decimals"),
                text("igm10_gas", "Тип газа", ""),
                num("igm10_set_zero_ack", "Калибровка нуля", "Success"),
                num("igm10_set_conc_ack", "Калибровка концентрации", "Success"),
                num("igm10_reset_factory_ack", "Сброс к заводским настройкам", "Success"),
                num("value", "Значение", "")
        );
        return new LegacyDeviceCatalog("IGM10MODBUS",
                new Igm10ModbusCommandRegistry(), 3000, channels,
                Map.of(
                        "001", List.of("igm10_conc", "igm10_status"),
                        "002", List.of("igm10_version"),
                        "003", List.of("igm10_serial"),
                        "004", List.of("igm10_gas_range", "igm10_gas_decimals", "igm10_gas"),
                        "005", List.of("igm10_set_zero_ack"),
                        "888", List.of("igm10_set_conc_ack"),
                        "006", List.of("igm10_reset_factory_ack")
                ),
                true);
    }

    private static DeviceCatalog igm11Modbus() {
        List<ChannelSpec> channels = List.of(
                num("igm11_conc", "Концентрация", "Concentration"),
                num("igm11_status", "Статус", "OK"),
                text("igm11_version", "Версия ПО", ""),
                text("igm11_serial", "Серийный номер", ""),
                num("igm11_gas_range", "Диапазон газа", "Range"),
                num("igm11_gas_decimals", "Десятичные знаки", "Decimals"),
                text("igm11_gas", "Тип газа", ""),
                num("igm11_set_zero_ack", "Калибровка нуля", "Success"),
                num("igm11_set_conc_ack", "Калибровка концентрации", "Success"),
                num("igm11_reset_factory_ack", "Сброс к заводским настройкам", "Success"),
                num("value", "Значение", "")
        );
        return new LegacyDeviceCatalog("IGM11MODBUS",
                new Igm11ModbusCommandRegistry(), 3000, channels,
                Map.of(
                        "getConc", List.of("igm11_conc", "igm11_status"),
                        "getVersion", List.of("igm11_version"),
                        "getSerial", List.of("igm11_serial"),
                        "getGasProperty", List.of("igm11_gas_range", "igm11_gas_decimals",
                                "igm11_gas"),
                        "setZero", List.of("igm11_set_zero_ack"),
                        "setConc", List.of("igm11_set_conc_ack"),
                        "resetFactory", List.of("igm11_reset_factory_ack")
                ),
                true);
    }

    private static DeviceCatalog igm12Modbus() {
        List<ChannelSpec> channels = List.of(
                num("igm12_conc", "Концентрация", "Unit "),
                num("igm12_status", "Статус", "OK"),
                text("igm12_version", "Версия ПО", ""),
                text("igm12_serial", "Серийный номер", ""),
                num("igm12_gas_range", "Диапазон газа", "Range"),
                num("igm12_gas_decimals", "Десятичные знаки", "Decimals"),
                text("igm12_gas", "Тип газа", ""),
                num("igm12_set_zero_ack", "Калибровка нуля", "Success"),
                num("igm12_set_conc_ack", "Калибровка концентрации", "Success"),
                num("igm12_reset_factory_ack", "Сброс к заводским настройкам", "Success"),
                num("value", "Значение", "")
        );
        return new LegacyDeviceCatalog("IGM12MODBUS",
                new Igm12ModbusCommandRegistry(), 3000, channels,
                Map.of(
                        "001", List.of("igm12_conc", "igm12_status"),
                        "002", List.of("igm12_version"),
                        "003", List.of("igm12_serial"),
                        "004", List.of("igm12_gas_range", "igm12_gas_decimals", "igm12_gas"),
                        "005", List.of("igm12_set_zero_ack"),
                        "888", List.of("igm12_set_conc_ack"),
                        "006", List.of("igm12_reset_factory_ack")
                ),
                true);
    }

    private static DeviceCatalog tt5166() {
        List<ChannelSpec> channels = List.of(
                num("tt5166_temp_pv", "Температура PV", "Температура PV (°C)"),
                num("tt5166_temp_sv", "Температура SV", "Температура SV (°C)"),
                num("tt5166_temp_out", "Выход температуры", "Выход температуры (%)"),
                num("tt5166_hum_pv", "Влажность PV", "Влажность PV (% RH)"),
                num("tt5166_hum_sv", "Влажность SV", "Влажность SV (% RH)"),
                num("tt5166_hum_out", "Выход влажности", "Выход влажности (%)"),
                text("tt5166_fault", "Код/текст ошибки", ""),
                num("tt5166_start_ack", "Запуск", "Успех"),
                num("tt5166_stop_ack", "Останов", "Успех"),
                num("tt5166_const_temp_ack", "Уставка температуры", "Успех"),
                num("tt5166_const_hum_ack", "Уставка влажности", "Успех"),
                text("tt5166_run_state", "Состояние работы", ""),
                text("tt5166_mode_state", "Режим работы", ""),
                num("tt5166_program_hours", "Время программы, часы",
                        "Время выполнения программы (часы)"),
                num("tt5166_program_minutes", "Время программы, минуты",
                        "Время выполнения программы (минуты)"),
                num("tt5166_channel_2_temp", "Канал 2 температура",
                        "Канал 2 температура (°C)"),
                num("tt5166_channel_3_temp", "Канал 3 температура",
                        "Канал 3 температура (°C)"),
                num("tt5166_channel_4_temp", "Канал 4 температура",
                        "Канал 4 температура (°C)"),
                num("tt5166_temp_gradient_ack", "Градиент температуры", "Успех"),
                num("tt5166_hum_gradient_ack", "Градиент влажности", "Успех"),
                num("value", "Значение", "")
        );
        return new LegacyDeviceCatalog("TT5166",
                new TT5166CommandRegistry(), 3000, channels,
                Map.ofEntries(
                        Map.entry("getData", List.of("tt5166_temp_pv", "tt5166_temp_sv",
                                "tt5166_temp_out", "tt5166_hum_pv", "tt5166_hum_sv",
                                "tt5166_hum_out")),
                        Map.entry("getFault", List.of("tt5166_fault")),
                        Map.entry("start", List.of("tt5166_start_ack")),
                        Map.entry("stop", List.of("tt5166_stop_ack")),
                        Map.entry("setConstTemp", List.of("tt5166_const_temp_ack")),
                        Map.entry("setConstHum", List.of("tt5166_const_hum_ack")),
                        Map.entry("getState", List.of("tt5166_run_state", "tt5166_mode_state")),
                        Map.entry("getProgramTime", List.of("tt5166_program_hours",
                                "tt5166_program_minutes")),
                        Map.entry("getAdditionalChannels", List.of("tt5166_channel_2_temp",
                                "tt5166_channel_3_temp", "tt5166_channel_4_temp")),
                        Map.entry("setTempGradient", List.of("tt5166_temp_gradient_ack")),
                        Map.entry("setHumGradient", List.of("tt5166_hum_gradient_ack"))
                ),
                true);
    }

    private static DeviceCatalog dps150() {
        List<ChannelSpec> channels = List.of(
                num("dps_vin", "Входное напряжение", "value"),
                num("dps_limit_vout", "Предел напряжения", "value"),
                num("dps_limit_iout", "Предел тока", "value"),
                num("dps_temp", "Температура", "value"),
                num("dps_output", "Статус выхода", "status"),
                num("dps_brightness", "Яркость", "status"),
                num("dps_set_vout", "Уставка напряжения", "value"),
                num("dps_set_iout", "Уставка тока", "value"),
                num("dps_set_output", "Уставка статуса выхода", "status"),
                num("dps_set_brightness", "Уставка яркости", "status"),
                num("dps_power_v", "Выход (напряжение)", "power1"),
                num("dps_power_a", "Выход (ток)", "power2"),
                num("dps_power_w", "Выход (мощность)", "power3"),
                num("dps_bg_out_v", "Выходное напряжение", "Out (V)"),
                num("dps_bg_out_a", "Выходной ток", "Out (A)"),
                num("dps_bg_out_w", "Выходная мощность", "Out (W)"),
                num("dps_bg_in_v", "Входное напряжение", "Input (V)"),
                num("dps_bg_vlimit", "Предел напряжения", "Out Limit (V)"),
                num("dps_bg_ilimit", "Предел тока", "Out Limit (A)"),
                num("dps_bg_temp", "Температура", "C deg"),
                text("dps_model", "Модель", ""),
                text("dps_sw_version", "Версия ПО", ""),
                text("dps_hw_version", "Версия аппаратной части", ""),
                text("dps_dump", "Дамп настроек", ""),
                text("dps_wake", "Пробуждение", ""),
                num("value", "Значение", "")
        );
        return new LegacyDeviceCatalog("DPS150",
                new FnirsiDps150CommandRegistry(), 3000, channels,
                Map.ofEntries(
                        Map.entry("getVin", List.of("dps_vin")),
                        Map.entry("getLimitVout", List.of("dps_limit_vout")),
                        Map.entry("getLimitCurrent", List.of("dps_limit_iout")),
                        Map.entry("getTemp", List.of("dps_temp")),
                        Map.entry("getOutput", List.of("dps_output")),
                        Map.entry("getBrightness", List.of("dps_brightness")),
                        Map.entry("setVout", List.of("dps_set_vout")),
                        Map.entry("setIout", List.of("dps_set_iout")),
                        Map.entry("setOutput", List.of("dps_set_output")),
                        Map.entry("setBrightness", List.of("dps_set_brightness")),
                        Map.entry("getPower", List.of("dps_power_v", "dps_power_a",
                                "dps_power_w")),
                        Map.entry("backgroundPolling", List.of("dps_bg_out_v",
                                "dps_bg_out_a", "dps_bg_out_w", "dps_bg_in_v",
                                "dps_bg_vlimit", "dps_bg_ilimit", "dps_bg_temp")),
                        Map.entry("getModel", List.of("dps_model")),
                        Map.entry("getSwVersion", List.of("dps_sw_version")),
                        Map.entry("getHwVersion", List.of("dps_hw_version")),
                        Map.entry("getDump", List.of("dps_dump")),
                        Map.entry("wakeUp", List.of("dps_wake"))
                ),
                true);
    }

    private static DeviceCatalog erstevakMtp4d() {
        List<ChannelSpec> channels = List.of(
                num("er_pressure", "Давление", " mbar"),
                num("er_setpoint_1", "Уставка 1 (давление)", " mbar"),
                num("er_setpoint_2", "Уставка 2 (давление)", " mbar"),
                num("er_calibration_1", "Калибровочный коэффициент 1", ""),
                num("er_calibration_2", "Калибровочный коэффициент 2", ""),
                num("er_penning_state", "Состояние Penning-датчика", ""),
                num("er_penning_sync", "Синхронизация Penning-датчика", ""),
                text("er_model", "Модель/тип датчика", ""),
                num("value", "Значение", "")
        );
        return new LegacyDeviceCatalog("ERSTEVAK_MTP4D",
                new ErstevakMtp4dCommandRegistry(), 300, channels,
                Map.of(
                        "M^", List.of("er_pressure"),
                        "S1^", List.of("er_setpoint_1"),
                        "S2^", List.of("er_setpoint_2"),
                        "C1^", List.of("er_calibration_1"),
                        "C2^", List.of("er_calibration_2"),
                        "I^", List.of("er_penning_state"),
                        "W^", List.of("er_penning_sync"),
                        "T^", List.of("er_model")
                ),
                true);
    }

    private static DeviceCatalog ectTc290() {
        List<ChannelSpec> channels = new ArrayList<>();
        channels.add(num("ect_crdg_direct", "Температура CRDG? (один датчик)", " °C"));
        channels.add(num("ect_krdg_direct", "Температура KRDG? (один датчик)", " °K"));
        channels.add(num("ect_srdg_direct", "Показание SRDG? (один датчик)", " Units"));
        for (int i = 1; i <= 10; i++) {
            channels.add(num("ect_crdg_" + i, "Температура CRDG? датчик " + i, " °C"));
        }
        for (int i = 1; i <= 10; i++) {
            channels.add(num("ect_krdg_" + i, "Температура KRDG? датчик " + i, " °K"));
        }
        for (int i = 1; i <= 10; i++) {
            channels.add(num("ect_srdg_" + i, "Показание SRDG? датчик " + i, " Units"));
        }
        channels.add(num("value", "Значение", ""));

        return new LegacyDeviceCatalog("ECT_TC290",
                new EctTc290CommandRegistry(), 150, channels,
                Map.of(
                        "CRDG? ", List.of("ect_crdg_direct"),
                        "KRDG? ", List.of("ect_krdg_direct"),
                        "SRDG? ", List.of("ect_srdg_direct"),
                        "CRDG?", broadcastIds("ect_crdg_"),
                        "KRDG?", broadcastIds("ect_krdg_"),
                        "SRDG?", broadcastIds("ect_srdg_")
                ),
                true);
    }

    private static List<String> broadcastIds(String prefix) {
        List<String> ids = new ArrayList<>();
        for (int i = 1; i <= 10; i++) {
            ids.add(prefix + i);
        }
        return List.copyOf(ids);
    }

    private static DeviceCatalog beLead() {
        List<ChannelSpec> channels = List.of(
                num("bl_version", "Версия прошивки", "Версия прошивки"),
                text("bl_status", "Статус", ""),
                num("bl_conc", "Концентрация", "Концентрация (ppm)"),
                num("bl_temp", "Температура", "Температура"),
                num("bl_detector_signal", "Сигнал детектора", "Detector Signal"),
                num("bl_reference_signal", "Опорный сигнал", "Reference Signal"),
                num("bl_absorbance", "Поглощение", "Absorbance"),
                num("bl_simple_conc", "Концентрация (упрощ.)", "Концентрация (ppm)"),
                num("bl_simple_temp", "Температура (упрощ.)", "Температура (°C)"),
                num("bl_simple_humidity", "Влажность (упрощ.)", "Влажность (% RH)"),
                num("bl_simple_absorbance", "Поглощение (упрощ.)", "Поглощение"),
                text("bl_ack", "Результат команды", ""),
                num("bl_live_status", "Живой статус", "Статус"),
                num("bl_live_conc", "Концентрация (живая)", "Концентрация (ppm)"),
                num("bl_live_temp", "Температура (живая)", "Температура (°C)"),
                num("bl_live_humidity", "Влажность (живая)", "Влажность (% RH)"),
                num("bl_live_absorbance", "Поглощение (живое)", "Поглощение"),
                num("bl_live_main", "Main канал (живой)", "Main канал"),
                num("bl_live_ref", "Ref канал (живой)", "Ref канал"),
                num("bl_live_main_min", "Main минимум (живой)", "Main минимум"),
                num("bl_live_main_max", "Main максимум (живой)", "Main максимум"),
                num("bl_live_ref_min", "Ref минимум (живой)", "Ref минимум"),
                num("bl_live_ref_max", "Ref максимум (живой)", "Ref максимум"),
                num("value", "Значение", "")
        );
        return new LegacyDeviceCatalog("Sens_Belead",
                new BeLeadCommandRegistry(), 500, channels,
                Map.of(
                        "getAllData", List.of("bl_version", "bl_status", "bl_conc", "bl_temp",
                                "bl_detector_signal", "bl_reference_signal", "bl_absorbance"),
                        "getSimpleData", List.of("bl_simple_conc", "bl_simple_temp",
                                "bl_simple_humidity", "bl_simple_absorbance"),
                        "setZero", List.of("bl_ack"),
                        "setConc", List.of("bl_ack"),
                        "readLive", List.of("bl_live_status", "bl_live_conc", "bl_live_temp",
                                "bl_live_humidity", "bl_live_absorbance", "bl_live_main",
                                "bl_live_ref", "bl_live_main_min", "bl_live_main_max",
                                "bl_live_ref_min", "bl_live_ref_max")
                ),
                true);
    }

    private static DeviceCatalog dynament() {
        List<ChannelSpec> channels = List.of(
                num("dyn_version", "Версия прошивки", "Версия прошивки"),
                text("dyn_status", "Статус", ""),
                num("dyn_conc", "Концентрация", "Концентрация (ppm)"),
                num("dyn_temp", "Температура", "Температура"),
                num("dyn_detector_signal", "Сигнал детектора", "Detector Signal"),
                num("dyn_reference_signal", "Опорный сигнал", "Reference Signal"),
                num("dyn_absorbance", "Поглощение", "Absorbance"),
                num("dyn_short_version", "Версия (короткий кадр)", "Version"),
                num("dyn_short_status", "Флаги статуса", "Status Flags"),
                num("dyn_short_gas", "Показание газа", "Gas Reading"),
                text("dyn_ack", "Результат команды", ""),
                num("value", "Значение", "")
        );
        return new LegacyDeviceCatalog("Sens_Dynament",
                new DynamentCommandRegistry(), 500, channels,
                Map.of(
                        "getConc", List.of("dyn_version", "dyn_status", "dyn_conc",
                                "dyn_temp", "dyn_detector_signal", "dyn_reference_signal",
                                "dyn_absorbance"),
                        "getVersion", List.of("dyn_short_version", "dyn_short_status",
                                "dyn_short_gas"),
                        "setZero", List.of("dyn_ack"),
                        "setConc", List.of("dyn_ack")
                ),
                true);
    }

    private static DeviceCatalog cubic() {
        List<ChannelSpec> channels = List.of(
                num("cub_conc", "Концентрация", "Concentration"),
                text("cub_status", "Статус", ""),
                text("cub_version", "Версия", ""),
                text("cub_serial", "Серийный номер", ""),
                num("cub_range", "Диапазон", "Range"),
                num("cub_decimals", "Разрядность", "Decimals"),
                text("cub_unit", "Единица измерения", ""),
                text("cub_ack", "Результат команды", ""),
                num("value", "Значение", "")
        );
        return new LegacyDeviceCatalog("Sens_Cubic",
                new CubicCommandRegistry(), 500, channels,
                Map.of(
                        "getConc", List.of("cub_conc", "cub_status"),
                        "getVersion", List.of("cub_version"),
                        "getSerial", List.of("cub_serial"),
                        "getGasProperty", List.of("cub_range", "cub_decimals", "cub_unit"),
                        "setZero", List.of("cub_ack"),
                        "setConc", List.of("cub_ack"),
                        "resetFactory", List.of("cub_ack")
                ),
                true);
    }

    private static DeviceCatalog simpleHex() {
        List<ChannelSpec> channels = List.of(
                text("sh_hex", "Принятые данные (hex)", ""),
                num("value", "Значение", "")
        );
        return new LegacyDeviceCatalog("SIMPLE_HEX",
                new SimpleHexCommandRegistry(), 500, channels,
                Map.of("sendHex", List.of("sh_hex")),
                true);
    }

    private static DeviceCatalog demoProtocol() {
        List<ChannelSpec> channels = List.of(num("value", "Значение", ""));
        return new LegacyDeviceCatalog("DEMO_PROTOCOL",
                new DemoProtocolCommandRegistry(), 500, channels,
                Map.of("AM_I_DEMO", List.of("value")),
                true);
    }

    private static DeviceCatalog gpsTest() {
        List<ChannelSpec> channels = new ArrayList<>();
        channels.add(num("gps_rssi", "RSSI", "RSSI"));
        channels.add(num("gps_snr", "SNR", "SNR"));
        channels.add(num("gps_lon", "Долгота", "LON"));
        channels.add(num("gps_lat", "Широта", "LAT"));
        channels.add(num("gps_sats", "Активные спутники", "act Sat"));
        channels.add(num("gps_msg_num", "Номер сообщения", "msg num"));
        channels.add(num("gps_msg_total", "Всего сообщений", "tot msg"));
        channels.add(num("gps_serial", "Серийный номер", "s.n."));
        channels.add(num("gps_battery", "Напряжение батареи", "bat, V"));
        channels.add(text("gps_source", "Источник", ""));
        for (int i = 11; i <= 15; i++) {
            channels.add(num("gps_reserved_" + i, "Резерв " + i, ""));
        }
        channels.add(num("value", "Значение", ""));

        List<String> ids = new ArrayList<>();
        ids.addAll(List.of("gps_rssi", "gps_snr", "gps_lon", "gps_lat", "gps_sats",
                "gps_msg_num", "gps_msg_total", "gps_serial", "gps_battery", "gps_source"));
        for (int i = 11; i <= 15; i++) {
            ids.add("gps_reserved_" + i);
        }
        List<String> gpsIds = List.copyOf(ids);

        return new LegacyDeviceCatalog("GPS_Test",
                new GpsTestCommandRegistry(), 5000, channels,
                Map.of(
                        "EVT:RXP2P", gpsIds,
                        "CEIVE TIME", gpsIds,
                        "BYTE:", gpsIds
                ),
                true);
    }

    private static DeviceCatalog espKantserBleEmu() {
        List<ChannelSpec> channels = List.of(
                text("esp_reply", "Ответ", ""),
                num("esp_connected", "Connected", " Connected"),
                num("esp_advertising", "Advertising", " Advertising"),
                num("esp_scanning", "Scanning", " Scanning"),
                text("esp_mac", "MAC", ""),
                num("value", "Значение", "")
        );
        EspKantserBleEmuCommandRegistry registry = new EspKantserBleEmuCommandRegistry();
        Map<String, List<String>> mapping = new LinkedHashMap<>();
        for (SingleCommand command : registry.getCommandList().getCommandPool().values()) {
            mapping.putIfAbsent(command.getMapKey(), List.of("esp_reply"));
        }
        mapping.put("BLST?", List.of("esp_connected", "esp_advertising", "esp_scanning"));
        mapping.put("CMMD", List.of("esp_mac"));
        mapping.put("GMAC", List.of("esp_mac"));
        return new LegacyDeviceCatalog("ESP_KANTSER_BLE_EMU",
                registry, 1000, channels, mapping, true);
    }

    private static DeviceCatalog spbStuMcps() {
        List<ChannelSpec> channels = List.of(
                text("mcps_mode", "Режим работы", ""),
                num("mcps_input", "Вход", ""),
                num("mcps_output", "Выход", ""),
                text("mcps_all_inputs", "Все входы", ""),
                text("mcps_all_outputs", "Все выходы", ""),
                num("mcps_write_ok", "Запись выхода", "OK"),
                num("value", "Значение", "")
        );
        return new LegacyDeviceCatalog("SPB_STU_MCPS",
                new SPbSTuMcpsCommandRegistry(), 500, channels,
                Map.of(
                        "getMode", List.of("mcps_mode"),
                        "getInput", List.of("mcps_input"),
                        "getOutput", List.of("mcps_output"),
                        "getAllInputs", List.of("mcps_all_inputs"),
                        "getAllOutputs", List.of("mcps_all_outputs"),
                        "setOutput", List.of("mcps_write_ok")
                ),
                true);
    }

    private static DeviceCatalog boto800() {
        List<ChannelSpec> channels = List.of(
                num("boto_temp_pv", "Текущая температура", "°C"),
                num("boto_temp_sp", "Уставка температуры", "°C"),
                num("boto_camera_power", "Состояние камеры (1=ВКЛ, 0=ВЫКЛ)", "ВКЛ"),
                num("value", "Значение", "")
        );
        return new LegacyDeviceCatalog("BOTO800_DEVICE",
                new Boto800CommandRegistry(), 500, channels,
                Map.of(
                        "readTemp", List.of("boto_temp_pv"),
                        "writeSetTemp", List.of("boto_temp_sp"),
                        "writeMod", List.of("boto_camera_power")
                ),
                true);
    }

    private static DeviceCatalog qdl80a() {
        List<ChannelSpec> channels = List.of(
                num("qdl_measurement", "Измеренное значение (PV)",
                        "Измеренное значение (целое)"),
                num("qdl_measurement_float", "Измеренное значение (float, IEEE754)",
                        "Измеренное значение (float)"),
                num("qdl_address", "Сетевой адрес", "Адрес устройства"),
                num("qdl_baud_code", "Код скорости (0..5)", "Код скорости"),
                num("qdl_unit_code", "Код единиц измерения", "Код единиц"),
                num("qdl_decimals", "Количество десятичных знаков", "Десятичных знаков"),
                num("qdl_write_result", "Результат записи", "Запись выполнена успешно"),
                num("value", "Значение", "")
        );
        return new LegacyDeviceCatalog("QDL80A",
                new Qdl80aCommandRegistry(), 3000, channels,
                Map.ofEntries(
                        Map.entry("readMeasurement", List.of("qdl_measurement")),
                        Map.entry("readFloatMeasurement", List.of("qdl_measurement_float")),
                        Map.entry("readAddress", List.of("qdl_address")),
                        Map.entry("readBaudRate", List.of("qdl_baud_code")),
                        Map.entry("readUnit", List.of("qdl_unit_code")),
                        Map.entry("readDecimalPoints", List.of("qdl_decimals")),
                        Map.entry("writeAddress", List.of("qdl_write_result")),
                        Map.entry("writeBaudRate", List.of("qdl_write_result")),
                        Map.entry("writeUnit", List.of("qdl_write_result")),
                        Map.entry("writeZeroOffset", List.of("qdl_write_result")),
                        Map.entry("saveParameters", List.of("qdl_write_result")),
                        Map.entry("restoreFactory", List.of("qdl_write_result"))
                ),
                true);
    }

    private static DeviceCatalog edwards() {
        List<ChannelSpec> channels = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            channels.add(num("eds_status_" + i, "Системный статус, поле " + (i + 1), "part" + i));
        }
        channels.add(text("eds_info_type", "Информация: тип", ""));
        channels.add(text("eds_info_sw", "Информация: версия ПО", ""));
        channels.add(text("eds_info_serial", "Информация: серийный номер", ""));
        channels.add(text("eds_info_pic", "Информация: версия PIC", ""));

        channels.add(num("eds_turbo_state", "Турбонасос: состояние", "state"));
        channels.add(num("eds_turbo_alert", "Турбонасос: алерт", "alert"));
        channels.add(num("eds_turbo_priority", "Турбонасос: приоритет", "priority"));
        channels.add(num("eds_turbo_speed", "Скорость турбонасоса", " value"));
        channels.add(num("eds_turbo_power", "Мощность турбонасоса", " value"));
        channels.add(num("eds_turbo_normal", "На нормальной скорости", " value"));
        channels.add(num("eds_turbo_standby", "Статус standby", " value"));
        channels.add(num("eds_turbo_hours", "Наработка турбонасоса", " value"));
        channels.add(num("eds_turbo_master", "Турбо slave: master", "master"));
        channels.add(num("eds_turbo_units", "Турбо slave: units", "units"));
        channels.add(num("eds_turbo_on_sp", "Турбо slave: on_sp", "on_sp"));
        channels.add(num("eds_turbo_off_sp", "Турбо slave: off_sp", "off_sp"));
        channels.add(num("eds_turbo_enable", "Турбо slave: enable", "enable"));

        channels.add(num("eds_backing_state", "Backing pump: состояние", "state"));
        channels.add(num("eds_backing_alert", "Backing pump: алерт", "alert"));
        channels.add(num("eds_backing_priority", "Backing pump: приоритет", "priority"));

        channels.addAll(gaugeChannels("913", "Датчик 1 (913)"));
        channels.addAll(gaugeChannels("914", "Датчик 2 (914)"));
        channels.addAll(gaugeChannels("915", "Датчик 3 (915)"));
        channels.addAll(gaugeChannels("934", "Датчик 22 (934)"));
        channels.addAll(gaugeChannels("935", "Датчик 23 (935)"));
        channels.addAll(gaugeChannels("936", "Датчик 24 (936)"));

        channels.addAll(relayChannels("916", "Реле 1 (916)"));
        channels.addAll(relayChannels("917", "Реле 2 (917)"));
        channels.addAll(relayChannels("918", "Реле 3 (918)"));

        channels.add(num("eds_ps_temp", "Температура блока питания", " value"));
        channels.add(num("eds_internal_temp", "Внутренняя температура TIC", " value"));
        channels.add(num("eds_analogue_out", "Аналоговый выход", " value"));
        channels.add(num("eds_vent_valve_state", "Vent valve: состояние", "state"));
        channels.add(num("eds_vent_valve_alert", "Vent valve: алерт", "alert"));
        channels.add(num("eds_vent_valve_priority", "Vent valve: приоритет", "priority"));
        channels.add(num("eds_heater_time", "Heater band: время", "time"));
        channels.add(num("eds_heater_state", "Heater band: состояние", "state"));
        channels.add(num("eds_air_cooler_state", "Air cooler: состояние", "state"));
        channels.add(num("eds_air_cooler_alert", "Air cooler: алерт", "alert"));
        channels.add(num("eds_air_cooler_priority", "Air cooler: приоритет", "priority"));
        channels.add(num("eds_command_ack", "Результат команды", "OK"));
        channels.add(num("value", "Значение", ""));

        return new LegacyDeviceCatalog("EDWARDS_D397_00_000",
                new EdwardsD397CommandRegistry(), 300, channels,
                Map.ofEntries(
                        Map.entry("?V00902", List.of("eds_status_0", "eds_status_1",
                                "eds_status_2", "eds_status_3", "eds_status_4", "eds_status_5",
                                "eds_status_6", "eds_status_7", "eds_status_8", "eds_status_9")),
                        Map.entry("?S00902", List.of("eds_info_type", "eds_info_sw",
                                "eds_info_serial", "eds_info_pic")),
                        Map.entry("?V00904", List.of("eds_turbo_state", "eds_turbo_alert",
                                "eds_turbo_priority")),
                        Map.entry("IC904 1", List.of("eds_command_ack")),
                        Map.entry("IC904 0", List.of("eds_command_ack")),
                        Map.entry("?S00904 4", List.of("eds_turbo_master", "eds_turbo_units",
                                "eds_turbo_on_sp", "eds_turbo_off_sp", "eds_turbo_enable")),
                        Map.entry("?S00904 21", List.of()),
                        Map.entry("?V00905", List.of("eds_turbo_speed")),
                        Map.entry("?V00906", List.of("eds_turbo_power")),
                        Map.entry("?V00907", List.of("eds_turbo_normal")),
                        Map.entry("?V00908", List.of("eds_turbo_standby")),
                        Map.entry("IC908 1", List.of("eds_command_ack")),
                        Map.entry("IC908 0", List.of("eds_command_ack")),
                        Map.entry("?V00909", List.of("eds_turbo_hours")),
                        Map.entry("?V00910", List.of("eds_backing_state", "eds_backing_alert",
                                "eds_backing_priority")),
                        Map.entry("IC910 1", List.of("eds_command_ack")),
                        Map.entry("IC910 0", List.of("eds_command_ack")),
                        Map.entry("?S00910 70", List.of()),
                        Map.entry("?V00913", gaugeIds("913")),
                        Map.entry("?V00914", gaugeIds("914")),
                        Map.entry("?V00915", gaugeIds("915")),
                        Map.entry("?V00934", gaugeIds("934")),
                        Map.entry("?V00935", gaugeIds("935")),
                        Map.entry("?V00936", gaugeIds("936")),
                        Map.entry("?V00940", List.of()),
                        Map.entry("IC913 1", List.of("eds_command_ack")),
                        Map.entry("IC913 0", List.of("eds_command_ack")),
                        Map.entry("IC913 3", List.of("eds_command_ack")),
                        Map.entry("IC913 4", List.of("eds_command_ack")),
                        Map.entry("IC913 5", List.of("eds_command_ack")),
                        Map.entry("IC913 2", List.of("eds_command_ack")),
                        Map.entry("?V00916", relayIds("916")),
                        Map.entry("?V00917", relayIds("917")),
                        Map.entry("?V00918", relayIds("918")),
                        Map.entry("IC916 1", List.of("eds_command_ack")),
                        Map.entry("IC916 0", List.of("eds_command_ack")),
                        Map.entry("?V00919", List.of("eds_ps_temp")),
                        Map.entry("?V00920", List.of("eds_internal_temp")),
                        Map.entry("?V00921", List.of("eds_analogue_out")),
                        Map.entry("?V00922", List.of("eds_vent_valve_state",
                                "eds_vent_valve_alert", "eds_vent_valve_priority")),
                        Map.entry("?V00923", List.of()),
                        Map.entry("?V00924", List.of("eds_air_cooler_state",
                                "eds_air_cooler_alert", "eds_air_cooler_priority"))
                ),
                true);
    }

    private static List<ChannelSpec> gaugeChannels(String obj, String title) {
        return List.of(
                num("eds_gauge_" + obj + "_value", title + ": значение", "value"),
                num("eds_gauge_" + obj + "_units", title + ": единицы", "units"),
                num("eds_gauge_" + obj + "_state", title + ": состояние", "state"),
                num("eds_gauge_" + obj + "_alert", title + ": алерт", "alert"),
                num("eds_gauge_" + obj + "_priority", title + ": приоритет", "priority")
        );
    }

    private static List<String> gaugeIds(String obj) {
        return List.of("eds_gauge_" + obj + "_value", "eds_gauge_" + obj + "_units",
                "eds_gauge_" + obj + "_state", "eds_gauge_" + obj + "_alert",
                "eds_gauge_" + obj + "_priority");
    }

    private static List<ChannelSpec> relayChannels(String obj, String title) {
        return List.of(
                num("eds_relay_" + obj + "_state", title + ": состояние", "state"),
                num("eds_relay_" + obj + "_alert", title + ": алерт", "alert"),
                num("eds_relay_" + obj + "_priority", title + ": приоритет", "priority")
        );
    }

    private static List<String> relayIds(String obj) {
        return List.of("eds_relay_" + obj + "_state", "eds_relay_" + obj + "_alert",
                "eds_relay_" + obj + "_priority");
    }

    private static DeviceCatalog fvd1() {
        List<ChannelSpec> channels = List.of(
                text("mode", "Режим", ""),
                num("uh", "Амплитуда", "В"),
                num("ul", "Напряжение удержания", "В"),
                num("th", "Длительность импульса", "мкс"),
                num("tl", "Длительность удержания", "мкс"));
        return new LegacyDeviceCatalog("FVD1", new Fvd1CommandRegistry(), 400, channels,
                buildChannelMap(new String[][]{{"getMode", "mode"},{"getUh", "uh"},{"getUl", "ul"},{"getTh", "th"},{"getTl", "tl"},{"setUh", "ok"},{"setUl", "ok"},{"setTh", "ok"},{"setTl", "ok"},{"setTp", "ok"},{"singlePulse", "ok"},{"startSequence", "ok"},{"stop", "ok"},}),
                true);
    }

    /** Map.of ограничен 10 парами — для больших карт. */
    private static java.util.Map<String, List<String>> buildChannelMap(String[][] pairs) {
        java.util.Map<String, List<String>> map = new java.util.LinkedHashMap<>();
        for (String[] pair : pairs) {
            map.put(pair[0], List.of(pair[1]));
        }
        return map;
    }

    private static ChannelSpec num(String id, String title, String unit) {
        return new ChannelSpec(id, title, unit, true);
    }

    private static ChannelSpec text(String id, String title, String unit) {
        return new ChannelSpec(id, title, unit, false);
    }
}
