@echo off
rem Сборка jar плагина FVD-1 вручную.
rem Использование: build.cmd [путь-к-plugin-api.jar] [имя-выходного-jar]
rem По умолчанию jar ищется в локальном репозитории Maven.

setlocal
set API_JAR=%1
if "%API_JAR%"=="" set API_JAR=%USERPROFILE%\.m2\repository\org\example\plugin-api\1.0.0\plugin-api-1.0.0.jar
set OUT_JAR=%2
if "%OUT_JAR%"=="" set OUT_JAR=fvd1-1.0.0.jar

set OUT_DIR=%TEMP%\fvd1-plugin-classes
if exist "%OUT_DIR%" rmdir /s /q "%OUT_DIR%"
mkdir "%OUT_DIR%"

javac -encoding UTF-8 -cp "%API_JAR%" -d "%OUT_DIR%" src\org\example\plugins\samples\Fvd1Catalog.java
if errorlevel 1 (
    echo Сборка НЕ выполнена: ошибки компиляции
    exit /b 1
)

jar cf "%OUT_JAR%" -C "%OUT_DIR%" org -C . META-INF
echo Готово: %OUT_JAR%
echo Положите его в папку plugins\ слона 2.0.2 и перезапустите программу.
endlocal
