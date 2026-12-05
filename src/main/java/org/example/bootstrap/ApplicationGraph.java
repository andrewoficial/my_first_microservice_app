package org.example.bootstrap;

import org.example.core.MainLeftPanelStateCollection;
import org.example.services.AnswerStorage;
import org.example.services.ConnectionSettingsService;
import org.example.services.GraphDataRepository;
import org.example.services.LauncherUpdateCheckService;
import org.example.services.PollingService;
import org.example.services.PortLifecycleService;
import org.example.services.SettingsService;
import org.example.services.TabService;
import org.example.services.UpdateCheckService;
import org.example.services.connectionPool.AnyPoolService;
import org.example.services.connectionPool.BlePoolService;
import org.example.services.transport.ble.BleTransportService;
import org.example.utilites.properties.MyProperties;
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
        PortLifecycleService portLifecycleService,
        PollingService pollingService,
        TabService tabService,
        AnswerStorage answerStorage,
        GraphDataRepository graphDataRepository,
        UpdateCheckService updateCheckService,
        LauncherUpdateCheckService launcherUpdateCheckService,
        BleTransportService bleTransportService,
        BlePoolService blePoolService) {

    public static ApplicationGraph from(ApplicationContext context) {
        ApplicationGraph graph = new ApplicationGraph(
                context.getBean(MyProperties.class),
                context.getBean(SettingsService.class),
                context.getBean(AnyPoolService.class),
                context.getBean(MainLeftPanelStateCollection.class),
                context.getBean(ConnectionSettingsService.class),
                context.getBean(PortLifecycleService.class),
                context.getBean(PollingService.class),
                context.getBean(TabService.class),
                context.getBean(AnswerStorage.class),
                context.getBean(GraphDataRepository.class),
                context.getBean(UpdateCheckService.class),
                context.getBean(LauncherUpdateCheckService.class),
                context.getBean(BleTransportService.class),
                context.getBean(BlePoolService.class)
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
