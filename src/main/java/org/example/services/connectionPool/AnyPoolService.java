package org.example.services.connectionPool;

import java.net.ConnectException;
import java.util.ArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.IntConsumer;
import java.util.stream.IntStream;

import com.fazecast.jSerialComm.SerialPort;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;
import org.example.core.MainLeftPanelStateCollection;
import org.example.protocols.BuiltInProtocolFactory;
import org.example.services.pooling.answers.AnswerStorage;
import org.example.services.pooling.behavior.sync.AnswerSaverSync;
import org.example.services.properties.MyProperties;
import org.example.services.utilites.MyUtilities;
import org.example.transport.serial.ComPort;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/*
Отвечает за хранение, остановку, запуск и синхронизацию разных сервисов опроса.
Сейчас это сервисы опроса ComPoolService (старое название класса PoolService)
 */

@Service
@Slf4j
public class AnyPoolService {
    private static final int N_60 = 60;

    private final ExecutorService thPool = Executors.newCachedThreadPool();

    @Getter
    private final ArrayList <ComDataCollector> comDataCollectors = new ArrayList<>();
    private final ComPort comPort;
    private MyProperties properties;
    @Getter
    private final AnswerSaverSync answerSaverLogger;
    private final AnswerStorage answerStorage;
    private volatile IntConsumer logFileStartedListener;

    @Autowired
    public AnyPoolService(ComPort comPort, MyProperties properties1, AnswerSaverSync answerSaverLogger,
        AnswerStorage answerStorage) {
        this.comPort = comPort;
        this.properties = properties1;
        this.answerSaverLogger = answerSaverLogger;
        this.answerStorage = answerStorage;
    }

    public void setLogFileStartedListener(IntConsumer listener) {
        this.logFileStartedListener = listener;
        for (ComDataCollector collector : comDataCollectors) {
            collector.setLogFileStartedListener(listener);
        }
    }

    public String createOrUpdateComDataCollector(MainLeftPanelStateCollection state, int clientId, int selectedComPort,
        int selectedProtocol, boolean pool, boolean isBtn, int poolDelay) throws ConnectException {
        if (state.getTabNumberByClientId(clientId) == -1) {
            log.error(" В AnyPoolService передан ИД клиента, для которого нет сохранённого состояния");
            return " В AnyPoolService передан ИД клиента, для которого нет сохранённого состояния";
        }
        ComDataCollector psSearch = findComDataCollector(clientId, selectedComPort);

        if (psSearch != null) {
            log.info("Изменение существующего потока. Отправка префикса ["  + state.getPrefix(clientId) +
                "] и команды [" + state.getCommand(clientId) + "]");
            byte[] rawToSend = state.containClientId(clientId) ? state.getRawCommand(clientId) : null;
            log.info("Binary (RAW): " + (rawToSend != null ? MyUtilities.bytesToHexString(rawToSend) :
                "null (будет взято из текста команды)"));
            processExistingComDataCollector(state, psSearch, clientId, pool, isBtn, poolDelay);
            return " Добавление вкладки к существующему потоку ";

        }
        else {
            log.info("Создание нового потока");
            createNewComDataCollector(state, clientId, pool, isBtn, poolDelay, selectedComPort, selectedProtocol);
            return " Был создан новый поток.(Порт " +
                findComDataCollectorByClientId(clientId).getComPort().getSystemPortName() + " ранее был закрыт) ";
        }
    }

    private void handleTabInExistingCollector(ComDataCollector psSearch, int clientId,
        MainLeftPanelStateCollection state, boolean pool, boolean isBtn, int poolDelay) {
        if (pool || isBtn) {
            if (isBtn) {
                //log.info("Разовая отправка");
                psSearch.sendOnce(state.getPrefix(clientId), state.getCommand(clientId), clientId, false);
            }
            else {
                log.info("Команда к запуску");
                psSearch.setNeedPool(clientId, true);
                psSearch.setPoolDelay(poolDelay);
                psSearch.setTextToSendString(state.getPrefix(clientId), state.getCommand(clientId), clientId);
                //thPool.submit(psSearch);
                sleepFor(N_60);
            }
        }
        else {
            log.info("Команда к остановке опроса");
            psSearch.setNeedPool(clientId, false);
        }
    }

    private void processExistingComDataCollector(MainLeftPanelStateCollection state, ComDataCollector psSearch,
        int clientId, boolean pool, boolean isBtn, int poolDelay) {
        //log.info("Порт уже используется, проверка среди запущенных потоков");
        if (psSearch.containClientId(clientId)) {
            log.info("Клинет уже содержится в потоке отправка префикса и команды");

            handleTabInExistingCollector(psSearch, clientId, state, pool, isBtn, poolDelay);
        }
        else {
            log.info("Клинет не содержится в потоке");
            addDeviceToCollector(psSearch, clientId, state, isBtn, pool, poolDelay);
        }
    }

    private void createNewComDataCollector(MainLeftPanelStateCollection state, int clientId, boolean pool,
        boolean isBtn, int poolDelay, int comPortNumber, int protocolIndex) throws ConnectException {
        log.info("Порт не используется, создание нового потока");

        SerialPort selectedPort = comPort.getPort(comPortNumber);
        if (selectedPort == null) {
            throw new ConnectException("COM-порт с индексом " + comPortNumber + " отсутствует в списке портов");
        }
        String protocolId = BuiltInProtocolFactory.idAt(protocolIndex);
        try {
            ComDataCollector toAdd = new ComDataCollector(state, protocolId, state.getPrefix(clientId),
                state.getCommand(clientId), selectedPort, poolDelay, false, clientId, this, answerStorage,
                properties);
            toAdd.setLogFileStartedListener(logFileStartedListener);
            this.addComDataCollector(toAdd);
            setupNewCollector(clientId, pool, isBtn, state);
        }
        catch (ConnectException exp) {
            throw new ConnectException("Ошибка в AnyPoolService при создании ComDataCollector " + exp.getMessage());
        }

    }

    private void setupNewCollector(int clientId, boolean pool, boolean isBtn, MainLeftPanelStateCollection state) {
        ComDataCollector lastAdded = getComDataCollectors().get(getComDataCollectors().size() - 1);

        if (isBtn) {
            lastAdded.setNeedPool(clientId, false);
            lastAdded.sendOnce(state.getPrefix(clientId), state.getCommand(clientId), clientId, false);
            log.info("Поток создан и запущен один раз");
            sleepFor(N_60);
        }
        else if (pool) {
            lastAdded.setNeedPool(clientId, true);
            log.info("Параметры добавленного потока установлены в режим с опросом");
        }
        else {
            lastAdded.setNeedPool(clientId, false);
            log.info("Поток создан и запущен для Event (без опроса)");
        }
    }

    private void addDeviceToCollector(ComDataCollector psSearch, int clientId, MainLeftPanelStateCollection state,
        boolean isBtn, boolean pool, long poolDelay) {
        if (!isBtn) {
            log.info("Для текущей вкладки устройство не существует в потоке опроса (по чек-боксу)");
            psSearch.addDeviceToService(clientId, state.getPrefix(clientId), state.getCommand(clientId), false, true,
                poolDelay);
        }
        else {
            log.info("Для текущей вкладки устройство не существует в потоке опроса (по кнопке)");
            psSearch.addDeviceToService(clientId, state.getPrefix(clientId), state.getCommand(clientId), false, false,
                poolDelay);
        }
    }

    public void addComDataCollector(ComDataCollector comPoolService) {
        comDataCollectors.add(comPoolService);
        thPool.submit(comPoolService);
        log.info("Количество потоков опроса теперь" + getCurrentComConnectionsQuantity());
        log.info("Количество клиентов опроса теперь" + getCurrentComClientsQuantity());
    }

    public ComDataCollector findComDataCollectorByClientId(int clientId) {
        for (ComDataCollector comDataCollector : comDataCollectors) {
            if (comDataCollector.containClientId(clientId)) {
                return comDataCollector;
            }
        }
        return null;
    }

    public ComDataCollector findComDataCollectorByOpenedPort(int portNumber) {
        for (ComDataCollector comDataCollector : comDataCollectors) {
            if (comDataCollector.getComPortForJCombo() == portNumber) {
                return comDataCollector;
            }
        }
        return null;
    }

    public ComDataCollector findComDataCollector(int tab, int comNumber) {
        ComDataCollector psSearch = this.findComDataCollectorByClientId(tab);
        if (psSearch == null) {
            psSearch = findComDataCollectorByOpenedPort(comNumber);
            if (psSearch != null) {
                log.info("Найден сервис опроса по КОМ-ПОРТУ");
            }
            else {
                log.info("Сервис опроса не найден ни для вкладки, ни для ком-порта");
            }
        }
        else {
            //log.info("Найден сервис опроса по ВКЛАДКЕ");
        }
        return psSearch;
    }

    public boolean isComDataCollectorByClientIdActiveDataSurvey(int clientId) {
        ComDataCollector ps = this.findComDataCollectorByClientId(clientId);
        if (ps != null) {
            return ps.isNeedPool(clientId);
        }
        return false;
    }

    public boolean isComDataCollectorByClientIdLogged(int clientId) {
        ComDataCollector ps = this.findComDataCollectorByClientId(clientId);
        if (ps != null) {
            return ps.isNeedLog(clientId);
        }
        return false;
    }

    public int getCurrentComClientsQuantity() {
        int counter = 0;
        for (ComDataCollector comDataCollector : comDataCollectors) {
            counter = counter + comDataCollector.getClientsCount();
        }
        return counter;
    }

    public int getCurrentComConnectionsQuantity() {
        return comDataCollectors.size();
    }

    public boolean isComPortInUse(int portNumber) {
        for (int j = 0; j < this.getComDataCollectors().size(); j++) {
            if (this.getComDataCollectors().get(j) != null &&
                    this.getComDataCollectors().get(j).getComPort() != null &&
                    this.getComDataCollectors().get(j).getComPort().isOpen() &&
                    this.getComDataCollectors().get(j).getComPortForJCombo() == portNumber) {
                return true;
            }
        }
        return false;
    }

    public int getRootTabForComConnection(int portNumber) {
        if (portNumber < 0) {
            log.info("В поиск корневой вкладки был передан неправильный номер порта ");
            return -1;
        }
        ArrayList<SerialPort> ports = comPort.getAllPorts();
        // Номер порта - индекс в списке, поэтому порт существует только при portNumber < size.
        if (portNumber >= ports.size()) { //Номер больше либо равен количеству портов
            log.info("Начинаю поиск корневой вкладки для порта номер: " + portNumber + " В системе порта нету ");
            return -1;
        }
        SerialPort port = ports.get(portNumber);
        if (port == null) {
            log.info("Начинаю поиск корневой вкладки для порта номер: " + portNumber + " В системе порта нету ");
            return -1;
        }
        if (port.isOpen()) { //Если порт открыт, то не ищу его вкладку
            log.info("Начинаю поиск корневой вкладки для порта номер: " + portNumber + " В системе этот " +
                port.getSystemPortName() + " Порт открыт.");
            return -1;
        }

        int forReturnFix = -1;
        for (int i = 0; i < getCurrentComClientsQuantity(); i++) { //Перебираю всех клиентов
            int j = 0;
             //Если среди всех поисков она была найдена только как клиент, то пусть будет управляющей чем никакой
            for (ComDataCollector comDataCollector : comDataCollectors) {
                //log.info("  Просматриваю позицию " + j + " в ArrayList comDataCollectors ");
                if (comDataCollector.getComPort() != null) { //Не виртуальный опрос
                    //log.info("      В просматриваемом comDataCollector существует ком-порт");
                    if (comDataCollector.getComPortForJCombo() == portNumber) { //Выбранный порт был выбран ранее
                        // log.info(" В просматриваемом comDataCollector ком-порт по номеру совпал с требуемым");

                        if (comDataCollector.isRootThread( i)) { //Просматриваемая вкладка корневая для опроса
                            // log.info(" В просматриваемом comDataCollector проверяемый клиент (вкладка) " + i + "
                            // является КОРНЕВОЙ");
                            //rootTab = i;
                            //log.info("Нашел корневую");
                            //rootTab = i;
                            return j;
                        }
                        else if (comDataCollector.containClientId(i)) {
                        // просматриваемая вкладка виртуальная, но содержится
                            // log.info(" В просматриваемом comDataCollector проверяемый клиент (вкладка) " + i + "
                            // просто найдена");
                            forReturnFix = j;
                        }
                    }
                    else {
                        // log.info(" В просматриваемом comDataCollector ком-порт по номеру не совпал с требуемым");
                    }
                }
                j++;
            }
            if (forReturnFix != -1) {
                return forReturnFix;
            }
            //log.info("  Завершен просмотр всех comDataCollector  в ArrayList");
        }
        return forReturnFix;
    }

    public int searchComPortNumberByName(String name) {
        return IntStream.range(0, comPort.getAllPorts().size())
                .filter(i -> comPort.getAllPorts().get(i).getSystemPortName().equalsIgnoreCase(name))
                .findFirst()
                .orElse(-1);
    }

    /**
     * Индекс COM-порта в едином снимке списка, или -1 если порта там нет.
     * Список обновляется в {@link org.example.services.uiagnistic.SerialLifecycleService#listPorts()}.
     */
    public int getComPortIndex(SerialPort port) {
        return comPort.getComNumber(port);
    }
    public void closeUnusedComConnection(int quantityTabs) {

        //Если в ArrayList больше объектов, чем открыто вкладок - позакрывать лишнее
        for (int i = 0; i < comDataCollectors.size(); i++) {
            if (i > quantityTabs) {
                int pointer = comDataCollectors.size() - 1;
                comDataCollectors.get(pointer).getComPort().closePort();
                comDataCollectors.get(pointer).removeDeviceFromComDataCollector(pointer);
                answerStorage.removeAnswersForTab(pointer);
                comDataCollectors.remove(pointer);
            }
        }
    }

    public void shutdownEmptyComDataCollectorThreads() {
        for (ComDataCollector comDataCollector : comDataCollectors) {
            if (comDataCollector.isEmpty()) {
                comDataCollector.shutdown();
            }
        }
    }

    public void shutDownComDataCollectorsThreadByClientId(int clientId) {
        ComDataCollector ps = this.findComDataCollectorByClientId(clientId);
        if (ps != null) {
            ps.removeDeviceFromComDataCollector(clientId);
            ps.shutdown();
            for (int i = 0; i < comDataCollectors.size(); i++) {
                if (comDataCollectors.get(i) != null && comDataCollectors.get(i).isAlive() == false) {
                    comDataCollectors.remove(i);
                    i--;
                }
            }
        }
        else {
            log.error("Попытка остановки потока с неассоциированного клиента (вкладки)");
        }
    }

    public void shutDownComDataCollectorThreadPool() {
        thPool.shutdownNow();
    }

    private void sleepFor(int millis) {
        try {
            Thread.sleep(millis);
        }
        catch (InterruptedException e) {
            //Thread.currentThread().interrupt();
            log.warn("Проблема при засыпании после создания потока опроса", e);
        }
    }

}
