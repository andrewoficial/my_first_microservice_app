# Elephant Monitor

Elephant Monitor — приложение для обмена данными с различными приборами. Поддерживаются подключения по COM-портам, BLE (Bluetooth Low Energy) и HID, с дополнительным веб-интерфейсом на базе Spring Boot.

Назначение системы — централизованная работа с большим количеством устройств: обмен командами по выбранному протоколу, визуализация результатов измерений, ведение журналов и настройка приборов как из настольного клиента, так и из браузера.

## Ключевые характеристики

- **Две пользовательские среды.** Настольный клиент на Java Swing (FlatLaf) и веб-интерфейс (Spring Boot 4, Thymeleaf, WebSocket) с общими сервисами и единым контрактом данных.
- **Поддержка протоколов приборов.** Набор встроенных протоколов (БКМ-4, OWON SPE3051, ACU10FD-MM, USBADC10 и др.), каждый из которых подобран и проверен. Журнал проверок ведётся в [docs/hw-check.md](docs/hw-check.md).
- **Собственная BLE-библиотека.** Взаимодействие с BLE построено на библиотеке [elephant-ble](https://github.com/andrewoficial/elephant-ble), включая нативное ядро (WinRT DLL, `blecore_winrt.dll`). DLL упакована в jar, подключение — через локальный Maven-репозиторий `local-mvn/`.
- **Декларативная система плагинов.** Внешний прибор описывается папкой с YAML-манифестом (транспорт, команды с regex-разбором ответов, каналы, панель управления), Java-хуки служат расширением. Описание контрактов — [docs/architecture/plugin-manifest.md](docs/architecture/plugin-manifest.md).
- **Качество кода.** Автотесты (JUnit 5), архитектурные правила ArchUnit, отчёты покрытия JaCoCo, статическая проверка Checkstyle.

## Технологии

- Java 17, Maven
- Java Swing + FlatLaf, IntelliJ Forms, JFreeChart
- Spring Boot 4: Web, Data JPA, Security, Validation, WebSocket, Thymeleaf
- Базы данных: PostgreSQL, H2, Apache Commons DBCP2 (пул соединений)
- Работа с оборудованием: jSerialComm (COM), elephant-ble (BLE, JNA/WinRT), hid4java (HID)
- Тестирование: JUnit 5, ArchUnit, JaCoCo, Checkstyle
- Lombok

## Архитектура

Проект разделён на слои: ядро (`core`, `transport`, `services`), настольный интерфейс (`gui`) и веб-интерфейс (`web`). Обмен с приборами идёт через единый контракт `DeviceCatalog` / `Codec` / `Session`: протокол описывается каталогом команд, кодеком и сессией, что делает ядро независимым от конкретного прибора и способа подключения (COM, BLE, HID). Правила зависимостей между слоями закреплены тестами ArchUnit.

Подробные материалы: [docs/roadmap.md](docs/roadmap.md), [docs/todo.md](docs/todo.md), [docs/architecture](docs/architecture).

## Запуск

Требования:

- JDK 17;
- Maven (зависимости подключаются автоматически, включая локальный репозиторий `local-mvn/` — сборка работает сразу после `git clone`);
- файл `configAcces.properties` в директории `src/main/resources`.

Сборка и запуск:

```
mvn package
```

## Документация

- [docs/roadmap.md](docs/roadmap.md) — долгосрочные цели развития;
- [docs/todo.md](docs/todo.md) — текущие задачи;
- [docs/architecture/plugin-manifest.md](docs/architecture/plugin-manifest.md) — контракт плагинов;
- [docs/hw-check.md](docs/hw-check.md) — журнал проверок на оборудовании.

## Лицензия

##### CC BY-NC 4.0 в следующей нотации:
  ###### RU
     Creative Commons Attribution-NonCommercial 4.0 Международная общедоступная лицензия
     
     Осуществляя Лицензионные права (определенные ниже), Вы принимаете и соглашаетесь соблюдать положения и условия настоящей публичной лицензии Creative Commons Attribution-NonCommercial 4.0 International ("Публичная лицензия"). В той мере, в какой эта Публичная лицензия может быть истолкована как договор, Вам предоставляются Лицензионные права при условии, что Вы принимаете настоящие положения и условия, а Лицензиар предоставляет Вам такие права с учетом выгод, которые Лицензиар получает от предоставления Лицензируемых материалов. на этих условиях.
     
     Вы можете:
     - Распространять — копируйте и распространяйте материал на любом носителе и в любом формате
     - Адаптировать — изменять, адаптировать и создавать на основе 
     
     На следующих условиях:
     - Авторство — вы должны предоставить ссылку на лицензию и указать, ссылку на репозиторий проекта, были ли внесены изменения. Вы можете сделать это любым разумным способом, но никоим образом не предполагающим, что лицензиар одобряет вас или ваше использование.
     - NonCommercial — Вы не можете использовать материал в коммерческих целях.
     
  ###### EN
    Creative Commons Attribution-NonCommercial 4.0 International Public License
    
    By exercising the Licensed Rights (defined below), You accept and agree to be bound by the terms and conditions of this Creative Commons Attribution-NonCommercial 4.0 International Public License ("Public License"). To the extent this Public License may be interpreted as a contract, You are granted the Licensed Rights in consideration of Your acceptance of these terms and conditions, and the Licensor grants You such rights in consideration of benefits the Licensor receives from making the Licensed Material available under these terms and conditions.
    
    You are free to:
    - Share — copy and redistribute the material in any medium or format
    - Adapt — remix, transform, and build upon the material
    
    Under the following terms:
    - Attribution — You must give appropriate credit, provide a link to the license,link to the github page project and indicate if changes were made. You may do so in any reasonable manner, but not in any way that suggests the licensor endorses you or your use.
    - NonCommercial — You may not use the material for commercial purposes.

## Ответственность
###### RU
    Программный продукт, представленный в этом репозитории, предоставляется "как есть" без каких-либо явных или подразумеваемых гарантий, включая, но не ограничиваясь, подразумеваемыми гарантиями коммерческой ценности, пригодности для конкретной цели и невыполнения прав. 
    Разработчик не несет ответственности за любые проблемы, ошибки или неполадки, возникшие при использовании данного продукта. Использование продукта осуществляется на ваш собственный риск.
      
###### EN
    The software product provided in this repository is provided "as is" without warranty of any kind, either express or implied, including, but not limited to, the implied warranties of merchantability, fitness for a particular purpose, and non-infringement.
    The developer is not responsible for any problems, errors or malfunctions that occur when using this product. Use of the product is at your own risk.

## Обратная связь
Ниже найдете список ссылок для связи с автором.

| Платформа     | Ссылка                                                                    | Отвечу за |
| ------------- |:-------------------------------------------------------------------------:| --------- |
| Почта         | [Ссылка](mailto:andrewoficial@yandex.ru "Ссылка")                         | 24 часа   |
| LinkedIn      | [Ссылка](https://www.linkedin.com/in/andrey-kantser-126554258/ "Ссылка")  | 3 часа    |
| Telegram      | [Ссылка](https://t.me/function_void "Ссылка")                             | 5 минут   |
