@echo off
setlocal
rem FutureOS GSI kit - go back to the stock Duoqin system: system_a + product_a from the backup, then wipe data.
set "PT=%LOCALAPPDATA%\Android\Sdk\platform-tools"
set "ADB=%PT%\adb.exe"
set "FB=%PT%\fastboot.exe"
set "BAK=%~dp0..\backup\images"
for %%P in (system_a product_a) do if not exist "%BAK%\%%P.img" ( echo Missing %BAK%\%%P.img & exit /b 1 )
echo Checking SHA256 of the backup...
powershell -NoProfile -Command "Set-Location '%BAK%'; $bad=0; foreach($p in 'system_a.img','product_a.img'){ $exp=((Get-Content SHA256SUMS | Select-String \" $p$\").Line -split '\s+')[0]; if((Get-FileHash -Algorithm SHA256 $p).Hash.ToLower() -ne $exp){Write-Host \"MISMATCH $p\"; $bad=1} }; exit $bad"
if errorlevel 1 exit /b 1

echo.
echo  This puts the stock system back and ERASES ALL DATA on the phone.
set /p OK= Type YES to continue:
if not "%OK%"=="YES" ( echo Cancelled. & exit /b 1 )

"%ADB%" get-state >nul 2>&1 && "%ADB%" reboot fastboot
"%FB%" getvar is-userspace 2>&1 | findstr /i /c:"is-userspace: yes" >nul
if errorlevel 1 ( echo Phone is not in fastbootd. Stopping. & exit /b 1 )
"%FB%" flash system_a "%BAK%\system_a.img" || ( echo system_a flash failed & exit /b 1 )
rem product_a may have been deleted by flash_gsi.bat: create it (fails harmlessly if it exists)
"%FB%" create-logical-partition product_a 4096 >nul 2>&1
"%FB%" flash product_a "%BAK%\product_a.img" || ( echo product_a flash failed & exit /b 1 )
"%FB%" -w
"%FB%" reboot
echo Done - stock system restored.
