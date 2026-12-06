package org.example.utilites.properties;

import org.example.core.MainLeftPanelStateCollection;
import org.example.services.pooling.answers.AnswerStorage;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class MyPropertiesSpringCreatingConfiguration {

    @Bean
    public MyProperties myProperties(
            AnswerStorage answerStorage, MainLeftPanelStateCollection stateCollection) {
        // Бин состояния вкладок создаётся Spring'ом, а legacy-код ходит в него
        // через статический getInstance(). Связываем их в одном месте.
        MainLeftPanelStateCollection.renewInstance(stateCollection);
        return new MyProperties(true, stateCollection, answerStorage);
    }
}

