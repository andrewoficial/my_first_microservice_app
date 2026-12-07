package org.example.protocols;

import java.util.List;
import java.util.Map;
import java.util.Set;
import org.example.protocols.arduino.ArdCurrLoopMeterCommandRegistry;
import org.example.protocols.arduino.ArdFeeBrdMeterCommandRegistry;
import org.example.protocols.arduino.ArdMipexEmuCommandRegistry;
import org.example.protocols.bkm4.Bkm4CommandRegistry;
import org.example.protocols.dvk.Dvk4rdCommandRegistry;
import org.example.protocols.mgu.usbadcten.MguUsbAdc10CommandRegistry;
import org.example.protocols.mipex.Mipex2CommandRegistry;
import org.example.protocols.owon.OwonSpe3051CommandRegistry;
import org.example.plugins.api.ChannelSpec;
import org.example.plugins.api.DeviceCatalog;

/**
 * Каталоги встроенных протоколов нового контракта. GUI/правила/график читают
 * команды и каналы без импорта конкретного протокола. Рабочий опрос
 * ({@code ComDataCollector}) использует каталог только для сравнения/переключения
 * по флагу {@code -Delephant.protocol.contract=LEGACY|COMPARE|NEW}; по умолчанию
 * включён {@code NEW} (без каталога — автоматический откат на старый путь).
 */
public final class BuiltInCatalogFactory {

    private static final Map<String, DeviceCatalog> CATALOGS = Map.of(
            "ARD_CUR_LOOP_METER", arduinoCurrentLoop(),
            "ARD_FEE_BRD_METER", arduinoFeeBoard(),
            "ARD_MIPEX_EMU", arduinoMipex(),
            "OWON_SPE3051", owon(),
            "BKM4_DEVICE", bkm4(),
            "Sens_DVK_4RD", dvk4rd(),
            "Sens_Mipex2", mipex2(),
            "MSK_MGU_UsbAdc10", mguUsbAdc10()
    );

    private BuiltInCatalogFactory() {
    }

    /** {@code null}, если протокол ещё не получил каталог. */
    public static DeviceCatalog catalog(String protocolId) {
        if (protocolId == null) {
            return null;
        }
        return CATALOGS.get(protocolId);
    }

    public static boolean supports(String protocolId) {
        return protocolId != null && CATALOGS.containsKey(protocolId);
    }

    public static Set<String> supported() {
        return CATALOGS.keySet();
    }

    private static DeviceCatalog arduinoCurrentLoop() {
        List<ChannelSpec> channels = List.of(
                num("g_term", "Температура", "°C"),
                num("g_pres", "Давление", "mmHg"),
                num("g_hydm", "Влажность", "%"),
                num("g_thre_v", "Напряжение", "V"),
                num("g_cur_one", "Ток 1", ""),
                num("g_cur_two", "Ток 2", ""),
                num("g_c_one_poly", "Полином 1", ""),
                num("g_c_two_poly", "Полином 2", ""),
                num("g_curr_res", "Сопротивление", "mA"),
                num("g_stat", "Статус", ""),
                num("g_raw", "Сырое значение", ""),
                num("value", "Значение", "")
        );
        return new LegacyDeviceCatalog("ARD_CUR_LOOP_METER",
                new ArdCurrLoopMeterCommandRegistry(), 1200, channels,
                Map.of("G", List.of("g_term", "g_pres", "g_hydm", "g_thre_v",
                        "g_cur_one", "g_cur_two", "g_c_one_poly", "g_c_two_poly",
                        "g_curr_res", "g_stat", "g_raw")));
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
                num("m_term", "Температура", ""),
                num("m_st", "St", ""),
                num("m_us", "Us", ""),
                num("m_uref", "Uref", ""),
                num("m_stz0", "Stz0", ""),
                num("m_stz", "Stz", ""),
                num("m_stzkt", "Stzkt", ""),
                num("m_c0", "C0", ""),
                num("m_c1", "C1", ""),
                num("m_status", "Статус", "st"),
                num("m_serial", "Серийный номер", "SN"),
                num("value", "Значение", "")
        );
        return new LegacyDeviceCatalog("ARD_MIPEX_EMU",
                new ArdMipexEmuCommandRegistry(), 450, channels,
                Map.of("F", List.of("m_term", "m_st", "m_us", "m_uref", "m_stz0",
                        "m_stz", "m_stzkt", "m_c0", "m_c1", "m_status", "m_serial")));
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
        List<ChannelSpec> channels = List.of(
                num("dvk_term", "Температура", "°C"),
                num("dvk_st", "St", ""),
                num("dvk_us", "Us", ""),
                num("dvk_uref", "Напряжение питания (Uref)", ""),
                num("dvk_stz0", "Stz0 (шунт 1 до полинома)", ""),
                num("dvk_stz", "Stz (шунт 2 до полинома)", ""),
                num("dvk_stzkt", "Stzkt (шунт 1 после полинома)", ""),
                num("dvk_c0", "Конц. заводская (C0)", ""),
                num("dvk_c1", "Конц. пользовательская (C1)", ""),
                num("dvk_status", "Статус", ""),
                num("dvk_serial", "Серийный номер", "SN"),
                num("dvk_fulu_1", "Напряжение канала 1", ""),
                num("dvk_fulu_2", "Напряжение канала 2", ""),
                num("dvk_fulu_3", "Напряжение канала 3", ""),
                num("dvk_fulu_4", "Напряжение канала 4", ""),
                num("dvk_fulu_5", "Напряжение канала 5", ""),
                num("dvk_fulu_6", "Напряжение канала 6", ""),
                num("dvk_fulu_7", "Напряжение канала 7", ""),
                num("dvk_fulu_8", "Напряжение канала 8", ""),
                num("dvk_fulu_9", "Напряжение канала 9", ""),
                num("dvk_fulu_10", "Напряжение канала 10", ""),
                num("dvk_fulu_11", "Напряжение канала 11", ""),
                num("dvk_fulu_12", "Напряжение канала 12", ""),
                num("dvk_fulu_13", "Напряжение канала 13", ""),
                num("dvk_fulu_14", "Напряжение канала 14", ""),
                num("dvk_fulu_serial", "Серийный номер", "SN"),
                num("dvk_fuls_1", "Отношение сигналов 1", ""),
                num("dvk_fuls_2", "Отношение сигналов 2", ""),
                num("dvk_fuls_3", "Отношение сигналов 3", ""),
                num("dvk_fuls_4", "Отношение сигналов 4", ""),
                num("dvk_fuls_5", "Отношение сигналов 5", ""),
                num("dvk_fuls_6", "Отношение сигналов 6", ""),
                num("dvk_fuls_7", "Отношение сигналов 7", ""),
                num("dvk_fuls_8", "Отношение сигналов 8", ""),
                num("dvk_fuls_9", "Отношение сигналов 9", ""),
                num("dvk_fuls_10", "Отношение сигналов 10", ""),
                num("dvk_fuls_11", "Отношение сигналов 11", ""),
                num("dvk_fuls_12", "Отношение сигналов 12", ""),
                num("dvk_fuls_13", "Отношение сигналов 13", ""),
                num("dvk_fuls_14", "Отношение сигналов 14", ""),
                num("dvk_fuls_15", "Отношение сигналов 15", ""),
                num("dvk_fuls_16", "Отношение сигналов 16", ""),
                num("dvk_fuls_17", "Отношение сигналов 17", ""),
                num("dvk_fuls_serial", "Серийный номер", "SN"),
                num("value", "Значение", "")
        );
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
                ));
    }

    private static DeviceCatalog mipex2() {
        List<ChannelSpec> channels = List.of(
                num("mx_term", "Температура", "°C"),
                num("mx_st", "St", " St"),
                num("mx_us", "Us", " Us"),
                num("mx_uref", "Uref", " Uref"),
                num("mx_stz0", "Stz0", " Stz0"),
                num("mx_stz", "Stz", " Stz"),
                num("mx_stzkt", "Stzkt", " Stzkt"),
                num("mx_c0", "Конц. заводская (C0)", " C0"),
                num("mx_c1", "Конц. пользовательская (C1)", " C1"),
                num("mx_status", "Статус", " Статус"),
                num("mx_serial", "Серийный номер", " SN"),
                num("value", "Значение", "")
        );
        return new LegacyDeviceCatalog("Sens_Mipex2",
                new Mipex2CommandRegistry(), 450, channels,
                Map.of("F", List.of("mx_term", "mx_st", "mx_us", "mx_uref", "mx_stz0",
                        "mx_stz", "mx_stzkt", "mx_c0", "mx_c1", "mx_status", "mx_serial")),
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
                ));
    }

    private static ChannelSpec num(String id, String title, String unit) {
        return new ChannelSpec(id, title, unit, true);
    }

    private static ChannelSpec text(String id, String title, String unit) {
        return new ChannelSpec(id, title, unit, false);
    }
}
