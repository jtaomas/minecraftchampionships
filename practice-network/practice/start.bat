@echo off
title MCC Network - practice
cd /d "%~dp0"
"C:\Users\duoka\OneDrive\Desktop\mcc\java\bin\java.exe" -Xms2G -Xmx6G -XX:+UseG1GC -XX:+ParallelRefProcEnabled -XX:MaxGCPauseMillis=200 -XX:+DisableExplicitGC -jar paper.jar --nogui
