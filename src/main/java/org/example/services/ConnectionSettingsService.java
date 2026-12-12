package org.example.services;

import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.IntConsumer;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.core.ConnectionType;
import org.example.core.MainLeftPanelState;
import org.example.core.MainLeftPanelStateCollection;
import org.example.services.properties.MyProperties;
import org.example.transport.serial.BaudRatesList;
import org.example.transport.serial.DataBitsList;
import org.example.transport.serial.StopBitsList;
import org.springframework.stereotype.Service;

@Service
@Slf4j
@RequiredArgsConstructor
public class ConnectionSettingsService {

    private final MainLeftPanelStateCollection stateCollection;
    private final MyProperties properties;
    private final CopyOnWriteArrayList<IntConsumer> changeListeners = new CopyOnWriteArrayList<>();

    /**
     * Слушатель получает clientId только когда сохранённое значение реально изменилось.
     * Повтор той же величины слушателя не зовёт: так Swing может отрисовать состояние
     * и записать его обратно, не зациклив обновление.
     */
    public void addChangeListener(IntConsumer listener) {
        if (listener != null) {
            changeListeners.add(listener);
        }
    }

    // === State creation ===

    public int ensureClientId(int tabNumber) {
        int clientId = stateCollection.findClientIdByTabNumber(tabNumber);
        if (clientId == -1) {
            clientId = stateCollection.getNewRandomId();
            stateCollection.addPairClientIdTabNumber(clientId, tabNumber);
            MainLeftPanelState state = new MainLeftPanelState();
            state.setTabNumber(tabNumber);
            state.setClientId(clientId);
            stateCollection.addOrUpdateIdState(clientId, state);
            log.info("ensureClientId: новая вкладка tabNumber={} → clientId={}", tabNumber, clientId);
        }
        return clientId;
    }

    // === Connection settings ===

    public void updateBaudRate(int clientId, int baudRateIndex) {
        if (stateCollection.getBaudRate(clientId) == baudRateIndex) {
            return;
        }
        stateCollection.setBaudRate(clientId, baudRateIndex);
        stateCollection.setBaudRateValue(clientId, BaudRatesList.getNameLikeArray(baudRateIndex));
        notifyChanged(clientId);
    }

    public void updateParity(int clientId, int parityIndex) {
        if (stateCollection.getParityBits(clientId) == parityIndex) {
            return;
        }
        stateCollection.setParityBits(clientId, parityIndex);
        stateCollection.setParityBitsValue(clientId, parityIndex);
        notifyChanged(clientId);
    }

    public void updateStopBits(int clientId, int stopBitsIndex) {
        if (stateCollection.getStopBits(clientId) == stopBitsIndex) {
            return;
        }
        stateCollection.setStopBits(clientId, stopBitsIndex);
        stateCollection.setStopBitsValue(clientId, StopBitsList.getNameLikeArray(stopBitsIndex));
        notifyChanged(clientId);
    }

    public void updateDataBits(int clientId, int dataBitsIndex) {
        if (stateCollection.getDataBits(clientId) == dataBitsIndex) {
            return;
        }
        stateCollection.setDataBits(clientId, dataBitsIndex);
        stateCollection.setDataBitsValue(clientId, DataBitsList.getNameLikeArray(dataBitsIndex));
        notifyChanged(clientId);
    }

    public void updateStringEndian(int clientId, int endianIndex) {
        if (stateCollection.getStringEndian(clientId) == endianIndex) {
            return;
        }
        stateCollection.setStringEndian(clientId, endianIndex);
        notifyChanged(clientId);
    }

    public void updateProtocol(int clientId, int protocolIndex) {
        if (stateCollection.getProtocol(clientId) == protocolIndex) {
            return;
        }
        stateCollection.setProtocol(clientId, protocolIndex);
        notifyChanged(clientId);
    }

    public ConnectionType getConnectionType(int clientId) {
        return stateCollection.getConnectionType(clientId);
    }

    public void updateConnectionType(int clientId, ConnectionType type) {
        ConnectionType next = type == null ? ConnectionType.COM : type;
        if (stateCollection.getConnectionType(clientId) == next) {
            return;
        }
        stateCollection.setConnectionType(clientId, next);
        notifyChanged(clientId);
    }

    // === Device name ===

    public void setDeviceName(int clientId, String name) {
        String next = name == null ? "" : name;
        if (Objects.equals(stateCollection.getDevName(clientId), next)) {
            return;
        }
        stateCollection.setDevName(clientId, next);
        notifyChanged(clientId);
    }

    public String getDeviceName(int clientId) {
        return stateCollection.getDevName(clientId);
    }

    // === State queries ===

    public int getBaudRate(int clientId) {
        return stateCollection.getBaudRate(clientId);
    }

    public int getParity(int clientId) {
        return stateCollection.getParityBits(clientId);
    }

    public int getStopBits(int clientId) {
        return stateCollection.getStopBits(clientId);
    }

    public int getDataBits(int clientId) {
        return stateCollection.getDataBits(clientId);
    }

    public int getProtocol(int clientId) {
        return stateCollection.getProtocol(clientId);
    }

    public int getStringEndian(int clientId) {
        return stateCollection.getStringEndian(clientId);
    }

    public int getClientIdByTab(int tabNumber) {
        return stateCollection.getClientIdByTabNumber(tabNumber);
    }

    public int getComPortComboNumber(int clientId) {
        return stateCollection.getComPortComboNumber(clientId);
    }

    public void setComPortComboNumber(int clientId, int portIndex) {
        if (stateCollection.getComPortComboNumber(clientId) == portIndex) {
            return;
        }
        stateCollection.setComPortComboNumber(clientId, portIndex);
        notifyChanged(clientId);
    }

    public String getCommand(int clientId) {
        return stateCollection.getCommand(clientId);
    }

    public String getPrefix(int clientId) {
        return stateCollection.getPrefix(clientId);
    }

    public void setCommand(int clientId, String command) {
        String next = command == null ? "" : command;
        if (Objects.equals(stateCollection.getCommand(clientId), next)) {
            return;
        }
        stateCollection.setCommandToSend(clientId, next);
        notifyChanged(clientId);
    }

    public void setPrefix(int clientId, String prefix) {
        String next = prefix == null ? "" : prefix;
        if (Objects.equals(stateCollection.getPrefix(clientId), next)) {
            return;
        }
        stateCollection.setPrefixToSend(clientId, next);
        notifyChanged(clientId);
    }

    /** Порт открыли, закрыли или переключили лог: значение полей то же, а кнопки Swing — нет. */
    public void notifyUi(int clientId) {
        notifyChanged(clientId);
    }

    private void notifyChanged(int clientId) {
        for (IntConsumer listener : changeListeners) {
            listener.accept(clientId);
        }
    }

    // === Persistence ===

    public void saveState() {
        properties.setLastLeftPanel(stateCollection);
    }

    public MainLeftPanelStateCollection getRestoredState() {
        MainLeftPanelStateCollection restored = properties.getLeftPanelStateCollection();
        if (restored == null) {
            log.warn("В настройках нет состояний. Создаю с нуля");
            return null;
        }
        return restored;
    }
}
