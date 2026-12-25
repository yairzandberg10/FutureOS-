# FutureOS GSI kit - install the FutureOS apps on the GSI, make them the defaults, open the first setup.
# The APKs go in exactly as they were released: with the release signature, so updates keep arriving.
# ASCII only: Windows PowerShell 5.1 reads a BOM-less script as ANSI.
$here = $PSScriptRoot
$adb = if ($env:ADB) { $env:ADB } else { "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe" }
if (-not (Get-Command $adb -ErrorAction SilentlyContinue)) { Write-Host "adb was not found: $adb" -ForegroundColor Red; exit 1 }
$apps = Import-Csv "$here/apps/apps.tsv" -Delimiter "`t" -Header dir, pkg, version, sha256, access
$byPkg = @{}
foreach ($a in $apps) { $byPkg[$a.pkg] = $a }

Write-Host "Checking the $($apps.Count) apps of the kit..."
foreach ($p in 'com.future.setup', 'com.future.futurelauncher', 'com.future.futureui', 'com.future.keyboard') {
    if (-not $byPkg[$p]) { Write-Host "$p is not in the kit. Build the kit again." -ForegroundColor Red; exit 1 }
}
foreach ($a in $apps) {
    $f = "$here/apps/$($a.pkg)/base.apk"
    if (-not (Test-Path $f) -or (Get-FileHash -Algorithm SHA256 $f).Hash.ToLower() -ne $a.sha256) {
        Write-Host "$($a.pkg): the file is missing or damaged. Build the kit again. Nothing was installed." -ForegroundColor Red
        exit 1
    }
}

Write-Host "Waiting for the phone (USB debugging must be on)..."
& $adb wait-for-device
function Phone([string]$cmd) { (& $adb shell $cmd | Out-String).Trim() }

# Only a phone that never had FutureOS gets the first setup. The launcher opens it while this is 0
# (FutureLauncher FirstSetup.kt), and the setup writes 1 when it is finished.
$state = Phone 'settings get global futureos_setup_done'
$new = $state -eq '0' -or ($state -eq 'null' -and -not (Phone 'pm list packages com.future.'))

$failed = @()
$order = @('com.future.futureui', 'com.future.keyboard') + @($apps.pkg | Where-Object { $_ -notin 'com.future.futureui', 'com.future.keyboard', 'com.future.futurelauncher' }) + 'com.future.futurelauncher'
foreach ($p in $order) {
    Write-Host "install $p $($byPkg[$p].version)"
    & $adb install -r -g "$here/apps/$p/base.apk"
    if ($LASTEXITCODE -ne 0) { $failed += $p; continue }
    foreach ($op in ($byPkg[$p].access -split ',' | Where-Object { $_ -ne '-' })) { Phone "appops set $p $op allow" | Out-Null }
}
if ($failed.Count) {
    Write-Host "FAILED: $($failed -join ', '). Fix it and run again. The first setup was not opened." -ForegroundColor Red
    exit 1
}
# The setup writes the messages it brings from the old phone. The build that is sold does this itself.
Phone 'appops set com.future.setup WRITE_SMS allow' | Out-Null
# The chat has no Google services to wake it, so it needs the network also while the phone sleeps
Phone 'cmd deviceidle whitelist +com.future.messages' | Out-Null

$ime = 'com.future.keyboard/.KeyboardService'
$ui = 'com.future.futureui/com.future.futureui'
$a11y = "$ui.statusbar.service.StatusBarAccessibilityService:$ui.controlcenter.service.ControlCenterAccessibilityService:$ui.notificationcenter.service.NotificationCenterAccessibilityService"
$roles = [ordered]@{ HOME = 'com.future.futurelauncher'; DIALER = 'com.future.dialer'; SMS = 'com.future.messages' }
$said = @{}
foreach ($r in $roles.Keys) { $said[$r] = Phone "cmd role add-role-holder android.app.role.$r $($roles[$r]) 2>&1" }
Phone "ime enable $ime" | Out-Null
Phone "ime set $ime" | Out-Null
Phone "cmd notification allow_listener $ui.controlcenter.service.MediaControlService" | Out-Null
Phone 'cmd notification allow_dnd com.future.futureui' | Out-Null
Phone 'cmd notification allow_dnd com.future.settings' | Out-Null
Phone "settings put secure enabled_accessibility_services $a11y" | Out-Null
Phone 'settings put secure accessibility_enabled 1' | Out-Null

$wrong = @()
# Android 12 has no command that prints one role: each stands in this dump with its name, then its holders
$state = Phone 'dumpsys role'
foreach ($r in $roles.Keys) {
    $part = [regex]::Match($state, "name=android\.app\.role\.$r\s(?:(?!name=).)*", 'Singleline').Value
    if ($part -notmatch [regex]::Escape($roles[$r])) { $wrong += "role $r ($($part -replace '\s+', ' ') $($said[$r]))" }
}
if ((Phone 'settings get secure default_input_method') -ne $ime) { $wrong += 'keyboard' }
if ((Phone 'settings get secure enabled_accessibility_services') -notmatch 'StatusBarAccessibilityService') { $wrong += 'status bar' }
if ($wrong.Count) { Write-Host "NOT SET as default: $($wrong -join ', ')" -ForegroundColor Red; exit 1 }

if ($new) { Phone 'settings put global futureos_setup_done 0' | Out-Null }
Phone 'am start -W -a android.intent.action.MAIN -c android.intent.category.HOME' | Out-Null
Write-Host "All $($apps.Count) FutureOS apps are installed."
if ($new) { Write-Host "The first setup is open on the phone." } else { Write-Host "This phone already had FutureOS, so the first setup stays closed." }
