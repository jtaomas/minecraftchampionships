@echo off
title MCC Network - hub
cd /d "%~dp0"
"C:\Program Files\Java\jdk-25.0.5.0.2\bin\java.exe" -Xms1G -Xmx1G -XX:+UseG1GC -XX:+ParallelRefProcEnabled -XX:MaxGCPauseMillis=200 -XX:+DisableExplicitGC -jar paper.jar --nogui
