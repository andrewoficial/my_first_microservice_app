package org.example.protocols;

import com.fazecast.jSerialComm.SerialPort;
import java.util.Map;
import java.util.Set;
import org.example.device.ProtocolsList;
import org.example.device.SomeDevice;
import org.example.device.protArdCurrLoopMeter.ARD_CUR_LOOP_METER;
import org.example.device.protArdFeeBrdMeter.ARD_FEE_BRD_METER;
import org.example.device.protArdMipexEmu.ARD_MIPEX_EMU;
import org.example.device.protBkm4.BKM4_DEVICE;
import org.example.device.protOwonSpe3051.OWON_SPE3051;
import org.example.services.AnswerStorage;

/**
 * Первый шаг нового пути встроенных протоколов: фабрика без switch в
 * {@code MyUtilities}. Пока возвращает тот же {@link SomeDevice}, поэтому опрос
 * и GUI не меняются; следующие шаги добавят каталог команд и кодек.
 */
public final class BuiltInProtocolFactory {

    private static final Map<ProtocolsList, Factory> FACTORIES = Map.of(
            ProtocolsList.ARD_FEE_BRD_METER,
            (port, storage) -> port == null
                    ? new ARD_FEE_BRD_METER(storage)
                    : new ARD_FEE_BRD_METER(port, storage),
            ProtocolsList.ARD_MIPEX_EMU,
            (port, storage) -> port == null
                    ? new ARD_MIPEX_EMU(storage)
                    : new ARD_MIPEX_EMU(port, storage),
            ProtocolsList.ARD_CUR_LOOP_METER,
            (port, storage) -> port == null
                    ? new ARD_CUR_LOOP_METER()
                    : new ARD_CUR_LOOP_METER(port),
            ProtocolsList.OWON_SPE3051,
            (port, storage) -> port == null
                    ? new OWON_SPE3051()
                    : new OWON_SPE3051(port),
            ProtocolsList.BKM4_DEVICE,
            (port, storage) -> port == null
                    ? new BKM4_DEVICE()
                    : new BKM4_DEVICE(port)
    );

    private BuiltInProtocolFactory() {
    }

    /** {@code null}, если протокол ещё не переведён на новый путь. */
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

    @FunctionalInterface
    private interface Factory {
        SomeDevice create(SerialPort port, AnswerStorage answerStorage);
    }
}
