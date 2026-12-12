@echo off
rem TBox shell over HU: JDWP -> AdbRepository -> TBox (see ИНСТРУКЦИЯ.md)
rem Commands come from stdin; type EXIT to finish.
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0start.ps1" %*
