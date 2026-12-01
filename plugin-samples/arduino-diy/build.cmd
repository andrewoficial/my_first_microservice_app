@echo off
setlocal
set SAMPLE_DIR=%~dp0
set SAMPLE_DIR_NO_SLASH=%SAMPLE_DIR:~0,-1%
set ROOT=%SAMPLE_DIR%..\..
set BUILD_DIR=%SAMPLE_DIR%build\classes

if not exist "%ROOT%\target\classes" (
    echo Build the host first: mvn -B package
    exit /b 1
)

if exist "%BUILD_DIR%" rmdir /s /q "%BUILD_DIR%"
mkdir "%BUILD_DIR%" || exit /b 1

javac -encoding UTF-8 -cp "%ROOT%\target\classes" -d "%BUILD_DIR%" ^
    "%SAMPLE_DIR%src\main\java\org\example\plugins\samples\ArduinoDiyCatalog.java" || exit /b 1

jar --create --file "%ROOT%\plugins\arduino-diy-1.0.3.jar" ^
    -C "%BUILD_DIR%" . -C "%SAMPLE_DIR_NO_SLASH%" META-INF || exit /b 1

echo Sample plugin built: %ROOT%\plugins\arduino-diy-1.0.3.jar
endlocal
