package org.example.web.controller;

import lombok.RequiredArgsConstructor;
import org.example.services.uiagnistic.CustomRulesService;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * Web-аналог окна «Пользовательские правила». Запись закрыта ролью ADMIN.
 */
@Profile({ "srv-offline", "srv-online" })
@RestController
@RequestMapping("/api/v1/rules")
@RequiredArgsConstructor
public class CustomRulesController {

    private final CustomRulesService customRulesService;

    public record CreateRequest(String templateId, Map<String, String> values) {
    }

    public record IndexRequest(Integer clientIndex, Integer ruleIndex) {
    }

    public record PairRequest(Integer clientId, String ruleId) {
    }

    @GetMapping("/snapshot")
    public CustomRulesService.Snapshot snapshot() {
        return customRulesService.snapshot();
    }

    @GetMapping("/fields")
    public List<CustomRulesService.FieldSpec> fields(@RequestParam("type") String type) {
        return customRulesService.fields(type);
    }

    @PostMapping
    public CustomRulesService.Snapshot create(@RequestBody CreateRequest request) {
        if (request == null) {
            throw new IllegalArgumentException("Некорректный запрос");
        }
        customRulesService.create(request.templateId(), request.values());
        return customRulesService.snapshot();
    }

    @PostMapping("/bind")
    public CustomRulesService.Snapshot bind(@RequestBody IndexRequest request) {
        indexes(request);
        customRulesService.bind(request.clientIndex(), request.ruleIndex());
        return customRulesService.snapshot();
    }

    @PostMapping("/unbind")
    public CustomRulesService.Snapshot unbind(@RequestBody IndexRequest request) {
        indexes(request);
        customRulesService.unbind(request.clientIndex(), request.ruleIndex());
        return customRulesService.snapshot();
    }

    @PostMapping("/pairs/remove")
    public CustomRulesService.Snapshot removePair(@RequestBody PairRequest request) {
        if (request == null || request.clientId() == null) {
            throw new IllegalArgumentException("Некорректный запрос");
        }
        customRulesService.unbindPair(request.clientId(), request.ruleId());
        return customRulesService.snapshot();
    }

    private static void indexes(IndexRequest request) {
        if (request == null || request.clientIndex() == null || request.ruleIndex() == null) {
            throw new IllegalArgumentException("Некорректный запрос");
        }
    }

    @ExceptionHandler(IllegalArgumentException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public Map<String, String> handleBadRequest(IllegalArgumentException e) {
        return Map.of("error", e.getMessage() == null ? "Некорректный запрос" : e.getMessage());
    }
}
