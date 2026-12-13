@echo off
title MCC Network - proxy
cd /d "%~dp0"
"C:\Program Files\Java\jdk-25.0.5.0.2\bin\java.exe" -Xms512M -Xmx512M -XX:+UseG1GC -jar velocity.jar
