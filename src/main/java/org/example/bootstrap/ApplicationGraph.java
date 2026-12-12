package org.example.bootstrap;

import org.example.core.MainLeftPanelStateCollection;
import org.example.services.ConnectionSettingsService;
import org.example.services.GraphDataRepository;
import org.example.services.LauncherUpdateCheckService;
import org.example.services.PollingService;
import org.example.services.SettingsService;
import org.example.services.TabService;
import org.example.services.UpdateCheckService;
import org.example.services.connectionPool.AnyPoolService;
import org.example.services.pooling.answers.AnswerStorage;
import org.example.services.properties.MyProperties;
import org.example.services.uiagnistic.Acu10fdService;
import org.example.services.uiagnistic.BleLifecycleService;
import org.example.services.uiagnistic.BleTerminalService;
import org.example.services.uiagnistic.CommandCatalogService;
import org.example.services.uiagnistic.CustomRulesService;
import org.example.services.uiagnistic.HidLifecycleService;
import org.example.services.uiagnistic.HidMonitorService;
import org.example.services.uiagnistic.SerialLifecycleService;
import org.example.services.uiagnistic.TabRedirectService;
import org.example.services.uiagnistic.VegaConsoleService;
import org.example.services.uiagnistic.WebSocketLifecycleService;
import org.springframework.context.ApplicationContext;

/**
 * Сервисы стартового экрана, собранные из контекста Spring в одном месте.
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

    /**
     * Достаёт бины из контекста и восстанавливает статические ссылки legacy-кода.
     *
     * @param context текущий контекст Spring
     * @return собранный граф
     */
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
     * Выставляет статические ссылки, которыми ещё пользуется старый код.
     */
    public void activateStatics() {
        MyProperties.restoreInstance(properties);
        MainLeftPanelStateCollection.renewInstance(leftPanelStateCollection);
    }
}
