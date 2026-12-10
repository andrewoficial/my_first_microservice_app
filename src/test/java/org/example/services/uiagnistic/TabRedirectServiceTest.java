package org.example.services.uiagnistic;

import org.example.services.GraphDataRepository;
import org.example.services.pooling.answers.AnswerStorage;
import org.example.services.properties.MyProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.List;
import java.util.concurrent.ConcurrentHashMap;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class TabRedirectServiceTest {

    private AnswerStorage storage;
    private MyProperties properties;
    private TabRedirectService service;

    @BeforeEach
    void setUp() {
        storage = new AnswerStorage(new GraphDataRepository());
        properties = mock(MyProperties.class);
        service = new TabRedirectService(storage, properties);
    }

    @Test
    @DisplayName("snapshot: пустое хранилище — нет связок и вкладок")
    void emptySnapshot() {
        TabRedirectService.Snapshot snapshot = service.snapshot();

        assertTrue(snapshot.pairs().isEmpty());
        assertTrue(snapshot.tabs().isEmpty());
    }

    @Test
    @DisplayName("snapshot: вкладки берутся из clientsList и нумеруются по порядку")
    void tabsComeFromClientsList() {
        storage.addInTabsList(500001);
        storage.addInTabsList(500002);

        TabRedirectService.Snapshot snapshot = service.snapshot();

        assertEquals(2, snapshot.tabs().size());
        assertEquals(500001, snapshot.tabs().get(0).clientId());
        assertEquals("dev1 (id:500001)", snapshot.tabs().get(0).label());
        assertEquals("dev2 (id:500002)", snapshot.tabs().get(1).label());
    }

    @Test
    @DisplayName("addPair: регистрирует связку в обе стороны и сохраняет в настройках")
    void addPairRegistersAndPersists() {
        TabRedirectService.Pair pair = service.addPair("  SN-1  ", 500001);

        assertEquals("SN-1", pair.ident());
        assertEquals(500001, pair.clientId());
        assertEquals(500001, storage.getTabByIdent("SN-1"));
        assertEquals("SN-1", storage.getIdentByTab(500001));

        ArgumentCaptor<ConcurrentHashMap<Integer, String>> captor = mapCaptor();
        verify(properties).setIdentAndTabBounding(captor.capture());
        assertEquals("SN-1", captor.getValue().get(500001));
    }

    @Test
    @DisplayName("snapshot: связки отсортированы по clientId")
    void snapshotSortsPairs() {
        storage.registerDeviceTabPair("SN-B", 500002);
        storage.registerDeviceTabPair("SN-A", 500001);

        List<TabRedirectService.Pair> pairs = service.snapshot().pairs();

        assertEquals("SN-A", pairs.get(0).ident());
        assertEquals("SN-B", pairs.get(1).ident());
    }

    @Test
    @DisplayName("addPair: пустой ident → IllegalArgumentException, связка не создаётся")
    void addPairRejectsBlankIdent() {
        assertThrows(IllegalArgumentException.class, () -> service.addPair(null, 500001));
        assertThrows(IllegalArgumentException.class, () -> service.addPair("", 500001));
        assertThrows(IllegalArgumentException.class, () -> service.addPair("   ", 500001));
        assertTrue(storage.getDeviceTabPair().isEmpty());
    }

    @Test
    @DisplayName("addPair: null/отрицательный clientId → IllegalArgumentException")
    void addPairRejectsInvalidClientId() {
        assertThrows(IllegalArgumentException.class, () -> service.addPair("SN-1", null));
        assertThrows(IllegalArgumentException.class, () -> service.addPair("SN-1", -1));
        assertTrue(storage.getDeviceTabPair().isEmpty());
    }

    @Test
    @DisplayName("addPair: повторная связка переназначает ident на новую вкладку")
    void addPairReassignsIdent() {
        service.addPair("SN-1", 500001);
        service.addPair("SN-1", 500002);

        assertEquals(500002, storage.getTabByIdent("SN-1"));
        assertNull(storage.getIdentByTab(500001));
        assertEquals("SN-1", storage.getIdentByTab(500002));
    }

    @Test
    @DisplayName("removePair: снимает связку в обе стороны и сохраняет настройки")
    void removePairRemovesBothDirections() {
        service.addPair("SN-1", 500001);

        service.removePair(500001);

        assertNull(storage.getTabByIdent("SN-1"));
        assertNull(storage.getIdentByTab(500001));
        verify(properties, org.mockito.Mockito.times(2))
                .setIdentAndTabBounding(org.mockito.ArgumentMatchers.any());
    }

    @Test
    @DisplayName("removePair: null/отрицательный clientId → IllegalArgumentException")
    void removePairRejectsInvalidClientId() {
        assertThrows(IllegalArgumentException.class, () -> service.removePair(null));
        assertThrows(IllegalArgumentException.class, () -> service.removePair(-1));
    }

    @Test
    @DisplayName("clear: удаляет все связки и сохраняет пустой набор")
    void clearRemovesAll() {
        service.addPair("SN-1", 500001);
        service.addPair("SN-2", 500002);

        TabRedirectService.Snapshot snapshot = service.clear();

        assertTrue(snapshot.pairs().isEmpty());
        assertTrue(storage.getDeviceTabPair().isEmpty());
        assertNull(storage.getTabByIdent("SN-1"));
        assertNull(storage.getTabByIdent("SN-2"));
    }

    @Test
    @DisplayName("persist: без MyProperties связка всё равно регистрируется, без падения")
    void persistsWithoutProperties() {
        TabRedirectService withoutProperties = new TabRedirectService(storage, null);

        TabRedirectService.Pair pair = withoutProperties.addPair("SN-1", 500001);

        assertNotNull(pair);
        assertEquals(500001, storage.getTabByIdent("SN-1"));
    }

    @Test
    @DisplayName("без AnswerStorage: snapshot пустой, изменения → IllegalStateException")
    void toleratesMissingStorage() {
        TabRedirectService withoutStorage = new TabRedirectService(null, null);

        assertTrue(withoutStorage.snapshot().pairs().isEmpty());
        assertTrue(withoutStorage.snapshot().tabs().isEmpty());
        assertTrue(withoutStorage.clear().pairs().isEmpty());
        assertThrows(IllegalStateException.class, () -> withoutStorage.addPair("SN-1", 500001));
        assertThrows(IllegalStateException.class, () -> withoutStorage.removePair(500001));
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static ArgumentCaptor<ConcurrentHashMap<Integer, String>> mapCaptor() {
        return (ArgumentCaptor) ArgumentCaptor.forClass(ConcurrentHashMap.class);
    }
}
