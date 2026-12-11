# plugin-api 1.0.0

Контракт внешнего плагина: `PluginCard`, `DeviceCatalog`, `Codec`, `Session`,
`Transport`, `CommandSpec`, `ChannelSpec`, `PluginApiVersion`. Мажор `1` не
поднимается, пока старые jar должны грузиться.

Исходники — этот каталог. Готовый jar лежит в `local-mvn/`, ядро берёт его оттуда
и собирается без `publishToMavenLocal`.

## Пересобрать jar после правки контракта

```
mvn -f plugin-api/pom.xml -B package
```

Скопировать `plugin-api/target/plugin-api-1.0.0.jar` и `plugin-api/pom.xml` в
`local-mvn/org/example/plugin-api/1.0.0/` под именами
`plugin-api-1.0.0.jar` и `plugin-api-1.0.0.pom`.

## Собрать плагин

Плагин — обычный jar. В корне `META-INF/elephant-plugin.properties`
(`id`, `title`, `version`, `apiVersion=1.0.0`, `minHostVersion`, `mainClass`)
и `META-INF/services/org.example.plugins.api.DeviceCatalog` со строкой класса
каталога. В classpath компиляции только этот jar, не классы ядра.

Готовый пример: `plugin-samples/arduino-diy` (`build.cmd` / `build.sh`).
Результат кладётся в `plugins/`.
