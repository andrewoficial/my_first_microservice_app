package org.example.bootstrap;

import org.example.core.MainLeftPanelStateCollection;
import org.example.services.pooling.answers.AnswerStorage;
import org.example.services.GraphDataRepository;
import org.example.services.connectionPool.AnyPoolService;
import org.example.utilites.properties.MyProperties;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.beans.factory.support.RootBeanDefinition;
import org.springframework.context.ApplicationContext;

import java.lang.reflect.Method;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class RestartCoordinatorTest {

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
    @DisplayName("Preserved снимает определения, регистрирует старые бины и восстанавливает статики")
    void preservedRegistersLegacyBeansAndActivatesStatics() throws Exception {
        DefaultListableBeanFactory factory = new DefaultListableBeanFactory();
        factory.registerBeanDefinition("myProperties", new RootBeanDefinition(MyProperties.class));
        factory.registerBeanDefinition("anyPoolService", new RootBeanDefinition(AnyPoolService.class));
        factory.registerBeanDefinition("mainLeftPanelStateCollection",
                new RootBeanDefinition(MainLeftPanelStateCollection.class));
        factory.registerBeanDefinition("answerStorage", new RootBeanDefinition(AnswerStorage.class));
        factory.registerBeanDefinition("graphDataRepository", new RootBeanDefinition(GraphDataRepository.class));

        ApplicationContext context = mock(ApplicationContext.class);
        MyProperties properties = mock(MyProperties.class);
        AnyPoolService anyPoolService = mock(AnyPoolService.class);
        MainLeftPanelStateCollection leftPanel = mock(MainLeftPanelStateCollection.class);
        AnswerStorage answers = mock(AnswerStorage.class);
        GraphDataRepository graphData = mock(GraphDataRepository.class);

        when(context.getBean(MyProperties.class)).thenReturn(properties);
        when(context.getBean(AnyPoolService.class)).thenReturn(anyPoolService);
        when(context.getBean(MainLeftPanelStateCollection.class)).thenReturn(leftPanel);
        when(context.getBean(AnswerStorage.class)).thenReturn(answers);
        when(context.getBean(GraphDataRepository.class)).thenReturn(graphData);

        Object preserved = capture(context);
        registerInto(preserved, factory);

        assertFalse(factory.containsBeanDefinition("myProperties"));
        assertFalse(factory.containsBeanDefinition("anyPoolService"));
        assertFalse(factory.containsBeanDefinition("mainLeftPanelStateCollection"));
        assertFalse(factory.containsBeanDefinition("answerStorage"));
        assertFalse(factory.containsBeanDefinition("graphDataRepository"));
        assertSame(properties, factory.getSingleton("myProperties"));
        assertSame(anyPoolService, factory.getSingleton("anyPoolService"));
        assertSame(leftPanel, factory.getSingleton("mainLeftPanelStateCollection"));
        assertSame(answers, factory.getSingleton("answerStorage"));
        assertSame(graphData, factory.getSingleton("graphDataRepository"));
        assertSame(properties, MyProperties.getInstance());
        assertSame(leftPanel, MainLeftPanelStateCollection.getInstance());
    }

    private static Object capture(ApplicationContext context) throws Exception {
        Method method = preservedClass().getDeclaredMethod("capture", ApplicationContext.class);
        method.setAccessible(true);
        return method.invoke(null, context);
    }

    private static void registerInto(Object preserved, ConfigurableListableBeanFactory factory) throws Exception {
        Method method = preservedClass().getDeclaredMethod(
                "registerInto", ConfigurableListableBeanFactory.class);
        method.setAccessible(true);
        method.invoke(preserved, factory);
    }

    private static Class<?> preservedClass() throws ClassNotFoundException {
        return Class.forName(RestartCoordinator.class.getName() + "$Preserved");
    }
}
