package org.example.web.service;

import org.example.protocols.devices.stu.mcps.AsyncLogger;
import org.example.protocols.devices.stu.mcps.control.McpsCommunicationService;
import org.example.protocols.devices.stu.mcps.emulation.McpsDeviceModel;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Веб-дубль панели эмулятора SPB_STU_MCPS. Экземпляр модели и COM-сервиса —
 * собственный для веба (Swing-панель эмуляции держит свой, два слушателя
 * на одном порту невозможны). Команды, пришедшие в открытый порт, отвечаются
 * моделью; ручная команда из веба работает даже без порта (протокол можно
 * щупать без железа).
 */
@Service
public class StuMcpsWebService {

    private final McpsDeviceModel model = new McpsDeviceModel();
    private final McpsCommunicationService service =
            new McpsCommunicationService(new AsyncLogger("mcps_web_emulator.log"));

    public StuMcpsWebService() {
        // команды из шины → модель → ответ обратно в шину
        service.addResponseListener(command -> {
            String response = model.respond(command);
            if (response != null) {
                service.sendCommand(response);
            }
        });
    }

    public record ChannelStatus(int channel, boolean on, long pulses, double frequency, double jitter) {
    }

    public record Status(boolean connected, String mode, List<ChannelStatus> channels) {
    }

    public Status status() {
        List<ChannelStatus> channels = new ArrayList<>();
        for (int ch = 1; ch <= McpsDeviceModel.CHANNEL_COUNT; ch++) {
            channels.add(new ChannelStatus(ch, model.isChannelOn(ch),
                    model.getPulseCount(ch), model.frequency(ch), model.jitter(ch)));
        }
        return new Status(service.isConnected(), model.getMode(), channels);
    }

    /** Открывает порт слушателя эмулятора. */
    public boolean openPort(String portName) {
        return service.openPort(portName);
    }

    public void closePort() {
        service.closePort();
    }

    /**
     * Ручная команда протокола: ответ модели. Если порт открыт — ответ уходит
     * и в шину (как из Swing-панели).
     */
    public Map<String, String> manualCommand(String command) {
        String response = model.respond(command);
        if (response != null && service.isConnected()) {
            service.sendCommand(response);
        }
        return Map.of(
                "response", response == null ? "—" : response,
                "sent", response != null && service.isConnected() ? "true" : "false");
    }
}
