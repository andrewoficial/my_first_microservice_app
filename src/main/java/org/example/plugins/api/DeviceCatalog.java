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

    /**
     * Разрешает в режиме {@code NEW} брать значения ответа из {@link #codec()},
     * а не из старого {@code SomeDevice.parseData()}. По умолчанию выключено:
     * протокол переводится на новый разбор постепенно.
     */
    default boolean usesCatalogDecode() {
        return false;
    }
}
