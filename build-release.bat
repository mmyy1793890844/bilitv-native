@echo off
setlocal EnableExtensions

cd /d "%~dp0"

if "%JAVA_HOME%"=="" (
  if exist "<local-toolchain-dir>\bin\jdk\jdk-17.0.20.1+1\bin\java.exe" (
    set "JAVA_HOME=<local-toolchain-dir>\bin\jdk\jdk-17.0.20.1+1"
  ) else if exist "<local-toolchain-dir>\jdk-17.0.21.1+2\bin\java.exe" (
    set "JAVA_HOME=<local-toolchain-dir>\jdk-17.0.21.1+2"
  )
)

if "%ANDROID_HOME%"=="" (
  if exist "<local-toolchain-dir>\sdk" (
    set "ANDROID_HOME=<local-toolchain-dir>\sdk"
  ) else (
    set "ANDROID_HOME=%LOCALAPPDATA%\Android\Sdk"
  )
)
if "%ANDROID_SDK_ROOT%"=="" (
  set "ANDROID_SDK_ROOT=%ANDROID_HOME%"
)

set "BUILD_ROOT=%USERPROFILE%\.gradle\bilitv-native-build"
set "SOURCE_APK=%BUILD_ROOT%\app\outputs\apk\release\app-release.apk"
set "OUTPUT_DIR=%BUILD_ROOT%\release-apks"

if not exist "%OUTPUT_DIR%" mkdir "%OUTPUT_DIR%"

echo Building BiliTVNative release APKs...
echo Android SDK: %ANDROID_HOME%
echo Output directory: %OUTPUT_DIR%
echo.

if "%~1"=="" (
  call :build_abi armeabi-v7a
  if errorlevel 1 goto failed
) else (
  call :build_abi "%~1"
  if errorlevel 1 goto failed
)

echo.
echo Release APKs are ready:
if exist "%OUTPUT_DIR%\BiliTVNative-armeabi-v7a-release.apk" echo   %OUTPUT_DIR%\BiliTVNative-armeabi-v7a-release.apk
if exist "%OUTPUT_DIR%\BiliTVNative-arm64-v8a-release.apk" echo   %OUTPUT_DIR%\BiliTVNative-arm64-v8a-release.apk
if not "%CI%"=="1" pause
exit /b 0

:build_abi
set "TARGET_ABI=%~1"

if /i not "%TARGET_ABI%"=="armeabi-v7a" if /i not "%TARGET_ABI%"=="arm64-v8a" (
  echo Unsupported release ABI: %TARGET_ABI%
  echo Supported values: armeabi-v7a, arm64-v8a
  exit /b 1
)

if /i "%TARGET_ABI%"=="arm64-v8a" (
  echo arm64-v8a is not enabled in app/build.gradle.kts releaseAbis yet.
  echo Add arm64-v8a to releaseAbis and make sure all native libraries have 64-bit builds first.
  exit /b 1
)

echo Building target ABI: %TARGET_ABI%
set "LOCAL_GRADLE=<local-toolchain-dir>\gradle\gradle-9.4.1\bin\gradle.bat"
if exist "%LOCAL_GRADLE%" (
  call "%LOCAL_GRADLE%" :app:assembleRelease -PtargetAbi=%TARGET_ABI% --offline
) else (
  call "%~dp0gradlew.bat" :app:assembleRelease -PtargetAbi=%TARGET_ABI%
)
if errorlevel 1 exit /b 1

if not exist "%SOURCE_APK%" (
  echo Release APK was not generated: %SOURCE_APK%
  exit /b 1
)

set "OUTPUT_APK=%OUTPUT_DIR%\BiliTVNative-%TARGET_ABI%-release.apk"
copy /y "%SOURCE_APK%" "%OUTPUT_APK%" >nul
if errorlevel 1 (
  echo Failed to copy release APK to: %OUTPUT_APK%
  exit /b 1
)

echo Created: %OUTPUT_APK%
echo.
exit /b 0

:failed
echo.
echo Build failed.
if not "%CI%"=="1" pause
exit /b 1
