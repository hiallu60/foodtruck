@echo off
setlocal
cd /d "%~dp0"
if exist "..\..\work\jdk21.0.13_1\bin\java.exe" (
  set "JAVA_HOME=%CD%\..\..\work\jdk21.0.13_1"
  set "GRADLE_USER_HOME=%CD%\..\..\work\gradle-local"
)
set "JAR=build\libs\foodtruck-0.0.6-SNAPSHOT.jar"
if not exist "%JAR%" goto build
if /i "%~1"=="build" goto build
goto launch
:build
call gradlew.bat --no-daemon --project-cache-dir .gradle-local bootJar
if errorlevel 1 exit /b 1
:launch
set "ADMIN_PIN="
set /p "ADMIN_PIN=Set admin PIN for this run: "
if not defined ADMIN_PIN exit /b 1
set "SPRING_PROFILES_ACTIVE=local"
set "SERVER_ADDRESS=127.0.0.1"
if defined JAVA_HOME set "PATH=%JAVA_HOME%\bin;%PATH%"
java -jar "%JAR%"
