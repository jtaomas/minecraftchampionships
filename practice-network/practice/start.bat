@echo off
title MCC Network - practice
cd /d "%~dp0"
"C:\Users\duoka\OneDrive\Desktop\mcc\java\bin\java.exe" -Xms4G -Xmx4G -XX:+UseG1GC -XX:+ParallelRefProcEnabled -XX:MaxGCPauseMillis=200 -XX:+DisableExplicitGC -jar paper.jar --nogui
