# Backlog — краткий список закрытых задач

> Формат: `дата | цель | задача`. Подробности — [backlog-details.md](backlog-details.md).
> Живые задачи — [todo.md](todo.md).

## 2026-11-29 / 11-30

- 11-29 | R5 | Инвентаризация TODO/FIXME и аудита тестов; старт Фазы 1
- 11-30 | R5 | Фаза 1: автотесты 332 → 1163, сервисный слой 13% → 82%; JaCoCo подключён
- 11-30 | R5 | Настройки: v2-файл + миграция (HEX-значения, массивы key.N)
- 11-30 | R5 | DI-шов 1: composition root + restart (прогон 33)
- 11-30 | R5 | SPI-каркас + spi-arch.md написан с нуля; лицензия CC BY-NC 4.0 в LICENSE
- 11-30 | R5 | Фаза 2.1: mgstest удалён (85 файлов); Фаза 2.2: LoRa/protArdBadVlt/protArdTerm (9 файлов)
- 11-30 | R4 | BLE-стек выбран: elephant-ble (WinRT/JNA), Linux-bluez удалён из pom
- 12-01 | R5 | Фаза 1: баг-бэклог №1–42 закрыт (characterization нашёл)
- 12-01 | R5 | DI-шов 2: SpringContextHolder удалён; Фаза 3: AnswerSaverSync async, ComDataCollector race, MyProperties deprecated (DI)
- 12-01 | R4 | BLE консолидирован: единый транспорт + панель + пул; NUS-терминал; опрос по воздуху
- 12-01 | R2 | Старый реестр удалён (ProtocolsList + switch); BuiltInProtocolFactory; версия 2.0.1

## 2026-12-02 / 12-04

- 12-02 | R5 | mvn -B verify: 1171 тест, CI success
- 12-04 | R5 | LeftPanelService: сценарий вкладок/соединений вынесен из Swing
- 12-04 | R2 | П.11: ble-core 0.4.0 release-сборка, local-mvn

## 2026-12-05 / 12-06

- 12-05 | R1 | SettingsService: логика окна настроек вынесена из Swing; 7 панелей стали тонкими
- 12-05 | R5 | БКМ-4 проверен на реальном COM85; pom 2.0.2 + флаг контракта LEGACY|COMPARE|NEW
- 12-06 | R3 | MSK_MGU_UsbAdc10 каталог; проверен в COMPARE и NEW
- 12-06 | R3 | БКМ-4 в NEW (&V? &F? &G?, запись &G0/&G1)
- 12-06 | R3 | Каталоги у всех 27 встроенных протоколов; usesCatalogDecode=true у всех; ComDataCollector поддержал текстовые каналы
- 12-06 | R5 | Передача на другой ПК задокументирована (hw-check.md)

## 2026-12-07 / 12-08

- 12-07 | R3 | OWON SPE3051 проверен на COM89 (чтение/запись/лимиты/OUTPut)
- 12-07 | R3 | ARD_FEE_BRD_METER проверена на COM90 (F/MMESU/CONC?/FPWR/SLAS/SDAS)
- 12-07 | R2 | Dynament: фикс DLE-stuffing в live-кадре getConc; golden-тесты по реальным COM9 кадрам
- 12-08 | R3 | ARD_MIPEX_EMU проверен на COM91 в NEW; п.8 «Проверка на железе» закрыт
- 12-08 | R2 | Эмулятор BeLead создан и доведён до официальной утилиты SomeProgramm (декомпиляция, EN-сборка); полный стек эмуляции в protocols/devices/belead/emulation

## 2026-12-09

- 12-09 | R5 | П.7 «Нормальные пакеты» закрыт: transport/ наверху, device/ → protocols/device, utilites/ растворён; ArchUnit coreIsPure + правило настроек
- 12-09 | R2 | П.12 «Эмулятор BeLead» закрыт: 校零/校准 с физикой, газы CH4/C3H8/C4H10, панель управления слона, команды readLive/readConfig/configEnter/configExit
- 12-09 | R1 | Настройки: веб-дубль /settings (server/polling/log/appearance/connections/loglevel), LogFolderService (список/очистка/zip), офлайн-режим по умолчанию, тема выпадающим списком, фикс перекрытия меню
- 12-09 | R2 | Плагины: веб-дубль /plugins (таблица, вкл/выкл, ADMIN), «Добавить плагин (jar)» в GUI и Web (installJar с .part-стейджингом)
- 12-09 | R1 | Меню «Утилиты»: порядок HID/BLE/Список команд; Serial-трафик — заглушка «в разработке»

## 2026-12-10

- 12-10 | R1 | HID-устройства + HID-монитор → веб (HidLifecycleService, HidMonitorService, /hid)
- 12-10 | R1 | BLE-устройства + NUS-терминал → веб (BleLifecycleService, BleTerminalService, /ble)
- 12-10 | R1 | Список команд → веб (CommandCatalogService, /commands)
- 12-10 | R1 | Serial-трафик → веб-заглушка /serialTraffic
- 12-10 | R1 | Переадресация вкладок → веб (TabRedirectService, /tabRedirect; починено ядро AnswerStorage/MyProperties)
- 12-10 | R1 | WebSocket (Vega) → веб (VegaConsoleService, /vega)
- 12-10 | R1 | Пользовательские правила → веб (CustomRulesService, /rules; фикс RuleFactory long)
- 12-10 | R1 | Меню Web ↔ Swing гармонизировано (мёртвые ссылки убраны)
- 12-10 | R1 | ACU10FD-MM: вынос сценария начат (protocols.acu10fd, Acu10fdService, characterization)
- 12-10 | R1 | ACU10FD-MM: веб-дубль /acu (порт, расход, смесь, журнал); сверка на приборе ещё впереди
- 12-10 | R1 | STU MCPS: модель, тонкие диалоги и страница /stu-mcps
- 12-10 | R2 | plugin-api 1.0.0 вынесен в local-mvn; семпл arduino-diy собирается против jar (раньше очереди окон)
- 12-10 | R1 | О программе → /about (AboutInfo общий для диалога и страницы)
- 12-10 | R5 | Документы разложены по ролям: roadmap/todo/backlog(+details), файл ≤200 строк
- 12-10 | R1 | Обновления (программа + лаунчер): проверка в настройках веба, загрузка из веба не делается
- 12-10 | R1 | Просмотр логов: GET /api/v1/logs/view (хвост, path traversal закрыт), клик по файлу в настройках
- 12-10 | R1 | Ресурсы системы: /resources (среда, память JVM, CPU, потоки)
- 12-10 | R1 | Приборы: меню-заглушки в вебе; панели управления приборов в веб не переносятся (решение автора); STU MCPS — единственная полная страница
- 12-10 | R1 | BLE-карточка: .form перерисован и подключён, контролы привязаны к MainWindow
- 12-10 | R1 | STU MCPS: characterization serial-сервиса (12) + виртуальный прибор McpsDeviceModel (10) + кросс-тест хост↔модель (5) + SequencePulseService (11) + McpsChannelLogic (9); диалоги и панель стали тонкими; веб /stu-mcps
- 12-10 | R1 | NPE на старте: адаптеры BLE-карточки удалены из формы, мёртвый код снят
- 12-10 | R2 | Архитектура плагинов переосмыслена: манифест-формат (ТЗ docs/architecture/plugin-manifest.md, 192 строки) — папка с YAML вместо jar
- 12-10 | R2 | Пилот 1: БКМ-4 манифест (11 команд, 5 каналов, панель из словаря виджетов) + ManifestSpec (4 теста) + ManifestSerialLink + ManifestPilotFrame; меню «БКМ-4 — пилот манифеста»

## 2026-12-11

- 12-11 | R1 | Полиномы TC290: закрыто — код не меняется, тестов не будет (решение автора)
- 12-11 | R2 | Пилот 1 манифестов: БКС (plugin.yaml + загрузчик + рендерер, меню «БКС — пилот манифеста»); Naruto упоминания удалены
- 12-11 | R5 | NPE на старте: адаптеры BLE-карточки удалены из формы, мёртвый код снят
- 12-11 | R1 | Зависание при закрытии панелей: Swing-таймеры без остановки держали JVM (STU control — dispose→shutdown; пилот манифеста — repeat-таймеры; shutdown() добавлен во все панели управления)
- 12-11 | R2 | Характеризация Boto800TcpEmulator (17 тестов): всеядность адресов, карта регистров, служебные блоки, ramp/полка, зажимы; регламент таргетных прогонов -Djacoco.skip=true
- 12-12 | R2 | BeLead characterization: BeLeadRequestAssembler (13 т., 90%), BeLeadResponder (16 т., 96.5%) — DAT/ACK/NAK, DLE-стаффинг, setZero/setConc, ручной ответ; найдены и исправлены 3 неверных ожидания (LE/байты статуса/нибблы)
- 12-12 | R2 | BeLead утилиты вынесены (единообразие с STU): BeLeadEmuSupport (parseHex/hex/RingLog, 100% покрытия, BeLeadEmuSupportTest), панель стала тоньше; BeLeadEmulationPanel осталась с GUI-логикой (1861 инстр) — следующий кандидат
- 12-12 | R2 | Testa + Binder: оживлены сломанные тесты (BinderServerServiceModbus — открыты хелперы MBAP/CRC; TestaServerServiceDatagram — byte-касты и видимость парсеров); parseHex дедуп в MyUtilities (единая реализация для BeLead/Testa, +3 теста, барьер 100% инструкций держится)
- 12-12 | R5 | Точка композиции: ApplicationGraph → CompositionRoot (+ProgramUpdater); JmenuFile — один конструктор вместо шести, рестарт обновляет меню одним updateRoot; окна настроек получают бины через цепочку
- 12-12 | R5 | Синглтон MyProperties ликвидирован: INSTANCE/getInstance/restoreInstance/destroy удалены, @Deprecated снят; ProgramUpdater стал @Service; коллекторы, DeviceAnswer, Localization, BLE/HID получают свойства явно (11 вызовов getInstance → 0)
- 12-12 | R5 | Версия: устаревший fallback «Version 1.8.48» заменён на Implementation-Version из манифеста jar (dev-запуск — «Version unknown»)
- 12-12 | R8 | Checkstyle по пакетам доведён до нуля: transport, services, plugins, bootstrap, config, web (тесты web — отложено), main-файл; pom: Mockito/byte-buddy подключены как -javaagent в surefire (флейк self-attach)
- 12-24 | R2 | FEE_BOARD мост: подтверждён characterization-тестами ArdFeeBrdMeterCommandRegistryTest (6 т.) — классика (фикс. смещения) и мост (переменные поля со знаком, авто-детект по байту 1) дают одинаковые значения, CRC защищает оба; TestaCommands characterization (12 т., TestaCommands 100%)
- 12-24 | R2 | FEE_BOARD авто-детект усилен: раньше мост ловился только по знаку «+»/«−» в байте 1 (положительная температура моста без плюса терялась); теперь — fallback «классика не разобралась → мост» + тесты (9 т., в т.ч. мост без плюса и кривые поля)
- 12-24 | R2 | FVD-1 как манифест-плагин: plugins/fvd1/plugin.yaml (13 команд документа, CRLF), меню «FVD-1 — пилот манифеста»; автотесты: Fvd1ManifestTest (6, сверка кадров с Fvd1CommandRegistry) + Fvd1Com0comEndToEndTest (5, сквозной через пару com0com COM40/41 с фейковым прибором, assumeTrue при отсутствии пары) — 22/22 зелёные