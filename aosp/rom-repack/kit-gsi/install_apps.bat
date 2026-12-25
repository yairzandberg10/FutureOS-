@echo off
rem FutureOS GSI kit - after the first boot of the GSI (USB debugging on): installs every FutureOS app,
rem makes them the launcher/dialer/SMS/keyboard, and opens the FutureOS first setup.
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0install_apps.ps1"
