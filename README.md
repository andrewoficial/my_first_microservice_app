# Elephant Monitor

## Описание

Elephant Monitor - это приложение, которое на данный момент больше всего похоже на терминал для COM-порта. 
Целевая идея приложения - система управления большим количеством устройвств, подключенных к множеству com-портов с возможностью визуализации результата выполнения команд, 
возможностью индивидуальной настройки приборов, возможности отображения данных в браузере.

Начиная с версии 1.8.57 монитор умеет общаться с устройствами и по **BLE** (Bluetooth Low Energy) — как из главного окна, так и из отдельной утилиты «BLE-устройства» с NUS-терминалом. 




## Технологии

В данном приложении были использованы следующие технологии и инструменты:

- Java: Основной язык программирования, на котором написано приложение.
- Java swing для реализации нативного пользовательского интерфейса.
- jSerialComm для управления соединениями с com-портами.
- elephant-ble (io.blecore:ble-core, JNA) для поддержки BLE (Bluetooth Low Energy) через WinRT.
- JFree для визуализации результатов выполнения команд.
- JUnit для написания автотестов и обеспечения надежности и корректности работы приложения.
- Log4j для логирования событий и отладки.
- Apache Commons DBCP для управления подключениями к базам данных.
- Spring Data JPA для для реализации Java Persistence API (для сохранения объектов в базе данных)
- Spring Starter Validation для проверки данных, приходящих от пользователя (через web-интерфейс)
- Spring security для реализации авторизации пользователей, получения токенов.
- Spring oauth2 для реализации авторизации по стандарту OAuth 2.0.
- Lombok для автоматической генерации гетеров и сетеров.
- Maven: Использован для управления зависимостями и сборки проекта.



## Запуск приложения
Для успешного запуска приложения Вам понадобиться:
- Java Runtime Environment (JRE) или Java Development Kit (JDK): Java-17. 

- Все зависимости, указанные в файле pom.xml для Maven.

- Необходим файл configAcces.properties в  директории src/main/resources. 

    

## BLE-поддержка

Работа с BLE построена на собственной библиотеке [elephant-ble](https://github.com/andrewoficial/elephant-ble)
(`io.blecore:ble-core`, JNA-биндинг к нативному WinRT-ядру). DLL (`blecore_winrt.dll`) упакована внутрь jar,
репозиторий `local-mvn/` в корне проекта подключён как file://-репозиторий Maven — дополнительных шагов
для сборки на новой машине не требуется (`git clone` → `mvn package`).

Что умеет (Windows, Bluetooth-радио включено):

- **Главное окно**: тип соединения `BLE` — поиск устройств по эфиру (~6 с), подключение по стандартному
  Nordic UART Service (RX `6E400002…`, TX `6E400003…`), терминал и опрос выбранным протоколом
  (например `ESP_KANTSER_BLE_EMU`) через воздух, логирование как по COM.
- **Утилиты → BLE-устройства**: сканер с живым RSSI и NUS-терминал — подключение двойным кликом,
  обмен ASCII-командами (CR в конце настраивается), история команд, правый клик — копирование адреса.
- **Панель ESP32:KantserBLE** (ESP_KANTSER_BLE_EMU): переключатель транспорта COM/BLE — один и тот же
  набор команд и автоопрос шапки работают и по USB-serial, и по воздуху.

Особенности: колбэки ядра приходят с нативных потоков (в UI маршалируются через EDT); одна запись
в полёте на соединение, длинные кадры режутся по MTU-3; остановка скана перед подключением —
скан и коннект конкурируют за радио.

Smoke-тест нативного стека (вручную, Windows с Bluetooth):

```
mvn test -Dtest=BleStackSmokeTest -Dble.smoke=true
```

    

## Проверка на железе

Живой журнал с портами, линиями, сырыми TX/RX и выводами — [hw-check.md](docs/hw-check.md).

| Устройство | Протокол | Что проверено | Дата |
|---|---|---|---|
| БКМ-4 | `BKM4_DEVICE` | read-only `&A? &V? &S? &F? &G?`, запись `&G0/&G1`, `COM85`, 9600 8N1, `CR`; режим `NEW`: encode/decode по каталогу, 1 канал на команду | 2026-12-06 |
| OWON SPE3051 | `OWON_SPE3051` | `*IDN?`, `MEAS:VOLT/CURR/POW?`, `OUTPut?`, `VOLT/CURR?`, `VOLT/CURR:LIM?`; запись `VOLT/CURR`, лимиты, `OUTPut`; `COM89`, 115200 8N1, `CRLF`; `NEW` decode | 2026-12-07 |
| ARD_FEE_BRD_METER | `ARD_FEE_BRD_METER` | `F`, `MMESU`, `CONC?`, `FPWR?`, `SREV?`, `SRAL?`, `%**`, `GCOEF`; запись `FPWR`, `SLAS`/`SDAS` (200→10/20→200/10); `COM90`, 57600 8N1, `CR`; `NEW` decode для `F`/`CONC?`/`FPWR`/`SRAL?`/`%**`, остальное — fallback; исправлен `CONC?` без `PWR` | 2026-12-07 |
| MSK_MGU USBADC10 | `MSK_MGU_UsbAdc10` | `ginf`/`gcon`/`gdta`, `COM7`, 57600 8N1; режимы `COMPARE` и `NEW`; encode совпал, decode ok 13/10/10 каналов; переподключение и логирование | 2026-12-06 |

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
