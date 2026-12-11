package org.example.gui.accu10fd;

import com.intellij.uiDesigner.core.GridConstraints;
import com.intellij.uiDesigner.core.GridLayoutManager;
import lombok.extern.slf4j.Slf4j;
import org.example.gui.Rendeble;
import org.example.gui.components.DecimalSpinner;
import org.example.services.properties.MyProperties;
import org.example.services.uiagnistic.Acu10fdService;
import org.example.transport.serial.BaudRatesList;
import org.example.transport.serial.ParityList;
import javax.swing.*;
import java.awt.*;
import java.awt.event.ActionEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.util.List;
import java.util.function.IntFunction;

@Slf4j
public class Acu10fdWindow extends JFrame implements Rendeble {
    private final MyProperties prop;
    private final Acu10fdService session;

    private JPanel mainPane;
    private JPanel comConnection;
    private JComboBox jcbComPortNumber;
    private JComboBox jcbComBarity;
    private JComboBox jcbComSpeed;
    private JButton jbOpenComPort;
    private JButton jbCloseComPort;
    private JPanel jpnColorStatus;
    private JLabel jlbStatus;
    private JComboBox jcbControlMode;
    private JButton jbCmdSetControlMode;
    private JButton jbCmdReadInstantFlow;
    private JButton jbCmdReadCumulativeFlow;
    private JButton jbCmdResetCumulativeFlow;
    private JSpinner jspTargetFlow;
    private JButton jbCmdSetFlow;
    private JButton jbCmdZeroing;
    private JButton jbCmdResetZeroing;
    private JPanel componentA;
    private JComboBox jcbFirstComponentName;
    private JSpinner jsFirstComponentConcentration;
    private JComboBox jcbSecondComponentName;
    private JSpinner jsSecondComponentConcentration;
    private JCheckBox jcbBackgroundDataPool;
    private JButton jbCmdCalculate;
    private JTextField jtfCalculateResult;
    private JButton jbCmdSetGasCoefficient;
    private JButton jbSearch;
    private JTextArea jtaStatus;
    private JButton jbCmdCalculateZeroGas;
    private JScrollPane jtaStatusScroll;
    private JButton очиститьButton;

    public Acu10fdWindow(MyProperties prop) {
        this(new Acu10fdService(prop));
    }

    public Acu10fdWindow(Acu10fdService session) {
        if (session == null) {
            throw new IllegalArgumentException("Acu10fdService is null");
        }
        $$$setupUI$$$();
        this.session = session;
        this.prop = session.properties();
        setContentPane(mainPane);
        for (Acu10fdService.Notice notice : session.loadNotices()) {
            doErrorMessage(notice.message(), notice.title());
        }

        updateComPortList();
        //Заполнение полей комбо-боксов
        initComboBox(jcbComBarity,
                ParityList.values(),
                i -> String.valueOf(ParityList.getNameLikeArray(i)));

        initComboBox(jcbComSpeed,
                BaudRatesList.values(),
                i -> String.valueOf(BaudRatesList.getNameLikeArray(i)));

        initComboBox(jcbControlMode,
                ControlMod.values(),
                i -> String.valueOf(ControlMod.getNameLikeArray(i)));

        List<String> gasNames = session.gasNames();
        if (!gasNames.isEmpty()) {
            initComboBoxStrings(jcbFirstComponentName,
                    gasNames,
                    i -> gasNames.get(i));

            initComboBoxStrings(jcbSecondComponentName,
                    gasNames,
                    i -> gasNames.get(i));
        }


        jbOpenComPort.addActionListener(this::openPortActionHandler);
        jbCloseComPort.addActionListener(this::closePortActionHandler);
        jbCmdReadInstantFlow.addActionListener(this::readInstantaneousFlow);
        jbCmdReadCumulativeFlow.addActionListener(this::readCumulativeFlow);
        jbCmdResetCumulativeFlow.addActionListener((this::clearCumulativeFlow));
        jbCmdSetControlMode.addActionListener(this::setControlMode);
        jbCmdZeroing.addActionListener(this::setZeroPoint);
        jbCmdResetZeroing.addActionListener(this::cancelZeroPoint);
        jbCmdCalculate.addActionListener(this::cmdCalculate);
        jbCmdSetGasCoefficient.addActionListener(this::setCoefficient);
        jcbBackgroundDataPool.addActionListener(this::changePoolState);
        jbSearch.addActionListener(this::testComPortSpeedsHandler);
        jbCmdCalculateZeroGas.addActionListener(this::calculateZeroGas);
        очиститьButton.addActionListener(event -> showRendered(session.clearStatus()));
        jtaStatus.setEditable(false);
        jtaStatus.setLineWrap(true);
        jtaStatus.setWrapStyleWord(true);

        this.addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent windowEvent) {
                log.info("Закрытие окна работы с расходомером:");
                session.closeForExit();
            }
        });

        if (prop != null && prop.getPortAcu10fd() != 0) {
            jcbComPortNumber.setSelectedIndex(prop.getPortAcu10fd());
        }

        if (prop != null && prop.getSpeedAcu10fd() != 0) {
            jcbComSpeed.setSelectedIndex(prop.getSpeedAcu10fd());
        }

        if (prop != null && prop.getFirstGasAcu10fd() != 0) {
            jcbFirstComponentName.setSelectedIndex(prop.getFirstGasAcu10fd());
        }

        if (prop != null && prop.getSecondGasAcu10fd() != 0) {
            jcbSecondComponentName.setSelectedIndex(prop.getSecondGasAcu10fd());
        }

        if (prop != null && prop.getFirstGasAcu10fdConcentration() != 0) {
            jsFirstComponentConcentration.setValue(prop.getFirstGasAcu10fdConcentration());
        }

        if (prop != null && prop.getSecondGasAcu10fdConcentration() != 0) {
            jsSecondComponentConcentration.setValue(prop.getSecondGasAcu10fdConcentration());
        }


    }

    private void changePoolState(ActionEvent actionEvent) {
        log.info("Change pool state");
        jcbBackgroundDataPool.setSelected(session.changePool(jcbBackgroundDataPool.isSelected()));
    }

    private void calculateZeroGas(ActionEvent actionEvent) {
        double conc1 = (Double) jsFirstComponentConcentration.getValue();
        jsSecondComponentConcentration.setValue(session.complementConcentration(conc1));
    }

    private void backgroundPool() {
        Acu10fdService.PollOutcome poll = session.poll();
        if (poll.clearPool()) {
            jcbBackgroundDataPool.setSelected(false);
        }
        if (poll.text() != null) {
            showRendered(poll.text());
        }
    }

    private void openPortActionHandler(ActionEvent actionEvent) {
        Acu10fdService.OpenOutcome opened = session.open(
                jcbComPortNumber.getSelectedIndex(),
                jcbComSpeed.getSelectedIndex(),
                jcbComBarity.getSelectedIndex());
        showRendered(opened.text());
        for (Acu10fdService.Notice notice : opened.notices()) {
            doErrorMessage(notice.message(), notice.title());
        }
    }

    private void closePortActionHandler(ActionEvent actionEvent) {
        Acu10fdService.CloseOutcome closed = session.close();
        if (closed.text() != null) {
            showRendered(closed.text());
        }
        if (closed.clearPool()) {
            jcbBackgroundDataPool.setSelected(false);
        }
    }

    private void cmdCalculate(ActionEvent actionEvent) {
        double conc1 = (Double) jsFirstComponentConcentration.getValue();
        double conc2 = (Double) jsSecondComponentConcentration.getValue();
        Acu10fdService.CalculateOutcome result = session.calculate(
                (String) jcbFirstComponentName.getSelectedItem(),
                conc1,
                jcbFirstComponentName.getSelectedIndex(),
                (String) jcbSecondComponentName.getSelectedItem(),
                conc2,
                jcbSecondComponentName.getSelectedIndex());
        if (!result.sumIsHundred()) {
            doErrorMessage("Сумма объемов должна быть 100", "Ошибка введённых данных!");
        }
        log.info("Calculated coefficient: " + result.coefficient());
        jtfCalculateResult.setText(String.valueOf(result.coefficient()));
    }

    private void setCoefficient(ActionEvent actionEvent) {
        try {
            session.setGasCoefficient();
        } catch (IllegalArgumentException e) {
            doErrorMessage(e.getMessage(), "Ошибочка");
        } catch (Exception e) {
            doErrorMessage(e.getMessage(), "Err");
            throw new RuntimeException(e);
        }
    }

    private void readInstantaneousFlow(ActionEvent actionEvent) {
        try {
            float result = session.readInstantaneousFlow();
            showStatus("Мгновенный расход: \n" + result);
        } catch (Exception e) {
            doErrorMessage(e.getMessage(), "Err");
            throw new RuntimeException(e);
        }
    }

    private void readCumulativeFlow(ActionEvent actionEvent) {
        try {
            float result = session.readCumulativeFlow();
            showStatus("Накопленный расход \n" + result);
        } catch (Exception e) {
            doErrorMessage(e.getMessage(), "Err");
            throw new RuntimeException(e);
        }
    }

    private void clearCumulativeFlow(ActionEvent actionEvent) {
        try {
            session.resetCumulativeFlow();
        } catch (Exception e) {
            doErrorMessage(e.getMessage(), "Err");
            throw new RuntimeException(e);
        }
        showStatus("Накопленный расход сброшен\n");
    }

    private void setControlMode(ActionEvent actionEvent) {
        try {
            if (jcbControlMode.getSelectedItem().equals(ControlMod.ANALOG.getName())) {
                log.info("Set " + ControlMod.ANALOG + " mode");
                session.setAnalogControlMode();
                showStatus("Установлен ANALOG режим работы\n");
            } else if (jcbControlMode.getSelectedItem().equals(ControlMod.DIGITAL.getName())) {
                log.info("Set " + ControlMod.DIGITAL + " mode");
                session.setDigitalControlMode();
                showStatus("Установлен DIGITAL режим работы\n");
            } else {
                doErrorMessage("Неизвестный тип работы", "Ошибка");
            }
        } catch (Exception e) {
            doErrorMessage(e.getMessage(), "Err");
            throw new RuntimeException(e);
        }
    }

    private void setZeroPoint(ActionEvent actionEvent) {
        log.info("Set zero point mode");
        try {
            session.setZeroPoint();
        } catch (Exception e) {
            doErrorMessage(e.getMessage(), "Err");
            throw new RuntimeException(e);
        }
        showStatus("Установлен нулевой уровень расхода\n");
    }

    private void cancelZeroPoint(ActionEvent actionEvent) {
        log.info("Cancel zero point mode");
        try {
            session.cancelZeroPoint();
        } catch (Exception e) {
            doErrorMessage(e.getMessage(), "Err");
            throw new RuntimeException(e);
        }
        showStatus("Отменён нулевой уровень расхода\n");
    }

    private void testComPortSpeedsHandler(ActionEvent actionEvent) {
        jbSearch.setEnabled(false);
        showStatus("Поиск скорости...\n");
        Thread worker = new Thread(() -> {
            try {
                Acu10fdService.SearchOutcome found = session.searchBaud();
                SwingUtilities.invokeLater(() -> applySearchOutcome(found));
            } catch (LinkageError error) {
                // Класс протокола не найден в classpath: приложение запущено из
                // устаревшей/неполной сборки. Не роняем EDT, объясняем причину.
                log.error("Не удалось загрузить классы протокола ACU10FD", error);
                SwingUtilities.invokeLater(() -> doErrorMessage(
                        "Не удалось загрузить классы протокола ACU10FD.\n"
                                + "Похоже, приложение запущено из устаревшей сборки.\n"
                                + "Пересоберите проект и перезапустите приложение.\n\n"
                                + error,
                        "Ошибка сборки"));
            } catch (RuntimeException error) {
                log.error("Ошибка поиска скорости ACU10FD", error);
                SwingUtilities.invokeLater(() -> doErrorMessage(
                        "Ошибка поиска скорости: " + error.getMessage(),
                        "Ошибка"));
            } finally {
                SwingUtilities.invokeLater(() -> jbSearch.setEnabled(true));
            }
        }, "acu10fd-baud-search");
        worker.setDaemon(true);
        worker.start();
    }

    private void applySearchOutcome(Acu10fdService.SearchOutcome found) {
        if (!found.portWasOpen()) {
            JOptionPane.showMessageDialog(this,
                    "Порт не открыт! Сначала откройте порт",
                    "Ошибка",
                    JOptionPane.ERROR_MESSAGE);
            return;
        }
        if (found.text() != null) {
            showRendered(found.text());
        }
        if (found.baud() > 0) {
            int index = findBaudRateIndex(found.baud());
            if (index >= 0) {
                jcbComSpeed.setSelectedIndex(index);
            }
            JOptionPane.showMessageDialog(this,
                    "Устройство найдено на скорости " + found.baud() + " бод",
                    "Успех",
                    JOptionPane.INFORMATION_MESSAGE);
        } else {
            JOptionPane.showMessageDialog(this,
                    "Не удалось определить скорость подключения",
                    "Ошибка",
                    JOptionPane.ERROR_MESSAGE);
        }
    }

    private int findBaudRateIndex(int baudRate) {
        for (int i = 0; i < jcbComSpeed.getItemCount(); i++) {
            String item = (String) jcbComSpeed.getItemAt(i);
            if (item.contains(String.valueOf(baudRate))) {
                return i;
            }
        }
        return -1;
    }

    private void showStatus(String text) {
        showRendered(session.show(text));
    }

    private void showRendered(String rendered) {
        jtaStatus.setText(rendered);
        jtaStatus.setCaretPosition(jtaStatus.getDocument().getLength());
    }

    private void doErrorMessage(String message, String title) {
        JOptionPane.showMessageDialog(null,
                message,
                title,
                JOptionPane.ERROR_MESSAGE);

    }

    private <T extends Enum<?>, U> void initComboBox(JComboBox<U> comboBox,
                                                     T[] values,
                                                     IntFunction<U> valueExtractor) {
        for (int i = 0; i < values.length; i++) {
            comboBox.addItem(valueExtractor.apply(i));
        }
    }

    private <T, U> void initComboBoxStrings(JComboBox<U> comboBox,
                                            List<T> values,
                                            IntFunction<U> valueExtractor) {

        for (int i = 0; i < values.size(); i++) {
            comboBox.addItem(valueExtractor.apply(i));
        }
    }

    private void updateComPortList() {
        jcbComPortNumber.removeAllItems();
        Acu10fdService.PortList ports = session.ports();
        for (String label : ports.labels()) {
            jcbComPortNumber.addItem(label);
        }
        if (ports.selectedIndex() >= 0) {
            jcbComPortNumber.setSelectedIndex(ports.selectedIndex());
        }
    }

    /**
     * Method generated by IntelliJ IDEA GUI Designer
     * >>> IMPORTANT!! <<<
     * DO NOT edit this method OR call it in your code!
     *
     * @noinspection ALL
     */
    private void $$$setupUI$$$() {
        createUIComponents();
        mainPane = new JPanel();
        mainPane.setLayout(new GridLayoutManager(14, 3, new Insets(0, 0, 0, 0), -1, -1));
        comConnection = new JPanel();
        comConnection.setLayout(new GridLayoutManager(10, 3, new Insets(0, 0, 0, 0), -1, -1));
        mainPane.add(comConnection, new GridConstraints(0, 0, 14, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_BOTH, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, null, null, new Dimension(400, -1), 0, false));
        jcbComPortNumber = new JComboBox();
        final DefaultComboBoxModel defaultComboBoxModel1 = new DefaultComboBoxModel();
        jcbComPortNumber.setModel(defaultComboBoxModel1);
        comConnection.add(jcbComPortNumber, new GridConstraints(0, 0, 1, 3, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        jcbComBarity = new JComboBox();
        comConnection.add(jcbComBarity, new GridConstraints(1, 0, 1, 3, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        jcbComSpeed = new JComboBox();
        comConnection.add(jcbComSpeed, new GridConstraints(2, 0, 1, 3, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        jbOpenComPort = new JButton();
        jbOpenComPort.setText("Открыть com-порт");
        comConnection.add(jbOpenComPort, new GridConstraints(3, 0, 1, 3, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        jbCloseComPort = new JButton();
        jbCloseComPort.setText("Закрыть com-порт");
        comConnection.add(jbCloseComPort, new GridConstraints(4, 0, 1, 3, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        jpnColorStatus = new JPanel();
        jpnColorStatus.setLayout(new GridLayoutManager(1, 1, new Insets(0, 0, 0, 0), -1, -1));
        comConnection.add(jpnColorStatus, new GridConstraints(9, 0, 1, 3, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_BOTH, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, null, null, null, 0, false));
        jlbStatus = new JLabel();
        jlbStatus.setText("Готов");
        jpnColorStatus.add(jlbStatus, new GridConstraints(0, 0, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_NONE, GridConstraints.SIZEPOLICY_FIXED, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        jcbControlMode = new JComboBox();
        jcbControlMode.setEnabled(false);
        comConnection.add(jcbControlMode, new GridConstraints(6, 0, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        jbCmdSetControlMode = new JButton();
        jbCmdSetControlMode.setEnabled(false);
        jbCmdSetControlMode.setText("Задать режим управления");
        comConnection.add(jbCmdSetControlMode, new GridConstraints(6, 2, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        jbSearch = new JButton();
        jbSearch.setText("Поиск устройства (определение скорости)");
        comConnection.add(jbSearch, new GridConstraints(5, 0, 1, 3, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        jtaStatusScroll = new JScrollPane();
        comConnection.add(jtaStatusScroll, new GridConstraints(7, 0, 1, 3, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_BOTH, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_WANT_GROW, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_WANT_GROW, null, null, null, 0, false));
        jtaStatus = new JTextArea();
        jtaStatusScroll.setViewportView(jtaStatus);
        очиститьButton = new JButton();
        очиститьButton.setText("Очистить");
        comConnection.add(очиститьButton, new GridConstraints(8, 0, 1, 3, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        jbCmdReadInstantFlow = new JButton();
        jbCmdReadInstantFlow.setText("Считать мгновенный расход");
        mainPane.add(jbCmdReadInstantFlow, new GridConstraints(0, 1, 1, 2, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        jbCmdReadCumulativeFlow = new JButton();
        jbCmdReadCumulativeFlow.setText("Считать накопленный расход");
        mainPane.add(jbCmdReadCumulativeFlow, new GridConstraints(1, 1, 1, 2, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        jbCmdResetCumulativeFlow = new JButton();
        jbCmdResetCumulativeFlow.setText("Сбросить накопленный расход");
        mainPane.add(jbCmdResetCumulativeFlow, new GridConstraints(2, 1, 2, 2, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        jspTargetFlow = new JSpinner();
        jspTargetFlow.setEnabled(false);
        mainPane.add(jspTargetFlow, new GridConstraints(4, 1, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_WANT_GROW, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        jbCmdSetFlow = new JButton();
        jbCmdSetFlow.setEnabled(false);
        jbCmdSetFlow.setText("Задать расход");
        mainPane.add(jbCmdSetFlow, new GridConstraints(4, 2, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        jbCmdZeroing = new JButton();
        jbCmdZeroing.setText("Калибровка нуля");
        mainPane.add(jbCmdZeroing, new GridConstraints(5, 1, 3, 2, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        jbCmdResetZeroing = new JButton();
        jbCmdResetZeroing.setText("Отмена калибровки нуля");
        mainPane.add(jbCmdResetZeroing, new GridConstraints(9, 1, 1, 2, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        final JPanel panel1 = new JPanel();
        panel1.setLayout(new GridLayoutManager(1, 2, new Insets(0, 0, 0, 0), -1, -1));
        mainPane.add(panel1, new GridConstraints(10, 1, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_BOTH, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, null, null, null, 0, false));
        componentA = new JPanel();
        componentA.setLayout(new GridLayoutManager(3, 1, new Insets(0, 0, 0, 0), -1, -1));
        panel1.add(componentA, new GridConstraints(0, 0, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_BOTH, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, null, null, null, 0, false));
        jcbFirstComponentName = new JComboBox();
        componentA.add(jcbFirstComponentName, new GridConstraints(1, 0, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        componentA.add(jsFirstComponentConcentration, new GridConstraints(2, 0, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_WANT_GROW, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        final JLabel label1 = new JLabel();
        label1.setText("Первый компонент");
        componentA.add(label1, new GridConstraints(0, 0, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_NONE, GridConstraints.SIZEPOLICY_FIXED, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        final JPanel panel2 = new JPanel();
        panel2.setLayout(new GridLayoutManager(3, 2, new Insets(0, 0, 0, 0), -1, -1));
        panel1.add(panel2, new GridConstraints(0, 1, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_BOTH, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, null, null, null, 0, false));
        jcbSecondComponentName = new JComboBox();
        panel2.add(jcbSecondComponentName, new GridConstraints(1, 0, 1, 2, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        panel2.add(jsSecondComponentConcentration, new GridConstraints(2, 1, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_WANT_GROW, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        final JLabel label2 = new JLabel();
        label2.setText("Второй компонент");
        panel2.add(label2, new GridConstraints(0, 0, 1, 2, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_NONE, GridConstraints.SIZEPOLICY_FIXED, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        jbCmdCalculateZeroGas = new JButton();
        jbCmdCalculateZeroGas.setText("Вычислить");
        panel2.add(jbCmdCalculateZeroGas, new GridConstraints(2, 0, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        jcbBackgroundDataPool = new JCheckBox();
        jcbBackgroundDataPool.setText("Фоновый опрос данных");
        mainPane.add(jcbBackgroundDataPool, new GridConstraints(11, 1, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_NONE, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        final JPanel panel3 = new JPanel();
        panel3.setLayout(new GridLayoutManager(2, 1, new Insets(0, 0, 0, 0), -1, -1));
        mainPane.add(panel3, new GridConstraints(10, 2, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_BOTH, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, null, null, null, 0, false));
        final JPanel panel4 = new JPanel();
        panel4.setLayout(new GridLayoutManager(2, 1, new Insets(0, 0, 0, 0), -1, -1));
        panel3.add(panel4, new GridConstraints(0, 0, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_BOTH, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, null, null, null, 0, false));
        jbCmdCalculate = new JButton();
        jbCmdCalculate.setText("Рассчитать");
        panel4.add(jbCmdCalculate, new GridConstraints(0, 0, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        jtfCalculateResult = new JTextField();
        jtfCalculateResult.setEditable(false);
        jtfCalculateResult.setEnabled(true);
        panel4.add(jtfCalculateResult, new GridConstraints(1, 0, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_WANT_GROW, GridConstraints.SIZEPOLICY_FIXED, null, new Dimension(150, -1), null, 0, false));
        final JPanel panel5 = new JPanel();
        panel5.setLayout(new GridLayoutManager(1, 1, new Insets(0, 0, 0, 0), -1, -1));
        panel3.add(panel5, new GridConstraints(1, 0, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_BOTH, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, null, null, null, 0, false));
        jbCmdSetGasCoefficient = new JButton();
        jbCmdSetGasCoefficient.setText("Задать");
        panel5.add(jbCmdSetGasCoefficient, new GridConstraints(0, 0, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
    }

    /**
     * @noinspection ALL
     */
    public JComponent $$$getRootComponent$$$() {
        return mainPane;
    }

    @Override
    public void renderData() {
        backgroundPool();
    }

    @Override
    public boolean isEnable() {
        return true;
    }


    private void createUIComponents() {
        //jsFirstComponentConcentration = new JSpinner();
        jsFirstComponentConcentration = new DecimalSpinner(95.6, 0.0, 100.0, 0.1);
        jsSecondComponentConcentration = new DecimalSpinner(4.4, 0.0, 100.0, 0.1);
    }

}
