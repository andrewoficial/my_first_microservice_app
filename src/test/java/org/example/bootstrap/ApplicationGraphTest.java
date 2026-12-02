package org.example.bootstrap;

import org.example.core.MainLeftPanelStateCollection;
import org.example.services.AnswerStorage;
import org.example.services.ConnectionSettingsService;
import org.example.services.GraphDataRepository;
import org.example.services.LauncherUpdateCheckService;
import org.example.services.PollingService;
import org.example.services.PortLifecycleService;
import org.example.services.TabService;
import org.example.services.UpdateCheckService;
import org.example.services.connectionPool.AnyPoolService;
import org.example.utilites.properties.MyProperties;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationContext;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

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
        AnyPoolService anyPoolService = mock(AnyPoolService.class);
        MainLeftPanelStateCollection leftPanel = mock(MainLeftPanelStateCollection.class);
        ConnectionSettingsService connectionSettings = mock(ConnectionSettingsService.class);
        PortLifecycleService portLifecycle = mock(PortLifecycleService.class);
        PollingService polling = mock(PollingService.class);
        TabService tabs = mock(TabService.class);
        AnswerStorage answers = mock(AnswerStorage.class);
        GraphDataRepository graphData = mock(GraphDataRepository.class);
        UpdateCheckService updates = mock(UpdateCheckService.class);
        LauncherUpdateCheckService launcherUpdates = mock(LauncherUpdateCheckService.class);

        when(context.getBean(MyProperties.class)).thenReturn(properties);
        when(context.getBean(AnyPoolService.class)).thenReturn(anyPoolService);
        when(context.getBean(MainLeftPanelStateCollection.class)).thenReturn(leftPanel);
        when(context.getBean(ConnectionSettingsService.class)).thenReturn(connectionSettings);
        when(context.getBean(PortLifecycleService.class)).thenReturn(portLifecycle);
        when(context.getBean(PollingService.class)).thenReturn(polling);
        when(context.getBean(TabService.class)).thenReturn(tabs);
        when(context.getBean(AnswerStorage.class)).thenReturn(answers);
        when(context.getBean(GraphDataRepository.class)).thenReturn(graphData);
        when(context.getBean(UpdateCheckService.class)).thenReturn(updates);
        when(context.getBean(LauncherUpdateCheckService.class)).thenReturn(launcherUpdates);

        ApplicationGraph graph = ApplicationGraph.from(context);

        assertSame(properties, graph.properties());
        assertSame(anyPoolService, graph.anyPoolService());
        assertSame(leftPanel, graph.leftPanelStateCollection());
        assertSame(connectionSettings, graph.connectionSettingsService());
        assertSame(portLifecycle, graph.portLifecycleService());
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
