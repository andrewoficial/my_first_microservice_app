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
