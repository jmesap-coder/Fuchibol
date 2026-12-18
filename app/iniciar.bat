@echo off
rem Arranca FUCHIBOL: backend en :8000 y frontend en :5173. Ctrl+C para salir.
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0scripts\iniciar.ps1" %*
