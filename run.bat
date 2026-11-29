@echo off
setlocal
cd /d "%~dp0"

if not exist "target\object-detection.jar" (
    echo Building the app...
    call mvnw.cmd -q -DskipTests package
    if errorlevel 1 (
        echo Build failed.
        pause
        exit /b 1
    )
)

set "JAVA=java"
if defined JAVA_HOME set "JAVA=%JAVA_HOME%\bin\java.exe"

if not exist "%JAVA%" (
    where java >nul 2>nul
    if errorlevel 1 (
        echo Java was not found.
        echo Install JDK 17 or newer, or set JAVA_HOME.
        pause
        exit /b 1
    )
    set "JAVA=java"
)

"%JAVA%" --enable-native-access=ALL-UNNAMED -Dfile.encoding=UTF-8 -jar "target\object-detection.jar"
if errorlevel 1 pause
