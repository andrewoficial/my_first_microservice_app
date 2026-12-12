package org.example.bootstrap;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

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
import org.example.services.uiagnistic.VegaConsoleService;
import org.example.services.uiagnistic.WebSocketLifecycleService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationContext;

class ApplicationGraphTest {

    private MyProperties previousProperties;
    private MainLeftPanelStateCollection previousState;

    @BeforeEach
    void rememberLegacyStatics() {
        previousProperties = MyProperties.getInstance();
        previousState = MainLeftPanelStateCollection.getInstance();
    }

    @AfterEach
    void restoreLegacyStatics() {
        MyProperties.restoreInstance(previousProperties);
        MainLeftPanelStateCollection.renewInstance(previousState);
    }

    @Test
    @DisplayName("ApplicationGraph.from собирает сервисы и сразу связывает legacy-статики")
    void fromBuildsGraphAndActivatesStatics() {
        ApplicationContext context = mock(ApplicationContext.class);
        MyProperties properties = mock(MyProperties.class);
        SettingsService settings = mock(SettingsService.class);
        AnyPoolService anyPoolService = mock(AnyPoolService.class);
        MainLeftPanelStateCollection leftPanel = mock(MainLeftPanelStateCollection.class);
        ConnectionSettingsService connectionSettings = mock(ConnectionSettingsService.class);
        SerialLifecycleService serialLifecycle = mock(SerialLifecycleService.class);
        BleLifecycleService bleLifecycle = mock(BleLifecycleService.class);
        BleTerminalService bleTerminal = mock(BleTerminalService.class);
        HidLifecycleService hidLifecycle = mock(HidLifecycleService.class);
        HidMonitorService hidMonitor = mock(HidMonitorService.class);
        CommandCatalogService commandCatalog = mock(CommandCatalogService.class);
        WebSocketLifecycleService webSocketLifecycle = mock(WebSocketLifecycleService.class);
        VegaConsoleService vegaConsole = mock(VegaConsoleService.class);
        CustomRulesService customRules = mock(CustomRulesService.class);
        Acu10fdService acu10fd = mock(Acu10fdService.class);
        PollingService polling = mock(PollingService.class);
        TabService tabs = mock(TabService.class);
        AnswerStorage answers = mock(AnswerStorage.class);
        GraphDataRepository graphData = mock(GraphDataRepository.class);
        UpdateCheckService updates = mock(UpdateCheckService.class);
        LauncherUpdateCheckService launcherUpdates = mock(LauncherUpdateCheckService.class);

        when(context.getBean(MyProperties.class)).thenReturn(properties);
        when(context.getBean(SettingsService.class)).thenReturn(settings);
        when(context.getBean(AnyPoolService.class)).thenReturn(anyPoolService);
        when(context.getBean(MainLeftPanelStateCollection.class)).thenReturn(leftPanel);
        when(context.getBean(ConnectionSettingsService.class)).thenReturn(connectionSettings);
        when(context.getBean(SerialLifecycleService.class)).thenReturn(serialLifecycle);
        when(context.getBean(BleLifecycleService.class)).thenReturn(bleLifecycle);
        when(context.getBean(BleTerminalService.class)).thenReturn(bleTerminal);
        when(context.getBean(HidLifecycleService.class)).thenReturn(hidLifecycle);
        when(context.getBean(HidMonitorService.class)).thenReturn(hidMonitor);
        when(context.getBean(CommandCatalogService.class)).thenReturn(commandCatalog);
        when(context.getBean(WebSocketLifecycleService.class)).thenReturn(webSocketLifecycle);
        when(context.getBean(VegaConsoleService.class)).thenReturn(vegaConsole);
        when(context.getBean(CustomRulesService.class)).thenReturn(customRules);
        when(context.getBean(Acu10fdService.class)).thenReturn(acu10fd);
        when(context.getBean(PollingService.class)).thenReturn(polling);
        when(context.getBean(TabService.class)).thenReturn(tabs);
        when(context.getBean(AnswerStorage.class)).thenReturn(answers);
        when(context.getBean(GraphDataRepository.class)).thenReturn(graphData);
        when(context.getBean(UpdateCheckService.class)).thenReturn(updates);
        when(context.getBean(LauncherUpdateCheckService.class)).thenReturn(launcherUpdates);

        ApplicationGraph graph = ApplicationGraph.from(context);

        assertSame(properties, graph.properties());
        assertSame(settings, graph.settingsService());
        assertSame(anyPoolService, graph.anyPoolService());
        assertSame(leftPanel, graph.leftPanelStateCollection());
        assertSame(connectionSettings, graph.connectionSettingsService());
        assertSame(serialLifecycle, graph.serialLifecycleService());
        assertSame(bleLifecycle, graph.bleLifecycleService());
        assertSame(bleTerminal, graph.bleTerminalService());
        assertSame(hidLifecycle, graph.hidLifecycleService());
        assertSame(hidMonitor, graph.hidMonitorService());
        assertSame(commandCatalog, graph.commandCatalogService());
        assertSame(webSocketLifecycle, graph.webSocketLifecycleService());
        assertSame(vegaConsole, graph.vegaConsoleService());
        assertSame(customRules, graph.customRulesService());
        assertSame(acu10fd, graph.acu10fdService());
        assertSame(polling, graph.pollingService());
        assertSame(tabs, graph.tabService());
        assertSame(answers, graph.answerStorage());
        assertSame(graphData, graph.graphDataRepository());
        assertSame(updates, graph.updateCheckService());
        assertSame(launcherUpdates, graph.launcherUpdateCheckService());
        assertSame(properties, MyProperties.getInstance());
        assertSame(leftPanel, MainLeftPanelStateCollection.getInstance());
    }
}
