package org.example.services.properties;

import org.example.core.MainLeftPanelStateCollection;
import org.example.services.pooling.answers.AnswerStorage;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

@Configuration
public class MyPropertiesSpringCreatingConfiguration {

    @Bean
    public MyProperties myProperties(
            AnswerStorage answerStorage,
            MainLeftPanelStateCollection stateCollection,
            Environment environment) {
        // Бин состояния вкладок создаётся Spring'ом, а legacy-код ходит в него
        // через статический getInstance(). Связываем их в одном месте.
        MainLeftPanelStateCollection.renewInstance(stateCollection);
        return new MyProperties(true, stateCollection, answerStorage, environment);
    }
}

