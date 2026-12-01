# TODO — путь слона: тесты → чистка → слои → плагины

> Оперативный план работ. Стратегические этапы живут в [roadmap.md](roadmap.md) —
> этот документ не дублирует их, а раскладывает по исполнению: что, в каком порядке,
> с какими критериями готовности. Обновлять по мере выполнения.

## Большая цель

Превратить монолит в проект с чистой слоистой архитектурой, где новые окна и модули
добавляются как **jar-плагины в папку `plugins/`** — без правки ядра.

Параллельная стратегическая линия — **чистка и консолидация**:
- **mgstest (МГС)** удаляется — свой ресурс для наладки отслужил;
- **LoRa** удаляется полностью;
- **дубли Bluetooth** схлопываются в один транспорт — и дальше BLE **наращивается**.

Последовательность: **сначала тесты** (страховочная сетка на выживающем коде),
**потом чистка и слои**, **потом plugin API**. Порядок принципиален: расчленять
монолит без тестов — это операция без анестезии; а тестировать код, приговорённый
к удалению, — выброшенное время.

Состояние проекта на старт (2026-11-29):
- ~467 главных классов, ~74 500 строк, 27 тестовых файлов (~225 `@Test`)
- Тесты покрывают в основном парсеры протоколов (`parsers.com.*`) и утилиты
- Сервисы, `device/`, `gui/`, `mgstest/` — **без тестов**
- JaCoCo не настроен (этап 7 roadmap)
- `spi-arch.md` (дизайн плагинов) **отсутствует**, хотя на него дважды ссылается roadmap

---

## Горячая очередь 2.0.0 (решение 2026-11-30)

> Только то, что реально мешает плагинам. Полный план — ниже.
> Правило: один пункт = одна зелёная сборка; characterization-тесты больше не расширяем.
> Уже есть WIP автора и считается закрытым: `PluginFolderScanner` + карточка
> `META-INF/elephant-plugin.properties` + тест. Классы из jar пока не грузятся.

- [x] **1. Настройки: v2-файл + миграция** ✅ 2026-11-30 (прогон 29)
      `config/configAccess.properties` остаётся legacy-семенем и не перезаписывается.
      2.0 пишет `config/configAccess.v2.properties` с `configVersion=2`, форматом
      `key = HEX` / `key_preview` / `key_decode_mode`; массив — `key.count` + `key.N`.
      `MyPropertiesFileHandler` делает dual-read и однократную миграцию; битый v2
      откладывается в `.corrupt-*`, читается legacy. `MyPropertiesSettingsLoader`
      читает/пишет массивы по элементам, `setLastLeftPanel` передаёт точные списки.
      **Проверено:** 4 новых теста в `@TempDir`; откат на 1.8.x безопасен; миграция
      идемпотентна; битый HEX не роняет старт. Полный прогон: 1125 тестов, 3 чужих
      падения, покрытие 32,47% строк. Следующий — DI-шов.

- [x] **2. Карточка и листинг плагинов** ✅ (WIP автора)
      `PluginFolderScanner` читает `plugins/*.jar`, достаёт
      `META-INF/elephant-plugin.properties`, сверяет `minHostVersion` и пишет строку в лог.
      Классы из jar **не загружаются** — это сканер метаданных, не загрузчик. Реальную
      загрузку откладываем до DI-шва: SPI не должен унаследовать Spring и статические
      глобалы. Каркас `org.example.plugins.api` пока не подключён и подлежит удалению или
      пересборке вместе с `spi-arch.md`.

- [x] **3. DI-шов 1: composition root + restart** ✅ 2026-11-30 (прогон 33)
      `ApplicationGraph` собирает стартовые сервисы в одном месте и связывает legacy-статики;
      `RestartCoordinator` держит сохранение бинов, BFPP и восстановление статиков до refresh.
      `MyPropertiesSpringCreatingConfiguration` больше не тянет бин через `ApplicationContext`.
      В `Main.restart()` и стартовом пути больше нет россыпи `context.getBean`.
      **Проверено:** компиляция и checkstyle зелёные; полный прогон **1127 тестов**, 3 чужих
      падения (Binder 2, EctTc290 1), 3 skipped; покрытие **13 350/40 984 = 32,57% строк**.
      Новые тесты: `ApplicationGraphTest`, `RestartCoordinatorTest` (сохранение/регистрация
      бинов и статики), helper-тест переехал на `RestartCoordinator`.
      **Осталось:** вручную проверить смену профиля из настроек сервера (перезапуск
      контекста) — автотестом это не покрыто.

- [ ] **4. DI-шов 2: убрать `SpringContextHolder`** (1–2 дня)
      Сейчас ~15 вызовов `getBean` из `device`/`gui` и столько же `MyProperties.getInstance()`.
      Начать с `AnswerStorage` в реестрах команд и GUI-окнах: передавать конструктором.
      `MainLeftPanelStateCollection` и `MyProperties` пока остаются статическими мостами.
      **Готово, когда:** в `device`/`gui` ноль `SpringContextHolder.getBean`, холдер удалён.

- [ ] **5. SPI-каркас + `spi-arch.md`** (день, после DI-шва 2)
      `org.example.plugins.api`: `PluginCard` (`id`, `title`, `version`, `apiVersion`,
      `mainClass`, `channels`), `DeviceCatalog`, `Codec`, `Session`, `Transport`.
      Загрузчик: отдельный `URLClassLoader` на jar, проверка `apiVersion`, сбой одного jar
      не роняет старт. `spi-arch.md`: 4 запрета (Swing, Spring, порт/сокет, файл) и
      правило «ядро не импортирует классы протокола».
      **Готово, когда:** `plugin-samples/` грузится и отдаёт каталог, битый/чужой jar
      попадает в лог и не мешает остальным.

- [ ] **6. Пилот Cubic через SPI** (1–2 дня)
      Только один протокол; старый путь остаётся для сравнения. Плагин не импортирует
      `gui.*`, `javax.swing`, `com.fazecast.*`, `org.springframework.*`.
      **Готово, когда:** те же байты запроса/ответа, что у текущего реестра, на N командах;
      `plugins.enabled=false` возвращает старое поведение.

- [ ] **7. После пилота: вынести `plugin-api` в отдельный модуль**
      Только когда контракт перестал меняться. До этого API живёт пакетом в основном jar.
      Это осознанная отсрочка, а не забывчивость.

**Не сейчас**, чтобы не расползлось: BLE-стек и Windows (Фаза 2.3), удаление
`ProtocolsList` (после двух пилотов), `AnswerSaverSync` / `ComDataCollector` (после шва),
массовый перенос `gui.devices.*`.

---

## Фаза 0 — сегодня ✅

- [x] Инвентаризация TODO/FIXME по коду (таблица ниже)
- [x] Аудит автотестов: что покрыто, что нет
- [x] Составить этот план
- [x] Картография будущей чистки: mgstest (85 файлов), LoRa (8), BLE-дубли (4 места)
- [x] Восстановить `spi-arch.md` — **решено 2026-11-30: НЕ восстанавливать**. Файл никогда
      не существовал (нет ни в git, ни на диске после обширного поиска, включая бэкапы).
      Дизайн plugin API обсуждается 2026-12-01 вместе с чисткой архитектуры — тогда и
      запишем `spi-arch.md` с нуля. На память: host (слон) + SPI jar + внешние `plugins/*.jar`,
      в т.ч. closed-source myDevice с N× HID R/W за один exchange; не расширять
      `ProtocolsList` enum / `SomeDevice`; multi-step HID poll/send — не в core, а в plugin
      session; модуль `plugin-api` (registry / parser / session + окна), загрузчик
      ServiceLoader / свой classloader, два пилота (протокол → окно); сюда же — выбор
      Windows-BLE-стека (Фаза 2.3). Образец границы плагина — контракт `ComPort`/`HidPort`
      (scan/list/read/write)
- [x] Мелкая гигиена в выживающем коде (по 5 минут):
  - [x] `FnirsiDps150CommandRegistryTest` — выяснилось: файл был **пустым (0 байт)** — удалён (2026-11-29)
  - [x] ~~Устаревшие TODO и мёртвый код в mgstest~~ — пакет удалён (Фаза 2.1, 2026-11-30)
- [x] Лицензия: ✅ 2026-12-01 — CC NC продублирована текстом в `LICENSE` в корне
      репозитория (CC BY-NC 4.0, канонический текст по ссылке). Смена лицензии —
      вопрос будущего (после первых внешних PR потребует согласия контрибьюторов;
      как правообладатель, от собственной NC-лицензии не ограничен)

---

## Фаза 1 — автотесты (~2 недели, 1–2 ч/день)

Цель: страховочная сетка перед рефакторингом. Проверка прогресса — Run with Coverage
(сначала я, затем плагин/JaCoCo).

### 1.1 Инфраструктура

- [x] Подключить `jacoco-maven-plugin` (0.8.13), отчёт `mvn test jacoco:report` →
      `target/site/jacoco/index.html` ✅ 2026-11-29. Важно: в surefire `argLine` теперь
      начинается с `@{argLine}` — не удалять при правках кодировок, иначе агент отвалится
- [x] Зафиксировать базовый % покрытия (точка отсчёта) ✅ 2026-11-29:
      **инструкции 12,7%, ветки 10,3%, строки 11,8%** (44 988 исполняемых строк, 332 теста).
      Самые покрытые — парсеры протоколов; `services` — 13%, `utilites.properties` — 0,7%,
      `gui` — 0,1%, весь `mgstest` — 0%. После удаления mgstest (~3 700 строк) процент
      вырастет сам, обманываться этим не стоит.
      Контрольный прогон ✅ 2026-11-30 (`mvn -B test jacoco:report`, BUILD SUCCESS):
      **инструкции 13,5%, ветки 11,8%, строки 12,8%**, 403 теста (3 skipped — Disabled
      resilience-сценарии из п.5). `services` 59,4% строк (60,8% инструкций),
      `services.connectionPool` 28,1% строк (30,0% инструкций), `services.transport.serial`
      45,1% / `hid` 10,3%, `utilites` 43,6%, `utilites.properties` (MyProperties) по-прежнему ~0,7%,
      `web/controller` — 0%.
      Прогон 2 ✅ 2026-11-30 (после тестов сервисов из п.2): **инструкции 14,1%, ветки 12,6%,
      строки 13,6%**, 445 тестов. `services` 59,4% → **75,0% строк (76,0% инструкций)** —
      критерий Фазы 1 «≥70% по сервисам» для пакета `services` достигнут
      (`connectionPool` 28% и `transport.*` — вне пакета, см. п.4–5).
      Прогон 3 ✅ 2026-11-30 (после тестов MyProperties из п.3): **инструкции 14,6%,
      ветки 13,2%, строки 14,1%**, 459 тестов. `utilites.properties` 0,7% → **28,4% строк
      (32,7% инструкций)**.
      Прогон 4 ✅ 2026-11-30 (удалён mgstest, Фаза 2.1; + тесты Igm10Ascii из п.6):
      **инструкции 16,3%, ветки 14,6%, строки 15,9%** (41 114 исполняемых строк), 471 тест.
      `device.protIgm10.ascii` — **66,3% строк**.
      Прогон 5 ✅ 2026-11-30 (меню: дубликаты из Утилит и витрина из Панелей убраны;
      + Dvk4rd 9 тестов, FnirsiDps150 20 тестов): **инструкции 16,9%, ветки 15,7%,
      строки 16,6%**. `protDvk4rd` — **61,7% строк**, `protFnirsiDps150` — **50,9%**.
      Прогон 6 ✅ 2026-11-30 (EctTc290 12 + Dynament 19 + Cubic 16; BeLead 19; + батч автора:
      AnyPoolService 21, WebSocketDataCollector 28; FIXED рассинхрон spring-websocket, баг №9):
      **инструкции 18,9%, ветки 18,4%, строки 18,8%**. `protBelead` — **61,7% строк**,
      `services.connectionPool` — **67,3% строк**. Полный прогон зелёный
      Прогон 7 ✅ 2026-11-30 (дополнительные тесты трёх ключевых сервисов):
      `AnyPoolServiceTest` — 21 тест, `WebSocketDataCollectorTest` — 33 теста,
      `ComDataCollectorAdditionalTest` — 27 тестов (raw-команда через `NonAscii`,
      `generateAnswerAndSend`/`Answerable`, `currentComRule.processResponse` → `updateState`,
      смена команды на лету, guard'ы `saveAndLogSome`, `closePort`/`reopenPort`,
      `notifyLogFileStarted`, переполнение буфера приёма). Покрытие классов:
      `AnyPoolService` — **91,5% строк**, `WebSocketDataCollector` — **72,2%**,
      `ComDataCollector` — **75,2%** (inner classes 78–100%). Срез по проекту:
      **8053/41051 = 19,6% строк**. Полный прогон: 690 тестов, 4 падения — все в чужих
      parser-тестах (Binder 2, EctTc290 1, Testa 1), три сервиса зелёные.
      Прогон 8 ✅ 2026-11-30 (пакет `org.example.services.rule`): `RuleFactoryTest` (18),
      `ParamMetadataTest` (7), `RuleTypeTest` (2), `ComRuleImplementationsTest` (8),
      `RuleStorageTest` (11) — 46 тестов, зелёные. Покрытие: `RuleFactory` 16/17 = 94,1%
      (единственная непокрытая строка — неявный конструктор класса), `ParamMetadata`,
      `RuleType` и все три реализации `ComRule` — 100%, `RuleStorage` 70/113 = 61,9%
      (дисковые `saveRulesToDisk`/`loadRulesFromDisk` намеренно не тестируются:
      в `rules/` лежат пользовательские `.rule`-файлы). Пакет целиком — **220/264 = 83,3% строк**.
      Срез по проекту: **8252/41051 = 20,1% строк**. Полный прогон: 736 тестов,
      3 падения — все в чужих parser-тестах (Binder 2, EctTc290 1).
      Зафиксировано тестами (не чиним): `StringBuilder.append(byte)` в Owon-правилах
      дописывает «13» и «10» вместо CR/LF; неаннотированный параметр конструктора
      молча игнорируется `ParamMetadata.fromClass`, после чего `RuleFactory.createRule`
      падает с `IllegalArgumentException`; фабрика берёт `getDeclaredConstructors()[0]`.
      Прогон 9 ✅ 2026-11-30 (гигиена: тесты из default package): `git mv` в пакеты,
      зеркалящие `main` — `org.example.utilites` (`MyUtilitiesTest`, `VersionChecker` →
      `ProgramUpdaterTest`), `org.example.services.loggers` (`PoolLoggerTest`,
      `DeviceLoggerTest`), `org.example.services.connectionPool` (`ComDataCollectorTest`),
      `org.example.device.protErstevakMtp4d` (`ConvertTest`); добавлены `package`.
      `VersionChecker` не запускался Surefire (имя не подходило под `*Test`) —
      после переименования его тест зелёный. Чистый прогон (`mvn clean test jacoco:report`):
      **737 тестов, 3 падения** — всё в чужих parser-тестах (Binder 2, EctTc290 1).
      Покрытие **8293/41051 = 20,2% строк** (+41 за счёт ProgramUpdaterTest).
      Прогон 10 ✅ 2026-11-30 (п.4, транспорт — минимально): `HidTransportMinimalTest` (6)
       и `SerialTransportMinimalTest` (3) — 9 зелёных тестов, без нативного HID I/O
       и без открытия COM-портов. serial 68,9% строк (113/164), hid 42,9% (100/233).
       Чистый прогон: **746 тестов, 3 падения** — всё в чужих parser-тестах
       (Binder 2, EctTc290 1). Покрытие **8399/41051 = 20,5% строк**.
       Прогон 11 ✅ 2026-11-30 (п.5, characterization гонки `deviceAnswer`):
       в `ComDataCollectorAdditionalTest` добавлен 28-й зелёный тест — детерминированная
       интерливинг-подмена поля из `device.parseData()` (вызов `sendOnce` посреди
       `saveReceivedByEvent`) фиксирует, что ранние поля остаются в старом объекте,
       а в `AnswerStorage` уходит новый, неполный. Баг **не исправлен**, падающие
       пути не включались. Класс `ComDataCollector` — 315/412 = **76,5% строк**,
       пакет `connectionPool` — 718/911 = 78,8%. Чистый прогон: **747 тестов,
       3 падения** — всё в чужих parser-тестах (Binder 2, EctTc290 1).
       Покрытие **8404/41051 = 20,5% строк**.
       Прогон 12 ✅ 2026-11-30 (п.6, Qdl80a + Edwards): два новых characterization-класса
       (не трогали тесты второго агента): `Qdl80aCommandRegistryCharacterizationTest` (14)
       и `EdwardsD397RegistryAdditionalTest` (12) — 26 зелёных. Зафиксированы кадры/CRC
       Modbus RTU, парсеры исключений и валидаторы аргументов QDL80A; для Edwards —
       парсеры статуса/инфо/940/настроек и их странности (без правки production-кода).
       Покрытие `protQdl80a` 26,1% → **50,9%** (224/440), `protEdwardsD397`
       26,3% → **37,5%** (197/525). Чистый прогон: **773 теста, 3 падения** — всё
       в чужих parser-тестах (Binder 2, EctTc290 1). Покрытие **8572/41051 = 20,9% строк**.

        Прогон 13 ✅ 2026-11-30 (п.6 закрыт): три новых characterization-класса —
        `OwonSpe3051RegistryCharacterizationTest` (11), `ErstevakMtp4dRegistryCharacterizationTest` (10),
        `TT5166RegistryAdditionalTest` (10) — 31 зелёный. Зафиксированы SCPI-команды OWON
        (в т.ч. несоответствие валидатора и билдера), коды MTP4D, кадры и уставки TT5166.
        Покрытие `protOwonSpe3051` 37,3% → **69,4%** (145/209), `protErstevakMtp4d`
        57,2% → **81,7%** (147/180), `protTt5166` 70,1% → **74,6%** (384/515).
        Чистый прогон: **804 теста, 3 падения** — всё в чужих parser-тестах (Binder 2, EctTc290 1).
        Покрытие **8707/41051 = 21,2% строк**.

        Прогон 14 ✅ 2026-11-30 (п.7): `WebControllersCharacterizationTest` (13 зелёных)
        на Mockito без подъёма Spring-контекста: Health/Map/Terminal/StateMeasure,
        view и атрибуты моделей, permission-проверка `ROLE_ADMIN`, ответы `/state/pool`
        и `/state/graph`. Покрытие `org/example/web/controller` 0/76 → **75/76 = 98,7%**.
        Чистый прогон: **817 тестов, 3 падения** — всё в чужих parser-тестах
        (Binder 2, EctTc290 1). Покрытие **8786/41051 = 21,4% строк**.

        Прогон 15 ✅ 2026-11-30 («Путь к ≥40%»: без сети, без записи пользовательских файлов):
        42 новых зелёных теста: `UpdateModelCharacterizationTest` (9 — модели релизов,
        `ReleaseParser`, `SourceChangelog`, helpers `GitFlicReleaseClient` без сети),
        `MyPropertiesSettingsLoaderAdditionalTest` (11 — все геттеры/сеттеры, arrays,
        `minSize < 0`, null-аргументы; `MyPropertiesFileHandler` — мок, реальные
        `configAccess.properties` не трогаются), `ProgramUpdaterAdditionalTest` (8 — версии,
        источники без Spring, `toListUrl`/`addSource`/Content-Disposition через reflection),
        `CalculatorCharacterizationTest` (4 — валидация и расчёт сдвига кривой),
        `SerializationCharacterizationTest` (10 — заголовки .curve/.340 и чтение данных
        из изолированного `@TempDir`). Покрытие: `utilites/update` 22,9% → **40,2%** (146/363),
        `utilites/properties` 28,4% → **46,7%** (321/687), `utilites` 50,7% → **59,3%** (362/610),
        `gui/curve/math` 0% → **100%** (51/51), `gui/curve/file` 0% → **77,0%** (124/161).
        Зафиксирована странность: `getIntegerArray` пишет созданный default-массив дважды
        (`createDefaultArray` → `saveIntegerArray`, затем сразу `saveIntegerArray`).
        Чистый прогон: **859 тестов, 3 падения** — всё в чужих parser-тестах
        (Binder 2, EctTc290 1). Покрытие **9261/41051 = 22,6% строк**.

        Прогон 16 ✅ 2026-11-30 (чистка п.2.2, согласованная автором): удалены
        `device/lora/**` (5 файлов), `device/protArdBadVlt/**` (2), `device/protArdTerm/**` (2)
        и их GUI/конфигурационные зацепки; **не трогали** `device/LORADIF.java` и
        `device/protGpsTest/**` — автор планирует восстановить эти протоколы после
        рефакторинга. `ArdFCommandParsersTest` минимально подрезан только для компиляции
        (убраны 2 registry, их поля/инициализация, smoke-тест badVlt и 2 строки в `crcErrors`);
        это не «фикс чужого падения». **Риск:** удаление трёх констант `ProtocolsList`
        (`ARD_BAD_VOLTMETER`, `ARD_TERM`, `IGM10LORA_MESH`) сдвигает ordinal остальных —
        если где-то сохраняются ordinal-индексы в настройках, нужна миграция (не делали).
        Чистый прогон: **858 тестов, 3 падения** — всё в чужих parser-тестах
        (Binder 2, EctTc290 1). Покрытие **9122/40482 = 22,53% строк**;
        знаменатель уменьшился на 569 строк за счёт удалённого кода.
        Checkstyle (`-DskipTests checkstyle:check`) зелёный.

        Прогон 17 ✅ 2026-11-30 (остатки `device/**` вне реестров): 20 новых зелёных
        тестов: `Igm12GasCharacterizationTest` (6 — 89 кодов, `byCode`/`getNameByCode`,
        `getByType`, границы и странные формулы), `EdwardsEnumsCharacterizationTest` (6 —
        коды/имена/группы `EdwardsAlert` и `EdwardsState`, дубли имён алертов и
        неоднозначность кода состояния), `WegaWanCharacterizationTest` (8 — три
        SCPI-команды, границы длины ответа, парсеры чисел/ON/OFF, stub-хелперы и
        поведение `VEGA_WAN` без порта). Профили пакетов: `device.gas` 0% → **97,7%**
        (128/131), `device.protEdwardsD397` 37,5% → **64,6%** (339/525),
        `device.protVega` 17,3% → **83,3%** (130/156). Чистый прогон: **878 тестов,
        3 падения** — всё в чужих parser-тестах (Binder 2, EctTc290 1), 3 skipped.
        Покрытие **9495/40482 = 23,45% строк**; ветки 24,67%, инструкции 23,68%.
        Checkstyle зелёный.

        Прогон 18 ✅ 2026-11-30 (communication-сервисы протоколов без железа): 17 новых
        зелёных тестов — `Qdl80aCommunicationServiceCharacterizationTest` (6),
        `SimpleHexCommunicationServiceCharacterizationTest` (5),
        `EdwardsCommunicationServiceCharacterizationTest` (6). Порт подставляется моком
        в приватное поле, приватные `processBuffer`/`deliverBuffer` и helpers вызываются
        отражением; `openPort()`/`startReader()` намеренно не тестируются (статический
        `SerialPort.getCommPort` и поток чтения). Зафиксированы границы длины Modbus-кадра
        QDL80A, дозапись CR в Edwards, доставка/очистка буфера и работа слушателей.
        Профили классов: `Qdl80aCommunicationService` 0% → **60,5%** (72/119),
        `SimpleHexCommunicationService` 0% → **47,5%** (38/80),
        `EdwardsCommunicationService` 0% → **44,2%** (34/77). Чистый прогон:
        **895 тестов, 3 падения** — всё в чужих parser-тестах (Binder 2, EctTc290 1),
        3 skipped. Покрытие **9639/40482 = 23,81% строк**; ветки 25,12%,
        инструкции 23,98%. Checkstyle зелёный.

        Прогон 19 ✅ 2026-11-30 (остатки `utilites`/`services` и дешёвый device без GUI):
        6 новых characterization-классов / 52 зелёных теста:
        `LittleEndianUtilsCharacterizationTest` (4), `LauncherUpdaterCharacterizationTest` (6),
        `UpdateCheckServiceCharacterizationTest` (10), `LauncherUpdateCheckServiceCharacterizationTest` (8),
        `MyPropertiesAdditionalTest` (10), `MguUsbAdc10CharacterizationTest` (14). Сеть не
        используется: `ProgramUpdater`/`LauncherUpdater` подменяются моками, файловый
        `MyPropertiesFileHandler` — мок, COM-порт — мок; приватные методы вызываются
        отражением. Профили классов: `LittleEndianUtils` 0% → **98,1%** (53/54),
        `LauncherUpdater` 0% → **31,2%** (35/112; inner-модели 100%),
        `UpdateCheckService` 0% → **83,1%** (49/59),
        `LauncherUpdateCheckService` 0% → **80,0%** (40/50),
        `MyProperties` 32,2% → **82,4%** (371/450),
        `MskMguUsbAdc10` 25,2% → **87,8%** (115/131),
        `MguUsbAdc10CommandRegistry` **92,2%** (94/102).
        Чистый прогон: **947 тестов, 3 падения** — всё в чужих parser-тестах
        (Binder 2, EctTc290 1), 3 skipped. Покрытие **10 236/40 482 = 25,29% строк**;
        ветки 26,59%, инструкции 25,22%. Checkstyle зелёный.

        Прогон 20 ✅ 2026-11-30 (transport/hid и «дешёвые» бинарные реестры/устройства):
        5 новых characterization-классов / 50 зелёных тестов:
        `HidCommunicatorImplCharacterizationTest` (8), `HidDeviceScannerTest` (+2),
        `ArdMipexEmuCommandRegistryCharacterizationTest` (11),
        `SPbSTuMcpsCommandRegistryCharacterizationTest` (8),
        `IgmModbusFamilyCharacterizationTest` (21 — общая сетка на IGM10/11/12; порт мок,
        COM и сеть не используются). Профили классов: `HidCommunicatorImpl` 0 → **100%**
        (50/50), `HidDeviceScanner` → **47,2%** (34/72),
        `ArdMipexEmuCommandRegistry` → **98,1%** (206/210),
        `SPbSTuMcpsCommandRegistry` → **85,8%** (109/127),
        `Igm10/11/12Modbus` → **93,5–93,6%** (129–131 строка), их реестры → **88,0–88,9%**.
        Чистый прогон: **997 тестов, 3 падения** — всё в чужих parser-тестах
        (Binder 2, EctTc290 1), 3 skipped. Покрытие **11 017/40 482 = 27,21% строк**;
        ветки 29,49%, инструкции 27,09%. Checkstyle зелёный.

        Прогон 21 ✅ 2026-11-30 (оболочки бинарных устройств): 1 новый
        `BinaryDeviceShellCharacterizationTest` / 21 зелёный тест — общая сетка на
        `FNIRSI_DPS150`, `TT5166`, `BeLead`, `Dynament`, `Cubic`: конструкторы и параметры
        порта, диспетчеризация команд (реестр знает больше, чем оболочка реально шлёт),
        разбор валидного ответа и fallback-ветки. COM-порт мок, `searchBaudrate()` и
        сеть не вызываются. Профили классов: `FNIRSI_DPS150` 17,9% → **85,1%** (166/195),
        `TT5166` 22,2% → **84,2%** (133/158), `BeLead` 23,2% → **83,4%** (126/151),
        `Dynament` 24,0% → **80,0%** (120/150), `Cubic` 25,0% → **94,1%** (128/136).
        Чистый прогон: **1018 тестов, 3 падения** — всё в чужих parser-тестах
        (Binder 2, EctTc290 1), 3 skipped. Покрытие **11 518/40 482 = 28,45% строк**;
        ветки 31,26%, инструкции 28,18%. Checkstyle зелёный.

        Прогон 22 ✅ 2026-11-30 (ядро GUI-эмуляторов без сокетов и COM): 1 новый
        `GuiEmulatorCoreCharacterizationTest` / 14 зелёных тестов — QDL80A
        `ModbusResponder` (регистры, CRC, grant/запрет записи, float, сброс) и Binder
        (`BinderEmulator` термодинамика, `BinderServerService` разбор RTU/MBAP-кадров
        через приватные методы отражением, политика неизвестных функций, слушатели,
        `drainPending`). Трассировка отключена, файлы и настоящие потоки не используются.
        Профили классов: `ModbusResponder` 0% → **96,8%** (214/221),
        `BinderEmulator` 0% → **93,8%** (61/65), `BinderServerService` 0% → **63,6%**
        (161/253). Чистый прогон: **1032 теста, 3 падения** — всё в чужих parser-тестах
        (Binder 2, EctTc290 1), 3 skipped. Покрытие **11 957/40 482 = 29,54% строк**;
        ветки 32,57%, инструкции 29,26%. Checkstyle зелёный.

        Прогон 23 ✅ 2026-11-30 (очередь важных узлов, первая пачка): 4 новых
        characterization-класса / 20 зелёных тестов:
        `LoggerEdgeCasesCharacterizationTest` (6) — краевые пути `DeviceLogger`
        и `PoolLogger` без записи вне `@TempDir`; `SerialTransportWrappersCharacterizationTest`
        (6) — helpers `DataBitsList`/`ParityList`/`StopBitsList` и `ComPort` на моках;
        `TT5166EmulatorCharacterizationTest` (4) — приложенная автором модель термокамеры;
        `Bkm4EmulationServiceCharacterizationTest` (4) — приватные `flushBuffer`/`sendResponse`
        на подменённом `SerialPort`, поток читателя не стартует. Профили классов:
        `TT5166Emulator` 50% → **100%** (72/72), `PoolLogger` 89,8% → **98,9%** (87/88),
        `DeviceLogger` 89,8% → **96,3%** (78/81), `ComPort` 50% → **96,2%** (25/26),
        `DataBitsList` 57,7% → **96,2%** (25/26), `ParityList` 54,8% → **96,8%** (30/31),
        `StopBitsList` 54,2% → **95,8%** (23/24), `Bkm4EmulationService` 0% → **56,6%**
        (69/122). Чистый прогон: **1052 теста, 3 падения** — всё в чужих parser-тестах
        (Binder 2, EctTc290 1), 3 skipped. Покрытие **12 122/40 485 = 29,94% строк**;
        ветки 33,06%, инструкции 29,56%. Checkstyle зелёный.

        Прогон 24 ✅ 2026-11-30 (пачка 24, по директиве автора продолжаем по пунктам):        4 новых characterization-класса / 19 зелёных тестов:
        `FnirsiDps150EmulatorCharacterizationTest` (6) — кадры F1/F0, CRC, все типы GET,
        SET и SPECIAL, клампы и `advance()`; `TestaEmulatorCharacterizationTest` (5) —
        термодинамика running/stopped, NaN-влажность, клоны массивов, бит подсветки;
        `TT5166ModbusUtilCharacterizationTest` (2) — CRC-16, длины кадров, bytesToHex;
        `CubicCommandRegistryEdgeCasesCharacterizationTest` (6) — приложенный автором
        реестр: no-arg сборщики, короткие ответы, ветки `extractNumericVersion`,
        gas property/ACK/NAK. Ни портов, ни сокетов, ни файлов. Профили классов:
        `FnirsiDps150Emulator` 0% → **100%** (112/112), `TestaEmulator` 0% → **100%**
        (65/65), `TT5166ModbusUtil` 65,7% → **100%** (35/35), `CubicCommandRegistry`
        87,3% → **97,1%** (238/245). Чистый прогон: **1071 тест, 3 падения** — всё в
        чужих parser-тестах (Binder 2, EctTc290 1), 3 skipped. Покрытие
        **12 335/40 485 = 30,47% строк**; ветки 33,95%, инструкции 30,03%.
        Checkstyle зелёный.

        Прогон 25 ✅ 2026-11-30 (пачка 25, serial-обвязки на моках): 4 новых
        characterization-класса / 28 зелёных тестов:
        `BotoSerialEmulationCharacterizationTest` (9) — `BotoEmulator` и Modbus-ответчик
        BOTO (все read/write register, exception-коды 0x01/0x03, ручные регистры, mapping);
        `ModbusSerialServiceCharacterizationTest` (7) — QDL80A `processBuffer`/дубликаты,
        длины кадров, `readAvailableImmediately`, слушатель, `closePort`;
        `EdwardsEmulationCharacterizationTest` (5) — ASCII-ответчик и serial-сервис Edwards;
        `BotoModbusSerialServiceCharacterizationTest` (7) — `processBuffer`, дубликаты,
        слушатели лога и поток `startReader` (150 мс на моке, без COM).
        Настоящие COM-порты не открываются, `SerialPort`/`AsyncLogger` мокнуты, файлы
        не пишутся. Профили классов: `BotoEmulator` 54,5% → **99,2%** (122/123),
        `BotoModbusResponder` 51,9% → **96,6%** (229/237),
        `BotoModbusSerialService` 0% → **77,8%** (63/81), `EdwardsResponder` 0% →
        **100%** (52/52), `EdwardsSerialService` 0% → **74,6%** (44/59),
        `ModbusSerialService` 0% → **73,4%** (116/158). Чистый прогон: **1099 тестов,
        3 падения** — всё в чужих parser-тестах (Binder 2, EctTc290 1), 3 skipped.
        Покрытие **12 799/40 485 = 31,61% строк**; ветки 35,96%, инструкции 31,31%.
        Checkstyle зелёный.

        Прогон 26 ✅ 2026-11-30 (пачка 26, хвост очереди эмуляторов): 1 новый
        characterization-класс / 7 зелёных тестов:
        `TT5166ModbusSerialServiceCharacterizationTest` (7) — `processBuffer`, дубликаты,
        чужой slave, слушатели лога и поток `startReader` на моке `SerialPort`, без COM.
        Профиль `TT5166ModbusSerialService` 0% → **77,8%** (63/81). Чистый прогон:
        **1106 тестов, 3 падения** — всё в чужих parser-тестах (Binder 2, EctTc290 1),
        3 skipped. Покрытие **12 862/40 485 = 31,77% строк**; ветки 36,22%,
        инструкции 31,44%. Checkstyle зелёный.

        Прогон 27 ✅ 2026-11-30 (финальный заход по приложенному `Main.java`): 1 новый
        characterization-класс / 2 зелёных теста:
        `MainBeanRegistryCharacterizationTest` — приватные helper'ы
        `removeBeanDefinitionsOfType`/`removeBeanByNames` на `DefaultListableBeanFactory`:
        удаление definition по типу и по имени, раннего синглтона, игнор null/blank/чужих
        имён. Настоящий `SpringApplicationBuilder`, GUI и `config/configAccess.properties`
        не задействуются. Профиль `Main` 0% → **16,5%** (18/109); остальное — `main()`,
        `restart()` и `readStartupProfile()`, которые без контекста/Swing не проверяем.
        Чистый прогон: **1108 тестов, 3 падения** — всё в чужих parser-тестах (Binder 2,
        EctTc290 1), 3 skipped. Покрытие **12 880/40 485 = 31,81% строк**; ветки 36,32%,
        инструкции 31,48%. Checkstyle зелёный. **Characterization-тесты на этом завершаем.**

        Прогон 28 ✅ 2026-11-30 (первый шаг Фазы 3 по просьбе автора — менеджер настроек):
        1 новый класс / 6 зелёных тестов `HexSettingCodecCharacterizationTest`. Добавлены
        `HexSettingCodec`, `SettingDecodeMode`, `SettingValue` — формат «каноничный HEX +
        {@code _preview} + {@code _decode_mode}», массив как {@code key.count} и
        {@code key.N}, старые индексы удаляются, legacy-строки читаются с warning.
        HEX — единственный источник значения; превью экранируется и никогда не используется
        для восстановления байтов. `Properties.store/load` проверен в памяти, файлы не пишутся.
        Профили: `HexSettingCodec` 91,1% (112/123), `SettingDecodeMode` 91,7% (11/12),
        `SettingValue` 100% (5/5). Чистый прогон: **1121 тест, 3 падения** — всё в чужих
        parser-тестах (Binder 2, EctTc290 1), 3 skipped. Покрытие
        **13 141/40 783 = 32,22% строк**; ветки 36,91%, инструкции 31,88%. Checkstyle зелёный.

        Прогон 29 ✅ 2026-11-30 (пункт 1 горячей очереди — v2-файл настроек):
        `MyPropertiesFileHandler` теперь dual-read: legacy-файл только семя и не
        перезаписывается, рабочее хранилище — `configAccess.v2.properties` с
        `configVersion=2`. Значения пишутся как `key = HEX` + `_preview` + `_decode_mode`,
        массивы — `key.count` + `key.N`; `setLastLeftPanel` и загрузчик передают точные
        списки, поэтому запятая внутри `command`/`prefix` больше не режет вкладки.
        Битый/чужой v2 уходит в `.corrupt-*` и поднимается legacy. Повреждённый HEX
        не роняет старт. 4 новых теста `SettingsV2FileCharacterizationTest` (@TempDir,
        реальные файлы только там). Профили: `MyPropertiesFileHandler` 73,4% (130/177),
        `MyPropertiesSettingsLoader` 93,8% (197/210), `MyProperties` 82,3% (394/479).
        Чистый прогон: **1125 тестов, 3 чужих падения** (Binder 2, EctTc290 1),
        3 skipped. Покрытие **13 294/40 939 = 32,47% строк**; ветки 37,15%,
        инструкции 32,09%. Checkstyle зелёный.

        Прогон 33 ✅ 2026-11-30 (DI-шов 1 по просьбе автора — composition root + restart):
        `bootstrap/ApplicationGraph` собирает стартовые сервисы в одной точке и связывает
        legacy-статики; `bootstrap/RestartCoordinator` держит сохранение пяти бинов, BFPP,
        удаление определений и восстановление статиков **до** refresh, а не после `run()`.
        `MyPropertiesSpringCreatingConfiguration` получает `MainLeftPanelStateCollection`
        параметром, без `ApplicationContext.getBean`. `Main` больше не разбрасывает
        `getBean` ни на старте, ни в `restart()`. Добавлены `ApplicationGraphTest` и
        `RestartCoordinatorTest`; helper-тест переведён на `RestartCoordinator`.
        Профили: `ApplicationGraph` 100% (18/18), `RestartCoordinator` 54,8% (17/31),
        `Main` 0% (не запускаем GUI в тестах). Чистый прогон: **1127 тестов**,
        3 чужих падения (Binder 2, EctTc290 1), 3 skipped. Покрытие
        **13 350/40 984 = 32,57% строк**; ветки 37,14%, инструкции 32,18%.
        Checkstyle зелёный. Ручная проверка перезапуска профиля — за автором.

        Прогон 34 ✅ 2026-12-01 (вне очереди по просьбе автора — HID-утилита):
        `HidDevWindow` переработан: типы MGS/MKRS/HID, зебра, сортировка, ширины колонок,
        tooltip с путём, счётчик найденных, кнопки «Применить/Сбросить/Обновить», без
        фонового `RenderThread`. Двойной клик открывает устройство и
        `HidDeviceMonitorWindow` с HEX-командой, Report ID, ответом и добором
        многостраничного ответа; правый клик даёт информацию, копирование пути и VID:PID.
        Пакет ограничен 63 байтами payload + Report ID (как в long-gas), иначе hid4java
        отправил бы 65. Добавлен `HexSequence` и 4 теста. Чистый прогон:
        **1131 тест**, 3 чужих падения (Binder 2, EctTc290 1), 3 skipped. Покрытие
        **13 378/41 365 = 32,34% строк**; ветки 36,92%, инструкции 31,98%.
        Checkstyle зелёный. GUI-классы не покрываются тестами, поэтому процент просел.

        Прогон 35 ✅ 2026-12-01 (OWON SPE3051 — приоритет 3 автора; осмотр BLE-интеграции):
        `OwonSpe3051CommandRegistryTest` / 14 зелёных тестов — SCPI-парсеры
        (числа с точкой/запятой, пустой/мусорный ответ), parseBool (1/0/ON/OFF/число),
        *IDN? (поля в units), *RST, OUTPut (дескриптор строже сборщика: Boolean/Number
        отклоняются), числовые сеттеры VOLT/CURR/VOLT:LIM/CURR:LIM (границы 0..24 / 0..5,
        строки с запятой отвергаются дескриптором). Профиль пакета `protOwonSpe3051`
        0% → **69,9% инструкций**. Осмотр BLE (коммиты автора 8410b0b/23a96d8/7792013):
        транспорт консолидирован в `services.transport.ble` (BleLink/BleDeviceEntry/
        BleTransportService), пул — BlePoolService/BleDataCollector, стек — собственный
        elephant-ble (WinRT/JNA, DLL в jar, local-mvn); есть ручной BleStackSmokeTest
        (`-Dble.smoke=true`). Развилка Фазы 2.3 «Windows-стек» решена автором —
        в spi-arch это констатация, а не выбор. Транспорт BLE для plugin-контракта —
        третий ряд рядом с ComPort/HidPort. Юнит-тесты на transport/ble (моки ядра) —
        свободная ниша. Чистый прогон: **1146 тестов, 0 падений**, 4 skipped.
        Покрытие **13 380/42 789 = 31,3% строк**; ветки 35,2%, инструкции 31,0%.
        («3 чужих падения Binder 2 / EctTc290 1» из прежних журналов в текущем
        состоянии не воспроизводятся — характеризационные тесты зелёные.)
        Checkstyle зелёный.

### Путь к ≥40% (решение 2026-11-30, уточнено после прогона 34)

Сейчас (прогон 34): 13 378 / 41 365 строк = 32,34%. Для 40% нужно покрыть **+3 168 строк**.
Таблица ниже — в основном срез прогона 16 (строки `utilites`, `services` обновлены
после прогона 19, `device/**` — после прогона 25, `gui/**` — после прогона 26);
качественные выводы сохраняются.
Непокрытое — в основном Swing-окна (не цель), но внутри много тестируемой без GUI
протокольной логики (прецеденты: `TT5166ModbusResponderTest`, `Boto800TcpServerServiceTest`).

| Источник | Непокрытые строки (срез прогона 16) | Оправданный вклад |
|----------|-------------------------------------|-------------------|
| `device/**` после прогона 28: 2 321 непокрытых / 6 623 покрытых = 74,0%; без `protGpsTest` (232 — не трогаем по директиве) — 2 089 непокрытых | ~2 100 | +300–500 |
| `utilites` после прогона 34: 524 непокрытых / 1 487 покрытых = 73,9%; ProgramUpdater, остатки SettingsLoader/FileHandler | ~520 | +200–300 |
| `services` после прогона 23: 476 непокрытых / 2 149 покрытых = 81,9% (2 resilience-сценария намеренно Disabled) | ~450 | +100–200 |
| `web/**`: конфиги/сервисы (контроллеры уже 75/76 = 98,7%) | 122 | +50–100 |
| `gui/**` без окон после прогона 34: 2 870 покрытых / 23 927 непокрытых = 10,7%; responders, emulation-сервисы, BinderServerService, DevicesSearch, CurveDeviceCommander и т.п. | ~4 600 | +1 350–2 750 |
| `gui/**` окна/панели/меню/диалоги (эвристика по именам классов) | ~19 100 | 0–500 — не цель, Фаза 3/4 |
| `gui/curve`: math 100%, file 77% уже закрыты, остался в основном `CurveHandlerWindow` | 1 360 | +200–400 |
| `main`/прочее | 619 | 0–100 |
| Итого покрытием | | **+3 000–4 700 → ~36–40% от текущего уровня** |
| ~~Удаление mgstest~~ | ~~−3 762 из знаменателя~~ | ✅ сделано 2026-11-30 |

**Оценка оправданности (2026-12-01, после прогона 34):**
- Комфортный потолок без насилия над GUI: **~30–33%** — закрыть остатки `device/**`,
  `utilites`, `services`, `web` и самые дешёвые GUI-эмуляторы. Здесь каждый тест ещё
  даёт реальную страховку перед рефакторингом.
- Амбициозный, но оправданный потолок: **~35–39%** — дополнительно покрыть сетевые
  responder/эмуляторные сервисы в `gui/devices/**` (по образцу уже зелёных
  `TT5166ModbusResponderTest`, `Boto800TcpServerServiceTest`). Дороже: потоки, сокеты,
  таймауты, моки портов.
- **40% — арифметически достижимо (+3 168 строк), но как самоцель не оправдано**:
  потребует почти всей GUI-логики, а Swing-окна (~19 100 непокрытых строк, ~66% всего
  непокрытого) по плану всё равно выносятся/плагинятся в Фазах 3–4. Гнаться за цифрой
  в ущерб качеству тестов не стоит.
- Метрика (прогон 34): Lines 32,34%; Branches 36,92%; Instructions 31,98%. При 35–39% строк ветки
  останутся заметно ниже (~30–35%), так что ориентир — строки, но качество важнее процента.

**Баги, найденные тестами (копим в бэклог; исправленные помечены ✅):**
1. `MainLeftPanelState.setVisibleName` — имя прибора молча режется до 5 символов —
   ✅ ИСПРАВЛЕНО 2026-12-01: лимит данных 5 → 50 (`DEVICE_NAME_LIMIT`), для ВЫВОДА во вкладки
   добавлен `DeviceNameShortener` (первые 3 + … + последние 2), лимит вывода — v2-настройка
   `tabNameLimit` (по умолчанию 8, зажим 6..64). Вторая голова (MainWindow.updateDevName
   не пускал длинные имена в заголовок вкладки) закрыта тем же сервисом
   (DeviceNameShortenerTest, MyPropertiesTabNameLimitTest)
2. `FnirsiDps150CommandRegistry.parseDumpResponse` — `length` 139 = `(byte)-113`, `copyOfRange(4, 4 + length)` кидает
   `IllegalArgumentException`: **команда getDump (дамп настроек) не работает никогда** —
   ✅ ИСПРАВЛЕНО 2026-12-01: `(length & 0xFF)` (FnirsiDps150CommandRegistryTest)
3. `Igm10AsciiCommandRegistry.parseFCmd` / `Dvk4rdCommandRegistry.parseFResponse` — ERR-маркеры (`-99.99`, `n(ERR)`)
   пишутся в `AnswerValues`, но функция возвращает `null` — маркеры до вызывающего кода не доезжают
4. `Dvk4rdCommandRegistry.parseFResponse` — поле `[37..41)` вычисляется, но `addValue` для него нет (теряется)
5. `EctTc290CommandRegistry` — direct-команды («CRDG? » с пробелом) **недостижимы через getCommand**:
   TrimNormalizer подрезает ключ поиска и возвращает broadcast-команду (EctTc290CommandRegistryTest)
6. `EctTc290CommandRegistry.parseXrdgBroadcast` — битое поле В СЕРЕДИНЕ ответа кидает `NullPointerException`
   (после `answerValues = null` цикл продолжается); хвостовое битое поле — null (EctTc290CommandRegistryTest)
7. `EctTc290CommandRegistry.createSrdgDirect` — SRDG? N парсится KRDG-парсером: единицы « °K» вместо « Units» —
   ✅ ИСПРАВЛЕНО 2026-12-01: createSrdgDirect переведён на `parseSrdgDirect` (EctTc290CommandRegistryTest)
8. `CubicCommandRegistry.extractNumericVersion` — «V2.1.5» -> **2.15** (комментарий в коде обещает 2.1;
   вторая точка не обрывает разбор) (CubicCommandRegistryTest)
9. `pom.xml` — **spring-websocket 6.2.19 при spring-core 7.0.8**: `WebSocketClient` 6.2 тянет `ListenableFuture`,
   удалённый из Framework 7 — интерфейс не грузился (`NoClassDefFoundError`) — ✅ ИСПРАВЛЕНО 2026-11-30: 7.0.8
   (это зависимость, не поведенческий баг — WebSocket-режим был сломан в рантайме)
10. `BinderCommandRegistry.isWriteAck` — сравнивает младший байт регистра (`reply[3]&0xFF`) с ПОЛНЫМ номером
    регистра (0x1581/0x158B > 255) — **проверка эха записи всегда false**; нужен `(register & 0xFF)`
    (BinderCommandRegistryTest)
11. Уточнение бага №5: у EctTc290 direct-парсер недостижим даже через адресный запрос —
    `getCommand("@01CRDG? 1")` сваливается в broadcast `CRDG?`, `getCommand("@01KRDG? 1")` — null
    (цепочка Trim+PrefixCut("CRDG") не режет KRDG-вариант до ключа `KRDG? `)
10. `OwonVoltLinearRule` / `OwonVoltSinusRule`: `generateCommand` дописывает «1310»
    вместо CR/LF — `StringBuilder.append(byte)` разрешается в `append(int)`
    (ComRuleImplementationsTest)
11. `ParamMetadata.fromClass` молча пропускает неаннотированные параметры конструктора:
    `RuleFactory.createRule` передаёт меньше аргументов и падает с IllegalArgumentException
    (RuleFactoryTest). Там же: фабрика всегда берёт `getDeclaredConstructors()[0]`
12. `ComDataCollector.deviceAnswer` (FIXME:66-71) — `volatile`-поле читается заново
    на каждой строке `saveReceivedByEvent`; если `sendOnce` подменит его посреди
    метода, часть полей остаётся в старом объекте, а в `AnswerStorage` сохраняется
    новый, неполный (ComDataCollectorAdditionalTest, characterization). Не чиним
13. `EdwardsD397CommandRegistry.parseSimpleControlResponse` — чистый ACK `*C904 1` /
    `=C904 1` ВСЕГДА даёт `-1` и юнит `error`: `cleanResponse` снимает префикс `*C`/`=C`,
    а парсер проверяет `startsWith("*C") || startsWith("=C")` уже по очищенной строке
    (EdwardsD397RegistryAdditionalTest, characterization). Не чиним
14. `OwonSpe3051CommandRegistry` — билдеры `OUTPut`/`VOLT`/`CURR` умеют Boolean/Number
    и строки с запятой, но `ArgumentDescriptor` пускает только `String ON/OFF/1/0`
    или `Number` соответственно: реальные сценарии (`true`, `7`, `"12,5"`)
    падают с IllegalArgumentException до вызова билдера (OwonSpe3051RegistryCharacterizationTest).
    Characterization, не чиним
15. `TT5166CommandRegistry` — сеттеры (`setConstTemp`, `setConstHum`, градиенты)
    объявляют `val -> true` и приводят аргумент к `Float`: `Integer`/`Double`/строка
    дают `ClassCastException`; значения >3276.8 тихо переполняют `short`
    (TT5166RegistryAdditionalTest). Characterization, не чиним
16. `ReleaseParser.parseSingle` читает `assets[0].name`, но создаёт `Release` только
    из трёх аргументов: имя файла релиза теряется, `resolveFileName()` вынужден
    выводить его из URL или версии (`Elephant-Monitor-<version>.jar`)
    (UpdateModelCharacterizationTest). Characterization, не чиним
17. `ProgramUpdater.extractFileNameFromContentDisposition` не декодирует percent-encoding
    в `filename*=UTF-8''...`: `My%20File.jar` остаётся таким и на диске
    (ProgramUpdaterAdditionalTest). Characterization, не чиним
18. `Igm12Gas` — странные формулы в справочнике: код 065 (нонан) — `C9H2` вместо
    ожидаемого `C9H20`, код 088 (1,2-дихлорэтан) — `C2H4C12` (буква `C` вместо `Cl`),
    код 005 (бутан) записан кириллицей `С4Н10`. Код/имя/тип/диапазоны не тронуты
    (Igm12GasCharacterizationTest). Characterization, не чиним
19. `EdwardsAlert` — имена алертов дублируются (`Over Range` ×3, `Not Struck` ×2,
    `Filament Fail` ×2): `getIndex`/`getByIndex` и `fromName` всегда приходят к первому
    совпадению, поэтому round-trip по имени для дублей невозможен
    (EdwardsEnumsCharacterizationTest). Characterization, не чиним
20. `WegaWanCommandRegistry` — приватные хелперы `parseSubResponse(byte[])` и
    `validateCrc(byte[])` остаются заглушками (`0.0` и `false`) и не участвуют в
    разборе ответов; `SingleCommand.parse(null)` для всех трёх команд падает
    с NPE (WegaWanCharacterizationTest). Characterization, не чиним
21. `MyProperties.setSyncSavingAnswerWindowMS(int)` пишет значение в поле
    `syncSavingAnswerTimerLimitMS`, оставляя `syncSavingAnswerWindowMS` неизменным;
    в properties ключ тоже `syncSavingAnswerWindowMS`. Строковая перегрузка с
    нечисловым/пустым значением молча ничего не делает (MyPropertiesAdditionalTest).
    Characterization, не чиним
22. `MskMguUsbAdc10.parseData()` на свежем устройстве падает с NPE: начальный
    `lastAnswerBytes = new byte[1]` после вырезания завершающего байта превращается
    в пустой массив, а `cmdToSend == null` (MguUsbAdc10CharacterizationTest).
    Characterization, не чиним
23. `MskMguUsbAdc10.setReceived(String)` обновляет байты и счётчик, но не трогает
    строковый буфер ответа: `hasAnswer()` становится `true`, а `getAnswer()` возвращает
    пустую строку (MguUsbAdc10CharacterizationTest). Characterization, не чиним
24. `MguUsbAdc10CommandRegistry.parseGinfResponse` создаёт `AnswerValues(12)`, но
    добавляет 13 значений — последнее (серийный номер) теряется в `AnswerValues.addValue`
    с ошибкой в логе (MguUsbAdc10CharacterizationTest). Characterization, не чиним
25. `MguUsbAdc10CommandRegistry` вешает один и тот же парсер на `gcon` и `gdta`:
    кадр с CID `gdta` принимается командой `gcon`, а единицы выбираются по CID внутри
    кадра («mV» против «raw»), а не по команде (MguUsbAdc10CharacterizationTest).
    Characterization, не чиним
26. `SPbSTuMcpsCommandRegistry` — билдеры `getInput`/`getOutput` формируют `@RI07`/`@RO03`,
    а парсеры проверяют `startsWith("@RA")`: ответы в формате собственных же команд
    не разбираются (SPbSTuMcpsCommandRegistryCharacterizationTest). Characterization, не чиним
27. `SPbSTuMcpsCommandRegistry` — аргументы объявлены `Float.class`, но defaultValue
    передаётся `Integer` (`1`, `0`): `build(Map.of())` для `getInput`/`getOutput`/`setOutput`
    падает с `ClassCastException` в валидаторе, а не подставляет значение по умолчанию
    (SPbSTuMcpsCommandRegistryCharacterizationTest). Characterization, не чиним
28. `Igm10ModbusCommandRegistry` / `Igm12ModbusCommandRegistry` — ключи команд числовые
    (`001`…`888`), а устройства формируют кадры по `guiName`: `setCmdToSend("getConc")`
    даёт `getExpectedBytes() == 500000` и `isKnownCommand() == false`, хотя кадр строится;
    `setCmdToSend("001")` даёт ожидаемые 7 байт и `isKnownCommand() == true`, но
    `getBytesToSend()` пуст. У IGM11 ключи — имена команд, расхождения нет
    (IgmModbusFamilyCharacterizationTest). Characterization, не чиним
29. `Igm10/11/12ModbusCommandRegistry` — `validateCRC` вызывается во всех parsers, но при
    несовпадении только пишет warn: ответ всё равно разбирается в `AnswerValues`
    (IgmModbusFamilyCharacterizationTest). Characterization, не чиним
30. `FNIRSI_DPS150.getBytesToSend()` — два подряд `else if ("getLimitCurrent".equals(cmdName))`:
    первый шлёт `TYPE_VOUT_LIMIT` (0xE2), второй (`TYPE_IOUT_LIMIT`, 0xE3) недостижим;
    команда `getLimitVout` есть в реестре, но оболочкой не диспетчеризуется
    (BinaryDeviceShellCharacterizationTest). Characterization, не чиним
31. `TT5166.getBytesToSend()` — из 11 команд реестра оболочка реально шлёт только 6
    (`getData`, `getFault`, `start`, `stop`, `setConstTemp`, `setConstHum`); `getState`,
    `getProgramTime`, `getAdditionalChannels`, `setTempGradient`, `setHumGradient` дают
    `isKnownCommand() == true`, но кадр не формируется (BinaryDeviceShellCharacterizationTest).
    Characterization, не чиним
32. `BeLead.getBytesToSend()` / `parseData()` — `getAllData` шлёт префикс `A5 13 13`,
    тогда как реестр и сопоставление ответа ждут `A5 13 01`: ответ на `getAllData`
    не распознаётся (BinaryDeviceShellCharacterizationTest). Characterization, не чиним
33. `Dynament.getBytesToSend()` / `parseData()` — `getVersion` шлёт префикс `10 13 00`,
    тогда как реестр ждёт `10 13 06`: ответ на `getVersion` не распознаётся
    (BinaryDeviceShellCharacterizationTest). Characterization, не чиним
34. QDL80A `ModbusResponder` — геттер `getZeroOffset()` возвращает беззнаковое `int`
    из записанного кадра (например, 65526 для `0xFFF6`), а регистр `0x000C` хранит
    `short` (-10); «отрицательный» offset при чтении регистра выглядит как 65526
    (GuiEmulatorCoreCharacterizationTest). Characterization, не чиним
35. `BinderServerService.parseSetTempFloat(byte[])` читает float из байт 5..8 PDU:
    байт `byteCount` команды 0x10 попадает в старшие разряды mantissы, поэтому
    корректный по Modbus кадр SetT даёт не ту уставку
    (GuiEmulatorCoreCharacterizationTest). Characterization, не чиним
36. `BinderEmulator.advance(0)` возвращается до «прилипания» измеренного значения
    к уставке: после `setSetpoint(50)` и `advance(0)` `getMeasuredTemperature()`
    остаётся 25.0, а не 50.0 (GuiEmulatorCoreCharacterizationTest).
    Characterization, не чиним
37. `PoolLogger.validateAnswer` — при отсутствии времени запроса или времени ответа
    внутри guard'а всё равно вызывается `getAnswerReceivedTime().isBefore(...)`, то есть
    `NullPointerException` вместо тихого отклонения записи
    (LoggerEdgeCasesCharacterizationTest). Characterization, не чиним
38. `TT5166Emulator.get/setChannelTempC` — `switch` по индексу: любой неизвестный индекс
    попадает в `default` (4-й канал): `setChannelTempC(99, 24.5)` меняет `getChannelTempC(4)`
    (TT5166EmulatorCharacterizationTest). Characterization, не чиним
39. `BotoModbusSerialService.processBuffer` и `TT5166ModbusSerialService.processBuffer` —
    очищают весь `buffer` до выделения кадра: байты после первого полного кадра
    (например, хвост `9,9` за запросом 0x03) теряются, а не переносятся в следующий вызов.
    Запись в порт при этом корректная (Boto/TT5166ModbusSerialServiceCharacterizationTest).
    Characterization, не чиним
- [x] Гигиена: тесты из default package перенести в пакеты, зеркалящие `main` ✅ 2026-11-30
      (`ComDataCollectorTest` → `org.example.services.connectionPool`, `MyUtilitiesTest`
      и `VersionChecker` → `org.example.utilites`, `PoolLoggerTest`/`DeviceLoggerTest` →
      `org.example.services.loggers`, `ConvertTest` → `org.example.device.protErstevakMtp4d`).
      `VersionChecker` переименован в `ProgramUpdaterTest`: старое имя не подходило
      под шаблоны Surefire, тест фактически не выполнялся.

### 1.2 Порядок покрытия (от дешёвого и ценного к дорогому)

**mgstest-парсеры исключены из списка** — пакет приговорён к удалению (Фаза 2),
тесты на него — потраченное время.

| # | Модуль | Почему первым | Оценка |
|---|--------|---------------|--------|
| ~~1. `services`: `AnswerStorage` ✅ (32), `AnswerSaverSync` ✅ (8), `GraphDataRepository` ✅ (9), `GraphHistory` ✅ (4), `TabService` ✅ (13)~~ **ЭТАП ЗАВЕРШЁН 2026-11-29** | Сердце опроса покрыто интеграционно (реальные синглтоны + storage). Покрытие пакета: 13% → **59,4%**. Открытые вопросы из тестов: `removeAnswersForTab` не удаляет ответы; `rebuildTabMappings` требует вызова после removeTab (иначе вкладка-призрак перехватывает номер) | — |
| ~~2. `services` — `ConnectionSettingsService` ✅ (18), `PollingService` ✅ (14), `PortLifecycleService` ✅ (10)~~ **ЭТАП ЗАВЕРШЁН 2026-11-30** | Моки `AnyPoolService` / `ComDataCollector` / `MyProperties` / `SerialPort` (по образцу ComDataCollectorResilienceTest); состояние — реальный синглтон. Покрытие пакета: 59,4% → **75,0% строк**. **Найдено тестами:** `MainLeftPanelState.setVisibleName` молча обрезает имя прибора до `DEVICE_NAME_LIMIT = 5` символов (Constants.Gui.Windows) — кандидат в бэклог, лимит мал для реальных имён | — |
| ~~3. `utilites.properties.MyProperties` ✅ (14)~~ **ЭТАП ЗАВЕРШЁН 2026-11-30** | Round-trip запись→чтение вкладок зелёный (инстанс через CALLS_REAL_METHODS-мок + reflection, файлы не трогаются). Покрытие пакета: 0,7% → **28,4% строк**. **Найдено тестами:** (а) `clientId` из файла не восстанавливается — генерируется заново; (б) числовые значения (`baudRateValue` и т.п.) не сохраняются — только индексы, GUI пересчитывает; (в) порядок вкладок в файле от ConcurrentHashMap — при чтении пары «вкладка↔значение» согласованы, но полагаться на порядок нельзя. Разделитель `", "` задокументирован тестом, **инвентаризация №1 остаётся открытой** (экранирование — кандидат, помнить регресс #119) | — |
| ~~4. `services.transport.*` (serial/hid)~~ **минимально закрыто 2026-11-30** | 9 characterization-тестов (`HidTransportMinimalTest` 6, `SerialTransportMinimalTest` 3): helpers перечислений, `ComPort`-копия и guard'ы, `HidPort`-фильтры/выбор, `HidDeviceEntry`. Покрытие serial 51,8% → **68,9%**, hid 10,3% → **42,9%**. Глубже не идём: автор считает, что HID может исчезнуть | — |
| 5 | `services.connectionPool.ComDataCollector` — **приоритет автора**. Сценарии живучести в `ComDataCollectorResilienceTest` (директива автора 2026-11-30: **цель — покрытие, не рефакторинг; падающий тест отключаем, баг НЕ фиксим**): **(1)** disconnect/replug ✅ зелёный; **(2)** исключение writeBytes — ⛔ Disabled: путь записи не защищён (pollCommands:319/poolRules:286 → run() без try-catch); **(3)** исключение логирования ✅ зелёный (ответ сохраняется, waiting сбрасывается); **(4)** исключение сохранения в storage ✅ зелёный, **документирован stall**: ранний return после ошибки addAnswer не сбрасывает waitingForAnswer → следующая отправка только через RESPONSE_TIMEOUT_MS 1.5с; **(5)** исключение в петле правил poolRules — ⛔ Disabled: правило через RuleStorage.registryRule, generateCommand кидает → поток умирает. **Найдено живьём**: незащищённый `collection.getCommand(clientId)` в sendOnce:423 кидает IndexOutOfBounds, если вкладка исчезла из state, а клиенты коллектора ещё живут (гонка закрытия вкладки) — кандидат в «молчаливые смерти». Замечание автора к poolRules: колбэки/листенеры регистрируются из другого потока (handleDataAvailableEvent finally → addDataListener, строка 198) — учесть при будущей защите. **Отложено (коммент автора)**: смена команды опроса на лету у работающего потока — тест добавить позже. Очередь следующих сценариев: смена команды на лету; `generateAnswerAndSend`/`Answerable`-устройства (петля «вопрос-ответ» с эмулятором); не-ASCII путь `sendOnce` (raw command через `NonAscii`); поток ответа правила `currentComRule.processResponse` → `updateState`; гонка `deviceAnswer` из FIXME (sendOnce vs saveReceivedByEvent, AtomicReference). **Очередь закрыта 2026-11-30**: 27 зелёных тестов в `ComDataCollectorAdditionalTest` покрывают смену команды, raw `NonAscii`, `Answerable`, `processResponse`→`updateState`, guard'ы `saveAndLogSome`, close/reopen порта, `notifyLogFileStarted` и переполнение буфера; гонка `deviceAnswer` закрыта 28-м characterization-тестом (подмена поля из `parseData()` через `sendOnce`: ранние поля остаются в старом объекте, в `AnswerStorage` уходит новый неполный); баг не исправлен, падающие пути не включались | — |
| 6 | Протоколы без тестов — **приоритет от автора (2026-11-30)**: 1) ~~Dynament/Cubic/BeLead~~ ✅ (19/16/19) и ~~EctTc290~~ ✅ (12→15); 2) ~~камеры Boto/Testa/Binder~~ сделаны вторым агентом (3 его падения в Binder/EctTc290 не трогаем); 3) ~~Qdl80a (14) + Edwards (12) + Owon (11) + Erstevak (10) + TT5166 (10)~~ ✅ п.6 закрыт 2026-11-30. **ДОКТРИНА: это фиксация текущего состояния** — что код делает сейчас, то и правильное поведение; найденные странности НЕ чинить, документировать тестами. BeLead — сенсора больше нет, тесты характеризационные | по приоритету автора |
| 7 | ~~`web/*` контроллеры~~ ✅ 2026-11-30: 13 тестов на Mockito, 75/76 строк (98,7%) | ~~`@WebMvcTest` в профилях srv-*~~ — обошлись юнит-тестами без контекста | закрыто |
| 8 | `gui/*` (кроме mgstest) | Прямо не тестируем; выносим логику из окон в тестируемые классы (это уже Фаза 3) | — |

### 1.3 Очередь важных узлов (директива автора 2026-11-30, подхват другим агентом)

Приоритет сверху вниз. Characterization только; падающий тест отключаем, баг не чиним;
COM/сокеты/настоящие конфиги в тестах не используем (порт — мок, файлы — `@TempDir`).

**Высокий приоритет — сервисное ядро:**
- [x] `services.connectionPool` — уже покрыт (AnyPool 91,5%, ComDataCollector 76,5%,
      WebSocketDataCollector 72,2%), **не трогать**
- [x] `services.loggers` — ✅ прогон 23 (6 тестов), **кроме `GPS_Loger`** (будет переделан):
      `DeviceLogger` 89,8% → **96,3%**, `PoolLogger` 89,8% → **98,9%**; остались только
      default-конструктор/синглтон с записью в рабочую папку — намеренно не трогаем
- [x] `services.rule` — уже покрывался (`ParamMetadata` 100%, `RuleFactory` 94,1%,
      `RuleStorage` 61,9% — оставшиеся методы дисковые, по директиве не трогаем)
- [x] `services.transport.serial` — ✅ прогон 23 (6 тестов): `ComPort` 50% → **96,2%**,
      `DataBitsList` 57,7% → **96,2%**, `ParityList` 54,8% → **96,8%**,
      `StopBitsList` 54,2% → **95,8%** (все на моках, без открытия COM)
- [x] `services.PollingService` — **уже 100%** (33/33); автор отметил «часто умирает незаметно»:
      регрессионная страховка есть, отдельные тесты не нужны
- [x] `services.AnswerStorage` — 85,9% + `CommandBuffer` 88,9%, **не смотреть**

**Приоритет ниже — эмуляторы (только не-GUI логика; панели/фреймы не трогать):**
- [ ] `gui.devices.binder.camera.emulation` — `BinderEmulator` 93,8%, `BinderServerService`
      63,6% (прогон 22); осталось ~92 строки сервера
- [x] `gui.devices.bkm4.emulation` — ✅ прогон 23 (4 теста): `Bkm4EmulationService`
      **0% → 56,6%** (69/122) через подменённый порт и приватные `flushBuffer`/
      `sendResponse`; `Bkm4Responder` 95,2%, `Bkm4Emulator` 78,9%. Осталась ветка
      `openPort`/`startReader` (-static `SerialPort.getCommPort`) — завтрашнему агенту
- [ ] `gui.devices.boto120.serial.emulation` — в пакете только GUI/панели (0%), проверять нечего без окон
- [x] `gui.devices.boto800.serial.emulation` — ✅ прогон 25 (16 тестов): `BotoEmulator`
      54,5% → **99,2%** (122/123), `BotoModbusResponder` 51,9% → **96,6%** (229/237),
      `BotoModbusSerialService` 0% → **77,8%** (63/81) через мок `SerialPort` и приватные
      `processBuffer`/`fireLog`/`startReader`. Осталась ветка `openPort` (static
      `SerialPort.getCommPort`) без mockito-inline — завтрашнему агенту
- [x] `gui.devices.qidian.qdl80a.emulation` — ✅ прогон 25 (7 тестов): `ModbusSerialService`
      0% → **73,4%** (116/158) через мок `SerialPort`/`AsyncLogger` и приватные методы;
      `ModbusResponder` 96,8%. Осталась ветка `openPort` (static `getCommPort`)
- [ ] `gui.devices.stu.mcps.emulation` — в пакете только GUI/панели (0%), проверять нечего без окон

**Совсем низкий приоритет:**
- [ ] `gui.devices.boto800.tcp.emulation` — **исключить пока, совсем не доделан** (директива автора)
- [x] `gui.devices.edvards.d39730880.emulation` — ✅ прогон 25 (5 тестов):
      `EdwardsResponder` 0% → **100%** (52/52), `EdwardsSerialService` 0% → **74,6%**
      (44/59) через мок `SerialPort`; осталась ветка `openPort` — не трогаем
- [x] `gui.devices.fnirsi.dps150.emulation` — ✅ прогон 24 (6 тестов): `FnirsiDps150Emulator`
      0% → **100%** (112/112), чистый `handle()` без порта и CRC
- [ ] `gui.devices.testa.emulation` — ✅ прогон 24 (5 тестов): `TestaEmulator` 0% → **100%**
      (65/65); осталось `TestaServerService` 0% (169), `TestaUdpSniffer` 0% (115) —
      UDP-сокеты не поднимать, только приватные helpers
- [ ] `gui.devices.owon.spe3051.debug` — чистый GUI debug (0%), не цель
- [x] `gui.devices.tt5166.emulation` — ✅ прогон 23 (4 теста): `TT5166Emulator`
      50% → **100%** (72/72, приложен исходник автора); прогон 24 (2 теста):
      `TT5166ModbusUtil` 65,7% → **100%** (35/35); прогон 26 (7 тестов):
      `TT5166ModbusSerialService` 0% → **77,8%** (63/81) через мок `SerialPort`.
      `TT5166ModbusResponder` 77,9% (23 строки) не трогаем. Осталась ветка `openPort`

**Дополнительно по приложенным файлам (прогоны 24 и 27):**
- [x] `device.protCubic.CubicCommandRegistry` (приложен автором) — +6 тестов в
      `CubicCommandRegistryEdgeCasesCharacterizationTest`: 87,3% → **97,1%** (238/245).
      Непокрытые 7 строк — catch-ветки `parseSerialResponse` и недостижимый
      `rawRange > Integer.MAX_VALUE` (байты DF1/DF2 дают максимум 65535) — не трогаем
- [x] `Main` (приложен автором, прогон 27) — +2 теста в
      `MainBeanRegistryCharacterizationTest`: helper'ы рестарта 0% → **16,5%** (18/109).
      `main()`/`restart()`/`readStartupProfile()` требуют Spring-контекст, Swing и реальный
      конфиг — по директиве не трогаем

Критерий готовности Фазы 1: **все сервисы и выжившие парсеры имеют тесты**, отчёт JaCoCo
показывает покрытие сервисного слоя ≥ 70%, ни один класс не «красный» без причины.

---

## Фаза 2 — чистка: убрать отслужившее, консолидировать BLE

Смысл: минус ~95 файлов мёртвого груза, минус дубли — плюс один полноценный BLE-транспорт.
Чистка идёт **после** того, как тесты на выживающий код уже стоят, но её можно поднять
раньше срока, если МГС перестанет быть нужен для наладки раньше времени.

### 2.1 Удаление mgstest (МГС) — 85 файлов, ~18% кодовой базы ✅ 2026-11-30

Своё отслужил: использовался для наладки приборов, дальше не нужен.
**Выполнено раньше срока** (изначально «спросить себя через месяц») — автор подтвердил,
что наладочные функции МГС больше не нужны, удаление поднято ради цели покрытия ≥40%.

- [x] Автор подтвердил: наладочные функции МГС больше нигде не нужны ✅ 2026-11-30
- [x] Внешние зацепки найдены: **только `JmenuFile`** (импорт `MultigassensWindow` +
      пункт меню «MGSTest» + listener). `DeviceAnswerParser`, `DeviceState`, `HidCommandName` —
      использовались только внутри mgstest (`EdwardsState.isDeviceState()` — собственный метод,
      к mgstest не относится)
- [x] Удалён `gui/mgstest/**` целиком, зачищен `JmenuFile` (импорт, пункт меню, listener).
      Сборка и все тесты зелёные. −3 762 непокрытые строки из знаменателя
- [x] Инвентаризация №1–3 (TODO в `GetDeviceInfoParser`, `TabMetrology`,
      `GetAllCoefficientsParser`) закрыта самим удалением
- [x] HID-транспорт `services.transport.hid.*` не тронут: это общий транспорт, не МГС

### 2.2 Удаление LoRa и неиспользуемых Ard-протоколов — 9 файлов ✅ 2026-11-30

Скоуп уточнён автором: удалить только перечисленные пакеты и их GUI-зацепки.
`LORADIF` и `protGpsTest` **намеренно сохранены** (автор планирует восстановить
работу этих протоколов после рефакторинга) — в том числе `LoraMyGpsMessage.java`.

- [x] Удалён `device/lora/**` (5 файлов: `LoraMeshMessage`, `Rui420Message`,
      `IgmTenMessage`, `Igm10LoraMesh`, `Igm10LoraMeshCommandRegistry`)
- [x] Удалён `device/protArdBadVlt/**` (2: `ARD_BAD_VOLTMETER`, `ArdBadVltCommandRegistry`)
- [x] Удалён `device/protArdTerm/**` (2: `ARD_TERM`, `ArdTermCommandRegistry`)
- [x] Зачищены `ProtocolsList` (константы `ARD_BAD_VOLTMETER`, `ARD_TERM`,
      `IGM10LORA_MESH`) и обе фабрики `MyUtilities` (импорты + `case` в
      `createDeviceByProtocol` с портом и без)
- [x] Удалён пункт меню `/ard-term-ascii` из `templates/fragments/header.html`;
      отдельных GUI-классов для ArdTerm/BadVlt/Lora не было (зацепки только через
      комбобокс `ProtocolsList` в `CommandsWindow` и web-меню)
- [x] Тесты и конфиги проверены: ссылок на удалённые пакеты/константы не осталось;
      `ArdFCommandParsersTest` подрезан минимально ради компиляции (см. прогон 16)
- [ ] **Риск (не закрыт):** удаление констант сдвинуло ordinal остальных значений
      `ProtocolsList`. Если сохраняются ordinal-индексы, нужна миграция сохранённых
      настроек; при восстановлении протоколов добавить константы **в конец** enum.

### 2.3 BLE: схлопнуть дубли в один транспорт ✅ 2026-12-01 (реализовано автором)

Сейчас работа с Bluetooth размазана по 4 местам:

| Место | Что там |
|-------|---------|
| `gui/BlueScanWindow.java` | своё окно скана BLE (из меню) |
| `gui/main/left/bleParamForm.java` | форма параметров BLE |
| `gui/devices/esp32/kantser/emu/ble/` | свой стек: `KantserBleCommunicationService`, `KantserBleMain`, `LampIndicator` |
| `device/protEspKantserBleEmu/` | протокол ESP_KANTSER_BLE_EMU |

Плюс: `ConnectionType.BLE` существует, но **не выбирается** в комбобоксе (`selectable = false`);
в `pom.xml` BLE-стек только Linux (`bluez-dbus` + dbus-java), Windows-вариант в pom
помечен как открытый вопрос.

**Итог (автор, коммиты 8410b0b / 23a96d8 / 7792013):** единый стек — собственный
**elephant-ble** (`io.blecore:ble-core` 0.4.0, JNA к WinRT, DLL внутри jar,
`local-mvn/` file://-репозиторий), NUS-терминал, опрос протоколами через воздух,
логирование как по COM; Windows-вопрос закрыт этим стеком.

- [x] Выбрать/спроектировать единый BLE-стек: **elephant-ble (WinRT/JNA)**; остатки
      Linux-стека bluez-dbus/dbus-java удалены из pom 2026-12-01 (импортов в коде не было);
      выбор зафиксировать в spi-arch (констатация, не развилка)
- [x] Скан + форма + связь в `services.transport.ble` (BleLink/BleDeviceEntry/
      BleTransportService) по духу контракта `ComPort`/`HidPort`; пул —
      BlePoolService/BleDataCollector
- [x] `ConnectionType.BLE` → `selectable = true`, панель bleParamForm в MainWindow
- [x] Протоколы поверх BLE идут через общий транспорт (панель KantserBLE —
      переключатель COM/BLE, один набор команд и автоопрос)

### 2.4 Наращивание BLE (после консолидации)

- [x] Опрос устройств по BLE как полноценный источник данных — ✅ 2026-12-01:
      опрос выбранным протоколом (например ESP_KANTSER_BLE_EMU) через воздух,
      логирование как по COM (README, секция BLE)
- [ ] Автоподключение/переподключение, статус соединения в панели вкладки
- [ ] Это будущий этап roadmap — после стабилизации транспорта описать его там отдельным этапом

---

## Фаза 3 — слои (медленное расчленение, ~1–2 месяца в фоне)

Цель: монолит → выраженные слои. Каждый шаг мал и защищён тестами из Фазы 1.

«Красиво изнутри» здесь — одно правило: каталог и кодек протокола не знают ни про окно, ни про сокет. Полный шаблон чистой архитектуры (entity / use case / adapter на каждый протокол) не делаем: jar Cubic станет тяжелее нынешнего реестра и ничего не выиграет. Пакеты ниже — раскладка ядра, не таксономия слоёв.

Целевая раскладка пакетов (эволюционно, не разом):

```
core/        домен: Tab, DeviceState, AnswerStorage, модели ответов
transport/   COM/HID/WebSocket — уже почти есть (services.transport.*)
protocols/   протоколы устройств: parsers, registries, SomeDevice (сегодня device/* + gui.devices.*)
services/    сценарии над доменом (уже есть)
gui/         Swing-окна, только отображение
web/         REST/WebSocket сервер (уже есть)
plugin-api/  SPI-интерфейсы для Фазы 4
```

### Точечные рефакторинги (из инвентаризации ниже)

- [x] **`AnswerSaverSync.doLog`** — ✅ 2026-12-01 (Фаза 3, план из FIXME реализован):
      файловый I/O вынесен из-под `synchronized` в поток-писатель
      `answer-saver-log-writer` (очередь `LinkedBlockingQueue`, батч-дрейн, троттлинг
      100 мс, `@PreDestroy`-shutdown с дописыванием остатка, переживает исключения
      логера). doLog использует переданный `poolLogger` (раньше игнорировался).
      Тесты: `AnswerSaverSyncAsyncLogTest` (7) — асинхронность, троттлинг, батчинг,
      отказ-не-пишется, shutdown-flush
- [ ] **`ComDataCollector.deviceAnswer`** — гонка `volatile` read-modify-write:
      передавать как параметр или `AtomicReference` (ComDataCollector.java:66).
      Поведение зафиксировано Characterization-тестом 2026-11-30 (см. п.1.2/5) —
      рефакторинг только после Фазы 1; баг в бэклоге №12
- [x] **`MyProperties` / `HexSettingCodec`** — ✅ прогон 29: формат
      `key = HEX`, `key_preview`, `key_decode_mode`, массив `key.count` + `key.N`.
      v2 подключён к `MyPropertiesSettingsLoader`/`MyPropertiesFileHandler`, legacy
      `configAccess.properties` оставлен семенем, миграция однократная.
      HEX — источник значения, превью только для человека; legacy-строки читаются с warning
- [x] **`MyProperties`** разделитель вкладок `", "` — ✅ прогон 29: массивы пишутся
      по элементам через `stageArray`, запятая внутри `command`/`prefix` больше не режет
      вкладки в v2. Старый плоский ключ остаётся для legacy-совместимости
- [ ] **`MyProperties`** экранирование значений в старом формате — закрыто переходом
      на v2; трогать только если понадобится обратная запись в legacy
- [ ] `gui.devices.*` — при переносе в `protocols/` сразу оформлять каждый прибор
      как кандидата в плагин (изолированный, без обратных ссылок в gui)

Правило Фазы 3: один рефакторинг = один PR = зелёные тесты. Слои вводим сверху вниз:
сначала от gui отделяем логику, потом domain отдаляем от transport.

---

## Фаза 4 — плагинная архитектура (после слоёв)

> Черновое ТЗ, 2026-12-01. Обсуждение, не проект. В `spi-arch.md` переносим, когда
> контракты перестанут меняться. `ProtocolsList` и `SomeDevice` в контракт не берём:
> это закрытый перечень и прибор, намертво сидящий на `SerialPort`. Текущий код
> можно переписать целиком.

Положить jar в `plugins/` и увидеть его везде значит: плагин публикует **каталог**, экраны его читают. Правая панель, конструктор алгоритмов и график не знают про Cubic. Они знают тип прибора, команду с аргументами и числовой канал с единицей. График подтягивается сам, если опрос отдаёт те же каналы, что и встроенные протоколы. Лог плагин не пишет: он отдаёт колонки или функцию «измерения → строка», файл ведёт ядро.

Два веса плагина, одна регистрация:

- **Каталог** (Cubic, Dynament, BeLead, почти весь BLE). Команды, сборка кадра, разбор ответа. Один запрос — один ответ. Транспорт даёт ядро.
- **Сессия** (TT5166, Binder, HID с несколькими обменами на один опрос, свой TCP). Плагин получает уже открытый канал и сам ведёт такт. Поток и файл ему не принадлежат.

### Требования к jar

- Стабильный id (`sens.cubic`) и человеческое имя. Enum ядра не пополняется.
- Версия API ядра. Чужую мажорную версию ядро не грузит.
- Какой канал нужен: serial, WS, BLE, HID, TCP. Можно несколько.
- Схема настроек канала (скорость, URL, VID/PID). Правая панель рисует поля по схеме, без окна на каждый протокол.
- Команды: id, подпись, аргументы, таймаут.
- Каналы: id, имя, единица, число или строка. Это вход графика, правил опроса и лога.
- Кодек без сокета, Swing и записи в файл.
- Для сессии: открыть такт на выданном канале, сделать один опрос, закрыть.
- Формат лога: колонки либо функция строки. По умолчанию ядро пишет каналы само.
- Изолированный classloader. Сбой одного jar не роняет старт: в списке его нет, причина есть в логе ядра.

Вне первой версии: свои Swing-окна, Spring внутри плагина, зависимость плагина от плагина, горячая подмена jar у живого опроса. Окна — второй контракт позже, для эмуляторов.

### Контракты

| Контракт | Кто | Что делает |
|---|---|---|
| `DeviceCatalog` | плагин | имя, команды, каналы, схема настроек, колонки лога |
| `Codec` | плагин-каталог | байты запроса и разбор ответа в значения каналов |
| `Session` | плагин-сессия | один такт опроса на уже открытом канале |
| `Transport` | ядро | записать, прочитать, таймаут. Реализации: serial, WS, BLE, HID, TCP |

Плагин не открывает порт и не импортирует драйвер канала. Ядро не импортирует классы протокола. Правило опроса ссылается на id команды и id каналов.

### Порядок

- [ ] Контракты и загрузчик `plugins/`
- [ ] Пилот-каталог: Cubic (запрос-ответ, serial)
- [ ] Пилот-сессия: HID или камера с несколькими кадрами на такт
- [ ] Встроенные протоколы грузятся тем же путём, что и внешние
- [ ] После пилотов удалить `ProtocolsList` и switch в `MyUtilities`, не оборачивать их
- [ ] Документация для стороннего разработчика протокола

Открытые развилки (меняют API): своё окно в первой версии или хватает схемы настроек; лог только колонками или нужна функция форматтера.

Зависимость: этапы 8–10 roadmap (WebUI, представления, about) могут идти параллельно как потребители стабильных слоёв. Все приборы до первого внешнего jar не переписывать.

---

## Инвентаризация TODO/FIXME в коде (срез 2026-11-29, только выживший код)

| № | Место | Суть | Куда |
|---|-------|------|------|
| 1 | `MyProperties.java:828` | Разделитель `", "` может ломаться о prefix/command | Фаза 3 |
| 2 | `CurveHandlerWindow.java:532` | «Доп. проверки» после чтения кривой — критерии не описаны | Бэклог; уточнить формулировку |
| 3 | `ComDataCollector.java:66` | Гонка на `volatile DeviceAnswer` | Фаза 3 |
| 4 | `AnswerSaverSync.java:83` | Блокировка потоков файловым I/O; план рефакторинга в комментарии | Фаза 3 (первым делом) |
| 5 | `BotoControlPanel.java:34` | Команда лампы камеры не найдена (новая панель v4.1) | Заблокировано железом — не брать |
| 6 | `CurveHandlerWindow.java:1592` | Артефакт GUI-билдера | Игнор |
| 7 | `LogSettingWindows.java:242` | Артефакт GUI-билдера | Игнор |

Позиции старой инвентаризации №1–3 (`GetDeviceInfoParser`, `TabMetrology`,
`GetAllCoefficientsParser`) жили в mgstest — закроются удалением пакета (Фаза 2).

---

## Правила движения

1. Тесты перед рефакторингом модуля, не после.
2. Малые шаги: один шаг — одно изменение смысла, зелёная сборка между шагами.
3. Плагины — только после того, как слои не «потеют» при добавлении нового протокола.
4. Этот файл — живой: отмечать `[x]`, обновлять оценки, переносить выполненное в roadmap.
