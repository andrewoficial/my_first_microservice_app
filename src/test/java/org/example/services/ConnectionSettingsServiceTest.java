package org.example.services;

import java.util.concurrent.atomic.AtomicInteger;
import org.example.core.ConnectionType;
import org.example.core.MainLeftPanelStateCollection;
import org.example.transport.serial.DataBitsList;
import org.example.transport.serial.StopBitsList;
import org.example.transport.serial.StringEndianList;
import org.example.services.properties.MyProperties;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Тесты ConnectionSettingsService — настроек подключения вкладки (baud, parity, stop/data bits,
 * protocol, device name, команда/префикс).
 * Реальный синглтон MainLeftPanelStateCollection (очищается между тестами) + мок MyProperties:
 * сервис не должен трогать файлы настроек в тестах.
 */
public class ConnectionSettingsServiceTest {

    private MainLeftPanelStateCollection stateCollection;
    private MyProperties properties;
    private ConnectionSettingsService service;
    private int clientId;

    @BeforeEach
    public void setUp() {
        stateCollection = MainLeftPanelStateCollection.getInstance();
        stateCollection.clearCollection();
        properties = mock(MyProperties.class);
        service = new ConnectionSettingsService(stateCollection, properties);
        clientId = service.ensureClientId(0);
    }

    @AfterEach
    public void tearDown() {
        stateCollection.clearCollection();
    }

    // ------------------------------------------------------------------
    // ensureClientId
    // ------------------------------------------------------------------

    @Test
    @DisplayName("ensureClientId: новая вкладка получает clientId >= 500000, связку и состояние")
    public void ensureClientIdCreatesStateAndMapping() {
        int fresh = service.ensureClientId(5);

        assertTrue(fresh >= 500_000, "clientId генерируется getNewRandomId() из диапазона 500000+");
        assertEquals(fresh, stateCollection.getClientIdByTabNumber(5));
        assertEquals(5, stateCollection.findTabNumberByClientId(fresh));
        assertNotNull(stateCollection.getClientIdTabState().get(fresh));
    }

    @Test
    @DisplayName("ensureClientId: повторный вызов для той же вкладки возвращает тот же clientId")
    public void ensureClientIdTwiceReturnsSameClient() {
        int first = service.ensureClientId(3);
        int second = service.ensureClientId(3);

        assertEquals(first, second);
    }

    @Test
    @DisplayName("ensureClientId: разные вкладки получают разные clientId")
    public void ensureClientIdDistinctClients() {
        int c1 = service.ensureClientId(1);
        int c2 = service.ensureClientId(2);

        assertNotEquals(c1, c2);
        assertNotEquals(clientId, c1);
        assertNotEquals(clientId, c2);
    }

    // ------------------------------------------------------------------
    // Параметры соединения
    // ------------------------------------------------------------------

    @Test
    @DisplayName("updateBaudRate: сохраняет и индекс в комбобоксе, и числовое значение (index 8 -> 9600)")
    public void updateBaudRateStoresIndexAndValue() {
        service.updateBaudRate(clientId, 8);

        assertEquals(8, service.getBaudRate(clientId));
        // index 8 в BaudRatesList — это B9600
        assertEquals(9600, stateCollection.getBaudRateValue(clientId));
    }

    @Test
    @DisplayName("updateParity: индекс сохраняется и в бит чётности, и в его значении")
    public void updateParityStoresIndexAndValue() {
        service.updateParity(clientId, 2);

        assertEquals(2, service.getParity(clientId));
        assertEquals(2, stateCollection.getParityBitsValue(clientId));
    }

    @Test
    @DisplayName("updateStopBits: индекс и значение (index 1 -> 2 stop bits)")
    public void updateStopBitsStoresIndexAndValue() {
        service.updateStopBits(clientId, 1);

        assertEquals(1, service.getStopBits(clientId));
        assertEquals(StopBitsList.getNameLikeArray(1), stateCollection.getStopBitsValue(clientId));
    }

    @Test
    @DisplayName("updateDataBits: индекс и значение")
    public void updateDataBitsStoresIndexAndValue() {
        service.updateDataBits(clientId, 1);

        assertEquals(1, service.getDataBits(clientId));
        assertEquals(DataBitsList.getNameLikeArray(1), stateCollection.getDataBitsValue(clientId));
    }

    @Test
    @DisplayName("updateProtocol: индекс протокола сохраняется")
    public void updateProtocolStoresIndex() {
        service.updateProtocol(clientId, 7);

        assertEquals(7, service.getProtocol(clientId));
    }

    // ------------------------------------------------------------------
    // Имя устройства, команда/префикс, порт
    // ------------------------------------------------------------------

    @Test
    @DisplayName("setDeviceName/getDeviceName: round trip с коротким именем")
    public void deviceNameRoundTrip() {
        service.setDeviceName(clientId, "ИГМ10");

        assertEquals("ИГМ10", service.getDeviceName(clientId));
    }

    @Test
    @DisplayName("setDeviceName: имя до 50 символов хранится целиком (баг №1 исправлен), длиннее — обрезается до 50")
    public void deviceNameTruncatedToLimit() {
        String longName = "X".repeat(50);
        service.setDeviceName(clientId, longName);
        assertEquals(longName, service.getDeviceName(clientId));

        String overLimit = "X".repeat(60);
        service.setDeviceName(clientId, overLimit);
        assertEquals(50, service.getDeviceName(clientId).length());
    }

    @Test
    @DisplayName("setDeviceName: null превращается в пустую строку")
    public void deviceNameNullBecomesEmpty() {
        service.setDeviceName(clientId, null);

        assertEquals("", service.getDeviceName(clientId));
    }

    @Test
    @DisplayName("setCommand/setPrefix: round trip")
    public void commandAndPrefixRoundTrip() {
        service.setPrefix(clientId, "/");
        service.setCommand(clientId, "getTemp");

        assertEquals("/", service.getPrefix(clientId));
        assertEquals("getTemp", service.getCommand(clientId));
    }

    @Test
    @DisplayName("setCommand/setPrefix: null и пустая команда сохраняются как пустая строка")
    public void commandAndPrefixNullBecomesEmpty() {
        service.setCommand(clientId, null);
        service.setPrefix(clientId, null);

        assertEquals("", service.getCommand(clientId));
        assertEquals("", service.getPrefix(clientId));
    }

    @Test
    @DisplayName("setComPortComboNumber/getComPortComboNumber: round trip")
    public void comPortComboNumberRoundTrip() {
        service.setComPortComboNumber(clientId, 4);

        assertEquals(4, service.getComPortComboNumber(clientId));
    }

    @Test
    @DisplayName("Слушатель вызывается только когда значение реально изменилось")
    public void listenerFiresOnlyWhenValueChanges() {
        AtomicInteger calls = new AtomicInteger();
        AtomicInteger seen = new AtomicInteger(-1);
        service.addChangeListener(id -> {
            calls.incrementAndGet();
            seen.set(id);
        });

        service.updateBaudRate(clientId, service.getBaudRate(clientId));
        assertEquals(0, calls.get());

        int nextBaud = service.getBaudRate(clientId) == 0 ? 1 : 0;
        service.updateBaudRate(clientId, nextBaud);
        assertEquals(1, calls.get());
        assertEquals(clientId, seen.get());
        service.updateBaudRate(clientId, nextBaud);
        assertEquals(1, calls.get());

        service.updateConnectionType(clientId, ConnectionType.COM);
        assertEquals(1, calls.get());
        service.updateConnectionType(clientId, ConnectionType.BLE);
        assertEquals(2, calls.get());
        assertEquals(ConnectionType.BLE, service.getConnectionType(clientId));
        service.updateConnectionType(clientId, ConnectionType.BLE);
        assertEquals(2, calls.get());

        service.setDeviceName(clientId, "ДМ-1");
        assertEquals(3, calls.get());
        service.setDeviceName(clientId, "ДМ-1");
        assertEquals(3, calls.get());

        service.notifyUi(clientId);
        assertEquals(4, calls.get());
    }

    @Test
    @DisplayName("getClientIdByTab: существующая вкладка — clientId, несуществующая — -1")
    public void getClientIdByTabDelegates() {
        assertEquals(clientId, service.getClientIdByTab(0));
        assertEquals(-1, service.getClientIdByTab(42));
    }

    // ------------------------------------------------------------------
    // Персистентность
    // ------------------------------------------------------------------

    @Test
    @DisplayName("saveState: делегирует в properties.setLastLeftPanel")
    public void saveStateDelegatesToProperties() {
        service.saveState();

        verify(properties).setLastLeftPanel(stateCollection);
    }

    @Test
    @DisplayName("getRestoredState: нет сохранённых состояний — null")
    public void getRestoredStateReturnsNullWhenNothingSaved() {
        when(properties.getLeftPanelStateCollection()).thenReturn(null);

        assertNull(service.getRestoredState());
    }

    @Test
    @DisplayName("getRestoredState: сохранённое состояние возвращается как есть")
    public void getRestoredStateReturnsSavedCollection() {
        when(properties.getLeftPanelStateCollection()).thenReturn(stateCollection);

        assertSame(stateCollection, service.getRestoredState());
    }

    // ------------------------------------------------------------------
    // Терминатор строки
    // ------------------------------------------------------------------

    @Test
    @DisplayName("stringEndian: по умолчанию -1 (типовой у протокола), затем сохраняется индекс")
    public void stringEndianStoredPerTab() {
        assertEquals(-1, service.getStringEndian(clientId));

        service.updateStringEndian(clientId, StringEndianList.CR.ordinal());
        assertEquals(StringEndianList.CR.ordinal(), service.getStringEndian(clientId));

        service.updateStringEndian(clientId, StringEndianList.CR_LF.ordinal());
        assertEquals(StringEndianList.CR_LF.ordinal(), service.getStringEndian(clientId));
    }
}
