package org.example.services;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.net.ConnectException;
import java.util.ArrayList;
import java.util.List;

import com.fazecast.jSerialComm.SerialPort;
import org.example.core.MainLeftPanelState;
import org.example.core.MainLeftPanelStateCollection;
import org.example.services.connectionPool.AnyPoolService;
import org.example.services.connectionPool.ComDataCollector;
import org.example.services.properties.MyProperties;
import org.example.services.uiagnistic.SerialLifecycleService;
import org.example.transport.serial.ComPort;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Тесты SerialLifecycleService — открытия/закрытия портов и проверки занятости.
 * AnyPoolService и ComDataCollector мокаются (реальные открывают COM-порты),
 * ConnectionSettingsService реальный поверх реального синглтона состояния.
 */
public class PortLifecycleServiceTest {
    private static final int N_3000 = 3000;

    private static final int CLIENT_ID = 1001;

    private MainLeftPanelStateCollection stateCollection;
    private AnyPoolService anyPoolService;
    private MyProperties properties;
    private ComDataCollector collector;
    private ComPort comPort;
    private ConnectionSettingsService connectionSettingsService;
    private SerialLifecycleService service;

    @BeforeEach
    public void setUp() {
        stateCollection = MainLeftPanelStateCollection.getInstance();
        stateCollection.clearCollection();
        stateCollection.addPairClientIdTabNumber(CLIENT_ID, 0);
        stateCollection.addOrUpdateIdState(CLIENT_ID, new MainLeftPanelState());

        anyPoolService = mock(AnyPoolService.class);
        properties = mock(MyProperties.class);
        collector = mock(ComDataCollector.class);

        SerialPort port = mock(SerialPort.class);
        when(port.getSystemPortName()).thenReturn("COM_TEST");
        when(collector.getComPort()).thenReturn(port);

        connectionSettingsService = new ConnectionSettingsService(stateCollection, properties);
        comPort = mock(ComPort.class);
        service = new SerialLifecycleService(anyPoolService, properties, connectionSettingsService, stateCollection,
            comPort);
    }

    @AfterEach
    public void tearDown() {
        stateCollection.clearCollection();
    }

    // ------------------------------------------------------------------
    // openPort
    // ------------------------------------------------------------------

    @Test
    @DisplayName("openPort: потока ещё нет — создаётся коллектор, индекс порта и имя порта возвращаются")
    public void openPortCreatesCollectorWhenNone() throws ConnectException {
        when(anyPoolService.findComDataCollectorByClientId(CLIENT_ID)).thenReturn(null, collector);
        when(anyPoolService.createOrUpdateComDataCollector(
                stateCollection, CLIENT_ID, 1, 2, false, false, N_3000))
                .thenReturn("создан");

        SerialLifecycleService.PortOpenResult result = service.openPort(CLIENT_ID, 1, 2);

        assertTrue(result.isSuccess());
        assertEquals("COM_TEST", result.getPortSystemName());
        // openPort сохранил выбранный индекс порта в состоянии вкладки
        assertEquals(1, stateCollection.getComPortComboNumber(CLIENT_ID));
    }

    @Test
    @DisplayName("openPort: поток уже есть — reopenPort вместо создания нового")
    public void openPortReopensExistingCollector() throws ConnectException {
        when(anyPoolService.findComDataCollectorByClientId(CLIENT_ID)).thenReturn(collector);
        when(collector.reopenPort(CLIENT_ID, stateCollection)).thenReturn("переоткрыт");

        SerialLifecycleService.PortOpenResult result = service.openPort(CLIENT_ID, 0, 2);

        assertTrue(result.isSuccess());
        assertEquals("переоткрыт", result.getMessage());
        verify(collector).reopenPort(CLIENT_ID, stateCollection);
        verify(anyPoolService, never()).createOrUpdateComDataCollector(
                any(), anyInt(), anyInt(), anyInt(), anyBoolean(), anyBoolean(), anyInt());
    }

    @Test
    @DisplayName("openPort: ConnectException — неуспешный результат, имя порта null")
    public void openPortConnectExceptionFailsGracefully() throws ConnectException {
        when(anyPoolService.findComDataCollectorByClientId(CLIENT_ID)).thenReturn(null);
        when(anyPoolService.createOrUpdateComDataCollector(
                any(), anyInt(), anyInt(), anyInt(), anyBoolean(), anyBoolean(), anyInt()))
                .thenThrow(new ConnectException("порт не найден"));

        int[] notified = {-1};
        connectionSettingsService.addChangeListener(id -> notified[0] = id);

        SerialLifecycleService.PortOpenResult result = service.openPort(CLIENT_ID, 0, 2);

        assertFalse(result.isSuccess());
        assertTrue(result.getMessage().contains("Ошибка при открытии порта"));
        assertTrue(result.getMessage().contains("порт не найден"));
        assertNull(result.getPortSystemName());
        assertEquals(CLIENT_ID, notified[0]);
    }

    // ------------------------------------------------------------------
    // closePort
    // ------------------------------------------------------------------

    @Test
    @DisplayName("closePort: потока нет — сообщение-заглушка, поток не глушится")
    public void closePortWithoutCollectorIsStubMessage() {
        when(anyPoolService.findComDataCollectorByClientId(CLIENT_ID)).thenReturn(null);

        String message = service.closePort(CLIENT_ID);

        assertEquals("Попытка закрыть ком-порт у несуществующего потока опроса", message);
        verify(anyPoolService, never()).shutDownComDataCollectorsThreadByClientId(anyInt());
    }

    @Test
    @DisplayName("closePort: поток есть — порт закрыт и поток опроса заглушен")
    public void closePortClosesAndShutsDownThread() throws ConnectException {
        when(anyPoolService.findComDataCollectorByClientId(CLIENT_ID)).thenReturn(collector);
        when(collector.closePort(CLIENT_ID)).thenReturn("порт закрыт");

        String message = service.closePort(CLIENT_ID);

        assertEquals("порт закрыт", message);
        verify(collector).closePort(CLIENT_ID);
        verify(anyPoolService).shutDownComDataCollectorsThreadByClientId(CLIENT_ID);
    }

    @Test
    @DisplayName("closePort: ConnectException не мешает заглушить поток опроса")
    public void closePortExceptionStillShutsDownThread() throws ConnectException {
        when(anyPoolService.findComDataCollectorByClientId(CLIENT_ID)).thenReturn(collector);
        when(collector.closePort(CLIENT_ID)).thenThrow(new ConnectException("уже закрыт"));

        String message = service.closePort(CLIENT_ID);

        assertEquals("уже закрыт", message);
        verify(anyPoolService).shutDownComDataCollectorsThreadByClientId(CLIENT_ID);
    }

    // ------------------------------------------------------------------
    // checkPortStatus
    // ------------------------------------------------------------------

    @Test
    @DisplayName("checkPortStatus: порт свободен — без предупреждений")
    public void checkPortStatusFreePort() {
        when(anyPoolService.isComPortInUse(0)).thenReturn(false);
        when(anyPoolService.getRootTabForComConnection(0)).thenReturn(-1);

        SerialLifecycleService.PortStatus status = service.checkPortStatus(0, 0);

        assertFalse(status.isPortInUse());
        assertEquals(-1, status.getOwningTab());
        assertFalse(status.isOwnedByCurrentTab());
        assertNull(status.getWarningMessage());
        verify(anyPoolService).closeUnusedComConnection(stateCollection.getSize());
    }

    @Test
    @DisplayName("checkPortStatus: порт занят текущей вкладкой — своё, без предупреждения")
    public void checkPortStatusOwnedByCurrentTab() {
        when(anyPoolService.isComPortInUse(0)).thenReturn(true);
        when(anyPoolService.getRootTabForComConnection(0)).thenReturn(0);

        SerialLifecycleService.PortStatus status = service.checkPortStatus(0, 0);

        assertTrue(status.isPortInUse());
        assertTrue(status.isOwnedByCurrentTab());
        assertNull(status.getWarningMessage());
    }

    @Test
    @DisplayName("checkPortStatus: порт занят чужой вкладкой — предупреждение с именем вкладки-владельца")
    public void checkPortStatusOwnedByOtherTabWarns() {
        when(anyPoolService.isComPortInUse(0)).thenReturn(true);
        when(anyPoolService.getRootTabForComConnection(0)).thenReturn(2);

        SerialLifecycleService.PortStatus status = service.checkPortStatus(0, 0);

        assertTrue(status.isPortInUse());
        assertFalse(status.isOwnedByCurrentTab());
        assertEquals(2, status.getOwningTab());
        assertNotNull(status.getWarningMessage());
        assertTrue(status.getWarningMessage().contains("dev3"));
    }

    // ------------------------------------------------------------------
    // listPorts
    // ------------------------------------------------------------------

    @Test
    @DisplayName("listPorts: берёт снимок из ComPort, индекс совпадает с позицией в списке")
    public void listPortsUsesSharedComPortSnapshot() {
        SerialPort first = mock(SerialPort.class);
        when(first.getSystemPortName()).thenReturn("COM3");
        when(first.getPortDescription()).thenReturn("USB Serial");
        SerialPort second = mock(SerialPort.class);
        when(second.getSystemPortName()).thenReturn("COM9");
        when(second.getPortDescription()).thenReturn("BT");
        when(comPort.refreshAndGetPorts()).thenReturn(new ArrayList<>(List.of(first, second)));

        List<SerialLifecycleService.PortInfo> ports = service.listPorts();

        assertEquals(2, ports.size());
        assertEquals(0, ports.get(0).index());
        assertEquals("COM3", ports.get(0).systemName());
        assertEquals(1, ports.get(1).index());
        assertEquals("COM9", ports.get(1).systemName());
    }

    @Test
    @DisplayName("isClientPortOpen: открыт коллектор клиента, без сверки индекса комбо")
    public void clientPortOpenFollowsCollector() {
        SerialPort openPort = mock(SerialPort.class);
        when(openPort.isOpen()).thenReturn(true);
        when(collector.getComPort()).thenReturn(openPort);
        when(anyPoolService.findComDataCollectorByClientId(CLIENT_ID)).thenReturn(collector);

        assertTrue(service.isClientPortOpen(CLIENT_ID));

        when(anyPoolService.findComDataCollectorByClientId(CLIENT_ID)).thenReturn(null);
        assertFalse(service.isClientPortOpen(CLIENT_ID));
    }

    @Test
    @DisplayName("indexOfSystemName: имя есть в снимке — ОС повторно не опрашивается")
    public void indexOfSystemNameUsesSnapshotBeforeRefresh() {
        SerialPort com50 = mock(SerialPort.class);
        when(com50.getSystemPortName()).thenReturn("COM50");
        when(comPort.getAllPorts()).thenReturn(new ArrayList<>(List.of(com50)));

        assertEquals(0, service.indexOfSystemName("COM50"));
        verify(comPort, never()).refreshAndGetPorts();
    }

    @Test
    @DisplayName("indexOfSystemName: имени нет в снимке — один перечит списка")
    public void indexOfSystemNameRefreshesWhenSnapshotMisses() {
        SerialPort com50 = mock(SerialPort.class);
        when(com50.getSystemPortName()).thenReturn("COM50");
        when(comPort.getAllPorts()).thenReturn(new ArrayList<>());
        when(comPort.refreshAndGetPorts()).thenReturn(new ArrayList<>(List.of(com50)));

        assertEquals(0, service.indexOfSystemName("com50"));
        verify(comPort).refreshAndGetPorts();
    }

    // ------------------------------------------------------------------
    // savePortForTab
    // ------------------------------------------------------------------

    @Test
    @DisplayName("savePortForTab: делегирует в properties.setPortForTab")
    public void savePortForTabDelegates() {
        service.savePortForTab("COM3", 0);

        verify(properties).setPortForTab("COM3", 0);
    }
}
