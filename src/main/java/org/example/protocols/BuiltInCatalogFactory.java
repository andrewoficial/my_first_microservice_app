package org.example.protocols;

import java.util.List;
import java.util.Map;
import java.util.Set;
import org.example.device.ProtocolsList;
import org.example.device.protArdCurrLoopMeter.ArdCurrLoopMeterCommandRegistry;
import org.example.device.protArdFeeBrdMeter.ArdFeeBrdMeterCommandRegistry;
import org.example.device.protArdMipexEmu.ArdMipexEmuCommandRegistry;
import org.example.device.protBkm4.Bkm4CommandRegistry;
import org.example.device.protOwonSpe3051.OwonSpe3051CommandRegistry;
import org.example.plugins.api.ChannelSpec;
import org.example.plugins.api.DeviceCatalog;

/**
 * Каталоги пяти встроенных протоколов. Рабочий опрос не использует этот класс
 * напрямую: он нужен, чтобы GUI/правила/график читали команды и каналы без
 * импорта конкретного протокола.
 */
public final class BuiltInCatalogFactory {

    private static final Map<ProtocolsList, DeviceCatalog> CATALOGS = Map.of(
            ProtocolsList.ARD_CUR_LOOP_METER, arduinoCurrentLoop(),
            ProtocolsList.ARD_FEE_BRD_METER, arduinoFeeBoard(),
            ProtocolsList.ARD_MIPEX_EMU, arduinoMipex(),
            ProtocolsList.OWON_SPE3051, owon(),
            ProtocolsList.BKM4_DEVICE, bkm4()
    );

    private BuiltInCatalogFactory() {
    }

    /** {@code null}, если протокол ещё не получил каталог. */
    public static DeviceCatalog catalog(ProtocolsList protocol) {
        if (protocol == null) {
            return null;
        }
        return CATALOGS.get(protocol);
    }

    public static boolean supports(ProtocolsList protocol) {
        return protocol != null && CATALOGS.containsKey(protocol);
    }

    public static Set<ProtocolsList> supported() {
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
        return new LegacyDeviceCatalog(ProtocolsList.ARD_CUR_LOOP_METER.getValue(),
                new ArdCurrLoopMeterCommandRegistry(), 1200, channels,
                Map.of("G", List.of("g_term", "g_pres", "g_hydm", "g_thre_v",
                        "g_cur_one", "g_cur_two", "g_c_one_poly", "g_c_two_poly",
                        "g_curr_res", "g_stat", "g_raw")));
    }

    private static DeviceCatalog arduinoFeeBoard() {
        List<ChannelSpec> channels = List.of(
                num("f_term", "Температура", "°C"),
                num("f_pres", "Давление", "mmHg"),
                num("f_hydm", "Влажность", "%"),
                num("f_thre_v", "Напряжение", "V"),
                num("f_cur_one", "Ток 1", "A"),
                num("f_cur_two", "Ток 2", "A"),
                num("f_c_one_poly", "Полином 1", "A"),
                num("f_c_two_poly", "Полином 2", "A"),
                num("f_curr_res", "Сопротивление", "A"),
                num("f_stat", "Статус", "st"),
                num("f_serial", "Серийный номер", "SN"),
                num("conc_fee", "FEE", ""),
                num("conc_cur", "CUR", ""),
                num("conc_ter", "TER", ""),
                num("conc_hud", "HUD", ""),
                num("conc_prs", "PRS", ""),
                num("conc_pwr", "PWR", ""),
                num("fee_power", "Питание потребителя", "bool"),
                num("version", "Версия ПО", ""),
                num("serial", "Серийный номер", ""),
                num("address", "Адрес", ""),
                num("value", "Значение", "")
        );
        return new LegacyDeviceCatalog(ProtocolsList.ARD_FEE_BRD_METER.getValue(),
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
                ));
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
        return new LegacyDeviceCatalog(ProtocolsList.ARD_MIPEX_EMU.getValue(),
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
        return new LegacyDeviceCatalog(ProtocolsList.OWON_SPE3051.getValue(),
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
                ));
    }

    private static DeviceCatalog bkm4() {
        List<ChannelSpec> channels = List.of(
                num("mode", "Режим работы", ""),
                num("valve", "Газовый клапан", ""),
                num("flow_set", "Уставка расхода", "мл/мин"),
                num("flow_actual", "Фактический расход", "мл/мин"),
                num("generation", "Генерация потока", ""),
                num("value", "Значение", "")
        );
        return new LegacyDeviceCatalog(ProtocolsList.BKM4_DEVICE.getValue(),
                new Bkm4CommandRegistry(), 450, channels,
                Map.of(
                        "A", List.of("mode"),
                        "V", List.of("valve"),
                        "S", List.of("flow_set"),
                        "F", List.of("flow_actual"),
                        "G", List.of("generation")
                ));
    }

    private static ChannelSpec num(String id, String title, String unit) {
        return new ChannelSpec(id, title, unit, true);
    }

    private static ChannelSpec text(String id, String title, String unit) {
        return new ChannelSpec(id, title, unit, false);
    }
}
