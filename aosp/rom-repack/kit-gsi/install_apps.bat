@echo off
rem FutureOS GSI kit - after the first boot of the GSI (setup done, USB debugging on):
rem installs every FutureOS app and restores the launcher/dialer/SMS/keyboard/accessibility defaults.
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0install_apps.ps1"
