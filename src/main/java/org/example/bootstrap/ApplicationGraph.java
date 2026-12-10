package org.example.bootstrap;

import org.example.core.MainLeftPanelStateCollection;
import org.example.services.*;
import org.example.services.pooling.answers.AnswerStorage;
import org.example.services.connectionPool.AnyPoolService;
import org.example.services.uiagnistic.BleLifecycleService;
import org.example.services.uiagnistic.BleTerminalService;
import org.example.services.uiagnistic.CommandCatalogService;
import org.example.services.uiagnistic.Acu10fdService;
import org.example.services.uiagnistic.CustomRulesService;
import org.example.services.uiagnistic.HidLifecycleService;
import org.example.services.uiagnistic.HidMonitorService;
import org.example.services.uiagnistic.SerialLifecycleService;
import org.example.services.uiagnistic.TabRedirectService;
import org.example.services.uiagnistic.VegaConsoleService;
import org.example.services.uiagnistic.WebSocketLifecycleService;
import org.example.services.properties.MyProperties;
import org.springframework.context.ApplicationContext;

/**
 * Одна точка сборки приложения: все сервисы, которые нужны стартовому экрану,
 * достаются из контекста здесь, а не россыпью {@code getBean} в {@code Main}.
 * <p>
 * Заодно выставляет статические ссылки, которыми пока пользуется legacy-код.
 * Это временный мост: новые зависимости должны приходить конструктором.
 */
public record ApplicationGraph(
        MyProperties properties,
        SettingsService settingsService,
        AnyPoolService anyPoolService,
        MainLeftPanelStateCollection leftPanelStateCollection,
        ConnectionSettingsService connectionSettingsService,
        SerialLifecycleService serialLifecycleService,
        BleLifecycleService bleLifecycleService,
        BleTerminalService bleTerminalService,
        HidLifecycleService hidLifecycleService,
        HidMonitorService hidMonitorService,
        CommandCatalogService commandCatalogService,
        TabRedirectService tabRedirectService,
        WebSocketLifecycleService webSocketLifecycleService,
        VegaConsoleService vegaConsoleService,
        CustomRulesService customRulesService,
        Acu10fdService acu10fdService,
        PollingService pollingService,
        TabService tabService,
        AnswerStorage answerStorage,
        GraphDataRepository graphDataRepository,
        UpdateCheckService updateCheckService,
        LauncherUpdateCheckService launcherUpdateCheckService) {

    public static ApplicationGraph from(ApplicationContext context) {
        ApplicationGraph graph = new ApplicationGraph(
                context.getBean(MyProperties.class),
                context.getBean(SettingsService.class),
                context.getBean(AnyPoolService.class),
                context.getBean(MainLeftPanelStateCollection.class),
                context.getBean(ConnectionSettingsService.class),
                context.getBean(SerialLifecycleService.class),
                context.getBean(BleLifecycleService.class),
                context.getBean(BleTerminalService.class),
                context.getBean(HidLifecycleService.class),
                context.getBean(HidMonitorService.class),
                context.getBean(CommandCatalogService.class),
                context.getBean(TabRedirectService.class),
                context.getBean(WebSocketLifecycleService.class),
                context.getBean(VegaConsoleService.class),
                context.getBean(CustomRulesService.class),
                context.getBean(Acu10fdService.class),
                context.getBean(PollingService.class),
                context.getBean(TabService.class),
                context.getBean(AnswerStorage.class),
                context.getBean(GraphDataRepository.class),
                context.getBean(UpdateCheckService.class),
                context.getBean(LauncherUpdateCheckService.class)
        );
        graph.activateStatics();
        return graph;
    }

    /**
     * Статический доступ — долг legacy-кода. Держим его в одном месте, чтобы
     * при перезапуске контекста не получалось двух разных экземпляров.
     */
    public void activateStatics() {
        MyProperties.restoreInstance(properties);
        MainLeftPanelStateCollection.renewInstance(leftPanelStateCollection);
    }
}
