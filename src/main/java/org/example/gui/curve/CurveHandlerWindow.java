package org.example.gui.curve;

import com.fazecast.jSerialComm.SerialPort;
import com.intellij.uiDesigner.core.GridConstraints;
import com.intellij.uiDesigner.core.GridLayoutManager;
import com.intellij.uiDesigner.core.Spacer;
import lombok.extern.slf4j.Slf4j;
import org.example.gui.Rendeble;
import org.example.core.curve.CurveData;
import org.example.core.curve.CurveDataTypes;
import org.example.core.curve.CurveDeviceCommander;
import org.example.core.curve.CurveMetaData;
import org.example.core.curve.CurveStorage;
import org.example.core.curve.StateWords;
import org.example.core.curve.file.CurveFileAccessException;
import org.example.core.curve.file.CurveFileSerializationException;
import org.example.core.curve.file.FileHandler;
import org.example.core.curve.file.Serialization;
import org.example.core.curve.math.CalculatedCurveData;
import org.example.core.curve.math.Calculator;
import org.example.core.curve.math.CurveCalculationException;
import org.example.core.curve.file.CurveFileAccessException;
import org.example.core.curve.file.CurveFileSerializationException;
import org.example.core.curve.file.FileHandler;
import org.example.core.curve.file.Serialization;
import org.example.core.curve.math.CalculatedCurveData;
import org.example.core.curve.math.Calculator;
import org.example.core.curve.math.CurveCalculationException;
import org.example.transport.serial.BaudRatesList;
import org.example.transport.serial.ParityList;
import org.example.core.utilites.ListenerUtils;
import org.example.services.utilites.MyUtilities;
import org.example.services.properties.MyProperties;
import org.jfree.chart.ChartFactory;
import org.jfree.chart.ChartPanel;
import org.jfree.chart.JFreeChart;
import org.jfree.chart.plot.XYPlot;
import org.jfree.chart.renderer.xy.XYLineAndShapeRenderer;
import org.jfree.data.xy.XYDataset;
import org.jfree.data.xy.XYSeries;
import org.jfree.data.xy.XYSeriesCollection;

import javax.swing.*;
import javax.swing.filechooser.FileNameExtensionFilter;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.awt.event.ActionEvent;
import java.io.*;
import java.net.ConnectException;
import java.util.*;
import java.util.List;
import java.util.function.Function;
import java.util.function.IntFunction;

@Slf4j
public class CurveHandlerWindow extends JFrame implements Rendeble {
    private final FileHandler fileHandler;
    private final MyProperties prop;
    private final Serialization ser = new Serialization();
    private final Calculator calc = new Calculator();
    private JPanel comConnection;
    private JComboBox jcbComPortNumber;
    private JComboBox jcbComBarity;
    private JComboBox jcbComSpeed;
    private JButton jbOpenComPort;
    private JTable jtbFromFilePreview;
    private JPanel jpnGraph;
    private JButton jbtSelectFile;
    private JPanel mainPane;
    private JPanel fileSelect;
    private JLabel jlbSelectedFile;
    private JTextField jtfFromFileCurveName;
    private JTextField jtfFromFileSerialNumber;
    private JTextField jtfFromFilePointLimit;
    private JComboBox jcbFromFileCurveFormat;
    private JTextField jtfFromFileTermCoef;
    private JTextField jtfFromFileNumbeCounts;
    private JButton jbCloseComPort;
    private JPanel jpFileSave;
    private JComboBox jcbFileExtensionForSave;
    private JButton jbtSaveFile;
    private JComboBox jcbMemoryAddres;
    private JComboBox jcbFileSourceForWrite;
    private JButton jbtWrite;
    private JPanel jpFileWrite;
    private JTextField jtfKelvinMeasured;
    private JTextField jtfVoltsMeasured;
    private JButton jbtCalculate;
    private JPanel jpEditGraph;
    private JPanel jpGraphActions;
    private JButton jbtClearGraph;
    private JButton jbtAddPolyFromFile;
    private JButton jbtAddPolyCalculated;
    private JTextField jtfCalculatedCurveName;
    private JTextField jtfCalculatedSerialNumber;
    private JLabel jlpCalculatedPointLimit;
    private JTextField jtfCalculatedPointLimit;
    private JComboBox jcbCalculatedCurveFormat;
    private JTextField jtfCalculatedTermCoef;
    private JTextField jtfCalculatedNumbeCounts;
    private JTable jtbCalculatedPreview;
    private JLabel jlbSavedFile;
    private JPanel jpnColorStatus;
    private JLabel jlbStatus;
    private JPanel jpDataTranserProggres;
    private JProgressBar jpbCommandSending;
    private JLabel jlbNearestPoint;
    private JLabel jlbAddingVolts;
    private JTabbedPane jtpFilePreview;
    private JPanel jpFromFileCurvePreview;
    private JPanel jpFromFileCurveInformation;
    private JPanel jpFromFileCurveName;
    private JPanel jpFromFileSerialNumber;
    private JPanel jpFromFilePointLimit;
    private JPanel jpFromFileCurveFormat;
    private JPanel jpFromFileTemperatCoeff;
    private JLabel jlbFromFileTermCoef;
    private JPanel jpFromFileNumberOfBreakpoints;
    private JLabel jlbFromFileNumbeCounts;
    private JPanel jpFromFileTable;
    private JScrollPane jspFromFileTable;
    private JPanel jpCalculatedCurvePreview;
    private JPanel jpCalculatedCurveInformation;
    private JLabel jlbCalculatedCurveName;
    private JLabel jlbCalculatedSerialNumber;
    private JLabel jlbCalculatedCurveFormat;
    private JLabel jlbCalculatedTermCoef;
    private JLabel jlbCalculatedNumbeCounts;
    private JPanel jpCalculatedTable;
    private JPanel jpFromDeviceCurvePreview;
    private JPanel jpCurveInformationSelected;
    private JPanel jpFromDeviceTable;
    private JTabbedPane tabbedPane1;
    private JScrollPane jspReadetNamesStandartCurves;
    private JScrollPane jspReadetNamesUsersCurves;
    private JTextField jtfFromDeviceCurveName;
    private JTextField jtfFromDeviceSerialNumber;
    private JTextField jtfFromDevicePointLimit;
    private JComboBox jcbFromDeviceCurveFormat;
    private JTextField jtfFromDeviceTermCoef;
    private JTextField jtfFromDeviceNumbeCounts;
    private JTable jtbFromDevicePreview;
    private JLabel jlbFromFileCurveName;
    private JLabel jlbFromFileSerialNumber;
    private JLabel jlbFromFilePointLimit;
    private JLabel jlbFromFileCurveFormat;
    private JPanel jtpFromFileCurvePreview;
    private JPanel jtpCalculatedCurvePreview;
    private JPanel jpnCalculatedCurveName;
    private JPanel jpCalculatedSerialNumber;
    private JPanel jpCalculatedPointLimit;
    private JPanel jpCalculatedCurveFormat;
    private JPanel jpCalculatedTemperatCoeff;
    private JPanel jpCalculatedNumberOfBreakpoints;
    private JScrollPane jspCalculatedTable;
    private JPanel jtpFromDeviceCurvePreview;
    private JPanel jpFromDeviceCurveName;
    private JLabel jlbFromDeviceCurveName;
    private JPanel jpFromDeviceSerialNumber;
    private JLabel jlbFromDeviceSerialNumber;
    private JPanel jpFromDevicePointLimit;
    private JLabel jlbFromDevicePointLimit;
    private JPanel jpFromDeviceCurveFormat;
    private JLabel jlbFromDeviceCurveFormat;
    private JPanel jpFromDeviceTemperatCoeff;
    private JLabel jlbFromDeviceTermCoef;
    private JPanel jpFromDeviceNumberOfBreakpoints;
    private JLabel jlbFromDeviceNumbeCounts;
    private JScrollPane jspFromDeviceTable;
    private JPanel jpnSelectedFile;
    private JScrollPane jspSelectedFile;
    private JPanel jpnSavedFile;
    private JScrollPane jspSavedFile;
    private JComboBox jcbFileSourceForSave;
    private JComboBox jcbFileSourceForCalc;
    private JButton jbtAddPolyFromDevice;
    private JButton jbCmdSleep;
    private JButton jbCmdWakeUp;
    private JButton jbCmdGetState;
    private XYSeries fromFileSeries = new XYSeries("From File");
    private XYSeries calculatedSeries = new XYSeries("Calculated");
    private XYSeries fromDeviceSeries = new XYSeries("From Device");
    private XYSeriesCollection dataset = new XYSeriesCollection();
    private JFreeChart chart;
    private ChartPanel chartPanel;
    private CurveStorage curveStorage = new CurveStorage();
    private ArrayList<CurveMetaData> curveMetaDtataInDeviceList = new ArrayList<>();
    private final Map<JButton, CurveMetaData> buttonCurveMap = new HashMap<>();
    private JPanel curvesContainerStandart; // ╨Ъ╨╛╨╜╤В╨╡╨╣╨╜╨╡╤А ╨┤╨╗╤П ╨║╨╜╨╛╨┐╨╛╨║
    private JPanel curvesContainerUsers; // ╨Ъ╨╛╨╜╤В╨╡╨╣╨╜╨╡╤А ╨┤╨╗╤П ╨║╨╜╨╛╨┐╨╛╨║
    private final ArrayList<CurveMetaData> curveMetaDataInDeviceList = new ArrayList<>();
    private SerialPort comPort = null;
    private StateWords currentState = StateWords.S04;


    public CurveHandlerWindow(MyProperties prop) {

        $$$setupUI$$$();
        fileHandler = new FileHandler();
        this.prop = prop;
        setContentPane(mainPane);

        curvesContainerStandart = new JPanel();
        curvesContainerStandart.setLayout(new BoxLayout(curvesContainerStandart, BoxLayout.Y_AXIS));
        jspReadetNamesStandartCurves.setViewportView(curvesContainerStandart);

        curvesContainerUsers = new JPanel();
        curvesContainerUsers.setLayout(new BoxLayout(curvesContainerUsers, BoxLayout.Y_AXIS));
        jspReadetNamesUsersCurves.setViewportView(curvesContainerUsers);
        updateComPortList();
        //╨Ч╨░╨┐╨╛╨╗╨╜╨╡╨╜╨╕╨╡ ╨┐╨╛╨╗╨╡╨╣ ╨║╨╛╨╝╨▒╨╛-╨▒╨╛╨║╤Б╨╛╨▓
        initComboBox(jcbComBarity,
                ParityList.values(),
                i -> String.valueOf(ParityList.getNameLikeArray(i)));

        initComboBox(jcbComSpeed,
                BaudRatesList.values(),
                i -> String.valueOf(BaudRatesList.getNameLikeArray(i)));


        jbtSelectFile.addActionListener(this::handleFileSelection);
        jbtClearGraph.addActionListener(this::clearGraph);
        jbtAddPolyFromFile.addActionListener(this::paintPolyFromFile);
        jbtAddPolyCalculated.addActionListener(this::paintCalculatedPoly);
        jbtAddPolyFromDevice.addActionListener(this::paintPolyFromDevice);

        jbtCalculate.addActionListener(this::calculateActionHandler);
        jbOpenComPort.addActionListener(this::openPortActionHandler);
        jbCloseComPort.addActionListener(this::closePortActionHandler);
        jbCmdGetState.addActionListener(this::getStateCmdActionHandler);
        jbCmdSleep.addActionListener(this::sleepCmdActionHandler);
        jbCmdWakeUp.addActionListener(this::wakeCmdActionHandler);

        jbtWrite.addActionListener(this::writeInDeviceHandler);

        ListenerUtils.addDocumentListener(jtfCalculatedCurveName, this::updateOnEditeCurveName);
        ListenerUtils.addKeyListener(jtfCalculatedCurveName, this::updateOnEnterCurveName);

        ListenerUtils.addDocumentListener(jtfCalculatedSerialNumber, this::updateOnEditeCurveSerialNumber);
        ListenerUtils.addKeyListener(jtfCalculatedSerialNumber, this::updateOnEnterCurveSerialNumber);

        ListenerUtils.addDocumentListener(jtfCalculatedPointLimit, this::updateOnEditeCurvePointsLimit);
        ListenerUtils.addKeyListener(jtfCalculatedPointLimit, this::updateOnEnterCurvePointsLimit);

        jcbCalculatedCurveFormat.addActionListener(this::updateOnEditeCurveFormat);

        ListenerUtils.addDocumentListener(jtfCalculatedTermCoef, this::updateOnEditeCurveTermKoefType);
        ListenerUtils.addKeyListener(jtfCalculatedTermCoef, this::updateOnEnterCurveTermKoefType);

        ListenerUtils.addDocumentListener(jtfCalculatedNumbeCounts, this::updateOnEditeCurvePointsCount);
        ListenerUtils.addKeyListener(jtfCalculatedNumbeCounts, this::updateOnEnterCurvePointsCount);

        jbtSaveFile.addActionListener(this::saveFileActionHandler);
        fillCurveFormats();
        fillSomeGuiElements();
        initChart();
    }


    private void openPortActionHandler(ActionEvent actionEvent) {
        Integer selectedBaudRate = null;
        Integer selectedParity = null;

        jlbStatus.setText("╨Ю╤В╨║╤А╤Л╨▓╨░╤О");
        if (comPort != null) {
            if (comPort.isOpen()) {
                comPort.closePort();
                jlbStatus.setText("╨Я╨╡╤А╨╡╨╛╤В╨║╤А╤Л╨▓╨░╤О...");
            }
        }
        try {
            // ╨Я╨╛╨╗╤Г╤З╨░╨╡╨╝ ╨▓╤Л╨▒╤А╨░╨╜╨╜╤Л╨╡ ╨┐╨░╤А╨░╨╝╨╡╤В╤А╤Л
            selectedBaudRate = BaudRatesList.getNameLikeArray(jcbComSpeed.getSelectedIndex());
            log.info("SelectedBaudRate = " + selectedBaudRate);
            selectedParity = ParityList.getValueKikeArray(jcbComBarity.getSelectedIndex());
            log.info("SelectedParity = " + selectedParity);

            SerialPort[] ports = SerialPort.getCommPorts();
            if (ports.length == 0 || jcbComPortNumber.getSelectedIndex() >= ports.length) {
                jlbStatus.setText("╨Т╤Л╨▒╤А╨░╨╜╨╜╤Л╨╣ ╨┐╨╛╤А╤В ╨╜╨╡ ╨╜╨░╨╣╨┤╨╡╨╜ ╨▓ ╤Б╨╕╤Б╤В╨╡╨╝╨╡ ╨╛.╨╛");
                return;
            }

            comPort = ports[jcbComPortNumber.getSelectedIndex()];
            if (comPort == null) {
                jlbStatus.setText("╨Т╤Л╨▒╤А╨░╨╜╨╜╤Л╨╣ ╨┐╨╛╤А╤В ╨╛╨║╨░╨╖╨░╨╗╤Б╤П null");
                return;
            }
        } catch (Exception e) {
            jlbStatus.setText("╨Ю╤И╨╕╨▒╨║╨░ ╤А╨░╨╖╨▒╨╛╤А╨░ ╨┐╨░╤А╨░╨╝╨╡╤В╤А╨╛╨▓");
            log.error("╨Ю╤И╨╕╨▒╨║╨░ ╤А╨░╨╖╨▒╨╛╤А╨░ ╨┐╨░╤А╨░╨╝╨╡╤В╤А╨╛╨▓", e);
            JOptionPane.showMessageDialog(
                    null,
                    "╨Ю╤И╨╕╨▒╨║╨░ ╤А╨░╨╖╨▒╨╛╤А╨░ ╨┐╨░╤А╨░╨╝╨╡╤В╤А╨╛╨▓: " + e.getMessage(),
                    "╨Ю╤И╨╕╨▒╨║╨░ ╤А╨░╨╖╨▒╨╛╤А╨░ ╨┐╨░╤А╨░╨╝╨╡╤В╤А╨╛╨▓",
                    JOptionPane.ERROR_MESSAGE
            );
        }
        try {
            // ╨Я╤А╨╛╨▓╨╡╤А╨║╨░ ╨╜╨░ ╨╖╨░╨┐╨╛╨╗╨╜╨╡╨╜╨╜╨╛╤Б╤В╤М
            if (selectedBaudRate == null || selectedParity == null || comPort == null) {
                throw new IllegalArgumentException("╨Э╨╡ ╨▓╤Б╨╡ ╨┐╨░╤А╨░╨╝╨╡╤В╤А╤Л ╨┐╨╛╤А╤В╨░ ╨▓╤Л╨▒╤А╨░╨╜╤Л");
            }


            // ╨г╤Б╤В╨░╨╜╨░╨▓╨╗╨╕╨▓╨░╨╡╨╝ ╨┐╨░╤А╨░╨╝╨╡╤В╤А╤Л ╤Б╨╛╨╡╨┤╨╕╨╜╨╡╨╜╨╕╤П
            comPort.setComPortParameters(
                    selectedBaudRate,  // ╨б╨║╨╛╤А╨╛╤Б╤В╤М
                    8,                               // ╨С╨╕╤В╤Л ╨┤╨░╨╜╨╜╤Л╤Е (╤Д╨╕╨║╤Б╨╕╤А╨╛╨▓╨░╨╜╨╛)
                    SerialPort.ONE_STOP_BIT,         // ╨б╤В╨╛╨┐-╨▒╨╕╤В╤Л (╤Д╨╕╨║╤Б╨╕╤А╨╛╨▓╨░╨╜╨╛)
                    selectedParity       // ╨з╨╡╤В╨╜╨╛╤Б╤В╤М
            );

            // ╨г╤Б╤В╨░╨╜╨░╨▓╨╗╨╕╨▓╨░╨╡╨╝ ╤В╨░╨╣╨╝╨░╤Г╤В╤Л (╨╖╨╜╨░╤З╨╡╨╜╨╕╤П ╨┐╨╛ ╤Г╨╝╨╛╨╗╤З╨░╨╜╨╕╤О)
            int readTimeout = 80;  // 1 ╤Б╨╡╨║╤Г╨╜╨┤╨░
            int writeTimeout = 120;  // 1 ╤Б╨╡╨║╤Г╨╜╨┤╨░
            comPort.setComPortTimeouts(
                    SerialPort.TIMEOUT_NONBLOCKING,
                    readTimeout,
                    writeTimeout
            );

            // ╨Ю╤В╨║╤А╤Л╨▓╨░╨╡╨╝ ╨┐╨╛╤А╤В
            boolean opened = comPort.openPort(readTimeout);

            if (opened) {
                jlbStatus.setText("╨Я╨╛╤А╤В " + comPort.getDescriptivePortName() + " ╨╛╤В╨║╤А╤Л╤В");
            } else {
                doErrorMessage("╨Э╨╡ ╤Г╨┤╨░╨╗╨╛╤Б╤М ╨╛╤В╨║╤А╤Л╤В╤М ╨┐╨╛╤А╤В. ╨Ъ╨╛╨┤ ╨╛╤И╨╕╨▒╨║╨╕: " + comPort.getLastErrorCode(), "╨в╨░╨║╨╛╨╡ ╨╕╨╜╨╛╨│╨┤╨░ ╤Б╨╗╤Г╤З╨░╨╡╤В╤Б╤П...");
                throw new ConnectException("╨Э╨╡ ╤Г╨┤╨░╨╗╨╛╤Б╤М ╨╛╤В╨║╤А╤Л╤В╤М ╨┐╨╛╤А╤В. ╨Ъ╨╛╨┤ ╨╛╤И╨╕╨▒╨║╨╕: " + comPort.getLastErrorCode());
            }

        } catch (Exception e) {
            jlbStatus.setText("╨Ю╤И╨╕╨▒╨║╨░ ╨╛╤В╨║╤А╤Л╤В╨╕╤П ╨┐╨╛╤А╤В╨░");
            log.error("╨Ю╤И╨╕╨▒╨║╨░ ╨┐╤А╨╕ ╨╛╤В╨║╤А╤Л╤В╨╕╨╕ COM-╨┐╨╛╤А╤В╨░", e);
            doErrorMessage("╨Ю╤И╨╕╨▒╨║╨░ ╨╛╤В╨║╤А╤Л╤В╨╕╤П ╨┐╨╛╤А╤В╨░:" + e.getMessage(), "╨в╨░╨║╨╛╨╡ ╨╕╨╜╨╛╨│╨┤╨░ ╤Б╨╗╤Г╤З╨░╨╡╤В╤Б╤П...");
        }


        jlbStatus.setText(checkDeviceConnection());
        getStateCmdActionHandler(null);
        getListOfCurvesInDevice();

    }

    private void closePortActionHandler(ActionEvent actionEvent) {
        if (comPort != null && comPort.isOpen()) {
            comPort.closePort();
            jlbStatus.setText("╨Я╨╛╤А╤В ╨╖╨░╨║╤А╤Л╤В");
        }
    }

    private String checkDeviceConnection() {
        if (comPort != null && comPort.isOpen()) {
            CurveDeviceCommander curveDeviceCommander = new CurveDeviceCommander(comPort);
            String status = curveDeviceCommander.pingDevice();
            jlbStatus.setText(status);
            return status;
        } else {
            return "╨Ю╤И╨╕╨▒╨║╨░ 001. ╨Я╨╛╤А╤В ╨╜╨╡ ╨╛╤В╨║╤А╤Л╤В.";
        }
    }

    private void getStateCmdActionHandler(ActionEvent actionEvent) {
        if (comPort != null && comPort.isOpen()) {
            CurveDeviceCommander curveDeviceCommander = new CurveDeviceCommander(comPort);
            StateWords status = null;
            try {
                status = curveDeviceCommander.getState();
            } catch (Exception e) {
                doErrorMessage("╨Ю╤И╨╕╨▒╨║╨░ ╨┐╤А╨╕ ╨╖╨░╨┐╤А╨╛╤Б╨╡ ╤Б╨╛╤Б╤В╨╛╤П╨╜╨╕╤П ╨┐╤А╨╕╨▒╨╛╤А╨░:"+e.getMessage(), "╨Ю╤И╨╕╨▒╨║╨░ ╨╖╨░╨┐╤А╨╛╤Б╨░ ╤Б╨╛╤Б╤В╨╛╤П╨╜╨╕╤П");
                jlbStatus.setText("╨Ю╤И╨╕╨▒╨║╨░ ╨┐╤А╨╕ ╨╖╨░╨┐╤А╨╛╤Б╨╡ ╤Б╨╛╤Б╤В╨╛╤П╨╜╨╕╤П ╨┐╤А╨╕╨▒╨╛╤А╨░:"+e.getMessage());
            }
            currentState = status;
            jlbStatus.setText("╨в╨╡╨║╤Г╤Й╨╡╨╡ ╤Б╨╛╤Б╤В╨╛╤П╨╜╨╕╨╡ ╨┐╤А╨╕╨▒╨╛╤А╨░: " + status.getName());
        } else {
            doErrorMessage("╨Ю╤И╨╕╨▒╨║╨░. ╨Я╨╛╤А╤В ╨╜╨╡ ╨╕╨╜╨╕╤Ж╨╕╨░╨╗╨╕╨╖╨╕╤А╨╛╨▓╨░╨╜." , "╨Ю╤И╨╕╨▒╨║╨░ ╨╖╨░╨┐╤А╨╛╤Б╨░ ╤Б╨╛╤Б╤В╨╛╤П╨╜╨╕╤П");
            jlbStatus.setText( "╨Ю╤И╨╕╨▒╨║╨░ 001. ╨Я╨╛╤А╤В ╨╜╨╡ ╨╛╤В╨║╤А╤Л╤В.");
        }
    }

    private void sleepCmdActionHandler(ActionEvent actionEvent) {
        if (comPort != null && comPort.isOpen()) {
            CurveDeviceCommander curveDeviceCommander = new CurveDeviceCommander(comPort);
            try {
                curveDeviceCommander.sendSleep();
            } catch (Exception e) {
                doErrorMessage("╨Ю╤И╨╕╨▒╨║╨░ ╨┐╤А╨╕ ╨╛╤В╨┐╤А╨░╨▓╨║╨╡ ╨║╨╛╨╝╨░╨╜╨┤╤Л SLEEP ╨┐╤А╨╕╨▒╨╛╤А╨░:"+e.getMessage(), "╨Ю╤И╨╕╨▒╨║╨░ ╨╛╤В╨┐╤А╨░╨▓╨║╨╕ ╨║╨╛╨╝╨░╨╜╨┤╤Л");
                jlbStatus.setText("╨Ю╤И╨╕╨▒╨║╨░ ╨┐╤А╨╕ ╨╛╤В╨┐╤А╨░╨▓╨║╨╡ ╨║╨╛╨╝╨░╨╜╨┤╤Л SLEEP ╨┐╤А╨╕╨▒╨╛╤А╨░:"+e.getMessage());
            }
            jlbStatus.setText("╨Ю╤В╨┐╤А╨░╨▓╨╗╨╡╨╜╨░ ╨║╨╛╨╝╨░╨╜╨┤╨░ SLEEP");
            getStateCmdActionHandler(null);
        } else {
            doErrorMessage("╨Ю╤И╨╕╨▒╨║╨░. ╨Я╨╛╤А╤В ╨╜╨╡ ╨╕╨╜╨╕╤Ж╨╕╨░╨╗╨╕╨╖╨╕╤А╨╛╨▓╨░╨╜." , "╨Ю╤И╨╕╨▒╨║╨░ ╨╛╤В╨┐╤А╨░╨▓╨║╨╕ SLEEP");
            jlbStatus.setText( "╨Ю╤И╨╕╨▒╨║╨░ 001. ╨Я╨╛╤А╤В ╨╜╨╡ ╨╛╤В╨║╤А╤Л╤В.");
        }
    }

    private void wakeCmdActionHandler(ActionEvent actionEvent) {
        if (comPort != null && comPort.isOpen()) {
            CurveDeviceCommander curveDeviceCommander = new CurveDeviceCommander(comPort);
            try {
                curveDeviceCommander.sendWakeUp();
            } catch (Exception e) {
                doErrorMessage("╨Ю╤И╨╕╨▒╨║╨░ ╨┐╤А╨╕ ╨╛╤В╨┐╤А╨░╨▓╨║╨╡ ╨║╨╛╨╝╨░╨╜╨┤╤Л WAKEUP ╨┐╤А╨╕╨▒╨╛╤А╨░:"+e.getMessage(), "╨Ю╤И╨╕╨▒╨║╨░ ╨╛╤В╨┐╤А╨░╨▓╨║╨╕ ╨║╨╛╨╝╨░╨╜╨┤╤Л");
                jlbStatus.setText("╨Ю╤И╨╕╨▒╨║╨░ ╨┐╤А╨╕ ╨╛╤В╨┐╤А╨░╨▓╨║╨╡ ╨║╨╛╨╝╨░╨╜╨┤╤Л WAKEUP ╨┐╤А╨╕╨▒╨╛╤А╨░:"+e.getMessage());
            }
            jlbStatus.setText("╨Ю╤В╨┐╤А╨░╨▓╨╗╨╡╨╜╨░ ╨║╨╛╨╝╨░╨╜╨┤╨░ WAKEUP");
            getStateCmdActionHandler(null);
        } else {
            doErrorMessage("╨Ю╤И╨╕╨▒╨║╨░. ╨Я╨╛╤А╤В ╨╜╨╡ ╨╕╨╜╨╕╤Ж╨╕╨░╨╗╨╕╨╖╨╕╤А╨╛╨▓╨░╨╜." , "╨Ю╤И╨╕╨▒╨║╨░ ╨╛╤В╨┐╤А╨░╨▓╨║╨╕ WAKEUP");
            jlbStatus.setText( "╨Ю╤И╨╕╨▒╨║╨░ 001. ╨Я╨╛╤А╤В ╨╜╨╡ ╨╛╤В╨║╤А╤Л╤В.");
        }
    }
    private String getListOfCurvesInDevice() {
        log.debug("╨Э╨░╤З╨╕╨╜╨░╤О ╨╛╤В╨╛╨▒╤А╨░╨╢╨╡╨╜╨╕╨╡ ╤Б╨┐╨╕╤Б╨║╨░ ╨║╤А╨╕╨▓╤Л╤Е");

        // ╨Э╨░╤Б╤В╤А╨╛╨╣╨║╨░ ╨┐╤А╨╛╨│╤А╨╡╤Б╤Б-╨▒╨░╤А╨░
        jpDataTranserProggres.setVisible(true);
        jpbCommandSending.setValue(0);
        jpbCommandSending.setStringPainted(true);

        new Thread(() -> {
            try {
                CurveDeviceCommander curveDeviceCommander = new CurveDeviceCommander(comPort);

                final ArrayList<CurveMetaData> resultHolder = curveDeviceCommander.getListOfCurvesInDevice(progress -> {
                    SwingUtilities.invokeLater(() -> {
                        jpbCommandSending.setValue(progress);
                        jlbStatus.setText("╨з╤В╨╡╨╜╨╕╨╡... " + progress + "%");
                        log.error("╨з╤В╨╡╨╜╨╕╨╡... " + progress + "%");
                    });
                });

                SwingUtilities.invokeLater(() -> {
                    jlbStatus.setText("╨б╤З╨╕╤В╤Л╨▓╨░╨╜╨╕╨╡ ╨╖╨░╨▓╨╡╤А╤И╨╡╨╜╨╛ ╤Г╤Б╨┐╨╡╤И╨╜╨╛!");
                    jpbCommandSending.setValue(100);
                    log.warn("╨Т ╨║╨╛╨╗╨╗╨╡╨║╤Ж╨╕╨╕ " + resultHolder.size());

                    curvesContainerUsers.removeAll();
                    curvesContainerStandart.removeAll();
                    // ╨Ф╨╛╨▒╨░╨▓╨╗╤П╨╡╨╝ ╨║╨╜╨╛╨┐╨║╨╕ ╨┤╨╗╤П ╨▓╤Б╨╡╤Е ╨║╤А╨╕╨▓╤Л╤Е
                    log.error("╨Э╨░╤З╨╕╨╜╨░╤О ╨┐╨╡╤А╨╡╨▒╨╛╤А ╨║╨╛╨╗╨╗╨╡╨║╤Ж╨╕╨╕");
                    for (CurveMetaData curve : resultHolder) {
                        //log.error("╨Я╤А╨╛╤Б╨╝╨░╤В╤А╨╕╨▓╨░╤О ╨║╤А╨╕╨▓╤Г╤О " + curve.getSensorModel());
                        if (curve.getIsUserCurve() != null && curve.getIsUserCurve()) {
                            curvesContainerUsers.add(createCurveButton(curve));
                        } else {
                            curvesContainerStandart.add(createCurveButton(curve));
                        }
                    }

                    // ╨б╨╛╤Е╤А╨░╨╜╤П╨╡╨╝ ╤А╨╡╨╖╤Г╨╗╤М╤В╨░╤В ╨▓ ╨╛╤Б╨╜╨╛╨▓╨╜╨╛╨╝ ╤Б╨┐╨╕╤Б╨║╨╡
                    curveMetaDataInDeviceList.clear();
                    curveMetaDataInDeviceList.addAll(resultHolder);

                    // ╨Я╤А╨╕╨╜╤Г╨┤╨╕╤В╨╡╨╗╤М╨╜╨╛╨╡ ╨╛╨▒╨╜╨╛╨▓╨╗╨╡╨╜╨╕╨╡ GUI
                    curvesContainerUsers.revalidate();
                    curvesContainerUsers.repaint();
                    curvesContainerStandart.revalidate();
                    curvesContainerStandart.repaint();

                    // ╨г╨▒╨╡╨╢╨┤╨░╨╡╨╝╤Б╤П, ╤З╤В╨╛ ╤Б╨║╤А╨╛╨╗╨╗╨┐╨╡╨╣╨╜ ╨▓╨╕╨┤╨╕╨╝
                    jspReadetNamesStandartCurves.setVisible(true);

                });
            } catch (Exception ex) {
                SwingUtilities.invokeLater(() -> {
                    jlbStatus.setText("╨Ю╤И╨╕╨▒╨║╨░ ╨╖╨░╨┐╨╕╤Б╨╕: " + ex.getMessage());
                    log.error("╨Ю╤И╨╕╨▒╨║╨░ ╨╖╨░╨┐╨╕╤Б╨╕ ╨▓ ╤Г╤Б╤В╤А╨╛╨╣╤Б╤В╨▓╨╛", ex);
                });
            }
        }).start();

        return "╨Ч╨░╨▓╨╡╤А╤И╨╡╨╜╨╛ ╨┐╨╛╨╗╤Г╤З╨╡╨╜╨╕╨╡ ╤Б╨┐╨╕╤Б╨║╨░ ╨║╤А╨╕╨▓╤Л╤Е";
    }

    private JButton createCurveButton(CurveMetaData curve) {
        //log.info("╨б╨╛╨╖╨┤╨░╤О ╨║╨╜╨╛╨┐╨║╤Г ╨║╤А╨╕╨▓╨╛╨╕╠Ж " + curve.getSensorModel());
        String buttonText = String.format("%s -- %s (SN: %s)",
                curve.getNumberInDeviceMemory(), curve.getSensorModel(), curve.getSerialNumber());

        JButton curveButton = new JButton(buttonText);
        curveButton.setAlignmentX(Component.LEFT_ALIGNMENT); // ╨Т╤Л╤А╨░╨▓╨╜╨╕╨▓╨░╨╜╨╕╨╡ ╨┐╨╛ ╨╗╨╡╨▓╨╛╨╝╤Г ╨║╤А╨░╤О
        curveButton.setMaximumSize(new Dimension(Integer.MAX_VALUE, curveButton.getPreferredSize().height));

        // ╨б╨╛╤Е╤А╨░╨╜╤П╨╡╨╝ ╤Б╨▓╤П╨╖╤М ╨║╨╜╨╛╨┐╨║╨╕ ╤Б ╨┤╨░╨╜╨╜╤Л╨╝╨╕ ╨║╤А╨╕╨▓╨╛╨╣
        buttonCurveMap.put(curveButton, curve);

        // ╨Ф╨╛╨▒╨░╨▓╨╗╤П╨╡╨╝ ╨▓╤Б╨┐╨╗╤Л╨▓╨░╤О╤Й╤Г╤О ╨┐╨╛╨┤╤Б╨║╨░╨╖╨║╤Г ╤Б ╨┤╨╡╤В╨░╨╗╤П╨╝╨╕
        curveButton.setToolTipText(createTooltip(curve));

        // ╨Ю╨▒╤А╨░╨▒╨╛╤В╤З╨╕╨║ ╨║╨╗╨╕╨║╨░
        curveButton.addActionListener(e -> {
            CurveMetaData selectedCurve = buttonCurveMap.get(e.getSource());
            if (selectedCurve != null) {
                loadCurveDataFromDevice(selectedCurve);
            }
        });

        return curveButton;
    }

    private void setCurveButtons(boolean flag){
        for (Map.Entry<JButton, CurveMetaData> jButtonCurveMetaDataEntry : buttonCurveMap.entrySet()) {
            jButtonCurveMetaDataEntry.getKey().setEnabled(flag);
        }
    }
    private void setAddressForWrite(int numberInDeviceMemory) {
        jcbMemoryAddres.setSelectedItem(numberInDeviceMemory);
    }
    private void loadCurveDataFromDevice(CurveMetaData curve) {
        setCurveButtons(false);
        setAddressForWrite(curve.getNumberInDeviceMemory());
        jpDataTranserProggres.setVisible(true);
        jpbCommandSending.setValue(0);
        jlbStatus.setText("╨Э╨░╤З╨░╤В╨╛ ╤З╤В╨╡╨╜╨╕╨╡ ╨║╤А╨╕╨▓╨╛╨╣...");
        new Thread(() -> {
            log.warn("╨С╤Г╨┤╨╡╤В ╨╛╤В╨┐╤А╨░╨▓╨╗╨╡╨╜╨░ ╨║╨╛╨╝╨░╨╜╨┤╨░ CRVPT? " + curve.getNumberInDeviceMemory() + ",1");
            CurveDeviceCommander curveDeviceCommander = new CurveDeviceCommander(comPort);

            try {
                List<Map.Entry<Double, Double>> curvePoints = curveDeviceCommander.readCurveFromDevice(
                        curve.getNumberInDeviceMemory(),
                        progress -> {
                            // ╨Ю╨▒╨╜╨╛╨▓╨╗╤П╨╡╨╝ ╨┐╤А╨╛╨│╤А╨╡╤Б╤Б ╨▓ ╨┐╨╛╤В╨╛╨║╨╡ GUI
                            SwingUtilities.invokeLater(() -> {
                                jpbCommandSending.setValue(progress);
                                jlbStatus.setText("╨з╤В╨╡╨╜╨╕╨╡ ╨┐╨╛╨╗╨╕╨╜╨╛╨╝╨░... " + progress + "%");
                                log.info("╨Я╤А╨╛╨│╤А╨╡╤Б╤Б ╤З╤В╨╡╨╜╨╕╤П: " + progress + "%");
                            });
                        });

                // ╨Я╨╛╤Б╨╗╨╡ ╤Г╤Б╨┐╨╡╤И╨╜╨╛╨│╨╛ ╤З╤В╨╡╨╜╨╕╤П
                SwingUtilities.invokeLater(() -> {
                    try {
                        if (curvePoints == null || curvePoints.isEmpty()) {
                            throw new IllegalStateException("Устройство вернуло пустую кривую");
                        }

                        jlbStatus.setText("Считывание завершено успешно! Точек: " + curvePoints.size());
                        jpbCommandSending.setValue(100);
                        log.info("Прочитано точек: {}", curvePoints.size());

                        curve.setNumberOfBreakpoints(curvePoints.size());
                        CurveData readCurveData = new CurveData();
                        readCurveData.setCurveMetaData(curve);
                        readCurveData.setCurvePoints(curvePoints);
                        curveStorage.addOrUpdateCurve("FromDevice", readCurveData);

                        CurveData storedCurve = curveStorage.getCurve("FromDevice");
                        if (storedCurve == null || storedCurve.getCurveMetaData() == null
                                || storedCurve.getCurvePoints() == null || storedCurve.getCurvePoints().isEmpty()) {
                            throw new IllegalStateException("Не удалось сохранить прочитанную кривую");
                        }

                        buildGraph(storedCurve, fromDeviceSeries);
                        updateDataTable(storedCurve, jtbFromDevicePreview);
                        updateCurveInfoFromDevice(storedCurve.getCurveMetaData());
                    } catch (Exception e) {
                        log.warn("Ошибка после чтения кривой: {}", e.getMessage());
                        doErrorMessage("Ошибка чтения: " + e.getMessage(), "Ошибка чтения кривой");
                    } finally {
                        setCurveButtons(true);
                    }

                });
            } catch (Exception e) {
                setCurveButtons(true);
                doErrorMessage("╨Ю╤И╨╕╨▒╨║╨░ ╤З╤В╨╡╨╜╨╕╤П: " + e.getMessage(), "╨Ю╤И╨╕╨▒╨║╨░ ╤З╤В╨╡╨╜╨╕╤П ╨║╤А╨╕╨▓╨╛╨╣");
            }
        }).start(); // ╨Ч╨░╨┐╤Г╤Б╨║╨░╨╡╨╝ ╤Д╨╛╨╜╨╛╨▓╤Л╨╣ ╨┐╨╛╤В╨╛╨║


    }

    private String createTooltip(CurveMetaData curve) {
        return String.format("<html>╨Ь╨╛╨┤╨╡╨╗╤М: %s<br>╨б/╨╜: %s<br>╨д╨╛╤А╨╝╨░╤В: %s<br>╨Ь╨░╨║╤Б.╤В╨╡╨╝╨┐.: %dK</html>",
                curve.getSensorModel(),
                curve.getSerialNumber(),
                curve.getDataFormat().getName(),
                curve.getSetPointLimit());
    }


    // ╨Т╤Б╨┐╨╛╨╝╨╛╨│╨░╤В╨╡╨╗╤М╨╜╤Л╨╣ ╨╝╨╡╤В╨╛╨┤ ╨┤╨╗╤П ╨┐╨╛╨╕╤Б╨║╨░ ╨║╤А╨╕╨▓╨╛╨╣
    private CurveMetaData findCurveBySerial(String serial) {
        for (CurveMetaData curve : curveMetaDtataInDeviceList) {
            if (curve.getSerialNumber().equals(serial)) {
                return curve;
            }
        }
        return null;
    }

    private void writeInDeviceHandler(ActionEvent actionEvent) {
        CurveDeviceCommander devCommander = new CurveDeviceCommander(comPort);

        if (!devCommander.isPortConsistent()) {
            log.warn("╨Я╨╛╤А╤В ╨╜╨╡ ╨╕╨╜╨╕╤Ж╨╕╨░╨╗╨╕╨╖╨╕╤А╨╛╨▓╨░╨╜");
            jlbStatus.setText("╨Я╨╛╤А╤В ╨╜╨╡ ╨╜╨╕╤Ж╨╕╨░╨╗╨╕╨╖╨╕╤А╨╛╨▓╨░╨╜");
            return;
        }
        String status = devCommander.pingDevice();
        if ("".equalsIgnoreCase(status)) {
            log.warn(status);
            jlbStatus.setText(status);
            return;
        }
        // ╨Ю╨┐╤А╨╡╨┤╨╡╨╗╨╡╨╜╨╕╨╡ ╨░╨┤╤А╨╡╤Б╨░ ╨┐╨░╨╝╤П╤В╨╕. ╨Ф╨╛╤Б╤В╤Г╨┐╨╜╤Л ╨░╨┤╤А╨╡╤Б╨░ ╤Б 21 ╨┐╨╛ 64.
        int memoryAddress = jcbMemoryAddres.getSelectedIndex() + 21;
        // ╨Ю╨┐╤А╨╡╨┤╨╡╨╗╨╡╨╜╨╕╨╡ ╨║╤А╨╕╨▓╨╛╨╣ ╨┤╨╗╤П ╨╖╨░╨┐╨╕╤Б╨╕
        String curveType;
        if(jcbFileSourceForWrite.getSelectedIndex() == 0){
            curveType = "FromFile";
        }else if(jcbFileSourceForWrite.getSelectedIndex() == 1){
            curveType = "FromDevice";
        }else if(jcbFileSourceForWrite.getSelectedIndex() == 2){
            curveType = "FromCalculated";
        }else{
            doErrorMessage("╨Э╨╡╨▓╨╡╤А╨╜╨╛ ╤Г╨║╨░╨╖╨░╨╜ ╨╕╤Б╤В╨╛╤З╨╜╨╕╨║ ╨┤╨░╨╜╨╜╤Л╤Е ╨┤╨╗╤П ╨╖╨░╨┐╨╕╤Б╨╕ ╨▓ ╨┐╤А╨╕╨▒╨╛╤А", "╨Ю╤И╨╕╨▒╨║╨░ ╨╖╨░╨┐╨╕╤Б╨╕ ╨▓ ╨┐╤А╨╕╨▒╨╛╤А");
            return;
        }
        log.info("╨Ч╨░╨┐╨╕╤Б╤М {" + curveType + "} ╤Д╨░╨╣╨╗╨░");

        if (!curveStorage.isContains(curveType)) {
            jlbStatus.setText("╨Ф╨░╨╜╨╜╤Л╨╡ ╨┤╨╗╤П ╨╖╨░╨┐╨╕╤Б╨╕ " + curveType + " ╨║╤А╨╕╨▓╨╛╨╣ ╨╜╨╡ ╨╜╨░╨╣╨┤╨╡╨╜╤Л");
            doErrorMessage("╨Ф╨░╨╜╨╜╤Л╨╡ ╨┤╨╗╤П ╨╖╨░╨┐╨╕╤Б╨╕ " + curveType + " ╨║╤А╨╕╨▓╨╛╨╣ ╨╜╨╡ ╨╜╨░╨╣╨┤╨╡╨╜╤Л", "╨Ю╤И╨╕╨▒╨╛╤З╨║╨░");
            return;
        }

        if(currentState != StateWords.SLP) {
            doErrorMessage("╨Ф╨╗╤П ╨┐╤А╨╕╨╝╨╡╨╜╨╡╨╜╨╕╤П ╨┐╨╛╨╗╨╕╨╜╨╛╨╝╨░ ╨▓ ╨┐╤А╨╕╨▒╨╛╤А ╨╜╨╡╨╛╨▒╤Е╨╛╨┤╨╕╨╝╨╛ ╨╛╤В╨┐╤А╨░╨▓╨╕╤В╤М ╨║╨╛╨╝╨░╨╜╨┤╤Г SLEEP. ╨Ч╨░╨┐╨╕╤Б╤Л╨▓╨░╨╡╨╝╤Л╨╡ ╨┤╨░╨╜╨╜╤Л╨╡ ╨▒╤Г╨┤╤Г╤В ╨┐╤А╨╛╨╕╨│╨╜╨╛╤А╨╕╤А╨╛╨▓╨░╨╜╤Л. ╨в╨╡╨║╤Г╤Й╨╕╨╣ ╤Б╤В╨░╤В╤Г╤Б:" + currentState.getName(), "╨Т╨╜╨╕╨╝╨░╨╜╨╕╨╡!");
        }
        // ╨Я╨╛╨╗╤Г╤З╨╡╨╜╨╕╨╡ ╨┤╨░╨╜╨╜╤Л╤Е ╨║╤А╨╕╨▓╨╛╨╣
        CurveData curve = curveStorage.getCurve(curveType);

        // ╨Э╨░╤Б╤В╤А╨╛╨╣╨║╨░ ╨┐╤А╨╛╨│╤А╨╡╤Б╤Б-╨▒╨░╤А╨░
        jpDataTranserProggres.setVisible(true);
        jpbCommandSending.setValue(0);
        jpbCommandSending.setStringPainted(true);

        new Thread(() -> {
            try {
                devCommander.writeCurveToDevice(curve, memoryAddress, progress -> {
                    // ╨Ю╨▒╨╜╨╛╨▓╨╗╨╡╨╜╨╕╨╡ UI ╨▓ ╨┐╨╛╤В╨╛╨║╨╡ EDT
                    SwingUtilities.invokeLater(() -> {
                        jpbCommandSending.setValue(progress);
                        jlbStatus.setText("╨Ч╨░╨┐╨╕╤Б╤М... " + progress + "%");
                    });
                });

                SwingUtilities.invokeLater(() -> {
                    jlbStatus.setText("╨Ч╨░╨┐╨╕╤Б╤М ╨╖╨░╨▓╨╡╤А╤И╨╡╨╜╨░ ╤Г╤Б╨┐╨╡╤И╨╜╨╛!");
                    jpbCommandSending.setValue(100);
                });
            } catch (Exception ex) {
                SwingUtilities.invokeLater(() -> {
                    jlbStatus.setText("╨Ю╤И╨╕╨▒╨║╨░ ╨╖╨░╨┐╨╕╤Б╨╕: " + ex.getMessage());
                    log.error("╨Ю╤И╨╕╨▒╨║╨░ ╨╖╨░╨┐╨╕╤Б╨╕ ╨▓ ╤Г╤Б╤В╤А╨╛╨╣╤Б╤В╨▓╨╛", ex);
                });
            }
        }).start();
    }

    private void updateOnEditeCurveFormat(ActionEvent actionEvent) {
        log.info("Do updateOnEditeCurveFormat set [" +  ((CurveDataTypes) jcbCalculatedCurveFormat.getSelectedItem()) + "]");
        if (curveStorage.isContains("FromCalculated"))
            curveStorage.getCurve("FromCalculated").getCurveMetaData().setDataFormat((CurveDataTypes) jcbCalculatedCurveFormat.getSelectedItem());
    }

    private void updateOnEditeCurvePointsCount() {
        Integer count = null;
        try {
            count = Integer.parseInt(jtfCalculatedNumbeCounts.getText());
        } catch (NumberFormatException e) {
            jtfCalculatedNumbeCounts.setText(String.valueOf(curveStorage.getCurve("FromCalculated").getCurveMetaData().getNumberOfBreakpoints()));
            log.warn("╨Ш╤Б╨║╨╗╤О╤З╨╡╨╜╨╕╨╡ ╨▓╨╛ ╨▓╤А╨╡╨╝╤П ╨┐╨╛╨╗╤Г╤З╨╡╨╜╨╕╤П ╤З╨╕╤Б╨╗╨░ ╨╕╨╖ ╤Б╤В╤А╨╛╨║╨╕ CurvePointsCount" + e.getMessage());
            //e.printStackTrace();
        }
        if (count != null) {
            if(curveStorage.isContains("FromCalculated"))
                curveStorage.getCurve("FromCalculated").getCurveMetaData().setNumberOfBreakpoints(Integer.parseInt(jtfCalculatedNumbeCounts.getText()));
        }
    }

    private void updateOnEnterCurveSerialNumber() {
        if (jtfCalculatedSerialNumber.getText() == null || jtfCalculatedSerialNumber.getText().isEmpty()) {
            log.warn("╨Я╨╛╨┐╤Л╤В╨║╨░ ╤Г╤Б╤В╨░╨╜╨╛╨▓╨║╨╕ null-╤Б╤В╤А╨╛╨║╨╕ ╨║╨░╨║ ╤Б╨╡╤А╨╕╨╣╨╜╤Л╨╣ ╨╜╨╛╨╝╨╡╤А ╤Б╨╡╨╜╤Б╨╛╤А╨░");
            jtfCalculatedSerialNumber.setText(curveStorage.getCurve("FromCalculated").getCurveMetaData().getSerialNumber());
        } else {
            curveStorage.getCurve("FromCalculated").getCurveMetaData().setSerialNumber(jtfCalculatedSerialNumber.getText());
        }
    }

    private void updateOnEditeCurveTermKoefType() {
        if (jtfCalculatedTermCoef.getText() != null && !jtfCalculatedTermCoef.getText().isEmpty()) {
            curveStorage.getCurve("FromCalculated").getCurveMetaData().setTemperatureCoefficient(jtfCalculatedTermCoef.getText());
        }
    }

    private void updateOnEnterCurvePointsLimit() {
        if (jtfCalculatedPointLimit.getText() == null || jtfCalculatedPointLimit.getText().isEmpty()) {
            log.warn("╨Я╨╛╨┐╤Л╤В╨║╨░ ╤Г╤Б╤В╨░╨╜╨╛╨▓╨║╨╕ null-╤Б╤В╤А╨╛╨║╨╕ CurvePointsLimit");
            jtfCalculatedPointLimit.setText(String.valueOf(curveStorage.getCurve("FromCalculated").getCurveMetaData().getSetPointLimit()));
        } else {
            Integer num = null;
            try {
                num = Integer.parseInt(jtfCalculatedPointLimit.getText());
            } catch (NumberFormatException ex) {
                jtfCalculatedPointLimit.setText(String.valueOf(curveStorage.getCurve("FromCalculated").getCurveMetaData().getSetPointLimit()));
                log.warn("╨Ш╤Б╨║╨╗╤О╤З╨╡╨╜╨╕╨╡ ╨▓╨╛ ╨▓╤А╨╡╨╝╤П ╨┐╨╛╨╗╤Г╤З╨╡╨╜╨╕╤П ╤З╨╕╤Б╨╗╨░ ╨╕╨╖ ╤Б╤В╤А╨╛╨║╨╕ OnEnterCurvePointsLimit" + ex.getMessage());
                //ex.printStackTrace();
            }
            if (num != null) {
                curveStorage.getCurve("FromCalculated").getCurveMetaData().setSetPointLimit(num);
            }
        }
    }

    private void updateOnEnterCurvePointsCount() {
        if (jtfCalculatedNumbeCounts.getText() == null || jtfCalculatedNumbeCounts.getText().isEmpty()) {
            log.warn("╨Я╨╛╨┐╤Л╤В╨║╨░ ╤Г╤Б╤В╨░╨╜╨╛╨▓╨║╨╕ null-╤Б╤В╤А╨╛╨║╨╕ CountEdited");
            jtfCalculatedNumbeCounts.setText(String.valueOf(curveStorage.getCurve("FromCalculated").getCurveMetaData().getNumberOfBreakpoints()));
        } else {
            Integer count = null;
            try {
                count = Integer.parseInt(jtfCalculatedNumbeCounts.getText());
            } catch (NumberFormatException e) {
                jtfCalculatedNumbeCounts.setText(String.valueOf(curveStorage.getCurve("FromCalculated").getCurveMetaData().getNumberOfBreakpoints()));
                log.warn("╨Ш╤Б╨║╨╗╤О╤З╨╡╨╜╨╕╨╡ ╨▓╨╛ ╨▓╤А╨╡╨╝╤П ╨┐╨╛╨╗╤Г╤З╨╡╨╜╨╕╤П ╤З╨╕╤Б╨╗╨░ ╨╕╨╖ ╤Б╤В╤А╨╛╨║╨╕ OnEnterCurvePointsCount" + e.getMessage());
                //e.printStackTrace();
            }
            if (count != null) {
                curveStorage.getCurve("FromCalculated").getCurveMetaData().setNumberOfBreakpoints(Integer.parseInt(jtfCalculatedNumbeCounts.getText()));
            }
        }
    }

    private void updateOnEnterCurveTermKoefType() {
        if (jtfCalculatedTermCoef.getText() == null || jtfCalculatedTermCoef.getText().isEmpty()) {
            log.warn("╨Я╨╛╨┐╤Л╤В╨║╨░ ╤Г╤Б╤В╨░╨╜╨╛╨▓╨║╨╕ null-╤Б╤В╤А╨╛╨║╨╕ ╨║╨░╨║ ╤В╨╡╨╝╨┐╨╡╤А╨░╤В╤Г╤А╨╜╨╛╨│╨╛ ╨║╨╛╤Н╤Д╤Д╨╕╤Ж╨╕╨╡╨╜╤В╨░");
            jtfCalculatedTermCoef.setText(curveStorage.getCurve("FromCalculated").getCurveMetaData().getTemperatureCoefficient());
        } else {
            curveStorage.getCurve("FromCalculated").getCurveMetaData().setTemperatureCoefficient(jtfCalculatedTermCoef.getText());
        }
    }

    private void updateOnEditeCurvePointsLimit() {
        Integer num = null;
        try {
            num = Integer.parseInt(jlpCalculatedPointLimit.getText());
        } catch (NumberFormatException e) {
            if (curveStorage.isContains("FromCalculated")){
                jlpCalculatedPointLimit.setText(String.valueOf(curveStorage.getCurve("FromCalculated").getCurveMetaData().getSetPointLimit()));
            }
            log.warn("╨Ш╤Б╨║╨╗╤О╤З╨╡╨╜╨╕╨╡ ╨▓╨╛ ╨▓╤А╨╡╨╝╤П ╨┐╨╛╨╗╤Г╤З╨╡╨╜╨╕╤П ╤З╨╕╤Б╨╗╨░ ╨╕╨╖ ╤Б╤В╤А╨╛╨║╨╕ OnEditeCurvePointsLimit" + e.getMessage());
        }
        if (num != null) {
            if (curveStorage.isContains("FromCalculated"))
                curveStorage.getCurve("FromCalculated").getCurveMetaData().setSetPointLimit(num);
        }
    }

    private void updateOnEditeCurveSerialNumber() {
        if (jtfCalculatedSerialNumber.getText() != null && !jtfCalculatedSerialNumber.getText().isEmpty() && curveStorage.isContains("FromCalculated")) {
            curveStorage.getCurve("FromCalculated").getCurveMetaData().setSerialNumber(jtfCalculatedSerialNumber.getText());
        }
    }

    private void updateOnEditeCurveName() {
        if(curveStorage.isContains("FromCalculated"))
            curveStorage.getCurve("FromCalculated").getCurveMetaData().setSensorModel(jtfCalculatedCurveName.getText());
    }

    private void updateOnEnterCurveName() {
        if(curveStorage.isContains("FromCalculated"))
            curveStorage.getCurve("FromCalculated").getCurveMetaData().setSensorModel(jtfCalculatedCurveName.getText());
    }


    // ╨Ю╨▒╤А╨░╨▒╨╛╤В╤З╨╕╨║ ╨▓╤Л╨▒╨╛╤А╨░ ╤Д╨░╨╣╨╗╨░
    private void handleFileSelection(ActionEvent e) {
        try {
            fileHandler.selectFileToOpen();
        } catch (CurveFileAccessException ex) {
            doErrorMessage("╨Ю╤И╨╕╨▒╨║╨░ ╨┐╤А╨╕ ╨╛╤В╨║╤А╤Л╤В╨╕╨╕ ╤Д╨░╨╣╨╗╨░: ["+ex.getMessage()+"]", "╨Ю╤И╨╕╨▒╨║╨░");
            return;
        }
        if(fileHandler.getSelectedFileToOpen() != null){
            jlbSelectedFile.setText(fileHandler.getSelectedFileToOpen().getName());

            CurveData read = null;
            try {
                read = ser.deserializeCurveData(fileHandler.getSelectedFileToOpen());
            } catch (CurveFileSerializationException ex) {
                doErrorMessage("╨Ю╤И╨╕╨▒╨║╨░ ╨┐╤А╨╕ ╤А╨░╨╖╨▒╨╛╤А╨╡ ╤Д╨░╨╣╨╗╨░: ["+ex.getMessage()+"]", "╨Ю╤И╨╕╨▒╨║╨░");
                return;
            }
            updateCurveInfoFromFile(read.getCurveMetaData());
            curveStorage.addOrUpdateCurve("FromFile", read);

            // ╨Ю╨▒╨╜╨╛╨▓╨╗╨╡╨╜╨╕╨╡ ╤В╨░╨▒╨╗╨╕╤Ж╤Л
            updateDataTable(read, jtbFromFilePreview);

            // ╨Я╨╛╤Б╤В╤А╨╛╨╡╨╜╨╕╨╡ ╨│╤А╨░╤Д╨╕╨║╨░
            buildGraph(curveStorage.getCurve("FromFile"), fromFileSeries);
        }
    }

    public void clearGraph(ActionEvent e) {
        fromFileSeries.clear();
        fromDeviceSeries.clear();
        calculatedSeries.clear();

        repaintChart();
    }

    public void calculateActionHandler(ActionEvent e) {
        String kelvinString = jtfKelvinMeasured.getText();
        String voltsString = jtfVoltsMeasured.getText();

        CurveData selectedCurve = null;
        if(jcbFileSourceForCalc.getSelectedItem().equals("From Device")) {
            selectedCurve = curveStorage.getCurve("FromDevice");
        }else if(jcbFileSourceForCalc.getSelectedItem().equals("From File")){
            selectedCurve = curveStorage.getCurve("FromFile");
        }
        CalculatedCurveData calculatedCurveData = null;
        try {
            calculatedCurveData = calc.calculateActionHandlerNew(kelvinString, voltsString, selectedCurve);
        } catch (CurveCalculationException ex) {
            jlbStatus.setText("╨Я╤А╨╛╨╕╨╖╨╛╤И╨╗╨░ ╨╛╤И╨╕╨▒╨║╨░ ╨▓╨╛ ╨▓╤А╨╡╨╝╤П ╤А╨░╤Б╤З╨╡╤В╨░ ╨║╤А╨╕╨▓╨╛╨╣" + ex.getMessage());
            doErrorMessage("╨Я╤А╨╛╨╕╨╖╨╛╤И╨╗╨░ ╨╛╤И╨╕╨▒╨║╨░ ╨▓╨╛ ╨▓╤А╨╡╨╝╤П ╤А╨░╤Б╤З╨╡╤В╨░ ╨║╤А╨╕╨▓╨╛╨╣: " + ex.getMessage(), "╨Ю╤И╨╕╨▒╨║╨░");
        }

        curveStorage.addOrUpdateCurve("FromCalculated", calculatedCurveData.getCurveData());
        jlbNearestPoint.setText(String.format("╨С╨╗╨╕╨╢.╤В.: %.2fK", calculatedCurveData.getNearestPoint()));
        jlbAddingVolts.setText(String.format("╨в╨╛╤З╨║╨╕ ╤Б╨╝╨╡╤Й╨╡╨╜╤Л ╨╜╨░: %.4fV", calculatedCurveData.getShiftSize()));
        updateCurveInfoCalculated(calculatedCurveData.getCurveData().getCurveMetaData());
        buildGraph(calculatedCurveData.getCurveData(), calculatedSeries);
        updateDataTable(calculatedCurveData.getCurveData(), jtbCalculatedPreview);
    }


    public void paintPolyFromFile(ActionEvent e) {
        buildGraph(curveStorage.getCurve("FromFile"), fromFileSeries);
    }

    public void paintCalculatedPoly(ActionEvent e) {
        log.info("paintCalculatedPoly event");
        buildGraph(curveStorage.getCurve("FromCalculated"), calculatedSeries);
    }

    public void paintPolyFromDevice(ActionEvent e) {
        buildGraph(curveStorage.getCurve("FromDevice"), fromDeviceSeries);
    }


    private void saveFileActionHandler(ActionEvent e) {
        JFileChooser fileChooser = new JFileChooser();
        FileNameExtensionFilter filter;
        String extension;

        if (jcbFileExtensionForSave.getSelectedItem().equals("340")) {
            filter = new FileNameExtensionFilter("Poly files (*.340)", "340");
            extension = ".340";
        } else {
            filter = new FileNameExtensionFilter("Poly files (*.curve)", "curve");
            extension = ".curve";
        }

        fileChooser.setFileFilter(filter);

        if (fileHandler.getFilePath() != null) {
            fileChooser.setCurrentDirectory(new File(fileHandler.getFilePath()));
        }

        int result = fileChooser.showSaveDialog(null);

        if (result == JFileChooser.APPROVE_OPTION) {
            File selectedFile = fileChooser.getSelectedFile();
            String filePath = selectedFile.getAbsolutePath();

            if (!filePath.endsWith(extension)) {
                selectedFile = new File(filePath + extension);
            }
            //ToDO ╨▓╤Л╨▒╨╛╤А ╨╕╤Б╤В╨╛╤З╨╜╨╕╨║╨░ ╨┤╨░╨╜╨╜╤Л╤Е
            CurveMetaData metaData = curveStorage.getCurve("FromCalculated").getCurveMetaData();
            List<Map.Entry<Double, Double>> CurveData = curveStorage.getCurve("FromCalculated").getCurvePoints();

            try (PrintWriter writer = new PrintWriter(selectedFile)) {
                writer.println("Sensor Model:   " + metaData.getSensorModel());
                writer.println("Serial Number:  " + metaData.getSerialNumber());
                writer.println("Data Format:    " +
                        metaData.getDataFormat().getValue() + "      (" +
                        metaData.getDataFormat() + ")");
                writer.println("SetPoint Limit: " +
                        metaData.getSetPointLimit() + "      (Kelvin)");

                if (".340".equals(extension)) {
                    writer.println("Temperature coefficient:  " +
                            metaData.getTemperatureCoefficient());
                    writer.println("Number of Breakpoints:   " +
                            metaData.getNumberOfBreakpoints());
                    writer.println();
                    writer.println("No.  Units  Temperature (K)");
                    writer.println();
                } else {
                    writer.println();
                    writer.println("Measurement (Volts)\tTemp (K)");
                }

                // ╨д╨╛╤А╨╝╨░╤В╨╕╤А╨╛╨▓╨░╨╜╨╕╨╡ ╤З╨╕╤Б╨╡╨╗ ╨▓ ╤Н╨║╤Б╨┐╨╛╨╜╨╡╨╜╤Ж╨╕╨░╨╗╤М╨╜╤Г╤О ╤Д╨╛╤А╨╝╤Г
                Function<Double, String> formatExponential = value ->
                        String.format(Locale.US, "%.5E", value)
                                .replace("E-0", "E-")
                                .replace("E+0", "E+")
                                .replace("E0", "E+");

                for (int i = 0; i < CurveData.size(); i++) {
                    Map.Entry<Double, Double> point = CurveData.get(i);
                    double value = point.getKey();
                    double temperature = point.getValue();

                    if (".340".equals(extension)) {
                        String valueStr = (Math.abs(value) < 0.1 || Math.abs(value) >= 1000)
                                ? formatExponential.apply(value)
                                : String.format(Locale.US, "%.5f", value);

                        String tempStr = String.format(Locale.US, "%.3f", temperature);

                        writer.printf(Locale.US, "%3d  %-11s   %s%n",
                                i + 1,
                                valueStr.length() > 11 ? valueStr.substring(0, 11) : valueStr,
                                tempStr);
                    } else {
                        // ╨Ф╨╗╤П curve ╤Д╨╛╤А╨╝╨░╤В╨╕╤А╤Г╨╡╨╝ ╨╛╨▒╨░ ╨╖╨╜╨░╤З╨╡╨╜╨╕╤П ╨▓ ╤Н╨║╤Б╨┐╨╛╨╜╨╡╨╜╤Ж╨╕╨░╨╗╤М╨╜╤Г╤О ╤Д╨╛╤А╨╝╤Г
                        String valueStr = formatExponential.apply(value);
                        String tempStr = formatExponential.apply(temperature);

                        writer.printf(Locale.US, "%-11s\t%-11s%n",
                                valueStr.length() > 11 ? valueStr.substring(0, 11) : valueStr,
                                tempStr.length() > 11 ? tempStr.substring(0, 11) : tempStr);
                    }
                }

                jlbSavedFile.setText(selectedFile.getAbsolutePath());
            } catch (FileNotFoundException ex) {
                log.error("╨Ю╤И╨╕╨▒╨║╨░ ╤Б╨╛╤Е╤А╨░╨╜╨╡╨╜╨╕╤П ╤Д╨░╨╣╨╗╨░", ex);
                doErrorMessage("╨Ю╤И╨╕╨▒╨║╨░ ╤Б╨╛╤Е╤А╨░╨╜╨╡╨╜╨╕╤П: " + ex.getMessage(), "╨Ю╤И╨╕╨▒╨║╨░");
            }
        }
    }

    private void doErrorMessage(String message, String title) {
        JOptionPane.showMessageDialog(null,
                message,
                title,
                JOptionPane.ERROR_MESSAGE);

    }

    private void initChart() {
        dataset.removeAllSeries();
        dataset.addSeries(fromFileSeries);
        dataset.addSeries(calculatedSeries);
        dataset.addSeries(fromDeviceSeries);

        chart = createChart(dataset);
        chartPanel = new ChartPanel(chart);
        chartPanel.setBorder(BorderFactory.createEmptyBorder(15, 15, 15, 15));
        chartPanel.setBackground(Color.white);

        // ╨г╤Б╤В╨░╨╜╨╛╨▓╨╕╤В╨╡ layout ╨┤╨╗╤П jpnGraph
        jpnGraph.setLayout(new BorderLayout());
        jpnGraph.add(chartPanel, BorderLayout.CENTER);
    }

    private JFreeChart createChart(final XYDataset dataset) {
        JFreeChart chart = ChartFactory.createXYLineChart(
                "Data Visualization",
                "Measurement (Volts)",
                "Temp (K)",
                dataset
        );

        chart.setBackgroundPaint(Color.WHITE);
        XYPlot plot = chart.getXYPlot();
        plot.setBackgroundPaint(Color.white);
        plot.setRangeGridlinePaint(Color.lightGray);
        plot.setDomainGridlinePaint(Color.lightGray);

        // ╨Э╨░╤Б╤В╤А╨╛╨╣╨║╨░ ╤А╨╡╨╜╨┤╨╡╤А╨╡╤А╨░
        XYLineAndShapeRenderer renderer = new XYLineAndShapeRenderer();
        // ╨Э╨░╤Б╤В╤А╨╛╨╣╨║╨╕ ╨┤╨╗╤П ╨Ъ╨Р╨Ц╨Ф╨Ю╨Щ ╤Б╨╡╤А╨╕╨╕ (0, 1, 2)
        // ╨б╨╡╤А╨╕╤П 0 (fromFileSeries): ╨б╨╕╨╜╨╕╨╣
        renderer.setSeriesPaint(0, Color.BLUE);
        renderer.setSeriesStroke(0, new BasicStroke(2.0f));

        // ╨б╨╡╤А╨╕╤П 1 (calculatedSeries): ╨Ъ╤А╨░╤Б╨╜╤Л╨╣
        renderer.setSeriesPaint(1, Color.RED);
        renderer.setSeriesStroke(1, new BasicStroke(2.0f));

        // ╨б╨╡╤А╨╕╤П 2 (fromDeviceSeries): ╨Ч╨╡╨╗╨╡╨╜╤Л╨╣
        renderer.setSeriesPaint(2, Color.GREEN);
        renderer.setSeriesStroke(2, new BasicStroke(2.0f));

        plot.setRenderer(renderer);

        return chart;
    }



    private void fillCurveFormats() {
        jcbFromFileCurveFormat.removeAllItems();
        jcbCalculatedCurveFormat.removeAllItems();
        jcbFromDeviceCurveFormat.removeAllItems();
        for (CurveDataTypes dataType : CurveDataTypes.values()) {
            jcbFromFileCurveFormat.addItem(dataType);
            jcbCalculatedCurveFormat.addItem(dataType);
            jcbFromDeviceCurveFormat.addItem(dataType);
        }
    }

    private void fillSomeGuiElements() {
        jcbFileExtensionForSave.removeAllItems();
        jcbFileExtensionForSave.addItem("*.340");
        jcbFileExtensionForSave.addItem("*.curve");

        jcbFileSourceForSave.removeAllItems();
        jcbFileSourceForSave.addItem("From File");
        jcbFileSourceForSave.addItem("From Device");
        jcbFileSourceForSave.addItem("Calculated");

        jcbFileSourceForWrite.removeAllItems();
        jcbFileSourceForWrite.addItem("From File");
        jcbFileSourceForWrite.addItem("From Device");
        jcbFileSourceForWrite.addItem("Calculated");


        jcbFileSourceForCalc.removeAllItems();
        jcbFileSourceForCalc.addItem("From File");
        jcbFileSourceForCalc.addItem("From Device");


        //21-64
        jcbMemoryAddres.removeAllItems();
        for (int i = 21; i < 65; i++) {
            jcbMemoryAddres.addItem(i);
        }

    }

    private void updateCurveInfoFromFile(CurveMetaData CurveMetaData) {
        if (CurveMetaData.getSensorModel() != null)
            jtfFromFileCurveName.setText(CurveMetaData.getSensorModel());
        if (CurveMetaData.getSerialNumber() != null)
            jtfFromFileSerialNumber.setText(CurveMetaData.getSerialNumber());
        if (CurveMetaData.getDataFormat() != null)
            jcbFromFileCurveFormat.setSelectedIndex(CurveMetaData.getDataFormat().getValue() - 1);
        if (CurveMetaData.getSetPointLimit() != null)
            jtfFromFilePointLimit.setText(CurveMetaData.getSetPointLimit().toString());
        if (CurveMetaData.getTemperatureCoefficient() != null)
            jtfFromFileTermCoef.setText(CurveMetaData.getTemperatureCoefficient());
        if (CurveMetaData.getNumberOfBreakpoints() != null)
            jtfFromFileNumbeCounts.setText(CurveMetaData.getNumberOfBreakpoints().toString());
    }

    private void updateCurveInfoCalculated(CurveMetaData CurveMetaData) {
        if (CurveMetaData.getSensorModel() != null)
            jtfCalculatedCurveName.setText(CurveMetaData.getSensorModel());
        if (CurveMetaData.getSerialNumber() != null)
            jtfCalculatedSerialNumber.setText(CurveMetaData.getSerialNumber());
        if (CurveMetaData.getDataFormat() != null)
            jcbCalculatedCurveFormat.setSelectedIndex(CurveMetaData.getDataFormat().getValue() - 1);
        if (CurveMetaData.getSetPointLimit() != null)
            jtfCalculatedPointLimit.setText(CurveMetaData.getSetPointLimit().toString());
        if (CurveMetaData.getTemperatureCoefficient() != null)
            jtfCalculatedTermCoef.setText(CurveMetaData.getTemperatureCoefficient());
        if (CurveMetaData.getNumberOfBreakpoints() != null)
            jtfCalculatedNumbeCounts.setText(CurveMetaData.getNumberOfBreakpoints().toString());
    }

    private void updateCurveInfoFromDevice(CurveMetaData CurveMetaData) {
        if (CurveMetaData.getSensorModel() != null)
            jtfFromDeviceCurveName.setText(CurveMetaData.getSensorModel());
        if (CurveMetaData.getSerialNumber() != null)
            jtfFromDeviceSerialNumber.setText(CurveMetaData.getSerialNumber());
        if (CurveMetaData.getDataFormat() != null)
            jcbFromDeviceCurveFormat.setSelectedIndex(CurveMetaData.getDataFormat().getValue() - 1);
        if (CurveMetaData.getSetPointLimit() != null)
            jtfFromDevicePointLimit.setText(CurveMetaData.getSetPointLimit().toString());
        if (CurveMetaData.getTemperatureCoefficient() != null)
            jtfFromDeviceTermCoef.setText(CurveMetaData.getTemperatureCoefficient());
        if (CurveMetaData.getNumberOfBreakpoints() != null)
            jtfFromDeviceNumbeCounts.setText(CurveMetaData.getNumberOfBreakpoints().toString());
    }


    private void updateDataTable(CurveData CurveData, JTable table) {
        if(CurveData == null){
            doErrorMessage("╨Ф╨╗╤П ╨╛╨▒╨╜╨╛╨▓╨╗╨╡╨╜╨╕╤П ╤В╨░╨▒╨╗╨╕╤Ж╤Л '╨╕╨╖ ╤Д╨░╨╣╨╗╨░' ╨┐╨╡╤А╨╡╨┤╨░╨╜ ╨┐╤Г╤Б╤В╨╛╨╣ ╨╛╨▒╤К╨╡╨║╤В ╨┤╨░╨╜╨╜╤Л╤Е","╨Ю╤И╨╕╨▒╨╛╤З╨║╨░");
            return;
        }

        if(CurveData.getCurveMetaData() == null){
            doErrorMessage("╨Ф╨╗╤П ╨╛╨▒╨╜╨╛╨▓╨╗╨╡╨╜╨╕╤П ╤В╨░╨▒╨╗╨╕╤Ж╤Л '╨╕╨╖ ╤Д╨░╨╣╨╗╨░' ╨┐╨╡╤А╨╡╨┤╨░╨╜ ╨╛╨▒╤К╨╡╨║╤В ╨┤╨░╨╜╨╜╤Л╤Е null ╨┐╨╛╨╗╨╡╨╝ MetaData","╨Ю╤И╨╕╨▒╨╛╤З╨║╨░");
            return;
        }

        if(CurveData.getCurveMetaData().getDataFormat() == null){
            doErrorMessage("╨Ф╨╗╤П ╨╛╨▒╨╜╨╛╨▓╨╗╨╡╨╜╨╕╤П ╤В╨░╨▒╨╗╨╕╤Ж╤Л '╨╕╨╖ ╤Д╨░╨╣╨╗╨░' ╨┐╨╡╤А╨╡╨┤╨░╨╜ ╨╛╨▒╤К╨╡╨║╤В ╨┤╨░╨╜╨╜╤Л╤Е MetaData null ╨┐╨╛╨╗╨╡╨╝ DataFormat","╨Ю╤И╨╕╨▒╨╛╤З╨║╨░");
            return;
        }
        // ╨Ч╨░╨│╨╛╨╗╨╛╨▓╨║╨╕ ╤Б╤В╨╛╨╗╨▒╤Ж╨╛╨▓
        String[] header = CurveData.getCurveMetaData().getDataFormat().getName().split("vs");

        //╨Ч╨░╨┐╨╛╨╗╨╜╨╡╨╜╨╕╨╡ ╤В╨░╨▒╨╗╨╕╤Ж╤Л
        // ╨Ф╨╛╨▒╨░╨▓╨╗╤П╨╡╨╝ ╨╜╨╛╨▓╤Л╨╡ ╤В╨╛╤З╨║╨╕ ╨┤╨░╨╜╨╜╤Л╤Е ╤З╨╡╤А╨╡╨╖ ╨╗╤П╨╝╨▒╨┤╨╛╤З╨║╤Г
        ArrayList<String[]> rowsList = new ArrayList<>();
        CurveData.getCurvePoints().forEach(it -> {
            rowsList.add(new String[]{String.valueOf(it.getKey()), String.valueOf(it.getValue())});
        });

        // ╨г╤Б╤В╨░╨╜╨╛╨▓╨║╨░ ╨╝╨╛╨┤╨╡╨╗╨╕ ╤В╨░╨▒╨╗╨╕╤Ж╤Л
        table.setModel(new DefaultTableModel(rowsList.toArray(new String[0][0]), header));
    }

    private void buildGraph(CurveData CurveData, XYSeries series) {

        series.clear();
        if(CurveData == null){
            if(series != null){
                doErrorMessage("╨Т ╨│╤А╨░╤Д╨╕╨║ ╨┐╨╡╤А╨╡╨┤╨░╨╜╤Л null ╨┤╨░╨╜╨╜╤Л╨╡ ╨┤╨╗╤П " + series.getDescription(), "╨г╨╢╨░╤Б╤Л...");
            }else{
                doErrorMessage("╨Т ╨│╤А╨░╤Д╨╕╨║ ╨┐╨╡╤А╨╡╨┤╨░╨╜╤Л null ╨┤╨░╨╜╨╜╤Л╨╡ ╨╕ ╨╕╤Е ╨║╨╛╨╜╤В╨╡╨╣╨╜╨╡╤А", "╨г╨╢╨░╤Б╤Л...");
            }
            jlbStatus.setText("╨Э╨╡╤В ╨┤╨░╨╜╨╜╤Л╤Е ╨┤╨╗╤П ╨│╤А╨░╤Д╨╕╨║╨░");
            return;

        }
        CurveData.getCurvePoints().forEach(it -> {
            series.add(it.getKey(), it.getValue());
        });
        repaintChart();
    }

    private void repaintChart() {
        if (chartPanel == null) {
            System.out.println("╨Я╨╛╨╜╨░╨┤╨╛╨▒╨╕╨╗╨░╤Б╤М ╤А╨╡╨╕╨╜╤Ж╨╕╨░╨╗╨╕╨╖╨░╤Ж╨╕╤П ╨│╤А╨░╤Д╨╕╨║╨░");
            initChart();
        }

        // ╨Ю╨▒╨╜╨╛╨▓╨╗╤П╨╡╨╝ ╨│╤А╨░╤Д╨╕╨║
        chartPanel.repaint();

        // ╨Р╨▓╤В╨╛╨╝╨░╤Б╤И╤В╨░╨▒╨╕╤А╨╛╨▓╨░╨╜╨╕╨╡
        XYPlot plot = chart.getXYPlot();
        plot.getDomainAxis().setAutoRange(true);
        plot.getRangeAxis().setAutoRange(true);
    }

    private <T extends Enum<?>, U> void initComboBox(JComboBox<U> comboBox, T[] values, IntFunction<U> valueExtractor) {
        for (int i = 0; i < values.length; i++) {
            comboBox.addItem(valueExtractor.apply(i));
            if (i == 12) {
                comboBox.setSelectedIndex(i);
            }
        }
        if (values.length > 12)
            comboBox.setSelectedIndex(12);
    }

    private void updateComPortList() {
        jcbComPortNumber.removeAllItems();
        for (int i = 0; i < SerialPort.getCommPorts().length; i++) {
            SerialPort currentPort = SerialPort.getCommPorts()[i];
            jcbComPortNumber.addItem(currentPort.getSystemPortName() + " (" + MyUtilities.removeComWord(currentPort.getPortDescription()) + ")");
            if (currentPort.getSystemPortName().equals(prop.getPorts()[0])) {
                jcbComPortNumber.setSelectedIndex(i);
            }
        }
    }
//╨Ъ╨╛╨╗╨╕╤З╨╡╤Б╤В╨▓╨╛ ╤Б╤В╤А╨╛╨║ 1152

    /**
     * Method generated by IntelliJ IDEA GUI Designer
     * >>> IMPORTANT!! <<<
     * DO NOT edit this method OR call it in your code!
     *
     * @noinspection ALL
     */
    private void $$$setupUI$$$() {
        mainPane = new JPanel();
        mainPane.setLayout(new GridLayoutManager(8, 3, new Insets(0, 0, 0, 0), -1, -1));
        comConnection = new JPanel();
        comConnection.setLayout(new GridLayoutManager(8, 3, new Insets(0, 0, 0, 0), -1, -1));
        mainPane.add(comConnection, new GridConstraints(0, 0, 8, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_BOTH, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, null, null, new Dimension(400, -1), 0, false));
        jcbComPortNumber = new JComboBox();
        final DefaultComboBoxModel defaultComboBoxModel1 = new DefaultComboBoxModel();
        jcbComPortNumber.setModel(defaultComboBoxModel1);
        comConnection.add(jcbComPortNumber, new GridConstraints(0, 0, 1, 3, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        jcbComBarity = new JComboBox();
        comConnection.add(jcbComBarity, new GridConstraints(1, 0, 1, 3, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        jcbComSpeed = new JComboBox();
        comConnection.add(jcbComSpeed, new GridConstraints(2, 0, 1, 3, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        jbOpenComPort = new JButton();
        jbOpenComPort.setText("╨Ю╤В╨║╤А╤Л╤В╤М com-╨┐╨╛╤А╤В");
        comConnection.add(jbOpenComPort, new GridConstraints(3, 0, 1, 3, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        jbCloseComPort = new JButton();
        jbCloseComPort.setText("╨Ч╨░╨║╤А╤Л╤В╤М com-╨┐╨╛╤А╤В");
        comConnection.add(jbCloseComPort, new GridConstraints(4, 0, 1, 3, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        jpnColorStatus = new JPanel();
        jpnColorStatus.setLayout(new GridLayoutManager(2, 1, new Insets(0, 0, 0, 0), -1, -1));
        comConnection.add(jpnColorStatus, new GridConstraints(6, 0, 1, 3, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_BOTH, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, null, null, null, 0, false));
        jlbStatus = new JLabel();
        jlbStatus.setText("╨У╨╛╤В╨╛╨▓");
        jpnColorStatus.add(jlbStatus, new GridConstraints(1, 0, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_NONE, GridConstraints.SIZEPOLICY_FIXED, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        jbCmdGetState = new JButton();
        jbCmdGetState.setText("╨Ч╨░╨┐╤А╨╛╤Б ╤Б╨╛╤Б╤В╨╛╤П╨╜╨╕╤П");
        jpnColorStatus.add(jbCmdGetState, new GridConstraints(0, 0, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        tabbedPane1 = new JTabbedPane();
        comConnection.add(tabbedPane1, new GridConstraints(7, 0, 1, 3, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_BOTH, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, null, new Dimension(200, 200), null, 0, false));
        final JPanel panel1 = new JPanel();
        panel1.setLayout(new GridLayoutManager(1, 1, new Insets(0, 0, 0, 0), -1, -1));
        tabbedPane1.addTab("╨Я╨╛╨╗╤М╨╖╨╛╨▓╨░╤В╨╡╨╗╤М╤Б╨║╨╕╨╡", panel1);
        jspReadetNamesUsersCurves = new JScrollPane();
        panel1.add(jspReadetNamesUsersCurves, new GridConstraints(0, 0, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_BOTH, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_WANT_GROW, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_WANT_GROW, null, null, null, 0, false));
        final JPanel panel2 = new JPanel();
        panel2.setLayout(new GridLayoutManager(1, 1, new Insets(0, 0, 0, 0), -1, -1));
        tabbedPane1.addTab("╨б╤В╨░╨╜╨┤╨░╤А╤В╨╜╤Л╨╡", panel2);
        jspReadetNamesStandartCurves = new JScrollPane();
        panel2.add(jspReadetNamesStandartCurves, new GridConstraints(0, 0, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_BOTH, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_WANT_GROW, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_WANT_GROW, null, null, null, 0, false));
        jbCmdSleep = new JButton();
        jbCmdSleep.setText("╨Ъ╨╛╨╝╨░╨╜╨┤╨░ SLEEP");
        comConnection.add(jbCmdSleep, new GridConstraints(5, 1, 1, 2, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        jbCmdWakeUp = new JButton();
        jbCmdWakeUp.setText("╨Ъ╨╛╨╝╨░╨╜╨┤╨░ WAKEUP");
        comConnection.add(jbCmdWakeUp, new GridConstraints(5, 0, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        fileSelect = new JPanel();
        fileSelect.setLayout(new GridLayoutManager(1, 2, new Insets(0, 0, 0, 0), -1, -1));
        mainPane.add(fileSelect, new GridConstraints(0, 2, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_BOTH, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, null, null, null, 0, false));
        jbtSelectFile = new JButton();
        jbtSelectFile.setText("╨Ю╤В╨║╤А╤Л╤В╤М ╤Д╨░╨╣╨╗");
        fileSelect.add(jbtSelectFile, new GridConstraints(0, 1, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        final Spacer spacer1 = new Spacer();
        fileSelect.add(spacer1, new GridConstraints(0, 0, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_WANT_GROW, 1, null, null, null, 0, false));
        jpnGraph = new JPanel();
        jpnGraph.setLayout(new GridLayoutManager(1, 1, new Insets(0, 0, 0, 0), -1, -1));
        mainPane.add(jpnGraph, new GridConstraints(7, 2, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_BOTH, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, new Dimension(200, 200), new Dimension(600, 400), new Dimension(800, 1000), 0, false));
        jpFileSave = new JPanel();
        jpFileSave.setLayout(new GridLayoutManager(1, 3, new Insets(0, 0, 0, 0), -1, -1));
        mainPane.add(jpFileSave, new GridConstraints(2, 2, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_BOTH, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, null, null, null, 0, false));
        jcbFileExtensionForSave = new JComboBox();
        jpFileSave.add(jcbFileExtensionForSave, new GridConstraints(0, 1, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        jbtSaveFile = new JButton();
        jbtSaveFile.setText("╨Ч╨░╨┐╨╕╤Б╤В╤М ╨▓ ╤Д╨░╨╣╨╗");
        jpFileSave.add(jbtSaveFile, new GridConstraints(0, 2, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        jcbFileSourceForSave = new JComboBox();
        jpFileSave.add(jcbFileSourceForSave, new GridConstraints(0, 0, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        jpFileWrite = new JPanel();
        jpFileWrite.setLayout(new GridLayoutManager(2, 5, new Insets(0, 0, 0, 0), -1, -1));
        mainPane.add(jpFileWrite, new GridConstraints(3, 2, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_BOTH, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, null, null, null, 0, false));
        jpnSavedFile = new JPanel();
        jpnSavedFile.setLayout(new GridLayoutManager(1, 1, new Insets(0, 0, 0, 0), -1, -1));
        jpFileWrite.add(jpnSavedFile, new GridConstraints(0, 0, 1, 5, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_BOTH, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, null, null, null, 0, false));
        jspSavedFile = new JScrollPane();
        jpnSavedFile.add(jspSavedFile, new GridConstraints(0, 0, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_BOTH, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_WANT_GROW, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_WANT_GROW, null, null, null, 0, false));
        jlbSavedFile = new JLabel();
        jlbSavedFile.setText(" ");
        jspSavedFile.setViewportView(jlbSavedFile);
        jcbMemoryAddres = new JComboBox();
        jpFileWrite.add(jcbMemoryAddres, new GridConstraints(1, 2, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        jcbFileSourceForWrite = new JComboBox();
        jpFileWrite.add(jcbFileSourceForWrite, new GridConstraints(1, 0, 1, 2, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        jbtWrite = new JButton();
        jbtWrite.setText("╨Ч╨░╨┐╨╕╤Б╨░╤В╤М ╨▓ ╨┐╤А╨╕╨▒╨╛╤А");
        jpFileWrite.add(jbtWrite, new GridConstraints(1, 3, 1, 2, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        jpEditGraph = new JPanel();
        jpEditGraph.setLayout(new GridLayoutManager(2, 4, new Insets(0, 0, 0, 0), -1, -1));
        mainPane.add(jpEditGraph, new GridConstraints(5, 2, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_BOTH, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, null, null, null, 0, false));
        jtfKelvinMeasured = new JTextField();
        jtfKelvinMeasured.setText("296");
        jpEditGraph.add(jtfKelvinMeasured, new GridConstraints(0, 1, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_WANT_GROW, GridConstraints.SIZEPOLICY_FIXED, null, new Dimension(150, -1), null, 0, false));
        jtfVoltsMeasured = new JTextField();
        jtfVoltsMeasured.setText("0,89586");
        jpEditGraph.add(jtfVoltsMeasured, new GridConstraints(0, 2, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_WANT_GROW, GridConstraints.SIZEPOLICY_FIXED, null, new Dimension(150, -1), null, 0, false));
        jbtCalculate = new JButton();
        jbtCalculate.setText("╨а╨░╤Б╤Б╤З╨╕╤В╨░╤В╤М");
        jpEditGraph.add(jbtCalculate, new GridConstraints(0, 3, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        jlbNearestPoint = new JLabel();
        jlbNearestPoint.setText("╨в╨╡╨╝╨┐╨╡╤А╨░╤В╤Г╤А╨░");
        jpEditGraph.add(jlbNearestPoint, new GridConstraints(1, 1, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_NONE, GridConstraints.SIZEPOLICY_FIXED, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        jlbAddingVolts = new JLabel();
        jlbAddingVolts.setText("╨Э╨░╨┐╤А╤П╨╢╨╡╨╜╨╕╨╡");
        jpEditGraph.add(jlbAddingVolts, new GridConstraints(1, 2, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_NONE, GridConstraints.SIZEPOLICY_FIXED, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        jcbFileSourceForCalc = new JComboBox();
        final DefaultComboBoxModel defaultComboBoxModel2 = new DefaultComboBoxModel();
        jcbFileSourceForCalc.setModel(defaultComboBoxModel2);
        jpEditGraph.add(jcbFileSourceForCalc, new GridConstraints(0, 0, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        final JLabel label1 = new JLabel();
        label1.setText("╨Ф╨░╨╜╨╜╤Л╨╡");
        jpEditGraph.add(label1, new GridConstraints(1, 0, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_NONE, GridConstraints.SIZEPOLICY_FIXED, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        jpGraphActions = new JPanel();
        jpGraphActions.setLayout(new GridLayoutManager(1, 4, new Insets(0, 0, 0, 0), -1, -1));
        mainPane.add(jpGraphActions, new GridConstraints(6, 2, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_BOTH, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, null, null, null, 0, false));
        jbtClearGraph = new JButton();
        jbtClearGraph.setText("╨Ю╤З╨╕╤Б╤В╨╕╤В╤М ╨│╤А╨░╤Д╨╕╨║");
        jpGraphActions.add(jbtClearGraph, new GridConstraints(0, 0, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        jbtAddPolyCalculated = new JButton();
        jbtAddPolyCalculated.setText("╨Я╨╛╤Б╤В╤А╨╛╨╕╤В╤М ╨╕╨╖ ╤А╨░╤Б╤Б╤З╨╕╤В╨░╨╜╨╜╨╛╨│╨╛");
        jpGraphActions.add(jbtAddPolyCalculated, new GridConstraints(0, 2, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        jbtAddPolyFromFile = new JButton();
        jbtAddPolyFromFile.setText("╨Я╨╛╤Б╤В╤А╨╛╨╕╤В╤М ╨╕╨╖ ╤Д╨░╨╣╨╗╨░");
        jpGraphActions.add(jbtAddPolyFromFile, new GridConstraints(0, 1, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        jbtAddPolyFromDevice = new JButton();
        jbtAddPolyFromDevice.setText("╨Я╨╛╤Б╤В╤А╨╛╨╕╤В╤М ╨╕╨╖ ╨┐╤А╨╕╨▒╨╛╤А╨░");
        jpGraphActions.add(jbtAddPolyFromDevice, new GridConstraints(0, 3, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        jpDataTranserProggres = new JPanel();
        jpDataTranserProggres.setLayout(new GridLayoutManager(1, 1, new Insets(0, 0, 0, 0), -1, -1));
        mainPane.add(jpDataTranserProggres, new GridConstraints(4, 2, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_BOTH, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, null, null, null, 0, false));
        jpbCommandSending = new JProgressBar();
        jpDataTranserProggres.add(jpbCommandSending, new GridConstraints(0, 0, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_WANT_GROW, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        jtpFilePreview = new JTabbedPane();
        mainPane.add(jtpFilePreview, new GridConstraints(0, 1, 8, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_BOTH, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, null, new Dimension(200, 200), null, 0, false));
        jtpFromFileCurvePreview = new JPanel();
        jtpFromFileCurvePreview.setLayout(new GridLayoutManager(1, 1, new Insets(0, 0, 0, 0), -1, -1));
        jtpFilePreview.addTab("╨Ш╨╖ ╤Д╨░╨╣╨╗╨░", jtpFromFileCurvePreview);
        jpFromFileCurvePreview = new JPanel();
        jpFromFileCurvePreview.setLayout(new GridLayoutManager(2, 1, new Insets(0, 0, 0, 0), -1, -1));
        jtpFromFileCurvePreview.add(jpFromFileCurvePreview, new GridConstraints(0, 0, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_BOTH, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, new Dimension(300, 300), new Dimension(320, -1), new Dimension(350, -1), 0, false));
        jpFromFileCurveInformation = new JPanel();
        jpFromFileCurveInformation.setLayout(new GridLayoutManager(7, 1, new Insets(0, 0, 0, 0), -1, -1));
        jpFromFileCurvePreview.add(jpFromFileCurveInformation, new GridConstraints(0, 0, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_BOTH, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, new Dimension(300, -1), new Dimension(320, -1), new Dimension(350, -1), 0, false));
        jpFromFileCurveName = new JPanel();
        jpFromFileCurveName.setLayout(new GridLayoutManager(1, 3, new Insets(0, 0, 0, 0), -1, -1));
        jpFromFileCurveInformation.add(jpFromFileCurveName, new GridConstraints(0, 0, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_BOTH, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, new Dimension(150, -1), new Dimension(200, -1), new Dimension(200, -1), 0, false));
        jlbFromFileCurveName = new JLabel();
        jlbFromFileCurveName.setText("Curve Name");
        jpFromFileCurveName.add(jlbFromFileCurveName, new GridConstraints(0, 0, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_NONE, GridConstraints.SIZEPOLICY_FIXED, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        jtfFromFileCurveName = new JTextField();
        jtfFromFileCurveName.setEditable(false);
        jtfFromFileCurveName.setEnabled(false);
        jpFromFileCurveName.add(jtfFromFileCurveName, new GridConstraints(0, 2, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_CAN_GROW, new Dimension(80, -1), new Dimension(100, -1), new Dimension(100, -1), 0, false));
        final Spacer spacer2 = new Spacer();
        jpFromFileCurveName.add(spacer2, new GridConstraints(0, 1, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_WANT_GROW, 1, null, null, null, 0, false));
        jpFromFileSerialNumber = new JPanel();
        jpFromFileSerialNumber.setLayout(new GridLayoutManager(1, 3, new Insets(0, 0, 0, 0), -1, -1));
        jpFromFileCurveInformation.add(jpFromFileSerialNumber, new GridConstraints(1, 0, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_BOTH, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, new Dimension(150, -1), new Dimension(200, -1), new Dimension(200, -1), 0, false));
        jlbFromFileSerialNumber = new JLabel();
        jlbFromFileSerialNumber.setText("Serial Number");
        jpFromFileSerialNumber.add(jlbFromFileSerialNumber, new GridConstraints(0, 0, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_NONE, GridConstraints.SIZEPOLICY_FIXED, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        jtfFromFileSerialNumber = new JTextField();
        jtfFromFileSerialNumber.setEditable(false);
        jtfFromFileSerialNumber.setEnabled(false);
        jpFromFileSerialNumber.add(jtfFromFileSerialNumber, new GridConstraints(0, 2, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_CAN_GROW, new Dimension(80, -1), new Dimension(100, -1), new Dimension(100, -1), 0, false));
        final Spacer spacer3 = new Spacer();
        jpFromFileSerialNumber.add(spacer3, new GridConstraints(0, 1, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_WANT_GROW, 1, null, null, null, 0, false));
        jpFromFilePointLimit = new JPanel();
        jpFromFilePointLimit.setLayout(new GridLayoutManager(1, 3, new Insets(0, 0, 0, 0), -1, -1));
        jpFromFileCurveInformation.add(jpFromFilePointLimit, new GridConstraints(2, 0, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_BOTH, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, new Dimension(150, -1), new Dimension(200, -1), new Dimension(200, -1), 0, false));
        jlbFromFilePointLimit = new JLabel();
        jlbFromFilePointLimit.setText("Point Limit");
        jpFromFilePointLimit.add(jlbFromFilePointLimit, new GridConstraints(0, 0, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_NONE, GridConstraints.SIZEPOLICY_FIXED, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        jtfFromFilePointLimit = new JTextField();
        jtfFromFilePointLimit.setEditable(false);
        jtfFromFilePointLimit.setEnabled(false);
        jpFromFilePointLimit.add(jtfFromFilePointLimit, new GridConstraints(0, 2, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_CAN_GROW, new Dimension(80, -1), new Dimension(100, -1), new Dimension(100, -1), 0, false));
        final Spacer spacer4 = new Spacer();
        jpFromFilePointLimit.add(spacer4, new GridConstraints(0, 1, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_WANT_GROW, 1, null, null, null, 0, false));
        jpFromFileCurveFormat = new JPanel();
        jpFromFileCurveFormat.setLayout(new GridLayoutManager(1, 3, new Insets(0, 0, 0, 0), -1, -1));
        jpFromFileCurveInformation.add(jpFromFileCurveFormat, new GridConstraints(3, 0, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_BOTH, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, new Dimension(150, -1), new Dimension(200, -1), new Dimension(200, -1), 0, false));
        jlbFromFileCurveFormat = new JLabel();
        jlbFromFileCurveFormat.setText("Curve Format");
        jpFromFileCurveFormat.add(jlbFromFileCurveFormat, new GridConstraints(0, 0, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_NONE, GridConstraints.SIZEPOLICY_FIXED, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        jcbFromFileCurveFormat = new JComboBox();
        jcbFromFileCurveFormat.setEnabled(false);
        jpFromFileCurveFormat.add(jcbFromFileCurveFormat, new GridConstraints(0, 2, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_CAN_GROW, new Dimension(80, -1), new Dimension(100, -1), new Dimension(100, -1), 0, false));
        final Spacer spacer5 = new Spacer();
        jpFromFileCurveFormat.add(spacer5, new GridConstraints(0, 1, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_WANT_GROW, 1, null, null, null, 0, false));
        jpFromFileTemperatCoeff = new JPanel();
        jpFromFileTemperatCoeff.setLayout(new GridLayoutManager(1, 3, new Insets(0, 0, 0, 0), -1, -1));
        jpFromFileCurveInformation.add(jpFromFileTemperatCoeff, new GridConstraints(4, 0, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_BOTH, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, new Dimension(150, -1), new Dimension(200, -1), new Dimension(200, -1), 0, false));
        jlbFromFileTermCoef = new JLabel();
        jlbFromFileTermCoef.setText("Term koef type");
        jpFromFileTemperatCoeff.add(jlbFromFileTermCoef, new GridConstraints(0, 0, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_NONE, GridConstraints.SIZEPOLICY_FIXED, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        jtfFromFileTermCoef = new JTextField();
        jtfFromFileTermCoef.setEditable(false);
        jtfFromFileTermCoef.setEnabled(false);
        jpFromFileTemperatCoeff.add(jtfFromFileTermCoef, new GridConstraints(0, 2, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_CAN_GROW, new Dimension(80, -1), new Dimension(100, -1), new Dimension(100, -1), 0, false));
        final Spacer spacer6 = new Spacer();
        jpFromFileTemperatCoeff.add(spacer6, new GridConstraints(0, 1, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_WANT_GROW, 1, null, null, null, 0, false));
        jpFromFileNumberOfBreakpoints = new JPanel();
        jpFromFileNumberOfBreakpoints.setLayout(new GridLayoutManager(1, 3, new Insets(0, 0, 0, 0), -1, -1));
        jpFromFileCurveInformation.add(jpFromFileNumberOfBreakpoints, new GridConstraints(5, 0, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_BOTH, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, new Dimension(150, -1), new Dimension(200, -1), new Dimension(200, -1), 0, false));
        jlbFromFileNumbeCounts = new JLabel();
        jlbFromFileNumbeCounts.setText("Points Count");
        jpFromFileNumberOfBreakpoints.add(jlbFromFileNumbeCounts, new GridConstraints(0, 0, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_NONE, GridConstraints.SIZEPOLICY_FIXED, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        jtfFromFileNumbeCounts = new JTextField();
        jtfFromFileNumbeCounts.setEditable(false);
        jtfFromFileNumbeCounts.setEnabled(false);
        jpFromFileNumberOfBreakpoints.add(jtfFromFileNumbeCounts, new GridConstraints(0, 2, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_CAN_GROW, new Dimension(80, -1), new Dimension(100, -1), new Dimension(100, -1), 0, false));
        final Spacer spacer7 = new Spacer();
        jpFromFileNumberOfBreakpoints.add(spacer7, new GridConstraints(0, 1, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_WANT_GROW, 1, null, null, null, 0, false));
        jpFromFileTable = new JPanel();
        jpFromFileTable.setLayout(new GridLayoutManager(1, 3, new Insets(0, 0, 0, 0), -1, -1));
        jpFromFileCurvePreview.add(jpFromFileTable, new GridConstraints(1, 0, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_BOTH, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, null, null, null, 0, false));
        jspFromFileTable = new JScrollPane();
        jpFromFileTable.add(jspFromFileTable, new GridConstraints(0, 1, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_BOTH, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_WANT_GROW, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_WANT_GROW, new Dimension(100, 200), new Dimension(200, 350), new Dimension(250, 400), 0, false));
        jtbFromFilePreview = new JTable();
        jspFromFileTable.setViewportView(jtbFromFilePreview);
        final Spacer spacer8 = new Spacer();
        jpFromFileTable.add(spacer8, new GridConstraints(0, 2, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_WANT_GROW, 1, null, null, null, 0, false));
        final Spacer spacer9 = new Spacer();
        jpFromFileTable.add(spacer9, new GridConstraints(0, 0, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_WANT_GROW, 1, null, null, null, 0, false));
        jtpCalculatedCurvePreview = new JPanel();
        jtpCalculatedCurvePreview.setLayout(new GridLayoutManager(1, 1, new Insets(0, 0, 0, 0), -1, -1));
        jtpFilePreview.addTab("╨а╨░╤Б╤Б╤З╨╕╤В╨░╨╜╨╛", jtpCalculatedCurvePreview);
        jpCalculatedCurvePreview = new JPanel();
        jpCalculatedCurvePreview.setLayout(new GridLayoutManager(2, 1, new Insets(0, 0, 0, 0), -1, -1));
        jtpCalculatedCurvePreview.add(jpCalculatedCurvePreview, new GridConstraints(0, 0, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_BOTH, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, new Dimension(300, -1), new Dimension(320, -1), new Dimension(350, -1), 0, false));
        jpCalculatedCurveInformation = new JPanel();
        jpCalculatedCurveInformation.setLayout(new GridLayoutManager(6, 1, new Insets(0, 0, 0, 0), -1, -1));
        jpCalculatedCurvePreview.add(jpCalculatedCurveInformation, new GridConstraints(0, 0, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_BOTH, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, new Dimension(300, -1), new Dimension(320, -1), new Dimension(350, -1), 0, false));
        jpnCalculatedCurveName = new JPanel();
        jpnCalculatedCurveName.setLayout(new GridLayoutManager(1, 3, new Insets(0, 0, 0, 0), -1, -1));
        jpCalculatedCurveInformation.add(jpnCalculatedCurveName, new GridConstraints(0, 0, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_BOTH, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, new Dimension(150, -1), new Dimension(200, -1), new Dimension(200, -1), 0, false));
        jlbCalculatedCurveName = new JLabel();
        jlbCalculatedCurveName.setText("╨Ш╨╝╤П ╨║╤А╨╕╨▓╨╛╨╣");
        jpnCalculatedCurveName.add(jlbCalculatedCurveName, new GridConstraints(0, 0, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_NONE, GridConstraints.SIZEPOLICY_FIXED, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        jtfCalculatedCurveName = new JTextField();
        jtfCalculatedCurveName.setEditable(true);
        jtfCalculatedCurveName.setEnabled(true);
        jpnCalculatedCurveName.add(jtfCalculatedCurveName, new GridConstraints(0, 2, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_CAN_GROW, new Dimension(80, -1), new Dimension(100, -1), new Dimension(100, -1), 0, false));
        final Spacer spacer10 = new Spacer();
        jpnCalculatedCurveName.add(spacer10, new GridConstraints(0, 1, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_WANT_GROW, 1, null, null, null, 0, false));
        jpCalculatedSerialNumber = new JPanel();
        jpCalculatedSerialNumber.setLayout(new GridLayoutManager(1, 3, new Insets(0, 0, 0, 0), -1, -1));
        jpCalculatedCurveInformation.add(jpCalculatedSerialNumber, new GridConstraints(1, 0, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_BOTH, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, new Dimension(150, -1), new Dimension(200, -1), new Dimension(200, -1), 0, false));
        jlbCalculatedSerialNumber = new JLabel();
        jlbCalculatedSerialNumber.setText("╨Ш╨╝╤П ╤Б╨╡╨╜╤Б╨╛╤А╨░");
        jpCalculatedSerialNumber.add(jlbCalculatedSerialNumber, new GridConstraints(0, 0, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_NONE, GridConstraints.SIZEPOLICY_FIXED, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        jtfCalculatedSerialNumber = new JTextField();
        jtfCalculatedSerialNumber.setEditable(true);
        jtfCalculatedSerialNumber.setEnabled(true);
        jpCalculatedSerialNumber.add(jtfCalculatedSerialNumber, new GridConstraints(0, 2, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_CAN_GROW, new Dimension(80, -1), new Dimension(100, -1), new Dimension(100, -1), 0, false));
        final Spacer spacer11 = new Spacer();
        jpCalculatedSerialNumber.add(spacer11, new GridConstraints(0, 1, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_WANT_GROW, 1, null, null, null, 0, false));
        jpCalculatedPointLimit = new JPanel();
        jpCalculatedPointLimit.setLayout(new GridLayoutManager(1, 3, new Insets(0, 0, 0, 0), -1, -1));
        jpCalculatedCurveInformation.add(jpCalculatedPointLimit, new GridConstraints(2, 0, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_BOTH, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, new Dimension(150, -1), new Dimension(200, -1), new Dimension(200, -1), 0, false));
        jlpCalculatedPointLimit = new JLabel();
        jlpCalculatedPointLimit.setText("╨Ь╨░╨║╤Б. ╨╖╨╜╨░╤З. (K)");
        jpCalculatedPointLimit.add(jlpCalculatedPointLimit, new GridConstraints(0, 0, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_NONE, GridConstraints.SIZEPOLICY_FIXED, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        jtfCalculatedPointLimit = new JTextField();
        jtfCalculatedPointLimit.setEditable(true);
        jtfCalculatedPointLimit.setEnabled(true);
        jpCalculatedPointLimit.add(jtfCalculatedPointLimit, new GridConstraints(0, 2, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_CAN_GROW, new Dimension(80, -1), new Dimension(100, -1), new Dimension(100, -1), 0, false));
        final Spacer spacer12 = new Spacer();
        jpCalculatedPointLimit.add(spacer12, new GridConstraints(0, 1, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_WANT_GROW, 1, null, null, null, 0, false));
        jpCalculatedCurveFormat = new JPanel();
        jpCalculatedCurveFormat.setLayout(new GridLayoutManager(1, 3, new Insets(0, 0, 0, 0), -1, -1));
        jpCalculatedCurveInformation.add(jpCalculatedCurveFormat, new GridConstraints(3, 0, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_BOTH, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, new Dimension(150, -1), new Dimension(200, -1), new Dimension(200, -1), 0, false));
        jlbCalculatedCurveFormat = new JLabel();
        jlbCalculatedCurveFormat.setText("╨д╨╛╤А╨╝╨░╤В ╨║╤А╨╕╨▓╨╛╨╣");
        jpCalculatedCurveFormat.add(jlbCalculatedCurveFormat, new GridConstraints(0, 0, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_NONE, GridConstraints.SIZEPOLICY_FIXED, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        jcbCalculatedCurveFormat = new JComboBox();
        jcbCalculatedCurveFormat.setEditable(true);
        jcbCalculatedCurveFormat.setEnabled(true);
        jpCalculatedCurveFormat.add(jcbCalculatedCurveFormat, new GridConstraints(0, 2, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_CAN_GROW, new Dimension(80, -1), new Dimension(100, -1), new Dimension(100, -1), 0, false));
        final Spacer spacer13 = new Spacer();
        jpCalculatedCurveFormat.add(spacer13, new GridConstraints(0, 1, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_WANT_GROW, 1, null, null, null, 0, false));
        jpCalculatedTemperatCoeff = new JPanel();
        jpCalculatedTemperatCoeff.setLayout(new GridLayoutManager(1, 3, new Insets(0, 0, 0, 0), -1, -1));
        jpCalculatedCurveInformation.add(jpCalculatedTemperatCoeff, new GridConstraints(4, 0, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_BOTH, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, new Dimension(150, -1), new Dimension(200, -1), new Dimension(200, -1), 0, false));
        jlbCalculatedTermCoef = new JLabel();
        jlbCalculatedTermCoef.setText("╨Ч╨░╨▓╨╕╤Б╨╕╨╝╨╛╤Б╤В╤М");
        jpCalculatedTemperatCoeff.add(jlbCalculatedTermCoef, new GridConstraints(0, 0, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_NONE, GridConstraints.SIZEPOLICY_FIXED, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        jtfCalculatedTermCoef = new JTextField();
        jtfCalculatedTermCoef.setEditable(true);
        jtfCalculatedTermCoef.setEnabled(true);
        jpCalculatedTemperatCoeff.add(jtfCalculatedTermCoef, new GridConstraints(0, 2, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_CAN_GROW, new Dimension(80, -1), new Dimension(100, -1), new Dimension(100, -1), 0, false));
        final Spacer spacer14 = new Spacer();
        jpCalculatedTemperatCoeff.add(spacer14, new GridConstraints(0, 1, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_WANT_GROW, 1, null, null, null, 0, false));
        jpCalculatedNumberOfBreakpoints = new JPanel();
        jpCalculatedNumberOfBreakpoints.setLayout(new GridLayoutManager(1, 3, new Insets(0, 0, 0, 0), -1, -1));
        jpCalculatedCurveInformation.add(jpCalculatedNumberOfBreakpoints, new GridConstraints(5, 0, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_BOTH, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, new Dimension(150, -1), new Dimension(200, -1), new Dimension(200, -1), 0, false));
        jlbCalculatedNumbeCounts = new JLabel();
        jlbCalculatedNumbeCounts.setText("╨в╨╛╤З╨╡╨║ ╨▓ ╨║╤А╨╕╨▓╨╛╨╣");
        jpCalculatedNumberOfBreakpoints.add(jlbCalculatedNumbeCounts, new GridConstraints(0, 0, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_NONE, GridConstraints.SIZEPOLICY_FIXED, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        jtfCalculatedNumbeCounts = new JTextField();
        jtfCalculatedNumbeCounts.setEditable(true);
        jtfCalculatedNumbeCounts.setEnabled(true);
        jpCalculatedNumberOfBreakpoints.add(jtfCalculatedNumbeCounts, new GridConstraints(0, 2, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_CAN_GROW, new Dimension(80, -1), new Dimension(100, -1), new Dimension(100, -1), 0, false));
        final Spacer spacer15 = new Spacer();
        jpCalculatedNumberOfBreakpoints.add(spacer15, new GridConstraints(0, 1, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_WANT_GROW, 1, null, null, null, 0, false));
        jpCalculatedTable = new JPanel();
        jpCalculatedTable.setLayout(new GridLayoutManager(1, 3, new Insets(0, 0, 0, 0), -1, -1));
        jpCalculatedCurvePreview.add(jpCalculatedTable, new GridConstraints(1, 0, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_BOTH, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, null, null, null, 0, false));
        jspCalculatedTable = new JScrollPane();
        jpCalculatedTable.add(jspCalculatedTable, new GridConstraints(0, 1, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_BOTH, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_WANT_GROW, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_WANT_GROW, new Dimension(100, 200), new Dimension(200, 350), new Dimension(250, 400), 0, false));
        jtbCalculatedPreview = new JTable();
        jspCalculatedTable.setViewportView(jtbCalculatedPreview);
        final Spacer spacer16 = new Spacer();
        jpCalculatedTable.add(spacer16, new GridConstraints(0, 2, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_WANT_GROW, 1, null, null, null, 0, false));
        final Spacer spacer17 = new Spacer();
        jpCalculatedTable.add(spacer17, new GridConstraints(0, 0, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_WANT_GROW, 1, null, null, null, 0, false));
        jtpFromDeviceCurvePreview = new JPanel();
        jtpFromDeviceCurvePreview.setLayout(new GridLayoutManager(1, 1, new Insets(0, 0, 0, 0), -1, -1));
        jtpFilePreview.addTab("╨Ш╨╖ ╨┐╤А╨╕╨▒╨╛╤А╨░", jtpFromDeviceCurvePreview);
        jpFromDeviceCurvePreview = new JPanel();
        jpFromDeviceCurvePreview.setLayout(new GridLayoutManager(2, 1, new Insets(0, 0, 0, 0), -1, -1));
        jtpFromDeviceCurvePreview.add(jpFromDeviceCurvePreview, new GridConstraints(0, 0, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_BOTH, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, new Dimension(300, -1), new Dimension(320, -1), new Dimension(350, -1), 0, false));
        jpCurveInformationSelected = new JPanel();
        jpCurveInformationSelected.setLayout(new GridLayoutManager(6, 1, new Insets(0, 0, 0, 0), -1, -1));
        jpFromDeviceCurvePreview.add(jpCurveInformationSelected, new GridConstraints(0, 0, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_BOTH, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, new Dimension(300, -1), new Dimension(320, -1), new Dimension(350, -1), 0, false));
        jpFromDeviceCurveName = new JPanel();
        jpFromDeviceCurveName.setLayout(new GridLayoutManager(1, 3, new Insets(0, 0, 0, 0), -1, -1));
        jpCurveInformationSelected.add(jpFromDeviceCurveName, new GridConstraints(0, 0, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_BOTH, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, new Dimension(150, -1), new Dimension(200, -1), new Dimension(200, -1), 0, false));
        jlbFromDeviceCurveName = new JLabel();
        jlbFromDeviceCurveName.setText("Curve Name");
        jpFromDeviceCurveName.add(jlbFromDeviceCurveName, new GridConstraints(0, 0, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_NONE, GridConstraints.SIZEPOLICY_FIXED, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        jtfFromDeviceCurveName = new JTextField();
        jtfFromDeviceCurveName.setEditable(false);
        jtfFromDeviceCurveName.setEnabled(false);
        jpFromDeviceCurveName.add(jtfFromDeviceCurveName, new GridConstraints(0, 2, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_CAN_GROW, new Dimension(80, -1), new Dimension(100, -1), new Dimension(100, -1), 0, false));
        final Spacer spacer18 = new Spacer();
        jpFromDeviceCurveName.add(spacer18, new GridConstraints(0, 1, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_WANT_GROW, 1, null, null, null, 0, false));
        jpFromDeviceSerialNumber = new JPanel();
        jpFromDeviceSerialNumber.setLayout(new GridLayoutManager(1, 3, new Insets(0, 0, 0, 0), -1, -1));
        jpCurveInformationSelected.add(jpFromDeviceSerialNumber, new GridConstraints(1, 0, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_BOTH, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, new Dimension(150, -1), new Dimension(200, -1), new Dimension(200, -1), 0, false));
        jlbFromDeviceSerialNumber = new JLabel();
        jlbFromDeviceSerialNumber.setText("Serial Number");
        jpFromDeviceSerialNumber.add(jlbFromDeviceSerialNumber, new GridConstraints(0, 0, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_NONE, GridConstraints.SIZEPOLICY_FIXED, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        jtfFromDeviceSerialNumber = new JTextField();
        jtfFromDeviceSerialNumber.setEditable(false);
        jtfFromDeviceSerialNumber.setEnabled(false);
        jpFromDeviceSerialNumber.add(jtfFromDeviceSerialNumber, new GridConstraints(0, 2, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_CAN_GROW, new Dimension(80, -1), new Dimension(100, -1), new Dimension(100, -1), 0, false));
        final Spacer spacer19 = new Spacer();
        jpFromDeviceSerialNumber.add(spacer19, new GridConstraints(0, 1, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_WANT_GROW, 1, null, null, null, 0, false));
        jpFromDevicePointLimit = new JPanel();
        jpFromDevicePointLimit.setLayout(new GridLayoutManager(1, 3, new Insets(0, 0, 0, 0), -1, -1));
        jpCurveInformationSelected.add(jpFromDevicePointLimit, new GridConstraints(2, 0, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_BOTH, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, new Dimension(150, -1), new Dimension(200, -1), new Dimension(200, -1), 0, false));
        jlbFromDevicePointLimit = new JLabel();
        jlbFromDevicePointLimit.setText("Point Limit");
        jpFromDevicePointLimit.add(jlbFromDevicePointLimit, new GridConstraints(0, 0, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_NONE, GridConstraints.SIZEPOLICY_FIXED, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        jtfFromDevicePointLimit = new JTextField();
        jtfFromDevicePointLimit.setEditable(false);
        jtfFromDevicePointLimit.setEnabled(false);
        jpFromDevicePointLimit.add(jtfFromDevicePointLimit, new GridConstraints(0, 2, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_CAN_GROW, new Dimension(80, -1), new Dimension(100, -1), new Dimension(100, -1), 0, false));
        final Spacer spacer20 = new Spacer();
        jpFromDevicePointLimit.add(spacer20, new GridConstraints(0, 1, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_WANT_GROW, 1, null, null, null, 0, false));
        jpFromDeviceCurveFormat = new JPanel();
        jpFromDeviceCurveFormat.setLayout(new GridLayoutManager(1, 3, new Insets(0, 0, 0, 0), -1, -1));
        jpCurveInformationSelected.add(jpFromDeviceCurveFormat, new GridConstraints(3, 0, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_BOTH, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, new Dimension(150, -1), new Dimension(200, -1), new Dimension(200, -1), 0, false));
        jlbFromDeviceCurveFormat = new JLabel();
        jlbFromDeviceCurveFormat.setText("Curve Format");
        jpFromDeviceCurveFormat.add(jlbFromDeviceCurveFormat, new GridConstraints(0, 0, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_NONE, GridConstraints.SIZEPOLICY_FIXED, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        jcbFromDeviceCurveFormat = new JComboBox();
        jcbFromDeviceCurveFormat.setEditable(false);
        jcbFromDeviceCurveFormat.setEnabled(false);
        jpFromDeviceCurveFormat.add(jcbFromDeviceCurveFormat, new GridConstraints(0, 2, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_CAN_GROW, new Dimension(80, -1), new Dimension(100, -1), new Dimension(100, -1), 0, false));
        final Spacer spacer21 = new Spacer();
        jpFromDeviceCurveFormat.add(spacer21, new GridConstraints(0, 1, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_WANT_GROW, 1, null, null, null, 0, false));
        jpFromDeviceTemperatCoeff = new JPanel();
        jpFromDeviceTemperatCoeff.setLayout(new GridLayoutManager(1, 3, new Insets(0, 0, 0, 0), -1, -1));
        jpCurveInformationSelected.add(jpFromDeviceTemperatCoeff, new GridConstraints(4, 0, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_BOTH, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, new Dimension(150, -1), new Dimension(200, -1), new Dimension(200, -1), 0, false));
        jlbFromDeviceTermCoef = new JLabel();
        jlbFromDeviceTermCoef.setText("Term koef type");
        jpFromDeviceTemperatCoeff.add(jlbFromDeviceTermCoef, new GridConstraints(0, 0, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_NONE, GridConstraints.SIZEPOLICY_FIXED, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        jtfFromDeviceTermCoef = new JTextField();
        jtfFromDeviceTermCoef.setEditable(false);
        jtfFromDeviceTermCoef.setEnabled(false);
        jpFromDeviceTemperatCoeff.add(jtfFromDeviceTermCoef, new GridConstraints(0, 2, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_CAN_GROW, new Dimension(80, -1), new Dimension(100, -1), new Dimension(100, -1), 0, false));
        final Spacer spacer22 = new Spacer();
        jpFromDeviceTemperatCoeff.add(spacer22, new GridConstraints(0, 1, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_WANT_GROW, 1, null, null, null, 0, false));
        jpFromDeviceNumberOfBreakpoints = new JPanel();
        jpFromDeviceNumberOfBreakpoints.setLayout(new GridLayoutManager(1, 3, new Insets(0, 0, 0, 0), -1, -1));
        jpCurveInformationSelected.add(jpFromDeviceNumberOfBreakpoints, new GridConstraints(5, 0, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_BOTH, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, new Dimension(150, -1), new Dimension(200, -1), new Dimension(200, -1), 0, false));
        jlbFromDeviceNumbeCounts = new JLabel();
        jlbFromDeviceNumbeCounts.setText("Points Count");
        jpFromDeviceNumberOfBreakpoints.add(jlbFromDeviceNumbeCounts, new GridConstraints(0, 0, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_NONE, GridConstraints.SIZEPOLICY_FIXED, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        jtfFromDeviceNumbeCounts = new JTextField();
        jtfFromDeviceNumbeCounts.setEditable(false);
        jtfFromDeviceNumbeCounts.setEnabled(false);
        jpFromDeviceNumberOfBreakpoints.add(jtfFromDeviceNumbeCounts, new GridConstraints(0, 2, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_CAN_GROW, new Dimension(80, -1), new Dimension(100, -1), new Dimension(100, -1), 0, false));
        final Spacer spacer23 = new Spacer();
        jpFromDeviceNumberOfBreakpoints.add(spacer23, new GridConstraints(0, 1, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_WANT_GROW, 1, null, null, null, 0, false));
        jpFromDeviceTable = new JPanel();
        jpFromDeviceTable.setLayout(new GridLayoutManager(1, 3, new Insets(0, 0, 0, 0), -1, -1));
        jpFromDeviceCurvePreview.add(jpFromDeviceTable, new GridConstraints(1, 0, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_BOTH, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, null, null, null, 0, false));
        jspFromDeviceTable = new JScrollPane();
        jpFromDeviceTable.add(jspFromDeviceTable, new GridConstraints(0, 1, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_BOTH, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_WANT_GROW, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_WANT_GROW, new Dimension(100, 200), new Dimension(200, 350), new Dimension(250, 400), 0, false));
        jtbFromDevicePreview = new JTable();
        jspFromDeviceTable.setViewportView(jtbFromDevicePreview);
        final Spacer spacer24 = new Spacer();
        jpFromDeviceTable.add(spacer24, new GridConstraints(0, 2, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_WANT_GROW, 1, null, null, null, 0, false));
        final Spacer spacer25 = new Spacer();
        jpFromDeviceTable.add(spacer25, new GridConstraints(0, 0, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_WANT_GROW, 1, null, null, null, 0, false));
        jpnSelectedFile = new JPanel();
        jpnSelectedFile.setLayout(new GridLayoutManager(1, 1, new Insets(0, 0, 0, 0), -1, -1));
        mainPane.add(jpnSelectedFile, new GridConstraints(1, 2, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_BOTH, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, null, null, null, 0, false));
        jspSelectedFile = new JScrollPane();
        jpnSelectedFile.add(jspSelectedFile, new GridConstraints(0, 0, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_BOTH, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_WANT_GROW, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_WANT_GROW, null, null, null, 0, false));
        jlbSelectedFile = new JLabel();
        jlbSelectedFile.setText(" ");
        jspSelectedFile.setViewportView(jlbSelectedFile);
    }

    /**
     * @noinspection ALL
     */
    public JComponent $$$getRootComponent$$$() {
        return mainPane;
    }

    private void createUIComponents() {
        // TODO: place custom component creation code here
    }

    @Override
    public void renderData() {
        //ToDo ╨┐╤А╨╕╨┤╤Г╨╝╨░╤В╤М ╤З╤В╨╛ ╨╜╨╕╨▒╤Г╨┤╤М ╨║╤А╨░╤Б╨╕╨▓╨╛╨╡
    }

    @Override
    public boolean isEnable() {
        return true;
    }
}
