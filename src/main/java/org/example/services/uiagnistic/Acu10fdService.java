package org.example.services.uiagnistic;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import com.fazecast.jSerialComm.SerialPort;
import lombok.extern.slf4j.Slf4j;
import org.example.protocols.acu10fd.Acu10fsCommander;
import org.example.protocols.acu10fd.AcuGasMix;
import org.example.protocols.acu10fd.AcuStatusLog;
import org.example.protocols.acu10fd.table.AcuTableCreator;
import org.example.protocols.acu10fd.table.AcuTableFileHandler;
import org.example.protocols.acu10fd.table.GasData;
import org.example.services.properties.MyProperties;
import org.example.services.utilites.MyUtilities;
import org.example.transport.serial.BaudRatesList;
import org.example.transport.serial.ParityList;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/**
 * Сценарий утилиты «Расходомер ACU10FD-MM»: один порт на процесс, команды
 * Modbus и расчёт смеси. Общий для {@code Acu10fdWindow} и будущего веба.
 *
 * <p>Кадры и формула живут в {@code org.example.protocols.acu10fd}. Окно только
 * рисует снимок и показывает диалоги.</p>
 */
@Service
@Slf4j
public class Acu10fdService {
    private static final double D_100_0 = 100.0;
    private static final int N_100 = 100;
    private static final int N_120 = 120;
    private static final int N_8 = 8;
    private static final int N_80 = 80;

    private final MyProperties properties;
    private final Acu10fsCommander commander;
    private final AcuStatusLog statusLog = new AcuStatusLog();
    private final List<GasData> gases;
    private final List<Notice> loadNotices;

    private SerialPort comPort;
    private double calculatedCoefficient;
    private boolean pool;

    @Autowired
    public Acu10fdService(MyProperties properties) {
        this.properties = properties;
        this.commander = new Acu10fsCommander(null);
        GasCatalog catalog = GasCatalog.load();
        this.gases = catalog.gases;
        this.loadNotices = catalog.notices;
    }

    /** Конструктор теста: без чтения {@code config/ACU10FD_GAS_TABLE.csv}. */
    Acu10fdService(MyProperties properties, Acu10fsCommander commander, List<GasData> gases) {
        this.properties = properties;
        this.commander = commander;
        this.gases = gases == null ? List.of() : List.copyOf(gases);
        this.loadNotices = List.of();
    }

    public MyProperties properties() {
        return properties;
    }

    /** Ошибки загрузки таблицы газов. Пустой список — таблица прочитана. */
    public List<Notice> loadNotices() {
        return loadNotices;
    }

    public List<String> gasNames() {
        List<String> names = new ArrayList<>();
        for (GasData gas : gases) {
            names.add(gas.getName());
        }
        return names;
    }

    public PortList ports() {
        List<String> labels = new ArrayList<>();
        int selected = -1;
        SerialPort[] found = SerialPort.getCommPorts();
        String preferred = null;
        if (properties != null && properties.getPorts() != null && properties.getPorts().length > 0) {
            preferred = properties.getPorts()[0];
        }
        for (int i = 0; i < found.length; i++) {
            SerialPort current = found[i];
            labels.add(current.getSystemPortName() + " ("
                    + MyUtilities.removeComWord(current.getPortDescription()) + ")");
            if (preferred != null && current.getSystemPortName().equals(preferred)) {
                selected = i;
            }
        }
        return new PortList(List.copyOf(labels), selected);
    }

    public String statusText() {
        return statusLog.render();
    }

    public String show(String text) {
        return statusLog.append(text);
    }

    public String clearStatus() {
        statusLog.clear();
        return statusLog.append("");
    }

    public OpenOutcome open(int portIndex, int baudIndex, int parityIndex) {
        List<Notice> notices = new ArrayList<>();
        show("Открываю");
        if (comPort != null && comPort.isOpen()) {
            comPort.closePort();
            show("Переоткрываю...");
        }
        Integer selectedBaudRate = null;
        Integer selectedParity = null;
        try {
            selectedBaudRate = BaudRatesList.getNameLikeArray(baudIndex);
            selectedParity = ParityList.getValueKikeArray(parityIndex);
            SerialPort[] found = SerialPort.getCommPorts();
            if (found.length == 0 || portIndex >= found.length || portIndex < 0) {
                show("Выбранный порт не найден в системе о.о");
                return new OpenOutcome(statusText(), List.copyOf(notices));
            }
            comPort = found[portIndex];
            if (comPort == null) {
                show("Выбранный порт оказался null");
                return new OpenOutcome(statusText(), List.copyOf(notices));
            }
        }
        catch (RuntimeException e) {
            log.error("Ошибка разбора параметров", e);
            show("Ошибка разбора параметров");
            notices.add(new Notice("Ошибка разбора параметров: " + e.getMessage(), "Ошибка разбора параметров"));
        }
        try {
            if (selectedBaudRate == null || selectedParity == null || comPort == null) {
                throw new IllegalArgumentException("Не все параметры порта выбраны");
            }
            comPort.setComPortParameters(
                    selectedBaudRate,
                    N_8,
                    SerialPort.ONE_STOP_BIT,
                    selectedParity);
            int readTimeout = N_80;
            int writeTimeout = N_120;
            comPort.setComPortTimeouts(SerialPort.TIMEOUT_NONBLOCKING, readTimeout, writeTimeout);
            boolean opened = comPort.openPort(readTimeout);
            if (opened) {
                show("Порт " + comPort.getDescriptivePortName() + " открыт");
            }
            else {
                notices.add(new Notice(
                        "Не удалось открыть порт. Код ошибки: " + comPort.getLastErrorCode(),
                        "Такое иногда случается..."));
            }
        }
        catch (RuntimeException e) {
            log.error("Ошибка при открытии COM-порта", e);
            show("Ошибка открытия порта");
            notices.add(new Notice("Ошибка открытия порта:" + e.getMessage(), "Такое иногда случается..."));
        }
        commander.setComPort(comPort);
        if (properties != null) {
            properties.setPortAcu10fd(portIndex);
            properties.setSpeedAcu10fd(baudIndex);
        }
        return new OpenOutcome(statusText(), List.copyOf(notices));
    }

    public CloseOutcome close() {
        String status = null;
        boolean clearPool = false;
        if (comPort != null && comPort.isOpen()) {
            comPort.closePort();
            status = show("Порт закрыт");
            pool = false;
            clearPool = true;
        }
        if (commander.getComPort() != null) {
            commander.getComPort().closePort();
        }
        return new CloseOutcome(status, clearPool);
    }

    public void closeForExit() {
        pool = false;
        if (comPort != null && comPort.isOpen()) {
            comPort.closePort();
        }
        if (commander.getComPort() != null) {
            commander.getComPort().closePort();
        }
    }

    /** Чекбокс фона. Возвращает фактическое состояние, его и нужно поставить в кнопку. */
    public boolean changePool(boolean checkboxSelected) {
        if (!pool) {
            if (commander.isPortConsistent()) {
                pool = checkboxSelected;
            }
            else {
                pool = false;
            }
        }
        else {
            pool = checkboxSelected;
        }
        return pool;
    }

    public boolean backgroundPoolEnabled() {
        return pool;
    }

    public double calculatedCoefficient() {
        return calculatedCoefficient;
    }

    /** Индексы, которые окно восстанавливает из настроек. Ноль значит «не выбирать». */
    public SavedForm savedForm() {
        if (properties == null) {
            return new SavedForm(0, 0, 0, 0, 0, 0);
        }
        return new SavedForm(
                properties.getPortAcu10fd(),
                properties.getSpeedAcu10fd(),
                properties.getFirstGasAcu10fd(),
                properties.getSecondGasAcu10fd(),
                properties.getFirstGasAcu10fdConcentration(),
                properties.getSecondGasAcu10fdConcentration());
    }

    /**
     * Один такт фона. {@code text == null} — строку статуса не менять.
     * {@code clearPool} — снять чекбокс: порт уже не открыт.
     */
    public PollOutcome poll() {
        if (!pool) {
            return new PollOutcome(null, false);
        }
        if (!commander.isPortConsistent()) {
            pool = false;
            return new PollOutcome(null, true);
        }
        if (commander.isBusy()) {
            return new PollOutcome(null, false);
        }
        String firstAskResult = null;
        String firstAskError = null;
        String secondAskResult = null;
        String secondAskError = null;
        try {
            firstAskResult = String.valueOf(commander.readCumulativeFlow());
        }
        catch (Exception e) {
            firstAskError = "Ошибка запроса в фоне CumulativeFlow \n" + e.getMessage();
        }
        try {
            secondAskResult = String.valueOf(commander.readInstantaneousFlow());
        }
        catch (Exception e) {
            secondAskError = "Ошибка запроса в фоне InstantaneousFlow \n" + e.getMessage();
        }
        String resultOne;
        if (firstAskResult != null) {
            resultOne = "Текущий накопленный расход: \n" + firstAskResult;
        }
        else if (firstAskError != null) {
            resultOne = "Текущий накопленный расход \nне был считан: \n" + firstAskError;
        }
        else {
            resultOne = "Текущий накопленный расход \nне был считан: \n(неизвестная ошибка)";
        }
        String resultSecond;
        if (secondAskResult != null) {
            resultSecond = "\nТекущий мгновенный расход: \n" + secondAskResult;
        }
        else if (secondAskError != null) {
            resultSecond = "\nТекущий мгновенный расход \nне был считан: \n" + secondAskError;
        }
        else {
            resultSecond = "\nТекущий мгновенный расход \nне был считан: \n(неизвестная ошибка)";
        }
        return new PollOutcome(show(resultOne + resultSecond), false);
    }

    public float readInstantaneousFlow() throws Exception {
        return commander.readInstantaneousFlow();
    }

    public float readCumulativeFlow() throws Exception {
        return commander.readCumulativeFlow();
    }

    public void resetCumulativeFlow() throws Exception {
        commander.resetCumulativeFlow();
    }

    public void setAnalogControlMode() throws Exception {
        commander.setAnalogControlMode();
    }

    public void setDigitalControlMode() throws Exception {
        commander.setDigitalControlMode();
    }

    public void setZeroPoint() throws Exception {
        commander.setZeroPoint();
    }

    public void cancelZeroPoint() throws Exception {
        commander.cancelZeroPoint();
    }

    public SearchOutcome searchBaud() {
        if (commander == null || !commander.isPortConsistent()) {
            return new SearchOutcome(-1, false, null);
        }
        if (commander.isBusy()) {
            return new SearchOutcome(-1, true, show("Идёт обмен с прибором, повторите поиск скорости"));
        }
        int found = commander.autoDetectBaudRate();
        if (found > 0) {
            commander.applyOptimalBaudRate();
            return new SearchOutcome(found, true, show("Найдена скорость: " + found + " бод"));
        }
        return new SearchOutcome(-1, true, show("Устройство не найдено"));
    }

    public double complementConcentration(double first) {
        return D_100_0 - first;
    }

    /** Считает коэффициент и запоминает его для «Задать». Сумма не 100 расчёт не отменяет. */
    public CalculateOutcome calculate(String name1, double conc1, int index1,
                                      String name2, double conc2, int index2) {
        double totalConc = conc1 + conc2;
        boolean sumIsHundred = totalConc == N_100;
        GasData firstGas = gasByName(name1);
        GasData secondGas = gasByName(name2);
        calculatedCoefficient = AcuGasMix.conversionCoefficient(
                conc1, conc2,
                firstGas.getName(), firstGas.getDensity(), firstGas.getSpecificHeat(),
                secondGas.getName(), secondGas.getDensity(), secondGas.getSpecificHeat());
        if (properties != null) {
            properties.setFirstGasAcu10fdConcentration(conc1);
            properties.setSecondGasAcu10fdConcentration(conc2);
            properties.setFirstGasAcu10fd(index1);
            properties.setSecondGasAcu10fd(index2);
        }
        return new CalculateOutcome(calculatedCoefficient, sumIsHundred);
    }

    public void setGasCoefficient() throws Exception {
        if (calculatedCoefficient <= 0.0) {
            throw new IllegalArgumentException("Не нужно задавать коэффициент равный или меньше нуля");
        }
        commander.setGasCoefficient((float) calculatedCoefficient);
    }

    private GasData gasByName(String name) {
        for (GasData gas : gases) {
            if (gas.getName().equalsIgnoreCase(name)) {
                return gas;
            }
        }
        return null;
    }

    public record PortList(List<String> labels, int selectedIndex) {
    }

    public record Notice(String message, String title) {
    }

    public record OpenOutcome(String text, List<Notice> notices) {
    }

    public record CloseOutcome(String text, boolean clearPool) {
    }

    public record PollOutcome(String text, boolean clearPool) {
    }

    /** {@code portWasOpen} — можно было искать. {@code baud} больше нуля, если прибор ответил. */
    public record SearchOutcome(int baud, boolean portWasOpen, String text) {
    }

    public record CalculateOutcome(double coefficient, boolean sumIsHundred) {
    }

    public record SavedForm(int portIndex, int speedIndex, int gas1, int gas2,
                            double conc1, double conc2) {
    }

    private record GasCatalog(List<GasData> gases, List<Notice> notices) {
        private static GasCatalog load() {
            List<Notice> notices = new ArrayList<>();
            try {
                AcuTableCreator.createDefaultIfNotExists();
            }
            catch (IOException e) {
                notices.add(new Notice(e.getMessage(), "Ошибка работы с файлом коэффициентов"));
            }
            try {
                return new GasCatalog(new AcuTableFileHandler().getAll(), List.copyOf(notices));
            }
            catch (IOException e) {
                notices.add(new Notice(e.getMessage(), "Разбора файла коэффициентов"));
                return new GasCatalog(List.of(), List.copyOf(notices));
            }
        }
    }
}
