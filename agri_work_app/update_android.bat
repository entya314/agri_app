@echo off
setlocal EnableExtensions DisableDelayedExpansion
set "RESULT=1"
set "OLD_CP="
for /f "tokens=2 delims=:" %%C in ('chcp') do set "OLD_CP=%%C"
chcp 65001 >nul
pushd "%~dp0" || goto :folder_error

set "APK=app\build\outputs\apk\debug\app-debug.apk"
set "TARGET=-d"
if not "%~1"=="" set "TARGET=-s "%~1""

rem Use the same SDK as Android Studio. Decode sdk.dir=C\:\\Users\\... from local.properties.
set "SDK_DIR="
if exist "local.properties" (
    for /f "usebackq tokens=1,* delims==" %%K in ("local.properties") do if /i "%%K"=="sdk.dir" set "SDK_DIR=%%L"
)
if defined SDK_DIR set "SDK_DIR=%SDK_DIR:\:=:%"
if defined SDK_DIR set "SDK_DIR=%SDK_DIR:\\=\%"
if not defined SDK_DIR set "SDK_DIR=%ANDROID_HOME%"
if not defined SDK_DIR set "SDK_DIR=%ANDROID_SDK_ROOT%"
if not defined SDK_DIR set "SDK_DIR=%LOCALAPPDATA%\Android\Sdk"
if not defined ANDROID_HOME if exist "%SDK_DIR%\platforms" set "ANDROID_HOME=%SDK_DIR%"
if not defined JAVA_HOME if exist "%ProgramFiles%\Android\Android Studio\jbr\bin\java.exe" set "JAVA_HOME=%ProgramFiles%\Android\Android Studio\jbr"

echo [1/3] デバッグAPKを作成しています...
call ".\gradlew.bat" :app:assembleDebug
if not "%ERRORLEVEL%"=="0" goto :build_error
if not exist "%APK%" goto :build_error
echo APK: "%CD%\%APK%"

echo [2/3] Android端末の接続を確認しています...
set "ADB=%SDK_DIR%\platform-tools\adb.exe"
if not exist "%ADB%" set "ADB="
if not defined ADB for %%A in (adb.exe) do set "ADB=%%~$PATH:A"
if not defined ADB goto :adb_error
"%ADB%" %TARGET% get-state
if not "%ERRORLEVEL%"=="0" goto :device_error

echo [3/3] 畑の作業日誌をインストールしています...
"%ADB%" %TARGET% install -r "%APK%"
if not "%ERRORLEVEL%"=="0" goto :install_error
echo 完了しました。端末で「畑の作業日誌」を開いてください。
set "RESULT=0"
goto :done

:build_error
echo [ERROR] APKを作成できませんでした。上のビルドログを確認してください。
goto :done

:adb_error
echo [ERROR] adb.exe が見つかりません。Android SDK Platform-Tools を確認してください。
goto :done

:device_error
echo [ERROR] USBデバッグを有効にして、端末でこのPCからの接続を許可してください。
echo 複数の端末がある場合は、次の一覧からシリアル番号を指定してください。
"%ADB%" devices -l
echo 例: update_android.bat SERIAL
goto :done

:install_error
echo [ERROR] インストールに失敗しました。上のエラーを確認してください。
echo 署名が異なる場合は、以前と同じ署名鍵でビルドしてください。
echo 記録を保護するため、アプリは自動削除しません。
goto :done

:folder_error
echo [ERROR] プロジェクトのフォルダーを開けませんでした。
goto :finish

:done
popd
:finish
if not defined AGRI_NO_PAUSE pause
if defined OLD_CP chcp %OLD_CP% >nul
exit /b %RESULT%
