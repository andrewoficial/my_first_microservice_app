package org.example.services.uiagnistic;

import java.net.ConnectException;
import java.util.function.Consumer;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.protocols.vega.VEGA_WAN;
import org.example.services.connectionPool.DataUpdateListener;
import org.example.services.connectionPool.WebSocketDataCollector;
import org.example.services.pooling.answers.AnswerStorage;
import org.example.services.properties.MyProperties;
import org.springframework.stereotype.Service;

/**
 * WebSocket-аналог {@link SerialLifecycleService}: lifecycle websocket-соединения
 * для UI (Swing/Web). Инкапсулирует создание/запуск {@link WebSocketDataCollector}
 * и базовые операции управления.
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class WebSocketLifecycleService {

    private final MyProperties properties;
    private final AnswerStorage answerStorage;

    public WebSocketDataCollector connect(String url, int poolDelay, boolean needLog, int clientId,
                                          DataUpdateListener listener, Consumer<Runnable> uiDispatcher)
            throws ConnectException {
        WebSocketDataCollector collector = createCollector(url, poolDelay, needLog, clientId, listener);
        if (uiDispatcher != null) {
            collector.setUiDispatcher(uiDispatcher);
        }
        startCollectorThread(collector, clientId);
        return collector;
    }

    protected Thread startCollectorThread(WebSocketDataCollector collector, int clientId) {
        Thread thread = new Thread(collector, "WebSocketDataCollector-" + clientId);
        thread.setDaemon(true);
        thread.start();
        return thread;
    }

    protected WebSocketDataCollector createCollector(String url, int poolDelay, boolean needLog, int clientId,
                                                     DataUpdateListener listener) throws ConnectException {
        return new WebSocketDataCollector(
                new VEGA_WAN(), url, poolDelay, needLog, clientId, listener, answerStorage, properties);
    }

    public String close(WebSocketDataCollector collector, int clientId) throws ConnectException {
        if (collector == null) {
            return "WebSocket-соединение не инициализировано";
        }
        return collector.closeSession(clientId);
    }

    public String reopen(WebSocketDataCollector collector, int clientId) {
        if (collector == null) {
            return "WebSocket-соединение не инициализировано";
        }
        return collector.reopenPort(clientId, null);
    }

    public void sendOnce(WebSocketDataCollector collector, String command, int clientId, boolean internal) {
        if (collector == null) {
            log.warn("WebSocket collector is null, send skipped");
            return;
        }
        collector.sendOnce(command, clientId, internal);
    }

    public String getToken(WebSocketDataCollector collector) {
        return collector == null ? null : collector.getToken();
    }

    public String getSavedAddress() {
        return properties.getVegaAddress();
    }

    public String getSavedLogin() {
        return properties.getVegaLogin();
    }

    public String getSavedPassword() {
        return properties.getVegaPassword();
    }

    public void saveAddress(String address) {
        properties.setVegaAddress(address);
    }

    public void saveLogin(String login) {
        properties.setVegaLogin(login);
    }

    public void savePassword(String password) {
        properties.setVegaPassword(password);
    }
}
