package org.example;

import org.example.bootstrap.RestartCoordinator;
import org.example.services.pooling.answers.AnswerStorage;
import org.example.services.properties.MyProperties;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.beans.factory.support.RootBeanDefinition;

import java.lang.reflect.Method;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Characterization чистых helper'ов {@link RestartCoordinator} по удалению bean definitions
 * и ранних синглтонов при рестарте. Настоящий {@code SpringApplicationBuilder},
 * GUI и чтение {@code config/configAccess.properties} не задействуются.
 */
class MainBeanRegistryCharacterizationTest {

    @Test
    @DisplayName("removeBeanDefinitionsOfType: удаляет definition нужного типа, чужую оставляет")
    void removeBeanDefinitionsOfType() throws Exception {
        DefaultListableBeanFactory factory = new DefaultListableBeanFactory();
        factory.registerBeanDefinition("myProperties", new RootBeanDefinition(MyProperties.class));
        factory.registerBeanDefinition("answerStorage", new RootBeanDefinition(AnswerStorage.class));

        Method method = RestartCoordinator.class.getDeclaredMethod(
                "removeDefinitionsOfType", ConfigurableListableBeanFactory.class, Class.class);
        method.setAccessible(true);
        method.invoke(null, factory, MyProperties.class);

        assertFalse(factory.containsBeanDefinition("myProperties"));
        assertTrue(factory.containsBeanDefinition("answerStorage"));
    }

    @Test
    @DisplayName("removeBeanByNames: удаление по имени, null/blank/неизвестные имена игнорируются")
    void removeBeanByNames() throws Exception {
        DefaultListableBeanFactory factory = new DefaultListableBeanFactory();
        factory.registerBeanDefinition("byName", new RootBeanDefinition(MyProperties.class));
        factory.registerBeanDefinition("keepDefinition", new RootBeanDefinition(AnswerStorage.class));
        factory.registerSingleton("earlySingleton", new Object());
        factory.registerSingleton("keepSingleton", new Object());

        removeByNames(factory, "byName", "earlySingleton", null, "  ", "missing");

        assertFalse(factory.containsBeanDefinition("byName"));
        assertFalse(factory.containsSingleton("earlySingleton"));
        assertTrue(factory.containsBeanDefinition("keepDefinition"));
        assertTrue(factory.containsSingleton("keepSingleton"));

        // null-массив — тоже тихий no-op
        removeByNames(factory, (String[]) null);
        assertTrue(factory.containsBeanDefinition("keepDefinition"));
    }

    private static void removeByNames(DefaultListableBeanFactory factory, String... names) throws Exception {
        Method method = RestartCoordinator.class.getDeclaredMethod(
                "removeDefinitionsByNames", ConfigurableListableBeanFactory.class, String[].class);
        method.setAccessible(true);
        method.invoke(null, factory, (Object) names);
    }
}
