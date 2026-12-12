package org.example.web.controller;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import lombok.RequiredArgsConstructor;
import org.example.services.uiagnistic.Acu10fdService;
import org.example.transport.serial.BaudRatesList;
import org.example.transport.serial.ParityList;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Веб-дубль окна «Расходомер ACU10FD-MM». Кадры и сценарий остаются в
 * {@link Acu10fdService}. Запись закрыта ролью ADMIN.
 */
@Profile({ "srv-offline", "srv-online" })
@RestController
@RequestMapping("/api/v1/acu")
@RequiredArgsConstructor
public class Acu10fdController {

    private static final String ANALOG = "analog control mode";
    private static final String DIGITAL = "digital control mode";

    private final Acu10fdService session;

    public record Snapshot(
            List<String> ports,
            int selectedPort,
            List<Integer> baudRates,
            List<String> parities,
            List<String> gases,
            List<Acu10fdService.Notice> loadNotices,
            String status,
            boolean pool,
            double coefficient,
            int portIndex,
            int speedIndex,
            int gas1,
            int gas2,
            double conc1,
            double conc2) {
    }

    public record OpenRequest(Integer portIndex, Integer baudIndex, Integer parityIndex) {
    }

    public record PoolRequest(Boolean selected) {
    }

    public record ModeRequest(String mode) {
    }

    public record CalculateRequest(
            String name1, Double conc1, Integer index1,
            String name2, Double conc2, Integer index2) {
    }

    public record ValueResult(float value, String status) {
    }

    public record StatusResult(String status) {
    }

    public record PoolResult(boolean pool) {
    }

    @GetMapping("/snapshot")
    public Snapshot snapshot() {
        Acu10fdService.PortList ports = session.ports();
        List<String> parities = new ArrayList<>();
        for (int i = 0; i < ParityList.values().length; i++) {
            parities.add(ParityList.getNameLikeArray(i));
        }
        Acu10fdService.SavedForm saved = session.savedForm();
        return new Snapshot(
                ports.labels(),
                ports.selectedIndex(),
                BaudRatesList.getValues(),
                parities,
                session.gasNames(),
                session.loadNotices(),
                session.statusText(),
                session.backgroundPoolEnabled(),
                session.calculatedCoefficient(),
                saved.portIndex(),
                saved.speedIndex(),
                saved.gas1(),
                saved.gas2(),
                saved.conc1(),
                saved.conc2());
    }

    @PostMapping("/open")
    public Acu10fdService.OpenOutcome open(@RequestBody OpenRequest request) {
        if (request == null || request.portIndex() == null
                || request.baudIndex() == null || request.parityIndex() == null) {
            throw new IllegalArgumentException("Некорректный запрос");
        }
        return session.open(request.portIndex(), request.baudIndex(), request.parityIndex());
    }

    @PostMapping("/close")
    public Acu10fdService.CloseOutcome close() {
        return session.close();
    }

    @PostMapping("/status/clear")
    public StatusResult clearStatus() {
        return new StatusResult(session.clearStatus());
    }

    @PostMapping("/pool")
    public PoolResult pool(@RequestBody PoolRequest request) {
        if (request == null || request.selected() == null) {
            throw new IllegalArgumentException("Некорректный запрос");
        }
        return new PoolResult(session.changePool(request.selected()));
    }

    /** Один такт фона. Пустой text значит «строку статуса не менять». */
    @GetMapping("/poll")
    public Acu10fdService.PollOutcome poll() {
        return session.poll();
    }

    @PostMapping("/read/instant")
    public ValueResult readInstant() {
        return value(() -> session.readInstantaneousFlow(), "Мгновенный расход: \n");
    }

    @PostMapping("/read/cumulative")
    public ValueResult readCumulative() {
        return value(() -> session.readCumulativeFlow(), "Накопленный расход \n");
    }

    @PostMapping("/reset")
    public StatusResult reset() {
        return status(() -> {
            session.resetCumulativeFlow();
            return "Накопленный расход сброшен\n";
        });
    }

    @PostMapping("/mode")
    public StatusResult mode(@RequestBody ModeRequest request) {
        if (request == null || request.mode() == null) {
            throw new IllegalArgumentException("Некорректный запрос");
        }
        if (ANALOG.equals(request.mode())) {
            return status(() -> {
                session.setAnalogControlMode();
                return "Установлен ANALOG режим работы\n";
            });
        }
        if (DIGITAL.equals(request.mode())) {
            return status(() -> {
                session.setDigitalControlMode();
                return "Установлен DIGITAL режим работы\n";
            });
        }
        throw new IllegalArgumentException("Неизвестный тип работы");
    }

    @PostMapping("/zero")
    public StatusResult zero() {
        return status(() -> {
            session.setZeroPoint();
            return "Установлен нулевой уровень расхода\n";
        });
    }

    @PostMapping("/zero/cancel")
    public StatusResult cancelZero() {
        return status(() -> {
            session.cancelZeroPoint();
            return "Отменён нулевой уровень расхода\n";
        });
    }

    @PostMapping("/search")
    public Acu10fdService.SearchOutcome search() {
        return session.searchBaud();
    }

    @PostMapping("/calculate")
    public Acu10fdService.CalculateOutcome calculate(@RequestBody CalculateRequest request) {
        if (request == null || request.conc1() == null || request.conc2() == null
                || request.index1() == null || request.index2() == null) {
            throw new IllegalArgumentException("Некорректный запрос");
        }
        try {
            return session.calculate(
                    request.name1(), request.conc1(), request.index1(),
                    request.name2(), request.conc2(), request.index2());
        }
        catch (NullPointerException e) {
            throw new IllegalArgumentException("Газ не найден");
        }
    }

    @PostMapping("/coefficient")
    public StatusResult coefficient() {
        try {
            session.setGasCoefficient();
            return new StatusResult(session.statusText());
        }
        catch (IllegalArgumentException e) {
            throw e;
        }
        catch (Exception e) {
            throw device(e);
        }
    }

    @ExceptionHandler(IllegalArgumentException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public Map<String, String> handleBadRequest(IllegalArgumentException e) {
        return Map.of("error", e.getMessage() == null ? "Некорректный запрос" : e.getMessage());
    }

    @ExceptionHandler(IllegalStateException.class)
    @ResponseStatus(HttpStatus.CONFLICT)
    public Map<String, String> handleDevice(IllegalStateException e) {
        return Map.of("error", e.getMessage() == null ? "Ошибка прибора" : e.getMessage());
    }

    private ValueResult value(Reader reader, String prefix) {
        try {
            float value = reader.read();
            return new ValueResult(value, session.show(prefix + value));
        }
        catch (IllegalArgumentException e) {
            throw e;
        }
        catch (Exception e) {
            throw device(e);
        }
    }

    private StatusResult status(Action action) {
        try {
            return new StatusResult(session.show(action.run()));
        }
        catch (IllegalArgumentException e) {
            throw e;
        }
        catch (Exception e) {
            throw device(e);
        }
    }

    private static IllegalStateException device(Exception e) {
        String message = e.getMessage() == null ? "Ошибка прибора" : e.getMessage();
        return new IllegalStateException(message, e);
    }

    @FunctionalInterface
    private interface Reader {
        float read() throws Exception;
    }

    @FunctionalInterface
    private interface Action {
        String run() throws Exception;
    }
}
