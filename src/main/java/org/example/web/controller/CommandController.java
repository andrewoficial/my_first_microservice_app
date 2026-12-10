package org.example.web.controller;

import lombok.RequiredArgsConstructor;
import org.example.services.uiagnistic.CommandCatalogService;
import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Web-аналог окна «Список команд»: протоколы и их команды. Логика — в
 * {@link CommandCatalogService}, контроллер только транслирует HTTP.
 */
@Profile({ "srv-offline", "srv-online" })
@RestController
@RequestMapping("/api/v1/commands")
@RequiredArgsConstructor
public class CommandController {

    private final CommandCatalogService commandCatalogService;

    @GetMapping("/protocols")
    public List<CommandCatalogService.ProtocolOption> protocols() {
        return commandCatalogService.protocols();
    }

    @GetMapping
    public CommandCatalogService.CommandList commands(
            @RequestParam(value = "protocol", required = false) String protocol) {
        return commandCatalogService.commands(protocol);
    }
}
