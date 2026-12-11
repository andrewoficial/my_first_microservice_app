package org.example.web.controller;

import lombok.RequiredArgsConstructor;
import org.example.web.service.SystemResourcesWebService;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Веб-дубль окна «Ресурсы системы» (DebugWindow): инфо о среде, память JVM,
 * потоки, загрузка CPU. Только чтение.
 */
@Profile({ "srv-offline", "srv-online" })
public class SystemResourcesControllers {

    @Profile({ "srv-offline", "srv-online" })
    @RestController
    @RequestMapping("/api/v1/resources")
    @RequiredArgsConstructor
    public static class ResourcesApiController {
        private final SystemResourcesWebService service;

        @GetMapping
        public SystemResourcesWebService.ResourceStatus snapshot() {
            return service.snapshot();
        }
    }

    @Profile({ "srv-offline", "srv-online" })
    @Controller
    public static class ResourcesPageController {
        @GetMapping("/resources")
        public String resourcesPage() {
            return "resources/resources";
        }
    }
}
