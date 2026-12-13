# Backlog — подробности

> Подробности выполненных задач по сессиям. Краткий список — [backlog.md](backlog.md).
> Ниже — полные снапшоты старых документов на момент перехода (2026-12-10):
> пункт, помеченный в снапшоте как открытый `[ ]`, либо уже закрыт (см. backlog.md),
> либо перенесён в живой [todo.md](todo.md).

## 2026-12-10 — страница «О программе»

Диалог и `/about` берут заголовок, строку версии и три адреса из `AboutInfo`.
Пустая версия оставляет «Version 1.8.48». Меню веба: «Справка → О программе».

## 2026-12-10 — plugin-api отдельно

Восемь классов контракта переехали в `plugin-api/`. Ядро зависит от
`org.example:plugin-api:1.0.0` из `local-mvn/`. Семпл `arduino-diy`
компилируется только против этого jar. Пакет тот же: `org.example.plugins.api`.

## 2026-12-10 — страница расходомера

`Acu10fdController` (`/api/v1/acu`: snapshot, open/close, poll, чтения, сброс,
режим, ноль, поиск скорости, расчёт смеси, задание коэффициента) и страница
`/acu`. POST закрыт ролью ADMIN. Кнопка «Задать расход» на странице выключена:
в Swing у неё нет обработчика. Байты Modbus не менялись. Живой прибор не
подключался.

## 2026-12-12 — DI: CompositionRoot вместо синглтона MyProperties

`ApplicationGraph` переименован в `CompositionRoot` — честное имя для снимка
Spring-бинов в точке композиции. В рекорд добавлен `ProgramUpdater` (теперь
`@Service`, `MyProperties` внедряется конструктором).

`JmenuFile` вместо шести перегруженных конструкторов с fallback-логикой имеет
один конструктор `JmenuFile(CompositionRoot)`; поля раскладывает приватный
`applyRoot`. Методы рестарта `updateServices` + `updateUiServices` (12
параметров суммарно) заменены одним `updateRoot(newRoot)`. Окна сохраняют
явные конструкторы: меню подставляет бины из корня
(`new UpdateWindow(graph.properties(), graph.programUpdater())`).

Статический синглтон `MyProperties` удалён целиком: `INSTANCE`,
`getInstance()`, `restoreInstance()`, `destroy()`, синхронизация в
конструкторе; вызовы из `CompositionRoot.activateStatics()` и
`RestartCoordinator` сняты, `@Deprecated` убран. Потребители переведены на
явную передачу: коллекторы (Ble/Com/WebSocket) получают `MyProperties`
через конструктор от создаваемых Spring-сервисов, `DeviceAnswer` — через
4-арг конструктор от коллекторов, `Localization`/`BleTransportService`/
`HidDeviceScanner` — через `bind()`/`bindProperties()` из
`activateStatics()` (они статические и создаются до контекста).

Попутно: fallback версии «Version 1.8.48» в `AboutInfo` заменён на
`Implementation-Version` из манифеста jar; в surefire добавлены
`-javaagent` Mockito и byte-buddy — без них inline-mock-maker падал
«Could not self-attach» при параллельных сборках.


---

# Приложение А. Снапшот docs/todo.md (2026-12-10)

# TODO — путь слона: тесты → чистка → протоколы/слои → WebUI → GPS → плагины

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
**потом чистка**, затем **встроенные протоколы через новый контракт + нормальные
пакеты + проверка на железе + отвязка GUI от логики**, затем **WebUI**, затем
**GPS и личные задачи**, внешние плагины — последними. Порядок принципиален:
расчленять монолит без тестов — операция без анестезии; а WebUI поверх хаоса
в слоях только закрепит этот хаос.

Состояние проекта на старт (2026-11-29):
- ~467 главных классов, ~74 500 строк, 27 тестовых файлов (~225 `@Test`)
- Тесты покрывают в основном парсеры протоколов (`parsers.com.*`) и утилиты
- Сервисы, `device/`, `gui/`, `mgstest/` — **без тестов**
- JaCoCo не настроен (этап 7 roadmap)
- `spi-arch.md` (дизайн плагинов) **отсутствует**, хотя на него дважды ссылается roadmap

---

## Горячая очередь 2.0.1–2.0.2 (перенос 2.0.0 + BLE release, решение 2026-11-30)

> Только то, что реально мешает нормальной работе с протоколами. Полный план — ниже.
> Правило: один пункт = одна зелёная сборка; characterization-тесты больше не расширяем.
> 2.0.0 закрыто: тесты, чистка, DI, SPI-каркас, реестр протоколов, пакеты.
> Версия в pom — **2.0.2**; в неё входит release-сборка `ble-core`,
> последующая доводка слона и флаг нового контракта опроса (п.6).
>
> **Срез 2026-12-09:**
> закрыты **п.7** (нормальные пакеты: `transport/` наверху, `device/` →
> `protocols/device`, `utilites/` растворён в core/services, ArchUnit
> `coreIsPure` усилен правилом «настройки только через SettingsService») и
> **п.12** (BeLead: эмулятор до полной совместимости с официальной утилитой —
> живые данные 13 05, конфиг-цикл 13 10/12/11, 校零/校准 с физикой, тип газа
> CH4/C3H8/C4H10; EN-сборка утилиты; `belead_protocol.md`).
> **п.9 продвинут:** окно настроек полностью тонкое (все панели только через
> `SettingsService`) и продублировано в вебе — основные секции, обновления
> (read-only), экспериментальные (заглушка), **плагины** (таблица + вкл/выкл +
> «Добавить плагин (jar)» и в Swing и в Web), папка логов (список/очистка
> ADMIN/скачивание zip); офлайн-режим по умолчанию включён; порядок меню
> «Утилиты» — HID, BLE, Список команд; Grabber — заглушка «в разработке».
> Cubic обойдён стороной (решение автора 2026-12-09).
> **Срез 2026-12-10 (актуальное состояние):** HID и BLE полностью в вебе —
> список, монитор HEX-обмена и NUS-терминал; «Список команд» тоже в вебе
> (общий `CommandCatalogService`, страница `/commands`, Swing-окно тонкое);
> Swing-окна `HidDevWindow`, `HidDeviceMonitorWindow`, `BlueScanWindow` стали
> тонкими (логика в `HidLifecycleService`/`HidMonitorService`/
> `BleLifecycleService`/`BleTerminalService`), сессии общие для Swing и
> веба (один журнал/одно соединение на процесс). «Переадресация вкладок» тоже
> в вебе: общий `TabRedirectService`, страница `/tabRedirect`, REST
> `/api/v1/tabRedirect` (POST — ADMIN); по пути починена и покрыта тестами
> хрупкая связка «идентификатор ↔ вкладка» (обе карты `AnswerStorage`,
> сохранение в читаемые ключи, обработка несовпадения длин массивов).
> Полный прогон до выноса Vega: **1678 тестов, 0 падений, 0 ошибок, 6 skipped**; ArchUnit 7/7.
> Остаток п.9 — «Расходомер ACU10FD-MM». «Полиномы TC290» хрупкие:
> обмен с прибором покрыт characterization-тестами и в веб пока не переносится
> (сверка на живом TC290; эмулятор кривых — в конце файла, приборов будет несколько);
> пользовательские правила вынесены 2026-12-10 (`CustomRulesService`, тонкое
> Swing-окно, страница `/rules`). WebSocket (Vega) вынесен
> 2026-12-10 (`VegaConsoleService`, тонкое Swing-окно, страница `/vega`).
> Serial-трафик формально
> продублирован заглушкой в вебе (функционала нет ни в Swing, ни в вебе).
> **Открыто:** хвост п.6 (убрать глобальный legacy-путь после стабилизации),
> остаток п.9 (94 импорта протоколов в gui/ вне настроек, 14 файлов с
> MyProperties; HID/BLE/«Список команд»/«Переадресация вкладок» в веб закрыты
> 2026-12-10, там же формальная заглушка Serial-трафика и вынос WebSocket
> (Vega); остались прочие утилиты — чек-лист внутри п.9), затем WebUI.
>
> **Срез 2026-12-05:** п.1–5, 10 и 11 закрыты; логика окна настроек вынесена
> из Swing в `services/SettingsService`; БКМ-4 проверен на реальном порту
> `COM85` (`hw-check.md`). Открыты п.6–9 и доводка BLE (раздел 2.4).
>
> **Срез 2026-12-06:** в `ComDataCollector` добавлен флаг
> `-Delephant.protocol.contract=LEGACY|COMPARE|NEW`; каталог `MSK_MGU_UsbAdc10`
> добавлен к `BuiltInCatalogFactory`. С 2026-12-06 по умолчанию включён `NEW`
> (если каталога нет — автоматический откат на `LEGACY`).
> Нужна проверка `COMPARE`/`NEW` на Mipex2, MSK_MGU и БКМ-4 (только read-only).
>
> ### Передача на другой ПК — 2026-12-06 (2.0.2)
>
> **Сделано (пуш делает автор):** флаг нового контракта в `ComDataCollector`, каталог
> `MSK_MGU_UsbAdc10`, тесты parity/decode, `pom.xml` = **2.0.2**. Полный прогон:
> `mvn -o test` — 1235 тестов, 0 failures/errors, 4 skipped.
> Подробный план проверки — в `hw-check.md`, раздел «План проверки нового
> контракта — 2026-12-06».
>
> **Как запускать на другом ПК (VM options / `JAVA_TOOL_OPTIONS`):**
>
> ```
> -Delephant.protocol.contract=COMPARE   # сравнение, отправка старым путём
> -Delephant.protocol.contract=NEW       # отправка кадром каталога, разбор старый
> ```
>
> Без свойства работает `NEW`; для полного отката на старый путь —
> `-Delephant.protocol.contract=LEGACY`.
>
> **Чек-лист на железе:**
> - [x] Mipex2 (`Sens_Mipex2`): `COMPARE`, команда `F`; в логе `encode совпал`,
>       `decode ok channels=11`; при успехе — повтор в `NEW`.
>       ✅ проверено автором (2026-12-07/08: данные с прибора + golden-тесты).
> - [x] MSK_MGU (`MSK_MGU_UsbAdc10`): проверено 2026-12-06 в `COMPARE` и `NEW`;
>       `ginf`/`gcon`/`gdta` — encode совпал, decode ok 13/10/10; переподключение
>       и логирование проверены (`hw-check.md`).
> - [x] БКМ-4 (`COM85`): только `&A? &V? &S? &F? &G?`; `encode совпал` и
>       `decode ok channels=1`. Команды записи **не отправлять**.
>       ✅ проверено: 2026-12-06 read-only + `NEW` с записью `&G0/&G1`;
>       2026-12-08 автор подтвердил полную проверку прибора.
> - [x] ARD_MIPEX_EMU (`COM91`, 57600 8N1 `CR`): проверено 2026-12-08 в `NEW` —
>       `encode совпал` на всех командах сессии, `F` → `decode ok channels=11`;
>       юнит `m_term` выровнен с legacy (`°C`), `decode used` включится с новой
>       сборки; найден и исправлен матч контракта (`FMOD 0001` → `F`).
>       Кадры и выводы — `hw-check.md`.
> - [x] Каждую проверку записать в `hw-check.md`: порт, линия, режим, TX/RX,
>       строки `[contract:...]`, вывод «совпало/расходится». ✅
>       (`ARD_CUR_LOOP_METER` исключён из плана железа по решению автора
>       2026-12-08.)
>
> **Критерий закрытия п.6:** `COMPARE` даёт совпадение encode/decode на всех трёх
> приборах; после этого — решить, переводить ли разбор `DeviceAnswer` на
> `Codec.decode` (сейчас он намеренно старый).
> **Критерий п.8:** ✅ закрыт 2026-12-08 — реальные ответы Mipex2, MSK_MGU,
> БКМ-4, OWON, FEE и ARD_MIPEX_EMU зафиксированы в `hw-check.md`; регрессий
> старого пути нет.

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
      **Уточнение 2026-12-01:** «откат безопасен» = старт не падает; настройки,
      изменённые **после** миграции, живут только в v2 — при откате теряются
      (legacy-семя заморожено и не перезаписывается).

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
      **Ручная проверка:** ✅ 2026-12-01 пройдена автором:
      gui-only → srv-offline (RestartCoordinator снял бины, Tomcat 8075 +
      Hibernate/Hikari поднялись, 4.76 с) и обратно в gui-only (EPP снова
      исключил JPA, 0.18 с); MainWindow жив после двойного рестарта.
      Наблюдение (не блокер): рестарт идёт на EDT, UI замирает на ~5 с.

- [x] **4. DI-шов 2: убрать `SpringContextHolder`** ✅ ЗАКРЫТ 2026-12-01 (1–2 дня)
      Было ~15 вызовов `getBean` из `device`/`gui` и столько же `MyProperties.getInstance()`.
      Начинали с `AnswerStorage` в реестрах команд и GUI-окнах: передавать конструктором.
      `MainLeftPanelStateCollection` и `MyProperties` пока остаются статическими мостами.
      **До старта:** ✅ выполнено 2026-12-01 — ручной цикл рестарта профиля
      пройден (см. п.3), путь проверен.
      **Готово, когда:** в `device`/`gui` ноль `SpringContextHolder.getBean`, холдер удалён.
      **Готово:** все 16 вызовов заменены инъекцией; `SpringContextHolder.java` удалён,
      поиск по `src/` пуст. `AnswerStorage` и `GraphDataRepository` приходят конструкторами
      (`DeviceCommandRegistry`, реестры/парсеры протоколов, `MyUtilities`, коллекторы,
      `MainWindow`, `JmenuFile`, `ChartWindow`, `AnswerLoader`, `AnswerValidator`,
      `CommandsWindow`). При рестарте живые окна графиков получают новые бины через
      `JmenuFile.updateServices(...)`. No-arg перегрузки сохранены; `null` означает
      «без привязки серийник → вкладка». `MyProperties.getInstance()` остаётся
      отдельным legacy-мостом и сознательно не входит в этот шов.
      **Проверено:** targeted 85 тестов зелёные; `mvn -B verify` — 1155 тестов,
      0 failures/errors, 4 skipped; пробный цикл `gui-only → srv-offline → gui-only`
      на собранном билде — 3.9 с / 0.5 с, Tomcat 8075 и Hikari/Hibernate поднялись
      и корректно закрылись, без исключений. CI run #3 на коммите `f69f272`
      завершился `success` (подтверждено автором 2026-12-01).

- [x] **5. SPI-каркас + `spi-arch.md`** ✅ закрыт 2026-12-01; локальный
      `mvn -B verify`: 1164 теста, 0 failures/errors; CI run #5 `success`
      (подтверждено автором 2026-12-01). Следующий шаг — встроенные протоколы
      новым путём: Arduino, OWON, BKM4.
      Контракт `org.example.plugins.api`: `PluginCard` (`id`, `title`, `version`,
      `apiVersion`, `mainClass`, `channels`), `DeviceCatalog`, `Codec`, `Session`,
      `Transport`, `CommandSpec`, `ChannelSpec`, `PluginApiVersion`. Существующие
      7 файлов пересобраны на месте; `@DeviceProtocol` + `META-INF/services`
      из Решения 5 roadmap **не введены** (один реестр — синхронизация 2026-12-01).
      `PluginLoader` для каждого jar создаёт отдельный `PluginClassLoader`,
      проверяет `apiVersion`/`minHostVersion` и не роняет старт из-за битых jar.
      `spi-arch.md` фиксирует 4 запрета (Swing, Spring, порт/сокет, файл) и правило
      «ядро не импортирует классы протокола».
      **Проверено:** семпл `plugin-samples/arduino-diy` собран в
      `plugins/arduino-diy-1.0.3.jar` и через `PluginLoader` отдаёт каталог
      `ARDUINO_DIY` (1 команда, 2 канала); тесты на битых/чужих jar — зелёные.

- [x] **5a. Окно «Плагины»** ✅ 2026-12-01: меню **Настройки → Плагины**,
      таблица «Плагин / Версия / Описание / Состояние», включение и отключение
      без удаления jar. Состояние хранится в `config/plugins.properties` по `id`
      карточки и применяется при следующем запуске `PluginLoader`.
      Оформление таблиц вынесено в `StyledTableFactory`; его используют HID, BLE
      и окно «Плагины». Локальный `mvn -B verify`: 1164 теста, 0 failures/errors;
      CI run #6 `success`.

- [ ] **6. Встроенные протоколы через новый контракт** (2–3 дня)
      Первыми: Arduino (`ARD_CUR_LOOP_METER`, `ARD_FEE_BRD_METER`, `ARD_MIPEX_EMU`),
      OWON (`OWON_SPE3051`) и БКМ-4 (`BKM4`). Cubic **не** в первой очереди.
      Каждый прибор получает адаптер к `DeviceCatalog`/`Codec` (или `Session`, если
      такт многошаговый), но остаётся встроенным: внешний jar не обязателен.
      **Срез 2026-12-01:** `org.example.protocols.BuiltInProtocolFactory` создаёт
      все 27 встроенных протоколов; отдельного ручного enum больше нет.
      `BuiltInCatalogFactory` отдаёт `DeviceCatalog` (команды, каналы,
      `Codec.encode/decode`) для Arduino/OWON/БКМ-4 поверх их registry;
      parity-тесты с legacy зелёные.
      **Срез 2026-12-06 (2.0.2):** добавлен безопасный переключатель опроса.
      `ComDataCollector` читает `-Delephant.protocol.contract=LEGACY|COMPARE|NEW`
      (по умолчанию `NEW`): в `COMPARE` пишет в лог расхождения encode/decode
      со старым путём, в `NEW` отправляет кадр каталога только для уверенно
      распознанных команд, иначе откатывается на legacy. Каталог `MSK_MGU_UsbAdc10`
      добавлен для сегодняшней проверки (гинф/gcon/gdta). Разбор ответа переведён
      на `Codec.decode` для `Sens_Mipex2` и `БКМ-4` (`usesCatalogDecode=true`):
      значения и строка ответа берутся из каталога, при пустом decode — откат
      на legacy. Остальные каталоги пока разбираются старым путём.
      **Готово, когда:** запрос/ответ на N командах совпадает со старым реестром;
      прибор выбирается в GUI без нового `case`; старый путь можно включить флагом
      для сравнения. MSK_MGU проверен (2026-12-06, `COMPARE` + `NEW`).
      БКМ-4 проверен 2026-12-06 в `NEW`: `&V? &F? &G?` и запись `&G0/&G1`,
      encode/decode по 1 каналу. OWON_SPE3051 проверен 2026-12-07 на `COM89`
      (чтение, запись, лимиты, `OUTPut`). FEE-плата проверена 2026-12-07
      на `COM90` (`F`/`MMESU`/`CONC?`/`FPWR`/`GCOEF`; запись `FPWR`/`SLAS`/`SDAS`;
      `CONC?` без `PWR` исправлен).
      **Срез 2026-12-07:** каталоги есть у **всех 27** встроенных протоколов,
      `usesCatalogDecode=true` включён у всех. `ComDataCollector` поддерживает
      текстовые каналы (значение 0 + строка в unit) и пустые/`null` units;
      страховка сравнивает количество, значения и units с legacy и при
      расхождении откатывается. Каналы/группировка добавлены для Arduino,
      IGM10/11/12, TT5166, Boto, QDL80A, Edwards, DPS150, Erstevak, ECT_TC290,
      Dynament, BeLead, Cubic, SimpleHex, Demo, GPS, ESP Kantser, SPB STU MCPS.
      - Dynament (2026-12-07/08): фикс DLE-stuffing в полном live-кадре `getConc` (CRC по сырому кадру -> `unescapeFrame` -> parse payload); golden-тесты по реальным COM9 кадрам (no gas / после `setZero` / стаффинг в absorbance), фикстуры выровнены по длине.
      - ARD_MIPEX_EMU (2026-12-08): проверен на реальном `COM91` (`NEW`): `encode совпал`
        на всех командах, `F` → `decode ok channels=11`; юнит `m_term` выровнен с
        legacy (`°C`), матчеру контракта добавлена граница слова (`FMOD 0001` больше
        не матчится на `F`); golden-тест `decodeMipexEmuRealFrames`. `hw-check.md`.
      **Осталось:** после стабилизации убрать глобальный legacy-путь
      (`ARD_CUR_LOOP_METER` исключён из плана железа по решению автора 2026-12-08).

- [x] **7. Нормальные пакеты** ✅ ЗАКРЫТ 2026-12-09 (3 транша, 1318 тестов зелёные)
      `core/`, `transport/`, `protocols/`, `services/`, `gui/`, `web/`.
      Сначала инфраструктура (`command`, `command.normalizers`, `connect`, `api`),
      затем вендоры по одному: Arduino, OWON, БКМ-4, дальше остальные.
      **Срез 2026-12-01:** все `device.prot*` перенесены в `org.example.protocols.*`
      (Arduino/OWON/БКМ, IGM, Boto, Edwards, TT5166, GPS и остальные);
      `command`/`normalizers`/`connect` — в `org.example.protocols.*`.
      `MyUtilities.createDeviceByProtocol` больше не содержит `switch`: все
      протоколы идут через `BuiltInProtocolFactory`. Ручной enum `ProtocolsList`
      удалён; список и индексы теперь берутся из реестра.
      **Готово, когда:** остаются только `core/transport/services/gui/web`.
      ✅ Выполнено 2026-12-09 — монолитные `device/` и `utilites/` растворены
      (см. срез выше в этом пункте); остались `core/transport/services/gui/web`
      + `protocols/plugins` (по плану) и инфраструктурные `bootstrap/config`
      (Spring-клей, 3 класса — оставлены осознанно).
      **Срез 2026-12-09 (транши п.7, 1318 тестов зелёные):**
      - `services/transport` → верхнеуровневый **`transport/`** (ble/hid/serial,
        15 классов); `org.example.transport` добавлен в `scanBasePackages`
        (BleTransportService — @Service, ComPort/HidPort — @Component).
      - **`device/` расформирован**: интерфейсы SomeDevice/DeviceCommandRegistry/
        DeviceCommandListClass/ProtocolComPort/NonAscii/Answerable/
        SlaveAddressable/TemplatedAscii → **`protocols/device`** (по правилам
        ArchUnit `core` — чистый домен без зависимостей, а этим классам нужны
        protocols.command и services.pooling); мёртвый `device/LORADIF.java`
        (целиком закомментирован) удалён.
      - **`utilites/` расформирован** (23 класса): `properties` → services/properties,
        `update` + ProgramUpdater → services/update, `i18n` → services/i18n,
        MyUtilities → services/utilites, чистые утилиты (Constants, HexSequence,
        LittleEndianUtils, ListenerUtils, DeviceNameShortener, ParseException) →
        **`core/utilites`**; `AsciiBytes.strToByte` вынесена в ядро — этим снят
        нарушенный `coreIsPure` (core/curve тянул сервисный MyUtilities).
      - Тестовые пакеты перенесены зеркально; проверка «package == каталог» —
        0 несоответствий; stray-пакет `service` (LeftPanelServiceTest) влит в
        `services`.
      - Остаются: `core/transport/services/gui/web` + `protocols/plugins`
        (по плану) и инфраструктурные `bootstrap/config` (Spring-клей, 3 класса —
        оставлены осознанно).

- [x] **8. Проверка на железе** ✅ ЗАКРЫТ 2026-12-08
      Arduino, OWON и БКМ-4 на реальных портах: выбор прибора, опрос, команды,
      ответы, график и лог. Один прибор = отдельный чек-лист; фактические ответы
      фиксируются в `hw-check.md` или прямо в этом пункте.
      **Срез 2026-12-05:** ✅ БКМ-4 проверен на реальном `COM85` (MOXA UPort 8,
      9600 8N1): все read-only команды `&A? &V? &S? &F? &G?` отвечают, `&F?`
      стабилен, реальные кадры (`@S  500`, `@F   61`) разбираются; подробности —
      в `hw-check.md`. Команды записи не трогали, чтобы не менять стенд.
      **2026-12-06:** ✅ БКМ-4 в `NEW` — запросы `&V? &F? &G?` и запись
      `&G0/&G1` идут через каталог, decode по 1 каналу.
      **2026-12-07:** ✅ OWON SPE3051 проверен на `COM89` (115200 8N1):
      чтение, запись уставок/лимитов и `OUTPut`; исходное состояние восстановлено.
      **2026-12-07:** ✅ ARD_FEE_BRD_METER проверена на `COM90` (57600 8N1):
      `F`/`MMESU`/`CONC?`/`FPWR?`/`SREV?`/`SRAL?`/`%**`/`GCOEF`; запись
      `FPWR`; `SLAS`/`SDAS` реально менялись `200→10`/`10→20` и возвращены
      `200/10`. Состояние восстановлено.
      **2026-12-08:** ✅ ARD_MIPEX_EMU проверен на `COM91` (57600 8N1 `CR`)
      в `NEW`; `ARD_CUR_LOOP_METER` исключён из плана железа по решению автора.
      **Готово, когда:** реальные ответы совпадают с characterization; регрессий
      в старом пути нет. ✅ Выполнено — `hw-check.md`.

- [ ] **9. Отвязка GUI от логики** (2–3 дня)
      `gui/` только отображает: не импортирует конкретные классы протоколов,
      не строит кадры и не держит собственный список протоколов. Выбор протокола
      и команд — через `services`/реестр/каталог. `protocols/`, `transport/`,
      `services/` не импортируют `javax.swing`/`gui`.
      **Срез 2026-12-05:** сценарий настроек вынесен из Swing в
      `services/SettingsService` (`SettingsTabbedWindow` получает его через DI),
      сценарий вкладок/соединений — в `LeftPanelService`. Это первые шаги
      «gui только отображает».
      **Осталось:** в `gui/` ещё **94** импорта `org.example.protocols.*`
      и **14** файлов с `MyProperties`.
      **Готово, когда:** поиск по `gui/` не находит конкретных классов протоколов;
      новый протокол подключается без правки окна.
      **Продолжение п.9: «весь раздел настроек — тонкий + дублирован в HTML»**
      (план 2026-12-09):
      - [x] Основные настройки в вебе (server/polling/connections/log/debug/
            appearance) — сделано 2026-12-09; сверка со Swing-панелями
            выполнена, элементы GUI не потеряны (debug → только logLevel,
            pool → 3 поля polling, server → 5 полей).
      - [x] Updates в вебе — read-only: просмотр версий + проверка наличия.
            Токены/запись и самообновление из веба — НЕ делаем (решение автора).
      - [x] Экспериментальные настройки → заглушка в вебе ✅ 2026-12-09:
            страница `/settings/experimental` (`templates/settings/experimental.html`,
            «поле для будущих панелей») — веб-аналог пустого Swing-таббеда.
      - [x] Окно «Плагины» → веб ✅ 2026-12-09: `web/service/PluginsWebService`
            (web, не services — ArchUnit запрещает services → загрузчик плагинов;
            PluginManager создаётся на каждый запрос, как в Swing-окне),
            `PluginsController` (REST `/api/v1/plugins`: view + POST /state,
            роль ADMIN), страница `/plugins` (`templates/plugins/plugins.html`):
            таблица (плагин/файл/версия/описание/состояние), сводка
            «найдено/подключено/отключено/с проблемами», выбор строки радио-кнопкой,
            Включить/Отключить (сохраняется в config/plugins.properties,
            применяется после перезапуска). Меню: Система → Плагины.
      - [x] «Добавить плагин» (GUI + Web) ✅ 2026-12-09: `PluginManager.installJar`
            — валидация имени (только .jar, путь обрезается), копия через
            `.part`-стейджинг (обрыв загрузки не оставляет битый jar),
            перезапись существующего запрещена; Swing: кнопка + JFileChooser
            (`PluginManagerWindow.addPluginJar`), Web: POST `/api/v1/plugins/upload`
            (multipart, ADMIN) + кнопка на странице; лимиты
            `spring.servlet.multipart.*` подняты до 50 МБ. Тесты
            `PluginManagerInstallTest` (5). Раздел плагины ЗАВЕРШЁН.
      - [~] Раздел «Утилиты» → веб (по одной утилите, порядок по ценности;
            «График» и «Карта сигнала» уже в вебе):
            порядок меню «Утилиты» в Swing — HID-устройства, BLE-устройства,
            Список команд, Serial-трафик, Переадресация вкладок, WebSocket
            (Vega), Пользовательские правила, Полиномы TC290,
            Расходомер ACU10FD-MM.
            Срез 2026-12-09: Serial-трафик (Grabber) заменён окном-заглушкой
            «в разработке» (GrabberWindow больше не открывается из меню).
            Срез 2026-12-10: в вебе пункт продублирован честной страницей-
            заглушкой (формальный перенос без функционала, см. ниже).
            - [x] HID-устройства + HID-монитор → веб ✅ 2026-12-10 (детали ниже).
            - [x] BLE-устройства + NUS-терминал → веб ✅ 2026-12-10 (детали ниже).
            - [x] «Список команд» → веб ✅ 2026-12-10: выдача «протокол →
                  команды (id/подпись)» вынесена из `CommandsWindow` в
                  `CommandCatalogService` (`services/uiagnistic`, поверх
                  `BuiltInCatalogFactory`, legacy-фолбэк на
                  `BuiltInProtocolFactory`/`SomeDevice`); Swing-окно стало
                  тонким, сервис прокинут через `ApplicationGraph`/`Main`/
                  `MainWindow`/`JmenuFile`; веб: `CommandController`
                  (`/api/v1/commands`, `/protocols`), страница `/commands`
                  (`templates/commands/commands.html`) и пункт меню
                  «Утилиты → Список команд». Read-only, без железа. Тесты:
                  `CommandCatalogServiceTest` (6), `CommandControllerTest` (3).
            - [x] Serial-трафик (Grabber) → веб ✅ 2026-12-10 (формально):
                  в Swing пункт уже открывает окно-заглушку «в разработке»,
                  поэтому в вебе добавлена страница `/serialTraffic`
                  (`templates/serial/serialTraffic.html`) и пункт меню
                  «Утилиты → Serial-трафик». Функциональности нет ни в Swing,
                  ни в вебе, API не создавался — страница только честно
                  сообщает статус. Когда появится захват/просмотр трафика,
                  она станет его веб-версией. Тест:
                  `SerialTrafficPageControllerTest` (1).
            - [x] «Переадресация вкладок» → веб ✅ 2026-12-10:
                  сценарий связок «идентификатор устройства ↔ вкладка» вынесен
                  в `TabRedirectService` (`services/uiagnistic`) поверх
                  `AnswerStorage`/`MyProperties`; Swing-окно `TabMarkersSettings`
                  стало тонким. Веб: `TabRedirectController`
                  (`GET/POST /api/v1/tabRedirect`, `POST /remove`, `POST /clear`;
                  изменения — только ADMIN), страница `/tabRedirect`
                  (`templates/tabRedirect/tabRedirect.html`) и пункт меню
                  «Утилиты → Переадресация вкладок». По пути починено и покрыто
                  тестами хрупкое ядро: `AnswerStorage` ведёт обе карты
                  (`ident→clientId` и `clientId→ident`), повторная привязка
                  снимает устаревшую обратную, удаление вкладки чистит обе
                  стороны, неизвестный ident возвращает `null`; сохранение идёт
                  в те же ключи (`clientAssociationMarkers`/`clientAssociationID`),
                  что и чтение; загрузка обрабатывает общую часть массивов при
                  несовпадении длин и пропускает пустые ident.
                  Тесты: `TabRedirectServiceTest` (12), `TabRedirectControllerTest` (9),
                  `TabRedirectPageControllerTest` (4),
                  `TabRedirectPersistenceTest` (3, сквозной save→reload), плюс
                  расширенные `AnswerStorageTest`/`MyPropertiesAdditionalTest`/
                  `MyPropertiesSettingsLoaderAdditionalTest`.
            - [x] WebSocket (Vega) (`WebSocketWindow`) → веб ✅ 2026-12-10:
                  сценарий (соединение, auth/шлюзы/устройства, добавление OTAA/ABP,
                  удаление, журнал) вынесен в `VegaConsoleService`. Swing-окно
                  стало тонким. Веб: `VegaController` (`/api/v1/vega/**`, POST —
                  ADMIN), страница `/vega`, пункт меню «Утилиты → WebSocket (Vega)».
                  Сессия одна на процесс. В таблицу устройств группа пишется
                  отдельной колонкой (раньше класс попадал в колонку Group).
                  `delete_devices_req` уходит настоящим JSON (раньше `asText()`
                  отправлял пустую строку). Тесты: `VegaConsoleServiceTest`,
                  `VegaControllerTest`, `VegaPageControllerTest`.
            - [x] Пользовательские правила (`RuleManagmentDialog`) → веб ✅ 2026-12-10:
                  сценарий шаблонов, полей, создания, списка и связок вынесен в
                  `CustomRulesService`. Swing-окно тонкое, кнопка «Обновить окно»
                  обновляет списки. Веб: `CustomRulesController`
                  (`/api/v1/rules`, POST — ADMIN), страница `/rules`.
                  `RuleFactory` для аннотации `INT` и java-типа `long` (интервал
                  OWON) передаёт `long`, иначе reflection не вызывает конструктор.
                  Список вкладок больше не копит дубли при каждом обновлении.
                  Тесты: `CustomRulesServiceTest`, `CustomRulesControllerTest`,
                  `CustomRulesPageControllerTest`, плюс `RuleFactoryTest` на long.
            - [ ] Полиномы TC290 (`CurveHandlerWindow`) — хрупкое, в веб пока не
                  переносится (2026-12-10). В заголовке окна и в меню есть пометка.
                  Обмен с прибором не менялся: `CR` у опроса и `LF` у записи,
                  склейка двух `*IDN?`, терминатор `(0, 0)` дописывается в тот же
                  список, `CRVHDR` после точек, коэффициент `1`, адреса 21–64.
                  Тест: `CurveDeviceCommanderCharacterizationTest`. Перенос после
                  сверки на живом TC290. Эмулятор кривых — не следующий шаг:
                  таких приборов будет несколько, пункт стоит в конце файла.
            - [ ] **Следующая цель: расходомер ACU10FD-MM (`Acu10fdWindow`) → веб.**
                  Прибор есть, сверка будет на нём. Кадры и журнал уже в
                  `Acu10fdFramesTest`. Перед переносом обмен командира зафиксирован
                  `Acu10fsCommanderCharacterizationTest` (регистры, CRC, занятость,
                  автопоиск скорости восстанавливает бод). Протокол не менять.
                  Вынос сценария начат (2026-12-10): командир и таблица газов в
                  `org.example.protocols.acu10fd`, формула в `AcuGasMix`, сценарий
                  в `Acu10fdService`, Swing-окно тонкое. Страница веб ещё не сделана.
      - [x] HID-устройства (окно списка HID) → веб ✅ 2026-12-09:
            список/фильтр VID:PID/карточка устройства вынесены в
            `HidLifecycleService` (`scan`, `info`, `findDevice`); Swing-окно
            `HidDevWindow` стало тонким и больше не сканирует hid4java напрямую;
            веб: `HidController` (`/api/v1/hid/devices`, `/devices/info`),
            страница `/hid` (`templates/hid/hid.html`) и пункт меню
            «Утилиты → HID-устройства».
      - [x] HID-монитор (обмен HEX-командами) → веб ✅ 2026-12-10:
            вся логика (открытие/закрытие, разбор HEX/Report ID/pad, обмен,
            буфер TX/RX с `seq`, ошибки) вынесена в `HidMonitorService`;
            Swing-окно `HidDeviceMonitorWindow` стало тонким, `HidDevWindow`
            открывает устройство через сервис. Веб: `/api/v1/hid/monitor`
            (`open|close|send|lines|clear`), панель «HID-монитор» на `/hid`
            (HEX-команда, опции Report ID/pad/таймаут, журнал с поллингом
            `lines?since=seq`). POST монитора — ADMIN.
      - [x] BLE-устройства (окно скана/списка BLE) → веб ✅ 2026-12-09:
            адаптер/скан/список и ручной NUS-терминал вынесены в сервисы
            (`BleLifecycleService.scanResults/stopScan/version`,
            `BleTerminalService` — одно активное соединение, буфер RX с `seq`,
            история команд); веб: `BleController` (`/api/v1/ble/status|devices|
            scan|connect|send|terminal`), страница `/ble`
            (`templates/ble/ble.html`) и пункт меню «Утилиты → BLE-устройства».
            Приём терминала — поллингом `/terminal?since=seq` (без отдельного
            канала событий); подключение в фоне, устаревшие линки закрываются.
            Тесты: `BleLifecycleServiceTest`, `BleTerminalServiceTest`,
            `BleControllerTest`.
      - [x] Тонкие Swing-вьюхи BLE/HID ✅ 2026-12-10: `BlueScanWindow` больше
            не создаёт `BleTransportService`/`BleLink` — только
            `BleLifecycleService` (скан, адаптеры) и `BleTerminalService`
            (connect/send/журнал, push-строки); `HidDeviceMonitorWindow` —
            только `HidMonitorService`; `HidDevWindow` открывает устройство
            через сервис. Сервисы прокинуты через
            `ApplicationGraph`/`Main`/`MainWindow`/`JmenuFile`, при рестарте
            профиля меню получает новые экземпляры.
      - [x] Гармонизация меню Web ↔ Swing ✅ 2026-12-09: шапка веба приведена
            к разделам Swing («Настройки», «Представления», «Утилиты»); настройки
            и плагины вынесены из «Системы» в «Настройки», убраны мёртвые ссылки
            (`/resources`, `/info`, `/scheme`, `/connectionCheck`, «Поддерживаемые
            устройства»); «Карта сигнала» оставлена пунктом в «Утилитах». Остальные
            разделы Swing (панели управления, система, справка) — по шагам.
      **Срез 2026-12-09 (настройки = тонкие в Swing, дубль в Web):**
      ревизия `gui/settings` показала, что окно настроек уже тонкое — все 7 панелей
      ходят только через `services/SettingsService` (0 обращений к MyProperties).
      Сделан веб-дубль: `web/controller/SettingsController` (REST `/api/v1/settings`:
      server/polling/log/appearance/connections/loglevel; updates — read-only:
      версия + проверка наличия, токены и сохранение из веба запрещены),
      `LogsController` (`/api/v1/logs`: files/clear/download-zip) и страница
      `/settings` (`templates/settings/settings.html`, меню «Система → Настройки»).
      Сервис `LogFolderService` (services/loggers): список/очистка/zip папки `logs`
      (занятые приложением файлы пропускаются). SecurityConfig: очистка логов —
      роль ADMIN. ArchUnit: `gui.settings..` и `web..` не трогают `services.properties`
      напрямую (TerminalController отцеплён от MyProperties). Тесты: 1322 зелёные.
      **Доработка по отзыву (веб-настройки):** секция «Соединения» получила
      состояние библиотек (BLE-ядро: loaded/backend через describeCoreState,
      hidapi-версия — та же логика, что в Swing-панели; вынесено в
      `SettingsService.bleState()/hidState()`); тема оформления — выпадающим
      списком (`AppTheme` перенесён `gui.theme` → `services.settings`, чтобы
      web мог видеть список тем без зависимости от gui); фикс CSS: нижняя
      панель статуса больше не перекрывает меню (footer z-index 500 < header
      1000, body padding-bottom 64px).

- [x] **10. Удалить старый реестр** ✅ 2026-12-02
      `switch` в `MyUtilities.createDeviceByProtocol` и enum `ProtocolsList`
      удалены. Все протоколы идут через `BuiltInProtocolFactory`; GUI и
      конфигурация получают список/индексы из реестра. Версия в `pom.xml` —
      **2.0.1** (актуализировано 2026-12-05).
      **Проверено 2026-12-02:** `mvn -B verify` — 1171 тест, 0 ошибок; CI `success`.

- [x] **11. BLE runtime: release-сборка `ble-core`** ✅ 2026-12-04
      `blecore_winrt.dll` пересобран в Release; `ble-core-0.4.0.jar` собран заново
      и подключён в project-local Maven (`local-mvn/io/blecore/ble-core/0.4.0`).
      Старый debug-DLL больше не используется. Проверка на реальном BLE-железе —
      отдельный smoke.

- [x] **12. Эмулятор BeLead** ✅ ЗАКРЫТ 2026-12-08
      Создан 2026-12-07, доведён 2026-12-08 до полной совместимости с
      официальной утилитой SomeProgramm (декомпиляция, EN-сборка exe):
      опрос `13 05` (DAT 55, payload 48), конфиг-цикл `13 10/12/11`
      (DAT 153 = struct SensorConfig 146 Б), записи ACK, 校零/校准 меняют
      концентрацию, тип газа CH4/C3H8/C4H10 с заводскими коэффициентами.
      Панель управления слона (чтение конфига, ноль/калибровка, живой опрос),
      команды реестра `readLive`/`readConfig`/`configEnter`/`configExit`.
      Написание конфигурации в сенсор из панели — опциональное продолжение.
      Подробности: `belead_protocol.md`, `hw-check.md`.
      Панель `gui/devices/belead/emulation` + модель/ответчик/сборщик кадров/COM-транспорт
      в `protocols/devices/belead/emulation`. Меню: «BeLead → Панель эмуляции».
      `getAllData` умеет 20 байт payload (кадр 27 — как у прибора) и 32 байта
      (кадр 39 — как ждёт `BeLeadCommandRegistry`), переключатель в панели.
      Кадр запроса хоста фиксирован — 17 байт; CS хоста намеренно не проверяется,
      чтобы принимать официальную программу с иным расчётом. Есть ручной hex-ответ,
      ACK/NAK и лог RX/TX.
      **Готово, когда:** официальная BeLead подключается и опрашивает эмулятор
      (`getAllData`/`getSimpleData`/`setZero`/`setConc`), а приложение в `NEW`
      разбирает ответы и значения совпадают с состоянием эмулятора.
      **Тесты:** `BeLeadResponderTest`.
      **Срез 2026-12-08:** официальная утилита SomeProgramm декомпилирована и
      переведена (EN-сборка `SomeProgramm_EN_V1.0.5.4.exe`, пароль jla1);
      её реальный протокол реализован в эмуляторе: опрос `13 05` → DAT 55
      (payload 48, little-endian), конфиг-цикл `13 10` (ACK) → `13 12`
      (DAT 153, struct SensorConfig 146 Б, fireware ≥ 150) → `13 11` (ACK),
      записи ACK; длинный 301-байтный кадр записи собирает
      `BeLeadRequestAssembler`; DLE-стаффинг выключен по умолчанию (документ
      и реальный датчик его не используют). Подробности и раскладки —
      `belead_protocol.md`. Линия утилиты и датчика — **38400 8N1**
      (дефолты слона исправлены с 57600).
      **2026-12-08 (вечер):** физика калибровок (校零 → конц. 0, 校准 →
      введённое значение); тип газа CH4/C3H8/C4H10 (селектор в панели
      эмуляции + GasType в конфиге + заводские коэффициенты a*/n*/SP* из
      утилиты); новые команды реестра `readLive` (05, DAT 55, 11 каналов),
      `readConfig` (12, DAT 153, 40 каналов SensorConfig), `configEnter`/
      `configExit` (10/11, ACK); каналы `bl_live_*` в каталоге; панель
      **BeLead → Панель управления** (чтение конфигурации, ноль/калибровка,
      живой опрос 13 05) — лёгкий аналог официальной утилиты.
---

## Путь к сложным плагинам — 2 дня (приоритет, решение 2026-12-09)

> Цель: через пару дней писать «хорошие и сложные» плагины. Инфраструктура
> загрузки готова и проверена (сэмпл `arduino-diy-1.0.3.jar` грузится, совместим,
> состояние сохраняется); контракт API — `plugins/api` v1.0.0 (PluginCard,
> DeviceCatalog, CommandSpec/ChannelSpec, Codec, Session, Transport).
> Слабое место: плагин собирается против **всего host-jar**, а не против
> компактного API-артефакта (осознанная отсрочка п.7 — теперь п.7 закрыт,
> контракт стабилен, пора выносить).

- [ ] **День 1. Вынести `plugin-api` в отдельный артефакт** (закрывает хвост
      «Что не входит в эту версию» из spi-arch.md):
      Maven-модуль/артефакт `plugin-api` = 8 классов из `plugins/api`
      (PluginCard, PluginApiVersion, DeviceCatalog, CommandSpec, ChannelSpec,
      Codec, Session, Transport); хост зависит от артефакта, артефакт кладётся
      в `local-mvn` (рядом с ble-core); сэмпл arduino-diy пересобирается только
      против plugin-api; собрать Recipe/README «как собрать сложный плагин»
      (build.cmd/sh, структура jar, ServiceLoader-регистрация).
- [ ] **День 2. Первый сложный плагин** под реальную задачу (кандидат — новый
      протокол с многошаговым опросом: catalog + Session.poll(Transport)):
      писать против чистого API, обнаруженные дыры контракта закрывать
      **аддитивно** (мажор 1.0 не поднимать).
- [ ] **Не блокирует плагины, закрывать параллельно/после:**
      - хвост п.6 (убрать legacy-путь) — делать **после** подтверждения первого
        сложного плагина в `NEW` (плагины ходят только по новому контракту);
      - остаток п.9 (94 импорта, 14 MyProperties, утилиты/HID/BLE в веб) —
        про WebUI-ползоту, не про плагины;
      - WebUI (этап 8 roadmap) — параллельная линия;
      - Этап 12 roadmap (GPS и личные протоколы) — как только появятся
        сложные плагины, часть личных протоколов переедет в jar.
- [ ] spi-arch.md: убрать пункт «вынос plugin-api» из «не входит в эту версию»,
      задокументировать артефакт и сборку сложных плагинов.

---

**После 2.0.1, по порядку:**
1. **WebUI** (этап 8 roadmap): графики, команды, состояние — на стабильных сервисах.
2. **GPS и личные протоколы**: `GPS_Loger`, `LORADIF`, `protGpsTest` и остальное,
   что нужно автору; без расползания на все приборы сразу.
1. **WebUI** (этап 8 roadmap): графики, команды, состояние — на стабильных сервисах.
2. **GPS и личные протоколы**: `GPS_Loger`, `LORADIF`, `protGpsTest` и остальное,
   что нужно автору; без расползания на все приборы сразу.
3. **Внешние плагины**: контракт стабилизирован (п.7 закрыт) — см. блок
   «Путь к сложным плагинам — 2 дня» выше (вынос plugin-api, первый сложный
   плагин). Cubic — один из кандидатов, но не условие и не первый шаг.

**Не сейчас**, чтобы не расползлось: BLE-стек и Windows (Фаза 2.3), `AnswerSaverSync` /
`ComDataCollector`, массовый перенос `gui.devices.*`.

---

## Фаза 0 — ✅ закрыта 2026-11-30 / 12-01

Инвентаризация TODO/FIXME и аудита тестов ✅; план составлен ✅;
картография чистки (mgstest 85 ф., LoRa 9, BLE-дубли) ✅;
`spi-arch.md` — решено не восстанавливать, написать с нуля при обсуждении plugin API
✅ создан 2026-12-01 вместе с SPI-каркасом;
гигиена выжившего кода ✅; лицензия ✅ — CC BY-NC 4.0 продублирована в `LICENSE`
в корне репозитория (канонический текст — по ссылке внутри файла).

## Фаза 1 — автотесты ✅ ЗАВЕРШЕНА 2026-11-30 / 12-01

Страховочная сетка перед рефакторингом. Критерий (сервисный слой ≥70%, все
выжившие парсеры покрыты) выполнен.

**Итог:** старт 332 теста / 11,8% строк → **1163 теста, 0 падений / 31,4% строк
(35,2% веток, 31,0% инструкций)**. Сервисный слой 13% → 82%.
**Актуальный полный прогон 2026-12-01:** 1164 теста, 0 падений, 4 skipped
(после фиксов бэклога №13–22, 27–31, 36, 41; `mvn -DskipTests package` — BUILD SUCCESS).
Независимый контрольный прогон 2026-12-01 (вечер, до CI): **1155 тестов, 0 падений,
4 skipped, BUILD SUCCESS, 2:10** — расхождение −9 объяснимо поздними коммитами
`fix: foundet bugs`; канонической считается цифра зелёного прогона на текущем HEAD.
Инфраструктура: JaCoCo подключён (в surefire НЕ трогать `@{argLine}`), тесты
перенесены из default-package в зеркальные пакеты. Прогоны 1–35 — полная
история в git-версиях этого файла.

**Что покрыто (тезисы):**
- сервисное ядро: AnswerStorage, AnswerSaverSync (+ асинхронный лог после Фазы 3),
  PollingService, PortLifecycleService, ConnectionSettingsService + live-сценарии
  ComDataCollector (смена команды на лету, NonAscii, Answerable, close/reopen,
  гонка deviceAnswer — закрыта, баг №14);
- MyProperties: round-trip вкладок + v2-формат настроек;
- транспорты: serial/hid-обвязки на моках; эмуляторы и серийные сервисы камер
  (Boto, Qdl80a, TT5166, Bkm4, Edwards, Fnirsi) без настоящих портов;
- протоколы, покрытые в Фазе 1 (исторический порядок тестов, не очередь разработки):
  Dynament/Cubic/BeLead/EctTc290 → камеры
  Boto800/Testa/Binder → Owon/Qdl80a/Edwards/Erstevak/TT5166; плюс Igm-семья,
  WegaWan, SPbSTuMcps, MguUsbAdc10 (characterization);
- web-контроллеры 98,7%; BLE — ручной smoke (`BleStackSmokeTest -Dble.smoke=true`).
- ДОКТРИНА characterization сохраняется: падающий тест отключаем, баг — в бэклог.

**Путь к ≥40% (вердикт):** комфортный потолок без насилия над GUI ~30–33%
(достигнут); амбициозный ~35–39% — responder/сервисы `gui/devices`,
ProgramUpdater, моки `transport/ble`, хвосты `utilites`. 40% как самоцель
не оправдан: потребует Swing-окон (~19K строк), которые в Фазах 3/4 выносятся
в плагины. Свободные ниши: control-панели `gui/devices` (0%), `transport/ble`,
`GPS_Loger` (будет переделан), `boto800.tcp.emulation` (не доделан, исключён).

### Баг-бэклог (найдено characterization-тестами; все пункты закрыты 2026-12-01)

Легенда: ✅ исправлено, ⬜ не исправлено / characterization.

1. ✅ `MainLeftPanelState.setVisibleName` — имя прибора молча режется до 5 символов —
   ✅ ИСПРАВЛЕНО 2026-12-01: лимит данных 5 → 50 (`DEVICE_NAME_LIMIT`), для ВЫВОДА во вкладки
   добавлен `DeviceNameShortener` (первые 3 + … + последние 2), лимит вывода — v2-настройка
   `tabNameLimit` (по умолчанию 8, зажим 6..64). Вторая голова (MainWindow.updateDevName
   не пускал длинные имена в заголовок вкладки) закрыта тем же сервисом
   (DeviceNameShortenerTest, MyPropertiesTabNameLimitTest)
2. ✅ `FnirsiDps150CommandRegistry.parseDumpResponse` — `length` 139 = `(byte)-113`, `copyOfRange(4, 4 + length)` кидает
   `IllegalArgumentException`: **команда getDump (дамп настроек) не работает никогда** —
   ✅ ИСПРАВЛЕНО 2026-12-01: `(length & 0xFF)` (FnirsiDps150CommandRegistryTest)
3. ✅ `Igm10AsciiCommandRegistry.parseFCmd` / `Dvk4rdCommandRegistry.parseFResponse` — ERR-маркеры (`-99.99`, `n(ERR)`)
   писались в `AnswerValues`, но функция возвращала `null` — маркеры до вызывающего кода не доезжали —
   ✅ ИСПРАВЛЕНО 2026-12-01: ERR-ветки возвращают `answerValues` (Igm10AsciiCommandRegistryTest, Dvk4rdCommandRegistryTest)
4. ✅ `Dvk4rdCommandRegistry.parseFResponse` — поле `[37..41)` вычислялось, но `addValue` для него не было (терялось) —
   ✅ ИСПРАВЛЕНО 2026-12-01: поле добавляется в ответ (`" Units"`), размер `AnswerValues` 10 → 11, индексы сдвинуты
   (Dvk4rdCommandRegistryTest)
5. ✅ `EctTc290CommandRegistry` — direct-команды («CRDG? » с пробелом) **недостижимы через getCommand**:
   TrimNormalizer подрезает ключ поиска и возвращает broadcast-команду —
   ✅ ИСПРАВЛЕНО 2026-12-01: `getCommand` ищет точный ключ перед нормализацией; добавлены нормализаторы
   `KRDG`/`SRDG`; `PrefixCutNormalizer` сохраняет значимый хвостовой пробел префиксного ключа
   (EctTc290CommandRegistryTest)
6. ✅ `EctTc290CommandRegistry.parseXrdgBroadcast` — битое поле В СЕРЕДИНЕ ответа кидало `NullPointerException`
   (после `answerValues = null` цикл продолжался); хвостовое битое поле — null —
   ✅ ИСПРАВЛЕНО 2026-12-01: `break` после обнуления в broadcast-парсерах (EctTc290CommandRegistryTest)
7. ✅ `EctTc290CommandRegistry.createSrdgDirect` — SRDG? N парсится KRDG-парсером: единицы « °K» вместо « Units» —
   ✅ ИСПРАВЛЕНО 2026-12-01: createSrdgDirect переведён на `parseSrdgDirect` (EctTc290CommandRegistryTest)
8. ✅ `CubicCommandRegistry.extractNumericVersion` — «V2.1.5» -> **2.15** (комментарий в коде обещает 2.1;
   вторая точка не обрывает разбор) —
   ✅ ИСПРАВЛЕНО 2026-12-01: вторая точка/нецифровой символ обрывает разбор (CubicCommandRegistryTest)
9. ✅ `pom.xml` — **spring-websocket 6.2.19 при spring-core 7.0.8**: `WebSocketClient` 6.2 тянет `ListenableFuture`,
   удалённый из Framework 7 — интерфейс не грузился (`NoClassDefFoundError`) — ✅ ИСПРАВЛЕНО 2026-11-30: 7.0.8
   (это зависимость, не поведенческий баг — WebSocket-режим был сломан в рантайме)
10. ✅ `BinderCommandRegistry.isWriteAck` — сравнивал младший байт регистра (`reply[3]&0xFF`) с ПОЛНЫМ номером
    регистра (0x1581/0x158B > 255) — **проверка эха записи всегда false** —
    ✅ ИСПРАВЛЕНО 2026-12-01: сравнение с `(register & 0xFF)` (BinderCommandRegistryTest)
11. ✅ Уточнение бага №5: у EctTc290 direct-парсер недостижим даже через адресный запрос —
    `getCommand("@01CRDG? 1")` сваливался в broadcast `CRDG?`, `getCommand("@01KRDG? 1")` — null —
    ✅ ИСПРАВЛЕНО 2026-12-01: точный lookup + нормализаторы KRDG/SRDG + сохранение префиксного ключа
    (EctTc290CommandRegistryTest)
12. ✅ `OwonVoltLinearRule` / `OwonVoltSinusRule`: `generateCommand` дописывал «1310»
    вместо CR/LF — `StringBuilder.append(byte)` разрешался в `append(int)` —
    ✅ ИСПРАВЛЕНО 2026-12-01: append как `(char)(b & 0xFF)` (ComRuleImplementationsTest)
13. ✅ `ParamMetadata.fromClass` молча пропускал неаннотированные параметры конструктора,
    из-за чего `RuleFactory.createRule` передавал меньше аргументов и падал с
    IllegalArgumentException; фабрика всегда брала `getDeclaredConstructors()[0]`.
    ✅ ИСПРАВЛЕНО 2026-12-01: общий `ParamMetadata.selectConstructor` предпочитает
    полностью аннотированный конструктор; неаннотированный параметр даёт понятную
    ошибку с номером/типом (RuleFactoryTest)
14. ✅ `ComDataCollector.deviceAnswer` — `volatile`-поле читалось заново на каждой
    строке `saveReceivedByEvent`; если `sendOnce` подменял его посреди метода,
    часть полей оставалась в старом объекте, а в `AnswerStorage` сохранялся
    новый, неполный.
    ✅ ИСПРАВЛЕНО 2026-12-01: ссылка фиксируется в локальной переменной один раз,
    все записи идут в один и тот же `DeviceAnswer`
    (ComDataCollectorAdditionalTest)
15. ✅ `EdwardsD397CommandRegistry.parseSimpleControlResponse` — чистый ACK `*C904 1` /
    `=C904 1` ВСЕГДА давал `-1` и юнит `error`: `cleanResponse` снимает префикс `*C`/`=C`,
    а парсер проверял `startsWith("*C") || startsWith("=C")` уже по очищенной строке.
    ✅ ИСПРАВЛЕНО 2026-12-01: ACK проверяется по сырому ответу до `cleanResponse`,
    также принимаются `=C`, `OK` и `1` (EdwardsD397RegistryAdditionalTest)
16. ✅ `OwonSpe3051CommandRegistry` — билдеры `OUTPut`/`VOLT`/`CURR` умели Boolean/Number
    и строки с запятой, но `ArgumentDescriptor` пускал только `String ON/OFF/1/0`
    или `Number`: реальные сценарии (`true`, `7`, `"12,5"`) падали с
    IllegalArgumentException до вызова билдера.
    ✅ ИСПРАВЛЕНО 2026-12-01: валидаторы `OUTPut` и числовых уставок принимают
    Boolean/Number/строку (в т.ч. с запятой), диапазоны сохранены
    (OwonSpe3051RegistryCharacterizationTest)
17. ✅ `TT5166CommandRegistry` — сеттеры (`setConstTemp`, `setConstHum`, градиенты)
    объявляли `val -> true` и приводили аргумент к `Float`: `Integer`/`Double`/строка
    давали `ClassCastException`; значения >3276.8 тихо переполняли `short`.
    ✅ ИСПРАВЛЕНО 2026-12-01: аргументы принимают Number/строку (в т.ч. с запятой),
    значение проверяется по диапазону `short` до сборки кадра; оболочка `TT5166`
    также отклоняет переполнение (TT5166RegistryAdditionalTest)
18. ✅ `ReleaseParser.parseSingle` читал `assets[0].name`, но создавал `Release` только
    из трёх аргументов: имя файла релиза терялось, `resolveFileName()` вынужден
    был выводить его из URL или версии (`Elephant-Monitor-<version>.jar`).
    ✅ ИСПРАВЛЕНО 2026-12-01: `fileName` передаётся в `Release` и имеет приоритет
    в `resolveFileName()` (UpdateModelCharacterizationTest)
19. ✅ `ProgramUpdater.extractFileNameFromContentDisposition` не декодировал percent-encoding
    в `filename*=UTF-8''...`: `My%20File.jar` оставался таким и на диске.
    ✅ ИСПРАВЛЕНО 2026-12-01: RFC 5987 percent-decoding через `URLDecoder`
    (charset из заголовка, `+` сохраняется), некорректный encoding не роняет разбор
    (ProgramUpdaterAdditionalTest)
20. ✅ `Igm12Gas` — странные формулы в справочнике: код 065 (нонан) — `C9H2` вместо
    `C9H20`, код 088 (1,2-дихлорэтан) — `C2H4C12` (буква `C` вместо `Cl`),
    код 005 (бутан) записан кириллицей `С4Н10`.
    ✅ ИСПРАВЛЕНО 2026-12-01: формулы приведены к `C9H20`, `C2H4Cl2`, `C4H10`
    (Igm12GasCharacterizationTest)
21. ✅ `EdwardsAlert` — имена алертов дублировались (`Over Range` ×3, `Not Struck` ×2,
    `Filament Fail` ×2, `Under Range` ×2): `getIndex`/`getByIndex` и `fromName`
    всегда приходили к первому совпадению, round-trip по имени для дублей невозможен.
    ✅ ИСПРАВЛЕНО 2026-12-01: имена дублей дополнены кодом (`Over Range 10`,
    `Under Range 11`, ...), все имена уникальны, round-trip работает
    (EdwardsEnumsCharacterizationTest)
22. ✅ `WegaWanCommandRegistry` — приватные хелперы `parseSubResponse(byte[])` и
    `validateCrc(byte[])` были заглушками (`0.0` и `false`) и не участвовали в
    разборе; `SingleCommand.parse(null)` падал с NPE.
    ✅ ИСПРАВЛЕНО 2026-12-01: `parseSubResponse` реально разбирает число и используется
    числовыми парсерами, `parse(null)` возвращает null; неиспользуемый `validateCrc`
    удалён (WegaWanCharacterizationTest)
23. ✅ `MyProperties.setSyncSavingAnswerWindowMS(int)` писал значение в поле
    `syncSavingAnswerTimerLimitMS`, оставляя `syncSavingAnswerWindowMS` неизменным —
    ✅ ИСПРАВЛЕНО 2026-12-01: исправлено присваивание/ключи; тест обновлён (MyPropertiesAdditionalTest)
24. ✅ `MskMguUsbAdc10.parseData()` на свежем устройстве падал с NPE: начальный
    `lastAnswerBytes = new byte[1]` после вырезания нулевых байт превращался
    в пустой массив, а `cmdToSend == null` —
    ✅ ИСПРАВЛЕНО 2026-12-01: явные проверки пустого буфера/`cmdToSend == null` (MguUsbAdc10CharacterizationTest)
25. ✅ `MskMguUsbAdc10.setReceived(String)` обновлял байты и счётчик, но не трогал
    строковый буфер ответа: `hasAnswer()` становился `true`, а `getAnswer()` возвращал
    пустую строку —
    ✅ ИСПРАВЛЕНО 2026-12-01: `setReceived` синхронизирует `lastAnswer` (MguUsbAdc10CharacterizationTest)
26. ✅ `MguUsbAdc10CommandRegistry.parseGinfResponse` создавал `AnswerValues(12)`, но
    добавлял 13 значений — последнее (серийный номер) терялось в `AnswerValues.addValue`
    с ошибкой в логе —
    ✅ ИСПРАВЛЕНО 2026-12-01: размер `AnswerValues` 12 → 13 (MguUsbAdc10CharacterizationTest)
27. ✅ `MguUsbAdc10CommandRegistry` вешал один и тот же парсер на `gcon` и `gdta`:
    кадр с CID `gdta` принимался командой `gcon`, а единицы выбирались по CID внутри
    кадра («mV» против «raw»), а не по команде.
    ✅ ИСПРАВЛЕНО 2026-12-01: у `gcon` и `gdta` отдельные парсеры со строгой
    проверкой ожидаемого CID и своих единиц (MguUsbAdc10CharacterizationTest)
28. ✅ `SPbSTuMcpsCommandRegistry` — билдеры `getInput`/`getOutput` формировали `@RI07`/`@RO03`,
    а парсеры проверяли `startsWith("@RA")`: ответы в формате собственных же команд
    не разбирались.
    ✅ ИСПРАВЛЕНО 2026-12-01: парсеры принимают и `@RA...`, и эхо `@RI`/`@RO`/`@RP...`;
    заодно согласованы `@RDMD`, `@RPIN`, `@RPOU`
    (SPbSTuMcpsCommandRegistryCharacterizationTest)
29. ✅ `SPbSTuMcpsCommandRegistry` — аргументы объявлены `Float.class`, но defaultValue
    передавался `Integer` (`1`, `0`): `build(Map.of())` для `getInput`/`getOutput`/`setOutput`
    падал с `ClassCastException` в валидаторе, а не подставлял значение по умолчанию.
    ✅ ИСПРАВЛЕНО 2026-12-01: defaults стали `Float`, валидаторы принимают
    Number/String, билдеры сами берут defaults для пустой карты
    (SPbSTuMcpsCommandRegistryCharacterizationTest)
30. ✅ `Igm10ModbusCommandRegistry` / `Igm12ModbusCommandRegistry` — ключи команд числовые
    (`001`…`888`), а устройства формируют кадры по `guiName`: `setCmdToSend("getConc")`
    давал `getExpectedBytes() == 500000` и `isKnownCommand() == false`, хотя кадр строился;
    `setCmdToSend("001")` давал ожидаемые 7 байт и `isKnownCommand() == true`, но
    `getBytesToSend()` был пуст.
    ✅ ИСПРАВЛЕНО 2026-12-01: `DeviceCommandListClass` регистрирует команду и по `guiName`,
    а `Igm10/12Modbus.getBytesToSend()` понимает числовые ключи
    (IgmModbusFamilyCharacterizationTest)
31. ✅ `Igm10/11/12ModbusCommandRegistry` — `validateCRC` вызывается во всех parsers, но при
    несовпадении только писал warn: ответ всё равно разбирался в `AnswerValues`.
    ✅ ИСПРАВЛЕНО 2026-12-01: при несовпадении CRC парсер возвращает `null`
    (IgmModbusFamilyCharacterizationTest)
32. ✅ `FNIRSI_DPS150.getBytesToSend()` — два подряд `else if ("getLimitCurrent".equals(cmdName))`:
    первый слал `TYPE_VOUT_LIMIT` (0xE2), второй (`TYPE_IOUT_LIMIT`, 0xE3) был недостижим;
    команда `getLimitVout` есть в реестре, но оболочкой не диспетчеризовалась —
    ✅ ИСПРАВЛЕНО 2026-12-01: первая ветка → `getLimitVout` (FnirsiDps150CommandRegistryTest/устройство)
33. ✅ `TT5166.getBytesToSend()` — из 11 команд реестра оболочка реально слала только 6;
    `getState/getProgramTime/getAdditionalChannels/setTempGradient/setHumGradient` не формировали кадр —
    ✅ ИСПРАВЛЕНО 2026-12-01: добавлена диспетчеризация в TT5166 (BinaryDeviceShellCharacterizationTest)
34. ✅ `BeLead.getBytesToSend()` — `getAllData` слал префикс `A5 13 13`, тогда как реестр ждёт `A5 13 01` —
    ✅ ИСПРАВЛЕНО 2026-12-01: `getAllData` шлёт `buildReadCommand((byte)0x01, ...)` (BinaryDeviceShellCharacterizationTest)
35. ✅ `Dynament.getBytesToSend()` — `getVersion` слал префикс `10 13 00`, тогда как реестр ждёт `10 13 06` —
    ✅ ИСПРАВЛЕНО 2026-12-01: `getVersion` шлёт `buildReadCommand(0x06)` (BinaryDeviceShellCharacterizationTest)
36. ✅ QDL80A `ModbusResponder` — геттер `getZeroOffset()` возвращал беззнаковое `int`
    из записанного кадра (например, 65526 для `0xFFF6`), а регистр `0x000C` хранит
    `short` (-10); «отрицательный» offset при чтении регистра выглядел как 65526.
    ✅ ИСПРАВЛЕНО 2026-12-01: геттер возвращает знаковое значение `(short) zeroOffset`
    (GuiEmulatorCoreCharacterizationTest)
37. ✅ `BinderServerService.parseSetTempFloat(byte[])` читала float из неверных байт PDU
    (учитывала byteCount в позиции 6 PDU) — давала неверную уставку —
    ✅ ИСПРАВЛЕНО 2026-12-01: разбор по формату SetT PDU (func,start,qty,byteCount,data) и тест эмулятора обновлён (GuiEmulatorCoreCharacterizationTest)
38. ✅ `BinderEmulator.advance(0)` возвращался до «прилипания» измеренного значения
    к уставке —
    ✅ ИСПРАВЛЕНО 2026-12-01: `advance(0)` фиксирует `actual=setpoint` (GuiEmulatorCoreCharacterizationTest)
39. ✅ `PoolLogger.validateAnswer` — при отсутствии времени запроса/ответа падал с NPE
    из-за `isBefore(null)` —
    ✅ ИСПРАВЛЕНО 2026-12-01: явные проверки null перед сравнением; тест обновлён (LoggerEdgeCasesCharacterizationTest)
40. ✅ `TT5166Emulator.get/setChannelTempC` — неизвестный индекс попадал в `default` (4-й канал) —
    ✅ ИСПРАВЛЕНО 2026-12-01: неизвестный индекс игнорируется/get возвращает ch4 как безопасное значение; тест обновлён (TT5166EmulatorCharacterizationTest)
41. ✅ `BotoModbusSerialService.processBuffer` и `TT5166ModbusSerialService.processBuffer` —
    очищали весь `buffer` до выделения кадра: байты после первого полного кадра
    (например, хвост `9,9` за запросом 0x03) терялись, а не переносились в следующий вызов.
    ✅ ИСПРАВЛЕНО 2026-12-01: остаток после кадра возвращается в буфер
    (Boto/TT5166ModbusSerialServiceCharacterizationTest)
42. ✅ `DeviceLogger.writeBuffer` — `file.getAbsolutePath()` разыменовывался **до**
     null-проверки: пустой буфер + несозданный файл = NPE. Вскрыл Linux-CI (прогон 1,
     `writeLine_handlesIOException`). Заодно: тест с `"/invalid/path"` на Windows резолвился
     в `C:\invalid\path` — каталог молча создавался в корне диска, тест ничего не проверял
     (мусор удалён).
     ✅ ИСПРАВЛЕНО 2026-12-01: null/exists-проверка переставлена в начало `writeBuffer`;
     тест переведён на честно невалидный путь (родитель — обычный файл, невалиден
     на обеих ОС); locked-file-тесты помечены `@EnabledOnOs(OS.WINDOWS)`
     (POSIX-лок писателю не мешает — «файл открыт в Excel» — семантика только Windows)
     (DeviceLoggerTest, PoolLoggerTest)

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
- [x] **Риск закрыт 2026-12-01 (проверено кодом):** настройки хранят протокол
      **именем** — `MyProperties` пишет строку `getValue()`, чтение идёт через
      `indexOfStoredName` (неизвестное имя → warn, вкладка без протокола; legacy
      `protocolCode` источником номера не является). ordinal нигде не
      персистится, миграция не нужна. Правило на будущее остаётся: при
      восстановлении протоколов добавить константы **в конец** enum.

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
- [ ] Автоподключение/переподключение и статус соединения в панели вкладки —
      после стабилизации транспорта; оформить отдельным этапом в `roadmap.md`

---

## Фаза 3 — слои (медленное расчленение, ~1–2 месяца в фоне)

Цель: монолит → выраженные слои. Приоритет 2.0.0: встроенные Arduino/OWON/БКМ-4,
их пакеты, проверка на железе и отвязка GUI. Внешние плагины — позже.

«Красиво изнутри» здесь — одно правило: каталог и кодек протокола не знают ни про окно, ни про сокет. Полный шаблон чистой архитектуры (entity / use case / adapter на каждый протокол) не делаем: внешний jar станет тяжелее нынешнего реестра и ничего не выиграет. Пакеты ниже — раскладка ядра, не таксономия слоёв.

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
- [x] **`ComDataCollector.deviceAnswer`** — ✅ 2026-12-01 (баг №14): ссылка
      фиксируется в локальной переменной один раз, `sendOnce` больше не разрывает
      ответ между объектами; проверка — `ComDataCollectorAdditionalTest`
- [x] **`MyProperties` / `HexSettingCodec`** — ✅ прогон 29: формат
      `key = HEX`, `key_preview`, `key_decode_mode`, массив `key.count` + `key.N`.
      v2 подключён к `MyPropertiesSettingsLoader`/`MyPropertiesFileHandler`, legacy
      `configAccess.properties` оставлен семенем, миграция однократная.
      HEX — источник значения, превью только для человека; legacy-строки читаются с warning
- [x] **`MyProperties`** разделитель вкладок `", "` — ✅ прогон 29: массивы пишутся
      по элементам через `stageArray`, запятая внутри `command`/`prefix` больше не режет
      вкладки в v2. Старый плоский ключ остаётся для legacy-совместимости
- [x] **`MyProperties`** экранирование значений в старом формате — ✅ закрыто переходом
      на v2 (HEX-кодирование значений, читаемое превью рядом); обратную запись в legacy
      не делаем — если когда-нибудь понадобится, вернёмся к пункту
- [x] **`MyProperties`** — ✅ 2026-12-01: класс помечен `@Deprecated` как legacy
      singleton-мост; фактическое хранение уже v2 (`MyPropertiesFileHandler`),
      новый код должен получать настройки через DI
- [x] **`LeftPanelService`** — ✅ 2026-12-04: сценарий вкладок/настроек/соединений
      вынесен в `services`; `LeftPanelController` стал тонким HTTP-адаптером.
      Полный snapshot настроек (protocol, port, baud, data/parity/stop, prefix,
      command, connected/portWarning) и `GET/POST /tabs/{tab}/settings` — база
      для нового окна настроек и WebUI. Протоколов пока не трогаем.
- [x] **Новое таббед-окно настроек** — ✅ 2026-12-04: `SettingsTabbedWindow`
      открывается из меню «Настройки → Сервер», вкладка «Управление сервером»
      использует `ServerSettingsPanel`; индикатор состояния — `LampIndicator`
      (по профилю: gui-only / srv-offline / srv-online). Старое
      `ServerSettingsWindow` больше не является точкой входа.
      В это же окно добавлена вкладка **«Опрос»** (`PoolSettingsPanel`):
      перенесена синхронизация ответов из старого окна логирования
      (`needSyncSavingAnswer`, допустимая разница и макс. время пропуска).
      Вкладка «Управление сервером» показывает и редактирует пользователей
      запущенного сервера: строки из `tb_users` (`UserRepository.findAll()`)
      с кнопками «Изменить»/«Удалить». В `srv-offline` вход идёт через
      `MyUserDetailServiceOffline` уже по этой же таблице; стартовый
      `offlineUser` создаётся `OfflineUserBootstrap` только для пустой базы.
      H2 в offline-профиле файловая (`./data/elephant-monitor`), поэтому
      пользователи переживают перезапуск. Пароли хранятся только как BCrypt-хеш;
      диалог «Текущий пароль» показывает это явно, а для смены нужно задать
      новый пароль.
- [x] **`SettingsService`** — ✅ 2026-12-05: логика окна настроек вынесена из Swing
      в `services/SettingsService` (сервер/БД, опрос, HID, тема, уровень логов,
      журналы, источники обновлений). Панели `ServerSettingsPanel`,
      `ConnectionsSettingsPanel`, `PoolSettingsPanel`, `logSettingsPanel`,
      `DebugSettingsPanel`, `AppearanceSettingsPanel`, `UpdateSettingsPanel`
      стали тонкими: только чтение/запись полей и вызов сервиса. Сервис принимает
      `MyProperties` конструктором и не импортирует Swing — тот же сценарий сможет
      использовать WebUI. `SettingsTabbedWindow` получает сервис через DI из
      `ApplicationGraph`, поэтому при смене GUI бизнес-правила переносить не нужно.
- [ ] `gui.devices.*` — при переносе в `protocols/` сразу оформлять каждый прибор
      как кандидата на общий контракт (изолированный, без обратных ссылок в gui).
      Входит в п.7 и п.9 горячей очереди.

Правило Фазы 3: один рефакторинг = один PR = зелёные тесты. Слои вводим сверху вниз:
сначала от gui отделяем логику, потом domain отдаляем от transport.

---

## Фаза 4 — внешние плагины (после 2.0.0 и стабилизации контракта)

> Встроенные протоколы переводятся на этот же контракт раньше, в Фазе 3;
> внешний jar не является условием для Arduino/OWON/БКМ-4. Cubic — не приоритет.
> Черновое ТЗ, 2026-12-01. Обсуждение, не проект. В `spi-arch.md` переносим, когда
> контракты перестанут меняться. `ProtocolsList` и `SomeDevice` в контракт не берём:
> это закрытый перечень и прибор, намертво сидящий на `SerialPort`. Текущий код
> можно переписать целиком.

Положить jar в `plugins/` и увидеть его везде значит: плагин публикует **каталог**, экраны его читают. Правая панель, конструктор алгоритмов и график не знают про конкретный протокол (Cubic, Arduino, OWON). Они знают тип прибора, команду с аргументами и числовой канал с единицей. График подтягивается сам, если опрос отдаёт те же каналы, что и встроенные протоколы. Лог плагин не пишет: он отдаёт колонки или функцию «измерения → строка», файл ведёт ядро.

Два веса плагина, одна регистрация:

- **Каталог** (Arduino, OWON, БКМ-4, Dynament, BeLead, почти весь BLE). Команды, сборка кадра, разбор ответа. Один запрос — один ответ. Транспорт даёт ядро.
- **Сессия** (TT5166, Binder, HID с несколькими обменами на один опрос, свой TCP). Плагин получает уже открытый канал и сам ведёт такт. Поток и файл ему не принадлежат.

### Требования к jar

- Стабильный id (`arduino.currLoop`, `owon.spe3051`, `bkm4`) и человеческое имя.
  Enum ядра не пополняется.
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

- [x] Контракты и загрузчик `plugins/` (каркас; см. п.5)
- Встроенные Arduino/OWON/БКМ-4 на контракте — **см. Фаза 3, п.6**
- Пакеты `core/transport/protocols/services/gui/web` — **см. Фаза 3, п.7**
- [ ] Пилот-сессия: HID или камера с несколькими кадрами на такт
- [x] `ProtocolsList` и switch в `MyUtilities` удалены; реестр — `BuiltInProtocolFactory`
- [ ] Первый внешний jar после стабилизации контракта (Cubic — не приоритет)
- [ ] Документация для стороннего разработчика протокола

Открытые развилки (меняют API): своё окно в первой версии или хватает схемы настроек; лог только колонками или нужна функция форматтера.

Зависимость: WebUI (этап 8 roadmap) — **после 2.0.0**, на стабильных сервисах и
протоколах; представления (этап 9) — после WebUI; about (этап 10) уже сделан.
Внешние jar — после стабилизации контракта; все приборы до этого не переписывать.

---

## Инвентаризация TODO/FIXME в коде (срез 2026-11-29, статус на 2026-12-01)

| № | Место | Суть | Куда |
|---|-------|------|------|
| 1 | `MyProperties.java:828` | Разделитель `", "` может ломаться о prefix/command | ✅ закрыто v2 (массивы `key.N`) |
| 2 | `CurveHandlerWindow.java:532` | «Доп. проверки» после чтения кривой — критерии не описаны | Бэклог; уточнить формулировку |
| 3 | `ComDataCollector.java:66` | Гонка на `volatile DeviceAnswer` | ✅ закрыто, баг №14 |
| 4 | `AnswerSaverSync.java:83` | Блокировка потоков файловым I/O; план рефакторинга в комментарии | ✅ закрыто (асинхронный writer) |
| 5 | `BotoControlPanel.java:34` | Команда лампы камеры не найдена (новая панель v4.1) | Заблокировано железом — не брать |
| 6 | `CurveHandlerWindow.java:1592` | Артефакт GUI-билдера | Игнор |
| 7 | `LogSettingWindows.java:242` | Артефакт GUI-билдера | Игнор |

Позиции старой инвентаризации №1–3 (`GetDeviceInfoParser`, `TabMetrology`,
`GetAllCoefficientsParser`) жили в mgstest — закроются удалением пакета (Фаза 2).

---

## Правила движения

1. Тесты перед рефакторингом модуля, не после.
2. Малые шаги: один шаг — одно изменение смысла, зелёная сборка между шагами.
3. Сначала встроенные Arduino/OWON/БКМ-4 через новый контракт и нормальные пакеты;
   внешние jar — только после проверки на железе и стабилизации контракта.
   Один прибор = один коммит; старый путь остаётся до сверки байтов.
4. `gui/` не импортирует конкретные классы протоколов: экран читает каталог/сервис.
5. Этот файл — живой: отмечать `[x]`, обновлять оценки, переносить выполненное в roadmap.

---

## В самом конце: эмуляторы кривых

Не браться, пока не закрыты утилиты и живые приборы, которые уже есть под рукой.
Кривых будет несколько (TC290 и похожие), поэтому эмулятор один на класс приборов,
а не отдельное окно «только TC290» в середине очереди.

- [ ] Эмулятор кривых (TC290 и следующие приборы того же обмена `CRVHDR`/`CRVPT`).
      После него — дописать тесты командира и только потом сверять на живом TC290
      и решать про веб.

---

# Приложение Б. Снапшот docs/roadmap.md (2026-12-10)

> Решения 1–8 (ADR), план миграции пакетов и детали этапов — здесь.
> Живой roadmap — [roadmap.md](roadmap.md).

# Elephant Monitor - Roadmap архитектурных улучшений

## Текущее состояние

> Срез **до** «Решений по архитектуре» (следующий раздел): частично снят ими —
> DI-шов 1 (`ApplicationGraph`/`RestartCoordinator`), настройки v2, BLE-транспорт
> elephant-ble. Канон актуального статуса — [TODO.md](TODO.md).

- Spring Boot 4.0.7 для DI
- Swing GUI + WebUI (REST контроллеры)
- H2 in-memory база (для будущего серверного режима)
- `AnswerStorage` — `@Service` Spring-бин с экземплярными методами
- REST-контроллеры для серверного режима (`srv-online`, `srv-offline`)
- Профиль `gui-only` по умолчанию (`config/configAccess.properties` → `startupProfile`)
- В `gui-only` JPA/Hikari/Security/WebMvc **не поднимаются** (`GuiOnlyEnvironmentPostProcessor`)
- Узкий component scan: `services` + `utilites.properties` + `web`; GUI-бины через `@Import` (не сканируем `device`/`gui` целиком)
- Холодный старт gui-only (замер 2026-07-16): **Started Main ~2.8 с**, process ~3.7 с (было ~6.9 / ~9.1)
- Transport: `services.transport.serial.*` (ComPort), `services.transport.hid.*` (HidPort, HidCommunicator); MainWindow COM/HID CardLayout + HID scan/filter

---

## Решения по архитектуре (зафиксировано 2026-12-01)

Контекст: Spring держится в проекте в основном ради WebUI; ядро и GUI — Swing,
работают без Spring. Старт приложения — приоритет №1 (дальше возможна
native-компиляция). Сначала встроенные протоколы переводятся на единый контракт;
внешние jar — позже, после стабилизации контракта.

### Решение 1. Spring — только на границе (web), ядро без Spring
- Composition root собирает core вручную (`ApplicationGraph` — единая точка).
- Статика в `core/*` стремится к нулю: `SpringContextHolder` удалён в DI-шве 2
  (2026-12-01), `MyProperties.getInstance()` пока остаётся отдельным legacy-мостом.
- Spring остаётся адаптером `view/web` (REST/WebSocket) и не владеет ядром.

### Решение 2. Spring не нужен при запуске
- Core стартует ручным composition root — без Spring.
- Web-сервер поднимается **лениво**, по первому обращению к WebUI, а не при старте.
- Это снимает «смешение двух контекстов»: контекст Spring создаётся только когда
  нужен web, и ему передаются уже собранные core-сервисы.

### Решение 3. Guice не вводим
- Два DI-контейнера (Spring + Guice) = те же два контекста, которых избегаем.
- Выбор: ручной composition root для core + Spring на границе. Полный отказ от
  Spring возможен позже без переписывания ядра.

### Решение 4. Настройки
- Хранилище v2 (`configAccess.v2.properties` + `MyPropertiesFileHandler` +
  `MyPropertiesSettingsLoader`) — чистый Java, работает **без Spring** и поднимается
  composition root'ом на старте.
- `MyProperties` перестаёт быть `@Component`: это обычный объект, собираемый на
  старте. В web-контекст (когда он лениво поднят) передаётся **уже готовый инстанс**,
  а не создаётся Spring'ом.
- Значения, которые сейчас приходят из Spring (`@Value`: version/title/профиль),
  читаются из v2 или передаются явно.
- В ядро отдаётся неизменяемый `Settings`/сам `MyProperties` через конструктор,
  а не статический `getInstance()`.
- Legacy-файл — только семя миграции.

### Решение 5. Протоколы — аннотация + ServiceLoader вместо ручной фабрики
> **Уточнение 2026-12-01 (синхронизация с Фазой 4 TODO):** единый контракт регистрации —
> plugin-api (`PluginCard` + `DeviceCatalog`/`Codec`/`Session`/`Transport`,
> карточка `META-INF/elephant-plugin.properties`). Отдельный механизм
> `@DeviceProtocol` + `META-INF/services` **не вводится** — иначе два реестра
> и две точки входа. Итог Решения 5 сохраняется (убрать `switch` и `ProtocolsList`),
> форма другая: встроенные протоколы **первыми** получают адаптеры к тому же
> контракту plugin-api; внешние jar подключаются после стабилизации контракта.

- ~~`@DeviceProtocol(id, name, transport, ...)` на каждом `SomeDevice`.~~
- ~~`ProtocolRegistry` = `Map<id, Supplier<SomeDevice>>` (новый экземпляр на порт,
  не синглтон).~~
- ~~Регистрация через `META-INF/services` — одинаково для встроенных и плагинных jar.~~
- ✅ Удалены `switch` в `MyUtilities.createDeviceByProtocol` и закрытый
  `ProtocolsList` (снимает боль со сдвигом ordinal); остался один
  `BuiltInProtocolFactory`.

### Решение 6. AnswerStorage → порт
- `AnswerRepository` (интерфейс) в core, in-memory реализация рядом.
- Привязка «серийник → вкладка» переезжает из парсеров протоколов в сервисный слой:
  парсер возвращает значения (+ серийник), направление выставляет
  `ComDataCollector`/сервис.

### Решение 7. Чистая архитектура — усечённый вариант
- Полный onion (entity/use-case/adapter на каждый протокол) избыточен.
- Достаточно однонаправленного разреза пакетов и портов на границах. Дерево —
  **как в Фазе 3 TODO (единый источник, синхронизация 2026-12-01)**:
  `gui/`, `web/` (отображение) → `services/` (сценарии) → `core/` (домен),
  плюс `protocols/`, `transport/{serial,hid,ble,tcp}`, `plugin-api/`.
  (Прежние `view/gui`, `view/web`, `core/services`, `core/transport` — то же
  словами раньше; расхождение устранено в пользу Фазы 3.)
- Правило: `core/`, `protocols/`, `transport/` не импортируют `gui`/`web`,
  Spring, Swing, `MyProperties`.
- Конкретный маппинг пакетов — в разделе «План реорганизации пакетов (`protocols.*`)» ниже.

### Решение 8. BLE — только Windows
- Единый стек — elephant-ble (JNA → WinRT, DLL внутри jar, `local-mvn/`).
  Linux-стек bluez-dbus/dbus-java удалён 2026-12-01 (импортов в коде не было).
- Linux-BLE **вне планов** (осознанное решение, а не дыра): при необходимости позже —
  отдельный провайдер того же контракта `services.transport.ble`.

### Следствие для native-компиляции
- Ядро без Spring и с минимумом рефлексии/прокси можно будет собирать в GraalVM
  native. Web-адаптер остаётся на JVM (или отдельным процессом).
- Отдельная задача (позже), но принятые здесь правила её не блокируют.

---

## План реорганизации пакетов (`protocols.*`)

> Цель: убрать кашу `protXxx` / `protArdCurrLoopMeter` / `mgu` / `spbstu` и привести
> протоколы к предсказуемому виду `org.example.protocols.<vendor>.<Device>`.
> Это **чистый рефакторинг (move/rename)**, маленькими шагами с зелёными тестами на каждом.
> **Статус 2026-12-01:** все `device.prot*` уже перенесены в `org.example.protocols.*`
> (включая `command`/`normalizers`/`connect`); `switch` в `MyUtilities` удалён.
> Дальше — `core/transport/services/gui/web` и отвязка `MainWindow` от `SomeDevice`.

### Принципы именования

- Пакет = вендор/семейство **нижним регистром**: `arduino`, `igm`, `dvk`, `mgu`, `spbstu`, `vega`.
- Класс прибора = `<Device>` в PascalCase, а не `ARD_CUR_LOOP_METER` / `protArd...`.
- Реестр команд = `<Device>Registry` (на переходный период допустимо `<Device>CommandRegistry`).
- Парсеры прибора — подпакет `parser/` внутри прибора, если их больше одного.
- Инфраструктура протокола (`SomeDevice`, `SingleCommand`, …) → `protocols.api` /
  `protocols.command` / `protocols.connect`.

### Целевое дерево (фрагмент)

```
org.example.protocols
├── api              SomeDevice, Answerable, NonAscii, SlaveAddressable,
│                    ProtocolComPort, DeviceCommandRegistry, DeviceCommandListClass
├── command          SingleCommand, CommandBuilder/Parser, ArgumentDescriptor, CommandType
│   └── normalizers  DeviceCommandNameNormalizer, TrimNormalizer, PrefixCutNormalizer
├── connect          ComConnectParameters
├── gas              GasType, Igm12Gas
├── arduino          CurrLoopMeter, FeeBrdMeter, MipexEmu (+ их Registry)
├── igm
│   ├── igm10        Igm10Ascii, Igm10Modbus
│   ├── igm11        Igm11Modbus
│   └── igm12        Igm12Modbus
├── dvk              Dvk4rd (+ parser/)
├── mipex            Mipex2
├── mgu              UsbAdc10
├── spbstu           mcps/, counter/
├── vega             VegaWan
└── ...              cubic, dynament, belead, bkm4, boto, demo, ecttc290, edwards,
                     erstevak, espkantser, fnirsi, gpstest, owon, qdl80a,
                     simplehex, tt5166, acu10fd, ethernet/{binder,testa}
```

### Маппинг `org.example.device.*` → `org.example.protocols.*`

| Старый пакет | Новый пакет | Прибор (класс) |
|---|---|---|
| `command` | `protocols.command` | SingleCommand и др. |
| `commandNameNormalizers` | `protocols.command.normalizers` | — |
| `connectParameters` | `protocols.connect` | ComConnectParameters |
| `gas` | `protocols.gas` | GasType, Igm12Gas |
| `ethernet` | `protocols.ethernet` | binder/, testa/ |
| `mgu` | `protocols.mgu` | UsbAdc10 (был MskMguUsbAdc10) |
| `protAcu10fd` | `protocols.acu10fd` | Acu10fd |
| `protArdCurrLoopMeter` | `protocols.arduino` | CurrLoopMeter (был ARD_CUR_LOOP_METER) |
| `protArdFeeBrdMeter` | `protocols.arduino` | FeeBrdMeter (был ARD_FEE_BRD_METER) |
| `protArdMipexEmu` | `protocols.arduino` | MipexEmu (был ARD_MIPEX_EMU) |
| `protBelead` | `protocols.belead` | BeLead |
| `protBkm4` | `protocols.bkm4` | Bkm4 |
| `protBoto` | `protocols.boto` | Boto |
| `protCubic` | `protocols.cubic` | Cubic |
| `protDemo` | `protocols.demo` | DemoProtocol |
| `protDvk4rd` | `protocols.dvk` | Dvk4rd (был DVK_4RD) |
| `protDynament` | `protocols.dynament` | Dynament (2026-12-07/08: DLE-stuffing fix + golden tests COM9) |
| `protEctTc290` | `protocols.ecttc290` | EctTc290 |
| `protEdwardsD397` | `protocols.edwards` | EdwardsD397 |
| `protErstevakMtp4d` | `protocols.erstevak` | ErstevakMtp4d |
| `protEspKantserBleEmu` | `protocols.espkantser` | EspKantserBleEmu |
| `protFnirsiDps150` | `protocols.fnirsi` | FnirsiDps150 |
| `protGpsTest` | `protocols.gpstest` | GpsTest |
| `protIgm10` | `protocols.igm.igm10` | Igm10Ascii, Igm10Modbus |
| `protIgm11` | `protocols.igm.igm11` | Igm11Modbus |
| `protIgm12` | `protocols.igm.igm12` | Igm12Modbus |
| `protMipex2` | `protocols.mipex` | Mipex2 |
| `protOwonSpe3051` | `protocols.owon` | OwonSpe3051 |
| `protQdl80a` | `protocols.qdl80a` | Qdl80a |
| `protSimpleHex` | `protocols.simplehex` | SimpleHex |
| `protTt5166` | `protocols.tt5166` | TT5166 |
| `protVega` | `protocols.vega` | VegaWan (был VEGA_WAN) |
| `spbstu` | `protocols.spbstu` | mcps/, counter/ |
| корневые файлы | `protocols.api` | SomeDevice и др. |

### Порядок миграции

1. **Инфраструктура** (`command`, `normalizers`, `connect`, `api`) — ✅ перенесена.
2. **Все вендоры** — ✅ перенесены в `org.example.protocols.*`; один вендор = один
   коммит, зеркальные тесты переехали.
3. **Переименование классов-приборов** (`ARD_*`, `VEGA_WAN`, `MskMguUsbAdc10`, `DVK_4RD`)
   — отдельным проходом, чтобы не мешать rename и move.
4. **Замена `MyUtilities.createDeviceByProtocol`** → `BuiltInProtocolFactory` — ✅
   switch и `ProtocolsList` удалены, реестр стал единственным источником.
5. **`gui/devices/*` и `services.transport/*`** — отдельный план, не смешивать с п.1–4;
   GUI отвязывается от конкретных протоколов после проверки на железе.

### Риски и защита

- Чистый move компилируется → ошибки импортов видны сразу; пакеты тестов
  `parsers.com.*` / `org.example.device.*` переезжают зеркально.
- Строковые FQCN в конфигах (`spring.factories`, `@Import`, `GuiOnlyEnvironmentPostProcessor`,
  логи) — проверить `grep` перед коммитом.
- Отражение в тестах (по имени класса/метода) — переехать вместе с пакетом.
- Никаких поведенческих изменений: только `move`/`rename`, чтобы ревью было тривиальным.

---

## Выполнено

### Этап 1: Хранение данных для графиков ✅

- `GraphDataRepository` — per (tabId, command) хранение через `ConcurrentHashMap<Integer, ConcurrentHashMap<String, GraphHistory>>`
- Данные ВСЕХ команд сохраняются; отображается только стабильная команда
- `GraphPoint` с кешированным `Millisecond` (ленивая инициализация)
- `GraphHistory.forEachPoint()` — снапшот под локом, итерация вне лока
- `ChartWindow` — `cachedSeriesRefs` для мгновенного поиска `TimeSeries`, `detectStabilityChanges()` сброс `lastProcessedTime`, `applySeriesVisibility()` скрытие нестабильных серий
- `AnswerLoader.getLastAnswerForTab()` — один проход итератором вместо копирования всей 20K очереди
- `CommandBuffer` в `AnswerStorage` — 3-конsecutive буфер, first-seen-stable правило
- `isCommandStable()` / `getStableCommand()` API

### Этап 2: Сервисный слой для GUI и WebUI ✅

- `ConnectionSettingsService` — управление настройками подключения (baud, parity, stop bits, data bits, protocol, device name)
- `SerialLifecycleService` — открытие/закрытие/проверка портов, возвращает результаты (`PortOpenResult`, `PortStatus`)
- `PollingService` — управление опросом (`startPolling`, `updatePoolDelay`, `toggleLog`, `updateCommand`, `sendOnce`)
- `TabService` — жизненный цикл вкладок (`addTab`, `removeTab`, `rebuildTabMappings`, `getTabData`, `getClientIdByTab`)
- `PortManager.java` удалён (заменён `SerialLifecycleService`)
- `MainWindow` делегирует все операции сервисам (~150 строк вынесено)
- `TabManager` делегирует бизнес-логику `TabService`

### Контроллеры переписаны на сервисы ✅

- `StateMeasureController` — использует `TabService.getTabData()` и `PollingService.sendOnce()` вместо прямых вызовов `AnswerStorage`
- `TerminalController` — использует `TabService.getStateSize()` вместо `leftPanelStateCollection`
- Все контроллеры на `@RequiredArgsConstructor` вместо `@Autowired` field injection
- Прямые обращения к `AnswerStorage` из контроллерей устранены

### Оптимизации горячего пути ✅

- `ComDataCollector` — `LockSupport.parkNanos(1ms)` вместо `Thread.sleep(20)`, переиспользуемые буферы, `StringBuilder` вместо `byte[]` конкатенации, sleep в главном цикле (30% CPU → 0%)
- `AnswerStorage` — `queueOffset.merge()` атомарный, iterator-based `getAnswersQueForTab()` без копирования
- `ChartWindow` — eliminated allocations в render loop
- `InterruptedException` — корректное восстановление флага прерывания

---

## Осталось

> Название условное: статусы внутри раздела, часть этапов уже закрыта (3, 5, 7;
> 4 — частично). Порядок «что делать сейчас» канонизирован в TODO.md (горячая
> очередь 2.0.0) — см. конец этого файла.

### Этап 3: AnswerStorage → Spring-бин ✅

**Цель**: `AnswerStorage` живёт в контейнере Spring, а не в статике.

**Решение**: преобразован в `@Service`.

- `AnswerStorage.java` — `@Service`, все методы и поля — экземплярные, внедряется через конструктор `GraphDataRepository`
- `GraphDataRepository.java` — `@Service` (singleton-паттерн заменён на Spring-бин)
- `SpringContextHolder.java` — `@Component` implementing `ApplicationContextAware` для доступа из не-Spring кода (позже удалён в DI-шве 2, 2026-12-01)
- `AnyPoolService.java` — `AnswerStorage` и `AnswerSaverSync` через конструктор (исправлена двойная инстанциализация `AnswerSaverSync`)
- `ComDataCollector.java` — `AnswerStorage` через конструктор
- `MainWindow.java` — `AnswerStorage` через конструктор
- `TabService.java` — `AnswerStorage` через `@RequiredArgsConstructor`
- `AnswerSaverSync.java` — `AnswerStorage` через конструктор
- `MyProperties.java` — `AnswerStorage` через конструктор
- `MyPropertiesSpringCreatingConfiguration.java` — передаёт `AnswerStorage` в `MyProperties`
- `Main.java` — передаёт `AnswerStorage` в `MainWindow`
- Non-Spring GUI классы (`JmenuFile`, `TabMarkersSettings`, `RuleManagmentDialog`, `ChartWindow`, `AnswerLoader`, `WebSocketWindow`) — `AnswerStorage` через конструктор; `SpringContextHolder` удалён в DI-шве 2
- Protocol parsers (`Mipex2CommandRegistry`, `ArdFeeBrdMeterCommandRegistry`, `Igm10AsciiCommandRegistry`, `Dvk4rdCommandRegistry`, `FULUParser`, `FULSParser`) — `AnswerStorage` через конструктор с null-check для тестов (DI-шов 2)
- `GPS_Loger` — удалён неиспользуемый import

### Этап 4: Ускорение запуска (частично ✅)

**Цель**: сократить запуск с ~6.8с до ~1с.

**Проблема**: JPA/Hibernate/Hikari/H2 грузились ~5.4с (79% времени) даже в `gui-only`, где нет ни одного JPA-репозитория.

**Было (до exclude, gui-only):**
```
+0.000s  JVM старт
+1.2s    Spring Boot стартует
+1.5s    Hibernate Validator           ← 0.3с
+2.5s    Spring Data JPA scan          ← 1.0с (0 репозиториев!)
+3.5s    HikariCP pool                 ← 0.5с
+4.0s    Hibernate ORM core            ← 0.7с
+4.8s    JPA EntityManagerFactory      ← 1.5с  ← всё лишнее
+6.0s    MyProperties + tabs           ← 0.6с
+6.8s    Started Main
```

**Стало (EPP + узкий scan, gui-only, замер 2026-07-16):**

```
+0.000s  JVM / process start
+0.00s   readStartupProfile + EPP marker
+1.14s   Starting Main                    (было ~3.4с до Starting)
+1.00s   → MyProperties (scan+бины)       (было ~3.8с)
+0.01s   MyProperties file I/O + вкладки  (не 0.6с — миф развеян логом)
+0.87s   остаток контекста → Started Main
———      Started Main in 2.764s (process 3.74s)   ← было 6.9s / 9.1s
+0.57s   EDT: Nimbus + 2 вкладки + протоколы
```

Маркер EPP: `[GuiOnlyEnvironmentPostProcessor] gui-only: excluded …`  
JPA/Hikari/EntityManagerFactory в логе **нет**.

**Итог по вкладу в ускорение (порядок величины, gui-only cold start):**

| Шаг | Что сделали | Эффект |
|-----|-------------|--------|
| 4.1 | Профиль до Spring (`.profiles` + `configAccess`) | Нужен для всего остального |
| 4.2 | EPP exclude JPA/DataSource/Validation/WebMvc/Security (Boot 4 FQCN) | Убрал Hibernate/Hikari из старта; один только exclude **не** дал «магические 1с» — classpath и scan всё ещё тяжёлые |
| **4.2b** | **Узкий `@SpringBootApplication(scanBasePackages=…)` + `@Import` двух GUI-бинов** | **Главный выигрыш по wall-time:** ~6.9с → ~2.8с Spring; process ~9с → ~3.7с. Не сканируем ~180 `gui` + ~88 `device` class-файлов |

Для потомков: **exclude auto-config ≠ не грузить jar и ≠ не сканировать пакеты.** После EPP узким местом стал **component scan всего `org.example`**. Сужение scan дало больший скачок, чем ожидалось от «просто выключить JPA».

---

#### 4.1 Профиль запуска — ✅

1. **`readStartupProfile()`** — читает `startupProfile` из `config/configAccess.properties` через `java.util.Properties` **до** старта Spring
2. **`.profiles(startupProfile)`** на `SpringApplicationBuilder` — единственный надёжный способ задать профиль до создания контекста
3. **Подавление HHH10001005** — `logback-spring.xml` (на случай серверных профилей, где Hibernate ещё жив)

---

#### 4.2 Exclude JPA/авто-конфигураций в `gui-only` — ✅

##### Файлы решения

| Файл | Назначение |
|------|------------|
| `src/main/java/org/example/config/GuiOnlyEnvironmentPostProcessor.java` | При `gui-only` кладёт `spring.autoconfigure.exclude` в Environment через `MapPropertySource.addFirst` |
| `src/main/resources/META-INF/spring.factories` | Регистрация EPP: ключ `org.springframework.boot.EnvironmentPostProcessor` |
| `Main.java` | Только `.profiles(startupProfile)` — без ручного exclude (EPP делает сам, в т.ч. на `restart()`) |

##### Почему сработало

`EnvironmentPostProcessor` выполняется на `ApplicationEnvironmentPreparedEvent` — **после** `.profiles()`, **до** `AutoConfigurationImportSelector`. Свойство уже в Environment, когда Spring решает, какие auto-config классы импортировать.

Регистрация в **Spring Boot 4**:

```
# META-INF/spring.factories  (не .imports!)
org.springframework.boot.EnvironmentPostProcessor=\
org.example.config.GuiOnlyEnvironmentPostProcessor
```

Интерфейс: `org.springframework.boot.EnvironmentPostProcessor` (пакет `env` — deprecated-путь; Boot 4 грузит основной ключ из `spring.factories`).

##### Имена классов — Spring Boot 4 (не Boot 2/3!)

Старые FQCN из документации/SO по Boot 2–3 **не существуют** как auto-config в Boot 4. Exclude по ним **молча ничего не отключает**.

| Было (Boot 2/3, неверно) | Стало (Boot 4, верно) |
|--------------------------|------------------------|
| `…autoconfigure.orm.jpa.HibernateJpaAutoConfiguration` | `org.springframework.boot.hibernate.autoconfigure.HibernateJpaAutoConfiguration` |
| `…autoconfigure.jdbc.DataSourceAutoConfiguration` | `org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration` |
| `…autoconfigure.data.jpa.JpaRepositoriesAutoConfiguration` | `org.springframework.boot.data.jpa.autoconfigure.DataJpaRepositoriesAutoConfiguration` |
| `…autoconfigure.validation.ValidationAutoConfiguration` | `org.springframework.boot.validation.autoconfigure.ValidationAutoConfiguration` |
| `…autoconfigure.web.servlet.WebMvcAutoConfiguration` | `org.springframework.boot.webmvc.autoconfigure.WebMvcAutoConfiguration` |
| `…autoconfigure.security.servlet.SecurityAutoConfiguration` | `org.springframework.boot.security.autoconfigure.SecurityAutoConfiguration` |

Актуальный список смотреть в JAR-ах:

```
jar tf ~/.m2/.../spring-boot-hibernate-4.x.jar | findstr AutoConfiguration
# и META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports
```

##### Профиль-зависимость (важно для `restart()`)

- `gui-only` → EPP добавляет exclude → без JPA/Hikari/Security/WebMvc
- `srv-offline` / `srv-online` → EPP **ничего не трогает** → JPA/web доступны
- `Main.restart(newProfile)` создаёт новый контекст; EPP снова смотрит активный профиль — отдельный Main-class не нужен

##### Как проверить по логу

**Успех:**
- есть `[GuiOnlyEnvironmentPostProcessor] gui-only: excluded …`
- **нет** Hibernate ORM, HikariCP, EntityManagerFactory, «Spring Data JPA»
- `Started Main` заметно раньше прежних ~6.8с

**Провал:** нет строки EPP или JPA/Hikari всё ещё поднимаются (часто: забыли `spring.factories` в jar / неверные FQCN / профиль не `gui-only`).

---

#### 4.2b Узкий component scan — ✅ (второй большой выигрыш)

##### Зачем

`@SpringBootApplication` по умолчанию сканирует **пакет класса Main и все подпакеты** → весь `org.example`.  
`@Profile` / exclude auto-config **не отменяют** чтение `.class` ASM'ом. В `device` и почти во всём `gui` **нет** Spring-стереотипов — scan был чистой потерей времени (~3–4 с «тишины» между `Starting Main` и `MyProperties`).

##### Что в коде (`Main.java`)

```java
@SpringBootApplication(scanBasePackages = {
    "org.example.services",           // @Service / @Component приложения
    "org.example.utilites.properties",// MyProperties + @Configuration
    "org.example.web"                 // контроллеры/security; в gui-only отсекаются @Profile
})
@Import({
    MainLeftPanelStateCollection.class,  // единственные @Component в gui —
    ServerSettingsWindow.class           // не тащим scan 180 файлов ради двух классов
})
```

| Пакет | ~java | Стереотипы Spring | Scan? |
|-------|------:|-------------------|-------|
| `services` | ~35 | да | ✅ base package |
| `utilites.properties` | ~4 | да | ✅ base package |
| `web` | ~16 | да (@Profile srv-*) | ✅ base package (дёшево) |
| `gui` | ~180 | **2** класса | ❌, только `@Import` |
| `device` | ~88 | **0** | ❌ |
| `config` | 1 EPP | не бин | ❌ (EPP через `spring.factories`) |

##### Как проверить

В логе при старте:
`Component scan: org.example.services, utilites.properties, web (+ Import: …)`  
Интервал `Starting Main` → первый лог `MyProperties` должен быть порядка **~1 с**, не ~4 с.

##### Ловушка для потомков

Появился новый `@Service` / `@Component` **вне** этих пакетов (например в `gui.foo` или `device.bar`) → Spring его **не увидит**.  
Варианты: перенести класс в `services` / `utilites.properties` / `web`, **или** добавить пакет в `scanBasePackages`, **или** `@Import` точечно.  
Не возвращать scan на весь `org.example` «на всякий случай» — это снова +секунды.

---

#### 4.2c Чтение лога: «всё по два раза» — не два потока и не двойной Spring

По логу gui-only (после 4.2+4.2b) часто кажется, что стартуют два контекста / два `MyProperties`. **Это не так.** Разбор:

##### 1) Три строки подряд про `MyProperties` — **один** конструктор

```
Вызван публичный конструтор с параметром fromSpringContext true
Задаю инстанс при запуске спринга
Инициализирую класс MyProperties
```

Это последовательные `log.info` **внутри одного** `MyProperties(true, …)` (`MyPropertiesSpringCreatingConfiguration` → `@Bean`).  
Признак **двойного** создания: вторая серия тех же строк **или** `Инстанс уже существует (динамический перезапуск?)`.  
Сейчас: один конструктор, `INSTANCE` один раз. `activeProfile … null` — отдельный баг: `@Value("${spring.profiles.active}")` пустой, когда профиль задан через `.profiles()`, а не property (смотреть `Environment.getActiveProfiles()`).

##### 2) Двойной WARN «Не найдена связка…» — **было** шумом lookup'а (исправлено)

**Было:** на каждую новую вкладку 2× WARN (`getClientIdByTabNumber` miss + `addPair` → тот же miss-check).

**Стало (API `MainLeftPanelStateCollection`):**

| Метод | Поведение |
|-------|-----------|
| `findClientIdByTabNumber` / `findTabNumberByClientId` | Silent probe, `-1` если нет — для ensure/create |
| `getClientIdByTabNumber` / `getTabNumberByClientId` | То же значение, miss только **DEBUG** |
| `containTabNumber` | Silent boolean |
| `addPairClientIdTabNumber` | Проверки через `find*`; **одна INFO** «Создана связка clientId=… ↔ tabNumber=…» |
| `MyProperties.processParameters` | `find*` + INFO «вкладка из файла… (первое поле: …)» |

Также починен баг: `getTabNumberByClientId` возвращал **key (clientId)** вместо **value (tabNumber)** — для проверок `== -1` «случайно работало».

Остаётся: в config `idents` / `tabNumbersIdents` length mismatch — починить properties (не API).

##### 3) `ARD_FEE_BRD_METER` / `Command F` / `Вкладка добавлена` ×2 — **две вкладки**

В логе `Количество вкладок 2` → EDT честно поднимает **две** вкладки → два протокола (эмуляция), два `TabService.addTab`. Это не дубль одного объекта.

##### 4) `[background-preinit] Hibernate Validator` — не JPA и не второй Spring

`BackgroundPreinitializer` Spring Boot, jar validator на classpath. EPP exclude `ValidationAutoConfiguration` **не** отключает preinit. При желании:  
`System.setProperty("spring.backgroundpreinitializer.ignore", "true")` в начале `main`.

##### 5) Два формата времени в логе

`12:12:57.596 [main] INFO org.example.Main -- …` (до полной инициализации logback)  
vs `2026-07-16 12:12:58.740 INFO …` (уже Spring/logback).  
Один процесс, смена appender/формата — не два запуска.

---

#### Хронология попыток (чтобы не наступать на те же грабли)

| # | Что пробовали | Результат | Настоящая причина (после разбора) |
|---|---------------|-----------|-----------------------------------|
| 1 | `spring.profiles.default=gui-only` в `application.properties` | Слабо | Профиль нужен **до** контекста; default ≠ active для наших целей |
| 2 | `System.setProperty("spring.profiles.active", …)` | Слабо | Поздний/низкий приоритет относительно того, как мы резолвим профиль |
| 3 | `System.setProperty("spring.autoconfigure.exclude", …)` + **старые FQCN** | Не сработало | В первую очередь **неверные имена классов Boot 2/3** |
| 4 | `spring.autoconfigure.exclude` в `application-gui-only.properties` | Не сработало | Плюс риск тайминга; надёжнее EPP с `addFirst` |
| 5 | `.properties("spring.profiles.active", …)` на Builder | Не сработало | Для профиля нужен `.profiles()`, не properties |
| 6 | `.properties("spring.autoconfigure.exclude", "a,b,c")` (два аргумента) | Не сработало | **`properties(String...)` ждёт `"key=value"`**, не пару key, value! + старые FQCN |
| 7 | `spring.config.name="gui-only"` | Сломало | Spring ищет `gui-only.properties` вместо `application*.properties` |
| 8 | **`.profiles(startupProfile)` на Builder** | ✅ | Профиль задан до контекста |
| 9 | **`readStartupProfile()` из configAccess.properties** | ✅ | Профиль до Spring, без контейнера |
| 10 | **`GuiOnlyEnvironmentPostProcessor` + Boot 4 FQCN + `spring.factories`** | ✅ | Exclude рано, условно по профилю, правильные имена |
| 11 | **Узкий `scanBasePackages` + `@Import` двух GUI-бинов** | ✅ | Убрал scan `gui`+`device`; **~6.9с → ~2.8с** Started Main |

##### Мифы, которые родились по дороге (и что верно на самом деле)

| Миф | Как есть |
|-----|----------|
| «В Boot 4 `spring.autoconfigure.exclude` удалён / не читается из Environment» | **Ложь.** `AutoConfigurationImportSelector` по-прежнему читает `spring.autoconfigure.exclude` через Binder / Environment |
| «Exclude через Properties принципиально невозможен» | **Ложь.** Нужны: (1) свойство **уже** в Environment к моменту import selector, (2) **актуальные** FQCN Boot 4, (3) корректная передача (`"key=value"` или `Map`, или EPP) |
| «Регистрация EPP — файл `…EnvironmentPostProcessor.imports`» | В **Boot 4** рабочий путь — **`META-INF/spring.factories`** с ключом `org.springframework.boot.EnvironmentPostProcessor` |
| `builder.properties("key", "value")` | **Неверно.** Надо: `properties("key=value")` или `properties(Map.of("key", value))` |
| «После exclude JPA старт обязан стать ~1с» | **Нет.** Classpath+scan+GUI остаются. У нас второй скачок дал **scan**, не exclude |
| «Двойные WARN = два потока / два Spring» | **Нет.** Один `[main]`, lookup+addPair оба логируют miss; 2 вкладки → 2 протокола |
| «MyProperties жрёт 0.6с» | **По актуальному логу ~10–30 мс.** Тяжёлым был scan **до** конструктора MyProperties |

##### Отклонённые альтернативы (и когда они имели бы смысл)

1. **`@SpringBootApplication(exclude = {…})`** — безусловно на все профили; ломает `srv-*` / `restart()`, если один Main-class
2. **Maven profiles / выкинуть `spring-boot-starter-data-jpa` из classpath** — чище по classpath, но нужна пересборка и разные артефакты/команды
3. **`spring.main.lazy-initialization=true`** — откладывает создание бинов, не убирает scan/init JPA-стека полностью; риск сюрпризов в GUI-коде

**Выбор для потомков:** один fat-jar, runtime-переключение `gui-only` ↔ `srv-*` → **EPP + Boot 4 FQCN**. Разные поставки «только GUI» vs «сервер» → можно Maven profile без JPA на classpath.

---

#### 4.3 Дальнейшее ускорение / чистка (бэклог)

После 4.2 + 4.2b **MyProperties больше не цель №1** (см. лог: десятки мс). Имеет смысл:

| Приоритет | Что | Зачем |
|-----------|-----|--------|
| ~~Средний~~ | ~~WARN-шум tab↔client lookup~~ | ✅ `find*` + INFO при создании (см. 4.2c) |
| Средний | Починить `idents`/`tabNumbersIdents` length mismatch в `configAccess.properties` | Меньше WARN, корректные association markers |
| Низкий | `backgroundpreinitializer.ignore=true` | Убрать HV preinit с classpath |
| Низкий | Splash + lazy протоколы на EDT (~0.5–1 с после Started) | Perceived startup |
| Если нужен &lt;2 с process | Maven profile без JPA/Security jar на classpath | Cold classloading |
| Не приоритет | «Ускорить MyProperties binary cache» | Выгоды мало при текущих цифрах |

#### 4.4 Чеклист «почему снова медленно» (для будущих регрессий)

1. В логе есть EPP marker? Нет → `spring.factories` / профиль не gui-only.  
2. Есть Hikari / EntityManagerFactory / Spring Data JPA? → exclude FQCN откатились на Boot 2/3 имена или EPP не грузится.  
3. `Starting Main` → `MyProperties` снова ~3–4 с? → кто-то вернул широкий scan или добавил огромный пакет в `scanBasePackages`.  
4. Двойные WARN связок? → см. 4.2c, не паниковать про «два контекста».  
5. Сравнивать **Started Main** и **process running for** — второе включает JVM+classload до Spring.

### Этап 5: HID inventory + transport foundation ✅

**Цель (достигнутая граница):** HID как тип соединения в MainWindow + список/фильтр устройств (как COM ports).  
**Полный poll/send multi-step HID** — **не** в core: см. Фазу 4 в [TODO.md](TODO.md) и этап 11 (плагины; раньше ссылался на несуществующий spi-arch.md). Решение 2026-07-16: остановиться на inventory.

#### Архитектура transport

| Роль | Serial | HID |
|------|--------|-----|
| Inventory / выбор | `transport.serial.ComPort` | `transport.hid.HidPort` ✅ |
| Кадр write/read | jSerialComm | `HidCommunicator` / `Impl` ✅ |
| Демон опроса | `ComDataCollector` ✅ | отложено → plugin session (этап 8) |
| UI тип соединения | — | `ConnectionType` + CardLayout + `hidParamForm` ✅ |

**Фильтр product id** (константы живут в `utilites.Constants.HidCommunication`; исторически из Multigassens):

- `MULTIGASSENSE_TARGET_PRODUCT_ID = 53456`, `MIKROSENSE_TARGET_PRODUCT_ID = 22356`
- `HidDeviceEntry` / `HidDeviceTypeFilter` / MainWindow «Обновить» + «Только известные»

**Сделано:** connection type UI, `HidPort` scan/list/filter, HID panel combos; roadmap
зафиксирован (spi-arch.md, существовавший на момент этапа, позже удалён — дизайн
живёт в Фазе 4 TODO, будет восстановлен как `spi-arch.md` вместе с SPI-каркасом).

### Этап 6: WebSocket-команды из основного окна

**Цель**: отправка простых команд через WebSocket так же, как через COM, из основного окна MainWindow.

**Текущее состояние**: `WebSocketDataCollector` и `WebSocketWindow` существуют как отдельная утилита. Протокол — JSON over WS (`auth_req/resp`, `get_devices_req/resp`). Интеграции с основным `AnyPoolService` нет.

> План написан **до** удаления mgstest (Фаза 2.1 TODO): упомянутые ниже
> `CradleCommunicationHelper` и `DeviceRepository` из Multigassens удалены,
> ссылки вычищены 2026-12-01. Перед реализацией заново решить, какой WS-шлюз/протокол
> является источником команд (мкрс-сервер MGS или другой).

**Решение**: опереться на существующий WS-протокол из `WebSocketDataCollector` для скорости.
- Добавить тип `WebSocket` в `jcbConnectionType`
- Панель настроек WebSocket (адрес, логин, пароль, кнопка «Подключить»)
- `WebSocketDataCollector` — интегрировать в `AnyPoolService` (или создать `WsDataCollector` по аналогии с `ComDataCollector`)
- Команды отправляются как байтовые массивы, ответы парсятся теми же `DeviceCommandRegistry`
- `AnyPoolService` — методы `createWsDataCollector`, `removeWsDataCollector`
- `ConnectionSettingsService` — хранить WS-настройки (url, login, password) в `MainLeftPanelState`

**Файлы для изменения**:
- `MainWindow.java` — listener на `jcbConnectionType`, переключение панелей
- `AnyPoolService.java` — методы для WebSocket коллекторов
- Новый `WsDataCollector.java` — аналог `ComDataCollector` для WebSocket
- `MainLeftPanelState.java` — добавить WS-поля (url, login, password)
- `ConnectionSettingsService.java` — добавить WS-методы
- GUI-форма — панель настроек WebSocket

### Этап 7: Покрытие тестами и анализ покрытия ✅ ЗАКРЫТ (Фаза 1 TODO, 2026-12-01)

JaCoCo подключён (surefire `@{argLine}` — не трогать), полный прогон 1164 теста /
0 падений, покрытие ~31–33% строк (35,2% веток), сервисный слой ~82%. Всё «под
лежачий камень» из старого списка закрыто: TabService, AnswerStorage,
ConnectionSettingsService, PortLifecycleService, PollingService, AnswerSaverSync,
GraphDataRepository.

Пункт «тесты `SpringContextHolder` fallback null-безопасность» **аннулирован**:
класс удалён в DI-шве 2 2026-12-01 (горячая очередь TODO, п.4) — тестировать код
под удаление не нужно (доктрина Фазы 1). Дальнейшее повышение покрытия — по
потребности, не как самоцель (пределы разобраны в Фазе 1).

### Этап 8: WebUI — графики данных

**Цель:** браузерный UI показывает те же ряды/историю, что и desktop `ChartWindow` / `GraphDataRepository`.

**Контекст:** данные для графиков уже есть (этап 1); REST/сервисы частично есть; WebUI пока без полноценных графиков.

**Предусловие:** сначала 2.0.1 — встроенные Arduino/OWON/БКМ-4 через новый контракт,
нормальные пакеты, проверка на железе и отвязка GUI от логики. WebUI не должен
компенсировать хаос в слоях.

**Есть:** `LeftPanelService` — сервисный сценарий вкладок, настроек, портов и
статуса соединения; web-контроллер стал тонким адаптером. Это база для нового
окна настроек и дальнейших web-эндпоинтов.

**Направление:**
- API: отдача точек / серий per tab / command (стабильные команды, как в desktop)
- UI: графики в `srv-offline` / `srv-online` (библиотека на выбор: Chart.js / uPlot / аналог)
- Не дублировать логику хранения — читать из `GraphDataRepository` / `AnswerStorage` через сервисы
- Учитывать профиль: в `gui-only` web нет; графики WebUI только при серверном профиле

---

### Этап 9: Представления — карта, план здания, схема устройства

**Цель:** в меню **«Представления»** (или аналог) подразделы с визуализацией пространства/устройства, не только терминал и chart.

#### 9.1 Карта местности
- Логику ориентировать на **ble-gui** (знакомый референс) — слои, маркеры, привязка устройств
- Поставщики тайлов: **OSM**, **Yandex** (и расширяемый интерфейс provider)
- Режим **карта из картинки** (custom image as basemap / geo-unreferenced plan overlay)

#### 9.2 План здания
- Поддержка **этажей** (переключение этажа, свой слой/картинка/привязки на этаж)
- Маркеры клиентов/точек на плане
- Связь с tab/clientId слона

#### 9.3 Схема устройства
- Переключение **видов**:
  - **Состояния** — статичная/условная схема (статусы, индикаторы)
  - **Процессы** — потоки/переходы (анимации или simplified process view)
- Данные с приборов через существующие ответы / graph / state services

**Зависимости:** **после WebUI** (этап 8) + сервисы состояния; ble-gui как источник
UX/логики карты; desktop-only MVP возможен, но цель — и WebUI.

---

### Этап 10: «О программе» — ссылки + сайт проекта

**Статус:** окно About уже сделано автором; сайт/лендинг — по желанию и в очередь
2.0.1 не входит.

**Цель:** в меню **«О программе»** (Info) — кликабельные ссылки:
- **GitHub** репозитория / org
- **Сайт проекта** (landing)

**Сайт** (отдельная поставка, не обязательно внутри jar):
- Сделать простую страницу проекта (описание Elephant Monitor, ссылки download/docs/GitHub)
- URL зафиксировать в about-диалоге и README

**UI:** `JmenuFile` / info dialog — `Desktop.browse(URI)` или HTML-ссылки в about panel.

---

### Этап 11: Протоколы через единый контракт (актуализировано 2026-12-01)

**Статус:** каркас готов; релиз 2.0.0 закрыл встроенные протоколы/пакеты/реестр.
2.0.1 — release-пересборка BLE (`ble-core-0.4.0` + `blecore_winrt.dll`).
2.0.2 — флаг нового контракта опроса в `ComDataCollector`
(`-Delephant.protocol.contract=LEGACY|COMPARE|NEW`, по умолчанию `NEW`)
и каталог `MSK_MGU_UsbAdc10`. Дальше — проверка `COMPARE`/`NEW` на Mipex2,
MSK_MGU и БКМ-4 (read-only) и отвязка `MainWindow` от `SomeDevice`;
внешние jar и Cubic — не первый шаг. Чек-лист — в `TODO.md` / `hw-check.md`.
**Архитектура:** [spi-arch.md](spi-arch.md) описывает контракт; черновое ТЗ —
Фаза 4 в TODO.md. Внешний jar и Cubic — **не** первый шаг.

**Суть:** встроенные Arduino/OWON/БКМ-4 и будущие внешние `plugins/*.jar` используют
один `DeviceCatalog`/`Codec`/`Session`; транспорт и потоки принадлежат ядру. Внешние
jar (в т.ч. closed-source myDevice с N× HID R/W за один exchange) — позже.
Новый прибор регистрируется одной записью в `BuiltInProtocolFactory`; отдельный
ручной enum не ведём.

**Когда браться:** продолжаем в 2.0.2; встроенные протоколы/реестр — сделано,
BLE runtime переведён на release, флаг нового контракта добавлен. Осталось
железо (`COMPARE`/`NEW`), `MainWindow` и WebUI; внешние jar — после стабилизации
контракта. «Своё окно» плагина — второй контракт позже.

---

### Этап 12: GPS и личные протоколы (после WebUI)

**Цель:** доделать то, что нужно автору в первую очередь после инфраструктуры:
`GPS_Loger`, `LORADIF`, `protGpsTest` и другие личные задачи. Не расползаться
на все приборы сразу.

**Предусловие:** 2.0.1 (встроенные протоколы, пакеты, железо, GUI) и WebUI.
Работа идёт небольшими отдельными задачами, каждая — с проверкой на реальном железе.

---

## Порядок выполнения

> Номера этапов — исторические. Актуальная очередь — в [TODO.md](TODO.md);
> ниже — рекомендуемый порядок с учётом перестановки приоритетов 2026-12-01.

| Этап | Сложность | Эффект | Риск |
|------|-----------|--------|------|
| ~~1. Data for graphs~~ | ~~Низкая~~ | ~~Высокий~~ | ~~Низкий~~ |
| ~~2. Service layer~~ | ~~Средняя~~ | ~~Высокий~~ | ~~Низкий~~ |
| ~~3. AnswerStorage → Spring~~ | ~~Средняя~~ | ~~Средний~~ | ~~Средний~~ |
| ~~4.1–4.2 Профиль + exclude JPA~~ | ~~Низкая~~ | ~~Высокий~~ | ~~Низкий~~ |
| ~~4.2b Узкий component scan~~ | ~~Низкая~~ | ~~Очень высокий~~ | ~~Низкий~~ |
| 4.3 Чистка WARN / splash / classpath | Низкая | Средний | Низкий |
| ~~5. HID inventory + transport~~ | ~~Средняя~~ | ~~Высокий~~ | ~~Низкий~~ |
| 6. WebSocket-команды (полный wire) | Средняя | Высокий | Низкий |
| ~~7. Покрытие тестами~~ | ~~Высокая~~ | ~~Высокий~~ | ~~Низкий~~ |
| **8. WebUI — графики** (после 2.0.2) | Средняя | Высокий | Низкий |
| **9. Представления (карта / план / схема)** (после WebUI) | Высокая | Очень высокий | Средний |
| 10. О программе — окно ✅; сайт по желанию | Низкая | Средний | Низкий |
| **11. Встроенные протоколы + SPI** | Высокая | Очень высокий | Средний |
| **12. GPS и личные протоколы** (после WebUI) | Средняя | Высокий | Средний |

Рекомендуемый порядок **сейчас** (синхронизация 2026-12-06): канон — **горячая очередь
2.0.2 в [TODO.md](TODO.md)**: ~~DI-шов 2~~ → ~~SPI-каркас~~ → ~~окно «Плагины»~~ →
~~все протоколы в `protocols.*`~~ → ~~`ProtocolsList` удалён~~ → ~~BLE release~~ →
**проверка `COMPARE`/`NEW` на Mipex2/MSK_MGU/БКМ-4 (read-only)** →
**отвязка `MainWindow` от `SomeDevice`** → WebUI → GPS →
внешние jar/`plugin-api`. Этап **9** — после WebUI; **10** — окно About готово,
сайт по желанию; **7** закрыт (Фаза 1 TODO); **6** — переписать план перед
реализацией; **11** = встроенные протоколы и реестр сделаны, внешний jar позже.
Этап 5 inventory ✅; per-tab `connectionType` в state/config ✅.
