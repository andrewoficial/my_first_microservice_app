@echo off
setlocal
set SAMPLE_DIR=%~dp0
set SAMPLE_DIR_NO_SLASH=%SAMPLE_DIR:~0,-1%
set ROOT=%SAMPLE_DIR%..\..
set BUILD_DIR=%SAMPLE_DIR%build\classes
set API_JAR=%ROOT%\local-mvn\org\example\plugin-api\1.0.0\plugin-api-1.0.0.jar

if not exist "%API_JAR%" (
    echo Missing plugin-api jar: %API_JAR%
    echo Build it: mvn -f plugin-api\pom.xml -B package
    exit /b 1
)

if exist "%BUILD_DIR%" rmdir /s /q "%BUILD_DIR%"
mkdir "%BUILD_DIR%" || exit /b 1

javac -encoding UTF-8 -cp "%API_JAR%" -d "%BUILD_DIR%" ^
    "%SAMPLE_DIR%src\main\java\org\example\plugins\samples\ArduinoDiyCatalog.java" || exit /b 1

jar --create --file "%ROOT%\plugins\arduino-diy-1.0.3.jar" ^
    -C "%BUILD_DIR%" . -C "%SAMPLE_DIR_NO_SLASH%" META-INF || exit /b 1

echo Sample plugin built: %ROOT%\plugins\arduino-diy-1.0.3.jar
endlocal
