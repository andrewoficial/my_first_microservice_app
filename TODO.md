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
- [ ] Мелкая гигиена в выживающем коде (по 5 минут):
  - [x] `FnirsiDps150CommandRegistryTest` — выяснилось: файл был **пустым (0 байт)** — удалён (2026-11-29)
  - ~~Устаревшие TODO и мёртвый код в mgstest~~ — не трогать: пакет под удаление (Фаза 2)
- [ ] (опционально, когда-нибудь) Лицензия: сейчас объявлена только в UI гита (CC NC).
      Продублировать текстом в `LICENSE` в корне репо. Решать о смене — **пока один
      разработчик**: после первых внешних PR смена потребует согласия контрибьюторов.
      Напоминание: как правообладатель, от собственной NC-лицензии не ограничен.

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

### Путь к ≥40% (решение 2026-11-30)

Сейчас: 6 523 / 41 114 строк = 15,9%. Для 40% нужно покрыть **+9 900 строк**.
Непокрытое — в основном Swing-окна (не цель), но внутри много тестируемой без GUI
протокольной логики (прецеденты: `TT5166ModbusResponderTest`, `Boto800TcpServerServiceTest`).

| Источник | Непокрытые строки (срез 2026-11-30) | Оценка вклада |
|----------|-------------------------------------|---------------|
| `device/**` реестры без тестов: Dvk4rd 231, FnirsiDps150 223, EctTc290 192, Dynament 183, ArdMipexEmu 141, Cubic 122, BeLead 119, +мелкие | ~1 900 | +1 500–1 800 |
| `gui/devices/**` респондеры/эмуляторы/сервисы: Binder 253+156, qdl80a ModbusResponder 221, Boto800Tcp 219+117, Testa 200+169, Mcps 192, Bkm4 162, MipexEmu 148+956, KantserBle 136, FeeBoard 133, FnirsiDps150 116, OwonSpe3051 116, DevicesSearch 217+160 | ~3 400 | +2 000–2 700 |
| `gui/curve` математика кривых (math/file, не окна) | ~1 400 | +700–1 000 |
| `utilites`: ProgramUpdater 249, остатки MyProperties 307, MyPropertiesSettingsLoader 129 | ~700 | +400–500 |
| `services.transport.*`: hid 10%, serial остатки | ~600 | +300–400 |
| `web/**` контроллеры через `@WebMvcTest` | 201 | +150 |
| Итого покрытием | | **+5 000–6 800 → ~27–33%** |
| ~~Удаление mgstest~~ | ~~−3 762 из знаменателя~~ | ✅ сделано 2026-11-30 |

Вывод: покрытием тестируемой логики получается ~30–33%; последние ~7% добираются
эмуляторами `gui/devices` сверх плана и/или дальнейшей чисткой мёртвого кода
(LoRa 8 файлов, BLE-дубли, `gui.devices` монолиты после выноса в плагины — Фаза 3/4).
Цивилизованный вариант: к 40% идём поэтапно, не гонясь за цифрой в ущерб качеству тестов.

**Баги, найденные тестами (по директиве не чиним, копим в бэклог):**
1. `MainLeftPanelState.setVisibleName` — имя прибора молча режется до `DEVICE_NAME_LIMIT = 5` символов (см. п.2)
2. `FnirsiDps150CommandRegistry.parseDumpResponse` — `length` 139 = `(byte)-113`, `copyOfRange(4, 4 + length)` кидает
   `IllegalArgumentException`: **команда getDump (дамп настроек) не работает никогда**; нужен `length & 0xFF` (FnirsiDps150CommandRegistryTest)
3. `Igm10AsciiCommandRegistry.parseFCmd` / `Dvk4rdCommandRegistry.parseFResponse` — ERR-маркеры (`-99.99`, `n(ERR)`)
   пишутся в `AnswerValues`, но функция возвращает `null` — маркеры до вызывающего кода не доезжают
4. `Dvk4rdCommandRegistry.parseFResponse` — поле `[37..41)` вычисляется, но `addValue` для него нет (теряется)
5. `EctTc290CommandRegistry` — direct-команды («CRDG? » с пробелом) **недостижимы через getCommand**:
   TrimNormalizer подрезает ключ поиска и возвращает broadcast-команду (EctTc290CommandRegistryTest)
6. `EctTc290CommandRegistry.parseXrdgBroadcast` — битое поле В СЕРЕДИНЕ ответа кидает `NullPointerException`
   (после `answerValues = null` цикл продолжается); хвостовое битое поле — null (EctTc290CommandRegistryTest)
7. `EctTc290CommandRegistry.createSrdgDirect` — SRDG? N парсится KRDG-парсером: единицы « °K» вместо « Units» (EctTc290CommandRegistryTest)
8. `CubicCommandRegistry.extractNumericVersion` — «V2.1.5» -> **2.15** (комментарий в коде обещает 2.1;
   вторая точка не обрывает разбор) (CubicCommandRegistryTest)
9. `pom.xml` — **spring-websocket 6.2.19 при spring-core 7.0.8**: `WebSocketClient` 6.2 тянет `ListenableFuture`,
   удалённый из Framework 7 — интерфейс не грузился (`NoClassDefFoundError`) — ✅ ИСПРАВЛЕНО 2026-11-30: 7.0.8
   (это зависимость, не поведенческий баг — WebSocket-режим был сломан в рантайме)
10. `OwonVoltLinearRule` / `OwonVoltSinusRule`: `generateCommand` дописывает «1310»
    вместо CR/LF — `StringBuilder.append(byte)` разрешается в `append(int)`
    (ComRuleImplementationsTest)
11. `ParamMetadata.fromClass` молча пропускает неаннотированные параметры конструктора:
    `RuleFactory.createRule` передаёт меньше аргументов и падает с IllegalArgumentException
    (RuleFactoryTest). Там же: фабрика всегда берёт `getDeclaredConstructors()[0]`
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
| 4 | `services.transport.*` (serial/hid) | Транспорт переживёт всё; BLE-транспорт (Фаза 2) будет строиться рядом по тем же контрактам. Контракт байт в/байт из — автор считает простым. serial 45,1% / hid 10,3% строк | 2 сессии |
| 5 | `services.connectionPool.ComDataCollector` — **приоритет автора**. Сценарии живучести в `ComDataCollectorResilienceTest` (директива автора 2026-11-30: **цель — покрытие, не рефакторинг; падающий тест отключаем, баг НЕ фиксим**): **(1)** disconnect/replug ✅ зелёный; **(2)** исключение writeBytes — ⛔ Disabled: путь записи не защищён (pollCommands:319/poolRules:286 → run() без try-catch); **(3)** исключение логирования ✅ зелёный (ответ сохраняется, waiting сбрасывается); **(4)** исключение сохранения в storage ✅ зелёный, **документирован stall**: ранний return после ошибки addAnswer не сбрасывает waitingForAnswer → следующая отправка только через RESPONSE_TIMEOUT_MS 1.5с; **(5)** исключение в петле правил poolRules — ⛔ Disabled: правило через RuleStorage.registryRule, generateCommand кидает → поток умирает. **Найдено живьём**: незащищённый `collection.getCommand(clientId)` в sendOnce:423 кидает IndexOutOfBounds, если вкладка исчезла из state, а клиенты коллектора ещё живут (гонка закрытия вкладки) — кандидат в «молчаливые смерти». Замечание автора к poolRules: колбэки/листенеры регистрируются из другого потока (handleDataAvailableEvent finally → addDataListener, строка 198) — учесть при будущей защите. **Отложено (коммент автора)**: смена команды опроса на лету у работающего потока — тест добавить позже. Очередь следующих сценариев: смена команды на лету; `generateAnswerAndSend`/`Answerable`-устройства (петля «вопрос-ответ» с эмулятором); не-ASCII путь `sendOnce` (raw command через `NonAscii`); поток ответа правила `currentComRule.processResponse` → `updateState`; гонка `deviceAnswer` из FIXME (sendOnce vs saveReceivedByEvent, AtomicReference). **Очередь закрыта 2026-11-30**: 27 зелёных тестов в `ComDataCollectorAdditionalTest` покрывают смену команды, raw `NonAscii`, `Answerable`, `processResponse`→`updateState`, guard'ы `saveAndLogSome`, close/reopen порта, `notifyLogFileStarted` и переполнение буфера; гонка `deviceAnswer` остаётся в бэклоге как описательный FIXME (тест на неё не добавлен) | Несколько сессий, по плану автора |
| 6 | Протоколы без тестов — **приоритет от автора (2026-11-30)**: 1) ~~Dynament/Cubic/BeLead~~ ✅ (19/16/19) и ~~EctTc290~~ ✅ (12→15); 2) **камеры, скоро «из рук уйдут»: Boto, Testa, Binder** — максимум сил, ≥10–15 тестов на класс; 3) Edwards, Erstevak, Owon, Qdl80a, TT5166 — на усмотрение. **ДОКТРИНА: это фиксация текущего состояния** — что код делает сейчас, то и правильное поведение; найденные странности НЕ чинить, документировать тестами. BeLead — сенсора больше нет, тесты характеризационные | по приоритету автора |
| 7 | `web/*` контроллеры | `@WebMvcTest` в профилях srv-* | 1–2 сессии |
| 8 | `gui/*` (кроме mgstest) | Прямо не тестируем; выносим логику из окон в тестируемые классы (это уже Фаза 3) | — |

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

### 2.2 Удаление LoRa — 8 файлов

- [ ] `device/lora/**` (5), `device/LORADIF.java`, `device/protGpsTest/LoraMyGpsMessage.java`
- [ ] Зачистить `ProtocolsList` / реестры протоколов от lora-записей
- [ ] Проверить тесты и конфиги на lora-упоминания

### 2.3 BLE: схлопнуть дубли в один транспорт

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

- [ ] Выбрать/спроектировать единый BLE-стек (вопрос номер один: **Windows-поддержка** —
      bluez-dbus не работает на Windows; варианты: собственный мост, TC-мост через ESP32,
      WinRT-binder, JNA к winrt API — зафиксировать выбор в spi-arch-документации)
- [ ] Собрать скан + форму + связь в один модуль `services.transport.ble` по контракту
      `ComPort`/`HidPort` (scan/list/read/write), как сделано для serial и HID
- [ ] `ConnectionType.BLE` → `selectable = true`, панель в MainWindow по аналогии с HID
- [ ] Протоколы поверх BLE идут через общий транспорт, никаких своих стеков в `gui.devices.*`

### 2.4 Наращивание BLE (после консолидации)

- [ ] Опрос устройств по BLE как полноценный источник данных (не только эмулятор Kantser)
- [ ] Автоподключение/переподключение, статус соединения в панели вкладки
- [ ] Это будущий этап roadmap — после стабилизации транспорта описать его там отдельным этапом

---

## Фаза 3 — слои (медленное расчленение, ~1–2 месяца в фоне)

Цель: монолит → выраженные слои. Каждый шаг мал и защищён тестами из Фазы 1.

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

- [ ] **`AnswerSaverSync.doLog`** — файловый I/O из-под `synchronized` вынести в поток
      с `BlockingQueue` + троттлинг 100 мс. Готовый 4-шаговый план уже написан
      в FIXME на месте (AnswerSaverSync.java:83). После Фазы 1.2 №1 тесты лягут сюда
- [ ] **`ComDataCollector.deviceAnswer`** — гонка `volatile` read-modify-write:
      передавать как параметр или `AtomicReference` (ComDataCollector.java:66)
- [ ] **`MyProperties`** разделитель вкладок `", "` — экранирование значений
      (учитывать регресс #119: старое экранирование ломало чтение)
- [ ] `gui.devices.*` — при переносе в `protocols/` сразу оформлять каждый прибор
      как кандидата в плагин (изолированный, без обратных ссылок в gui)

Правило Фазы 3: один рефакторинг = один PR = зелёные тесты. Слои вводим сверху вниз:
сначала от gui отделяем логику, потом domain отдаляем от transport.

---

## Фаза 4 — плагинная архитектура (после слоёв)

> **Старт обсуждения — 2026-12-01** (вместе с чисткой архитектуры). Дизайн пишем с нуля
> в `spi-arch.md` — старый не существовал (см. Фаза 0).

Полный дизайн: восстановить [spi-arch.md] (см. Фаза 0). Суть из roadmap (этап 11):
host (слон) + SPI-jar + внешние `plugins/*.jar`, в т.ч. closed-source протоколы.
Не расширять `ProtocolsList` enum / `SomeDevice` под каждый новый прибор.

- [ ] `plugin-api` модуль: интерфейсы протокола (registry, parser, session) и окна
- [ ] Загрузчик плагинов из `plugins/` (ServiceLoader / собственный classloader)
- [ ] Первый пилот: один существующий протокол, вынесенный в плагин
- [ ] Второй пилот: окно/модуль как плагин (проверка, что «новые окна» тоже плагинуются)
- [ ] Документация для сторонних разработчиков протоколов

Зависимость: этапы 8–10 roadmap (WebUI, представления, about) могут идти параллельно
как потребители стабильных слоёв.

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
