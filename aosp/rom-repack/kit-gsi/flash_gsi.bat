@echo off
setlocal
rem FutureOS GSI kit - flash the GSI to system_a on the Qin F22 Pro and WIPE DATA.
rem Way back: restore_stock.bat (flashes system_a/product_a from ..\backup\images).
set "HERE=%~dp0"
set "PT=%LOCALAPPDATA%\Android\Sdk\platform-tools"
set "ADB=%PT%\adb.exe"
set "FB=%PT%\fastboot.exe"
set "IMG=%HERE%images\system_a.img"
set "BAK=%HERE%..\backup\images"

if not exist "%IMG%" ( echo Missing %IMG% & exit /b 1 )
if not exist "%HERE%VERSION.txt" ( echo The kit is not complete. Run gsi_kit.sh again. & exit /b 1 )
if not exist "%HERE%apps\apps.tsv" ( echo The kit has no apps. Run gsi_kit.sh again. & exit /b 1 )
if not exist "%BAK%\system_a.img" ( echo No stock backup in %BAK% - refusing to flash without a way back. & exit /b 1 )
echo Checking SHA256 of the GSI image...
powershell -NoProfile -Command "$h=(Get-FileHash -Algorithm SHA256 '%IMG%').Hash.ToLower(); $exp=((Get-Content '%HERE%images\SHA256SUMS' | Select-String 'system_a.img').Line -split '\s+')[0]; if($h -ne $exp){Write-Host 'SHA256 MISMATCH - stopping'; exit 1} else {Write-Host 'SHA256 OK'}"
if errorlevel 1 exit /b 1

echo.
echo  This flashes the GSI (Android 12 AOSP) to system_a and ERASES ALL DATA on the phone
echo  (apps, messages, contacts, photos). Kernel, modem, vendor and IMEI partitions are not touched.
set /p OK= Type YES to continue:
if not "%OK%"=="YES" ( echo Cancelled. & exit /b 1 )

"%ADB%" get-state >nul 2>&1 && "%ADB%" reboot fastboot
echo Waiting for fastbootd...
"%FB%" getvar is-userspace 2>&1 | findstr /i /c:"is-userspace: yes" >nul
if errorlevel 1 ( echo Phone is not in fastbootd ^(userspace^). Stopping, nothing flashed. & exit /b 1 )
"%FB%" getvar current-slot 2>&1 | findstr /i /r /c:"current-slot: *a *$" >nul
if errorlevel 1 ( echo Active slot is not a. Stopping, nothing flashed. & exit /b 1 )

"%FB%" flash system_a "%IMG%"
if not errorlevel 1 goto wipe
echo.
echo  Flash failed - usually not enough room in super. Deleting product_a frees ~200MB
echo  (restore_stock.bat puts it back).
set /p OK2= Type YES to delete product_a and retry:
if not "%OK2%"=="YES" ( echo Stopped. The phone is in fastbootd: run restore_stock.bat. & exit /b 1 )
"%FB%" delete-logical-partition product_a
"%FB%" flash system_a "%IMG%"
if errorlevel 1 ( echo Flash failed again. Run restore_stock.bat. & exit /b 1 )

:wipe
"%FB%" -w
if errorlevel 1 ( echo Data wipe failed. Do a factory reset from recovery before booting. & exit /b 1 )
"%FB%" reboot
echo Done. First boot can take several minutes.
echo Then: enable USB debugging on the phone and run install_apps.bat. It ends with the FutureOS first setup on the screen.
