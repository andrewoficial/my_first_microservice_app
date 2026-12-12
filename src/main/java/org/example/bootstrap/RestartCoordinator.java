package org.example.bootstrap;

import java.util.Collections;

import org.example.core.MainLeftPanelStateCollection;
import org.example.services.GraphDataRepository;
import org.example.services.connectionPool.AnyPoolService;
import org.example.services.pooling.answers.AnswerStorage;
import org.example.services.properties.MyProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory;
import org.springframework.beans.factory.support.BeanDefinitionRegistry;
import org.springframework.beans.factory.support.DefaultSingletonBeanRegistry;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ApplicationContext;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.support.GenericApplicationContext;

/**
 * Перезапуск Spring-контекста при смене профиля с сохранением живых бинов.
 */
public final class RestartCoordinator {

    private static final Logger log = LoggerFactory.getLogger(RestartCoordinator.class);

    private RestartCoordinator() {
    }

    /**
     * Закрывает текущий контекст и поднимает новый с тем же набором сохранённых бинов.
     *
     * @param current    контекст, который закрываем; может быть {@code null}
     * @param source     класс-источник Spring Boot
     * @param profile    активный профиль
     * @param serverPort порт HTTP-сервера
     * @return новый контекст
     */
    public static ConfigurableApplicationContext restart(
            ConfigurableApplicationContext current,
            Class<?> source,
            String profile,
            String serverPort) {

        Preserved preserved = Preserved.capture(current);
        if (current != null) {
            current.close();
            log.info("Закрыл контекст Spring");
        }

        ConfigurableApplicationContext next = new SpringApplicationBuilder(source)
                .profiles(profile)
                .properties(Collections.singletonMap("server.port", serverPort))
                .initializers(initializer -> {
                    if (initializer instanceof GenericApplicationContext genericContext) {
                        genericContext.addBeanFactoryPostProcessor(preserved::registerInto);
                    }
                })
                .run();

        preserved.activateStatics();
        return next;
    }

    private record Preserved(
            MyProperties myProperties,
            AnyPoolService anyPoolService,
            MainLeftPanelStateCollection leftPanelStateCollection,
            AnswerStorage answerStorage,
            GraphDataRepository graphDataRepository) {

        static Preserved capture(ApplicationContext context) {
            if (context == null) {
                return new Preserved(null, null, null, null, null);
            }
            return new Preserved(
                    context.getBean(MyProperties.class),
                    context.getBean(AnyPoolService.class),
                    context.getBean(MainLeftPanelStateCollection.class),
                    context.getBean(AnswerStorage.class),
                    context.getBean(GraphDataRepository.class)
            );
        }

        void registerInto(ConfigurableListableBeanFactory beanFactory) {
            removeDefinitionsOfType(beanFactory, MyProperties.class);
            removeDefinitionsOfType(beanFactory, AnyPoolService.class);
            removeDefinitionsOfType(beanFactory, MainLeftPanelStateCollection.class);
            removeDefinitionsOfType(beanFactory, AnswerStorage.class);
            removeDefinitionsOfType(beanFactory, GraphDataRepository.class);
            removeDefinitionsByNames(beanFactory,
                    "myProperties",
                    "anyPoolService",
                    "mainLeftPanelStateCollection",
                    "answerStorage",
                    "graphDataRepository",
                    MyProperties.class.getName(),
                    AnyPoolService.class.getName(),
                    MainLeftPanelStateCollection.class.getName(),
                    AnswerStorage.class.getName(),
                    GraphDataRepository.class.getName());

            if (myProperties != null) {
                beanFactory.registerSingleton("myProperties", myProperties);
            }
            if (anyPoolService != null) {
                beanFactory.registerSingleton("anyPoolService", anyPoolService);
            }
            if (leftPanelStateCollection != null) {
                beanFactory.registerSingleton("mainLeftPanelStateCollection", leftPanelStateCollection);
            }
            if (graphDataRepository != null) {
                beanFactory.registerSingleton("graphDataRepository", graphDataRepository);
            }
            if (answerStorage != null) {
                beanFactory.registerSingleton("answerStorage", answerStorage);
            }

            // Старые бины уже созданы, поэтому статические ссылки можно
            // восстановить до refresh и не ждать конца run().
            activateStatics();
        }

        void activateStatics() {
            if (myProperties != null) {
                MyProperties.restoreInstance(myProperties);
            }
            if (leftPanelStateCollection != null) {
                MainLeftPanelStateCollection.renewInstance(leftPanelStateCollection);
            }
        }
    }

    private static void removeDefinitionsOfType(
            ConfigurableListableBeanFactory beanFactory, Class<?> type) {
        removeDefinitionsByNames(beanFactory, beanFactory.getBeanNamesForType(type, true, false));
    }

    private static void removeDefinitionsByNames(
            ConfigurableListableBeanFactory beanFactory, String... names) {
        if (names == null) {
            return;
        }
        for (String name : names) {
            if (name == null || name.isBlank()) {
                continue;
            }
            if (beanFactory instanceof BeanDefinitionRegistry registry
                    && registry.containsBeanDefinition(name)) {
                registry.removeBeanDefinition(name);
                log.info("restart: removed bean definition '{}'", name);
            }
            if (beanFactory instanceof DefaultSingletonBeanRegistry singletonRegistry
                    && singletonRegistry.containsSingleton(name)) {
                singletonRegistry.destroySingleton(name);
                log.info("restart: destroyed early singleton '{}'", name);
            }
        }
    }
}
