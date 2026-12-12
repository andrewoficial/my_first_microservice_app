package org.example.services.connectionPool;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

import java.util.ArrayList;
import java.util.List;

import org.example.core.MainLeftPanelStateCollection;
import org.example.services.pooling.answers.AnswerStorage;
import org.example.services.pooling.behavior.sync.AnswerSaverSync;
import org.example.services.properties.MyProperties;
import org.example.transport.ble.BleTransportService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class BlePoolServiceMessagesTest {
    private static final long L_205 = 205L;
    private static final long L_6 = 6L;
    private static final int N_200 = 200;
    private static final int N_205 = 205;

    private BlePoolService service;

    @BeforeEach
    void setUp() {
        service = new BlePoolService(
                mock(BleTransportService.class),
                mock(MainLeftPanelStateCollection.class),
                mock(AnswerSaverSync.class),
                mock(AnswerStorage.class),
                mock(MyProperties.class));
    }

    @Test
    @DisplayName("сообщения BLE сохраняются с seq и доходят до старого слушателя")
    void messagesAreStoredAndForwarded() {
        List<String> seen = new ArrayList<>();
        service.setMessageListener(seen::add);

        service.createOrUpdate(1, "  ", 0, false, false, 0);

        assertEquals(1, seen.size());
        List<BlePoolService.MessageLine> lines = service.messagesSince(0);
        assertEquals(1, lines.size());
        assertEquals(1L, lines.get(0).seq());
        assertEquals(1L, service.lastMessageSeq());
        assertEquals(lines.get(0).text(), service.lastMessage());
        assertTrue(service.messagesSince(1).isEmpty());
    }

    @Test
    @DisplayName("журнал BLE ограничен последними 200 сообщениями")
    void messagesAreBounded() {
        for (int i = 0; i < N_205; i++) {
            service.createOrUpdate(1, "  ", 0, false, false, 0);
        }

        List<BlePoolService.MessageLine> lines = service.messagesSince(0);
        assertEquals(N_200, lines.size());
        assertEquals(L_6, lines.get(0).seq());
        assertEquals(L_205, service.lastMessageSeq());
    }
}
