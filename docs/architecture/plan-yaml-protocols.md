# План: YAML-протоколы как плагины (ФВД-1 — пилот)

**Статус:** план к реализации. Исполнитель: любой агент, можно с нуля.
**Приоритет:** следующий большой срез после текущих задач.
**Заказная цель:** заказчик кладёт файл-описание протокола в `plugins/`, перезапускает
слон — протокол появляется в списке и опрос работает. Если плагин не заработал —
переключается на штатный протокол. Переопределение штатных протоколов плагинами
**запрещено** (решение автора, 12.24).

---

## 0. Принятые решения (не обсуждать заново)

1. **Имена с суффиксом происхождения**: штатный протокол — `FVD1-Native`,
   jar-плагин — `FVD1-JAR`, YAML-плагин — `FVD1-YAML`. Суффикс — часть id
   протокола (не только отображаемого имени): так все три варианта стоят рядом
   в списке и переключаются одним выбором.
2. **Никаких переопределений**: если id уже занят (штатным протоколом или другим
   плагином) — YAML-протокол не регистрируется, в лог предупреждение.
   Пользователь просто выбирает другой вариант из списка.
3. **Штатные протоколы со временем уйдут** — программа идёт к модулям/плагинам.
   Штатный `Fvd1CommandRegistry`/`Fvd1Device` останется до полной стабилизации
   YAML-пути (заказчику нужен запасной вариант).
4. **Транспорт пока только serial** (терминатор/baud из YAML). TCP/HID/BLE —
   следующие итерации, в коде оставить точку расширения.
5. Файлы плагинов лежат **в корне `plugins/`** рядом с jar (без подпапок).
6. **Jar-плагины в этом срезе не трогаем** — их интеграция в конвейер будет
   отдельным шагом позже (механизм тот же, суффикс `-JAR`).

---

## 1. Что уже есть (не делать заново)

| Сущность | Где | Состояние |
|---|---|---|
| Штатный протокол ФВД-1 | `protocols/spbstu/fvd1/Fvd1Device.java`, `Fvd1CommandRegistry.java` | готов, 15 тестов; зарегистрирован в `BuiltInProtocolFactory` как `FVD1` (строка 92) |
| YAML-манифест ФВД-1 | `plugins/fvd1/plugin.yaml` | готов, 13 команд, CRLF, RS-485 9600 8N1 |
| Загрузчик манифестов | `plugins/manifest/ManifestSpec.java` (`org.example.plugins.manifest`) | готов: `load(Path)` → команды (id/title/send/answerRegex/args), каналы (source = `команда.группа`), transport (terminator/baud), panel |
| Тонкий transport-класс | `gui/plugins/manifest/ManifestSerialLink.java` (**package-private!**) | line-based COM: `setTerminator/open(port,baud)/send/setOnLine/close` — используется в E2E-тесте |
| Пилот-панель | `gui/plugins/manifest/ManifestPilotFrame.java` + пункт меню «Утилиты» | готов (отладка, не конвейер) |
| E2E-тест через com0com | `src/test/java/org/example/gui/plugins/manifest/Fvd1Com0comEndToEndTest.java` | готов; **assumeTrue** на наличие COM40/COM41; фейковый прибор отвечает по документу |
| Pure-тесты YAML | `src/test/java/org/example/protocols/spbstu/fvd1/Fvd1ManifestTest.java` | готов; 6 тестов, сверка с Java-реестром |
| Тесты Java-реестра | `src/test/java/org/example/protocols/spbstu/fvd1/Fvd1CommandRegistryTest.java` | готов; 15 тестов, включая граничные значения |
| Ключевые факты конвейера | `services/connectionPool/ComDataCollector.java` | см. §2 |

Пара com0com на машине автора: **COM40↔COM41** и **COM50↔COM51**.

## 2. Ключевые факты конвейера (куда встраиваться)

`services/connectionPool/ComDataCollector.java` — класс потока опроса вкладки:

- **строка 164**: `DeviceCatalog resolvedCatalog = BuiltInCatalogFactory.catalog(protocolId);`
  — каталог резолвится **только из статической карты встроенных**. Плагины сюда не
  попадают — это и есть главная дыра.
- **строка 180**: `device = createDeviceByProtocol(protocolId, comPort, answerStorage)`
  (`MyUtilities`, строки 96–116) — создаёт `SomeDevice`; для неизвестного id
  возвращает `DEMO_PROTOCOL` (молча!). Для YAML-протоколов нужен свой `SomeDevice`.
- **NEW-контракт** (`resolveProtocolContractMode()`): если каталог есть и
  `usesCatalogDecode()` — кадры собирает `codec().encode()` (строки 1021–1074,
  `encodeByCatalog`: точный id; `&X`-форма для BKM; `<id><число>` → `encode(id, [число])`),
  ответ разбирает `codec().decode()` (строки 1084+, пустая карта → fallback в legacy).
- **строки 990–991**: `withEndian(encoded.body, device.getStrEndian())` —
  терминатор добавляет `SomeDevice`, кодек терминатор **не включает**.
- `BuiltInProtocolFactory.register("FVD1", ...)` — строка 92; `BuiltInCatalogFactory.register(...)`
  добавляет в карту `CATALOGS`.

**Вывод:** YAML-протоколу нужно (а) попасть в `BuiltInCatalogFactory.CATALOGS`
с id `FVD1-YAML` и (б) получить свой `SomeDevice` от `createDeviceByProtocol`.

## 3. Шаг 1 — `ManifestDevice`: YAML-протокол как `SomeDevice`

Новый класс `org.example.plugins.manifest.ManifestDevice implements SomeDevice,
ProtocolComPort, TemplatedAscii` (образец: `Fvd1Device.java` — скопировать каркас):

- конструктор `(SerialPort port, ManifestSpec spec, DeviceCatalog catalog)`:
  - `comParameters`: baud из `spec.transport().get("baud")`, 8N1,
    `StringEndianList` из terminator (`"\r\n"` → CR_LF, `"\r"` → CR);
  - `setMillisLimit(spec.transport().get("answerTimeout"))`.
- `getStrEndian()` → байты терминатора из манифеста;
- `isKnownCommand()` → `catalog.usesCatalogDecode()` (catalog-only путь);
- `parseData()` → **не используется** (`usesCatalogDecode() = true` — значения
  берёт `decodeCatalogValues` из каталога); оставить пустым + лог;
- `isASCII()` → true (сериал-ASCII; для будущих бинарных — флаг в YAML).
- Проверка: `SomeDevice`-методы, требующие данных из реестра (`getExpectedBytes`),
  берутся из каталога: `CommandSpec.timeoutMs` / длина ответа ≈ ожидаемой.

⚠ Регистрация `FVD1-YAML` в `BuiltInProtocolFactory` **не нужна** (и вредна —
конфликт с native): `SomeDevice` для YAML создаётся отдельно, минуя фабрику.

## 4. Шаг 2 — сканирование и фабрика

Новый класс `org.example.plugins.manifest.YamlProtocolRegistry` (статическая
карта по образцу `BuiltInCatalogFactory`):

- `scan(Path pluginsDir)`: обходит `plugins/*.yaml` → `ManifestSpec.load(file)`
  → на каждый манифест:
  - `protocolId = spec.id() + "-YAML"` (суффикс обязателен);
  - `DeviceCatalog`-адаптер поверх `ManifestSpec` (13 команд → `CommandSpec(id, title, answerTimeout)`;
    каналы → `ChannelSpec(id, title, unit, numeric)`; кодек: `encode` — подстановка
    `{arg}` значениями из `List<String>` (один аргумент = первый плейсхолдер),
    `decode` — `answerRegex` с именованными группами → карта каналов);
  - если `protocolId` уже занят (штатный или другой плагин) — **пропуск + warn**
    (правило 2, без переопределений);
  - создаёт `ManifestDevice`-фабрику для `createDeviceByProtocol`.
- Регистрация: каталоги — в `BuiltInCatalogFactory.CATALOGS` (добавить публичный
  `registerExternal(id, catalog)` или `merge(Map)`), `SomeDevice` — в `MyUtilities.createDeviceByProtocol`
  (проверка `protocolId.endsWith("-YAML")` → делегат в реестр YAML-устройств).
- Вызов `scan(...)` — из `Main` рядом с `manager.listings()` (строки ~145–151),
  **до** создания вкладок.
- Транспорт не serial (в YAML `type != serial`) → пропуск с warn («тип транспорта
  пока не поддерживается»), файл не блокирует остальные.

**Критерий готовности шага:** `BuiltInCatalogFactory.supports("FVD1-YAML") == true`
после `scan`, `createDeviceByProtocol("FVD1-YAML", port, storage)` возвращает
`ManifestDevice`.

## 5. Шаг 3 — проброс в интерфейс

- Найти, где GUI берёт список протоколов для вкладки (grep `protocolId` в `gui/` —
  выпадающий список/поле настроек потока; источник списка дополнить
  `BuiltInCatalogFactory.supported()`).
- Проверить: выбор `FVD1-YAML` сохраняется в конфиг вкладки и доезжает до
  `ComDataCollector.protocolId` без изменений.
- Ничего другого в GUI не менять.

## 6. Шаг 4 — интеграционный тест «слон подключился через com0com»

Образец логики: `Fvd1Com0comEndToEndTest` (тот же assumeTrue на COM40/COM41,
фейковый прибор — responder по документу ФВД-1).

- Тест собирает конвейер **без Spring**: `new ComDataCollector(state, "FVD1-YAML",
  prefix="", command="@RDUH", comPort=COM41, poolDelay, needLog, clientId, parent,
  answerStorage, myProperties)`; фейковый прибор — на COM40 (как в
  `Fvd1Com0comEndToEndTest.deviceResponds`).
- Порты из системных свойств `fvd1.device.port`/`fvd1.host.port` (дефолт COM40/COM41).
- Проверка «на том конце» (на приборе): что реально пришла строка `@RDUH\r\n`;
- Проверка «в слоне»: после тика потока — `answerStorage`/`AnswerValues` содержит
  канал `uh` = 5000 (значение прибора), т.е. разбор NEW-контракта сработал.
- Второй сценарий: команда записи `@WRUH 6000` → на приборе state изменился.

⚠ Риск: `ComDataCollector` требует `MainLeftPanelStateCollection`, `MyProperties`,
`AnyPoolService` — если конструктор слишком тяжёлый для теста, допустимо
минимальное заполнение (посмотреть, как делают существующие тесты connectionPool —
`src/test/java/org/example/services/connectionPool/`).

## 7. Шаг 5 — набор автотестов YAML-файла

- `Fvd1ManifestTest` (уже есть, 6 тестов) — pure-проверка YAML, дополнять по мере
  изменения формата.
- Новое: тесты `YamlProtocolRegistry` — скан/коллизия/суффикс/не-serial (mock-файлы
  во временной папке, не зависят от plugins/).
- Условные тесты с флагом: интеграционные тесты (шаг 4 + настоящий `plugins/fvd1/plugin.yaml`)
  пометить `@EnabledIfSystemProperty(named = "fvd1.integration")` или assumeTrue
  на наличие `plugins/fvd1/plugin.yaml` + COM40/41 — **потом отключаются** на
  машинах без файла/портов (решение автора: не падать там, где нет стенда).
- Команда локального запуска стенда:
  `mvn -o verify "-Dtest=Fvd1Com0comEndToEndTest,YamlProtocolRegistryTest" -Djacoco.skip=true -Dcheckstyle.skip=true`

## 8. Порядок работ и приёмка

| # | Задача | Критерий |
|---|---|---|
| 1 | `ManifestDevice` + YAML→`DeviceCatalog` адаптер | unit-тесты encode/decode/каналы |
| 2 | `YamlProtocolRegistry.scan` + регистрация (коллизии → skip+warn) | `supports("FVD1-YAML")`, тесты скана |
| 3 | `createDeviceByProtocol` → `ManifestDevice` для `-YAML` | unit-тест фабрики |
| 4 | Проброс списка протоколов в GUI | выбор `FVD1-YAML` сохраняется |
| 5 | Интеграционный тест через com0com | запрос уходит на прибор, значения в слоне |
| 6 | Регламент: полный `mvn verify` (барьер utilites 100% инструкций) | BUILD SUCCESS |

## 9. Риски и грабли

- **Не забыть**: суффикс `-YAML` обязателен — иначе конфликт с `FVD1-Native`
  (правило 2; тест на коллизию обязателен).
- **Терминатор**: кодек его не включает, добавляет `withEndian` через
  `SomeDevice.getStrEndian()` — у `ManifestDevice` терминатор из YAML.
- `com0com`-пары: COM40↔COM41 и COM50↔COM51; тесты без портов — skip, не падение.
- Барьер jacoco на `services/utilites` (100% инструкций): таргетные прогоны —
  `-Djacoco.skip=true`; полный `verify` — только на полном наборе тестов.
- `ManifestSerialLink` package-private — при необходимости вынести использование
  в тест того же пакета (как сделано в E2E-тесте).
- Не создавать второй реестр команд ФВД-1 в Java: источник правды по YAML —
  `plugins/fvd1/plugin.yaml`; по Java — `Fvd1CommandRegistry` (сверка — в
  `Fvd1ManifestTest`).
