# FutureOS GSI kit - install the FutureOS apps on the GSI and replay the recorded defaults.
# ASCII only: Windows PowerShell 5.1 reads a BOM-less script as ANSI.
$here = $PSScriptRoot
$adb = "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe"
Write-Host "Waiting for the phone (USB debugging must be on)..."
& $adb wait-for-device
$failed = @()
foreach ($d in Get-ChildItem "$here\apps" -Directory) {
    $apks = @((Get-ChildItem $d.FullName -Filter *.apk).FullName)
    Write-Host "install $($d.Name) ($($apks.Count) apk)"
    & $adb install-multiple -r -g @apks
    if ($LASTEXITCODE -ne 0) { $failed += $d.Name }
}

$def = @{}
Get-Content "$here\defaults.txt" | ForEach-Object { if ($_ -match '^([^=]+)=(.*)$') { $def[$matches[1]] = $matches[2].Trim() } }
$roles = [ordered]@{ HOME = 'com.future.futurelauncher'; DIALER = 'com.future.dialer'; SMS = 'com.future.messages' }
foreach ($r in $roles.Keys) {
    Write-Host "role $r -> $($roles[$r])"
    & $adb shell cmd role add-role-holder "android.app.role.$r" $roles[$r]
}
$ime = $def['ime']
if ($ime -like 'com.future.*') { Write-Host "keyboard -> $ime"; & $adb shell ime enable $ime; & $adb shell ime set $ime }
$a11y = (($def['a11y'] -split ':') | Where-Object { $_ -like 'com.future.*' }) -join ':'
if ($a11y) {
    Write-Host "accessibility -> $a11y"
    & $adb shell settings put secure enabled_accessibility_services $a11y
    & $adb shell settings put secure accessibility_enabled 1
}

if ($failed.Count) { Write-Host "FAILED: $($failed -join ', ')" -ForegroundColor Red; exit 1 }
Write-Host "All FutureOS apps installed."
