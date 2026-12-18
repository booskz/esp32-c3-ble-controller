@echo off
set "JAVA_HOME=C:\Program Files\BellSoft\LibericaJDK-17"
set "ANDROID_HOME=C:\Users\chunk\Android\Sdk"
set "ANDROID_SDK_ROOT=C:\Users\chunk\Android\Sdk"
set "PATH=C:\Users\chunk\Android\gradle-8.9\bin;C:\Users\chunk\Android\Sdk\platform-tools;%PATH%"
cd /d "%~dp0"
gradle assembleDebug --console=plain
if errorlevel 1 exit /b %errorlevel%
echo.
echo APK: %~dp0app\build\outputs\apk\debug\app-debug.apk
pause