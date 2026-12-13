@echo off
title MCC Network - sleeping server starter (keep this window open)
cd /d "%~dp0sss"
echo Keep this window open. Players join on port 24454; the network wakes up on the first join
echo and goes back to sleep after 15 minutes with nobody online.
echo (The official MCC server is separate: start it with start-mcm-server.bat in its own folder.)
echo.
mcsleepingserverstarter-win-x64.exe
pause
