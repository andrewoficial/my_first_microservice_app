package org.example.protocols.device;

import org.example.services.pooling.answers.AnswerStorage;

public abstract class DeviceCommandRegistry {
    protected final DeviceCommandListClass commandList = new DeviceCommandListClass();

    /**
     * Привязка «серийник → вкладка» для парсеров протокола.
     * {@code null} = привязка не пишется (тесты, эмуляция без ядра) —
     * то же поведение, что раньше давал статический доступ к бину вне контекста
     * вне поднятого контекста. DI-шов 2: приходит конструктором, а не из статики.
     */
    protected final AnswerStorage answerStorage;
    
    public DeviceCommandListClass getCommandList() {
        return commandList;
    }
    
    protected abstract void initCommands();
    
    public DeviceCommandRegistry() {
        this(null);
    }

    public DeviceCommandRegistry(AnswerStorage answerStorage) {
        this.answerStorage = answerStorage;
        initCommands();
    }
}
