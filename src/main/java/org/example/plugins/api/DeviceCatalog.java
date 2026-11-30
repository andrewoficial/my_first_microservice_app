package org.example.plugins.api;

import java.util.List;

/**
 * Каталог прибора: кто он, какие команды и каналы публикует и каким кодеком
 * собирает/разбирает обмен. Экраны ядра читают каталог и не знают про конкретный протокол.
 */
public interface DeviceCatalog {

    /** Должен совпадать с {@code id} карточки плагина. */
    String id();

    List<CommandSpec> commands();

    List<ChannelSpec> channels();

    Codec codec();
}
