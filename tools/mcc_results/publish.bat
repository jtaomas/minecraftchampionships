@echo off
rem Publishes the championship results to glenaven.com: commits ONLY the results files and pushes them.
rem The server does this by itself after the champion is announced (config results.auto-publish);
rem double-click this only if the console said "Results website: ... Run tools/mcc_results/publish.bat later."
cd /d "%~dp0..\.."
set R=plugins/MinecraftMondayCore/results
git add -- %R%/mcc*.json %R%/index.html %R%/next.txt
git commit --only -m "MCC results" -- %R%/mcc*.json %R%/index.html %R%/next.txt
git pull --no-rebase --no-edit origin main
if errorlevel 1 (
  echo.
  echo Pull failed - see the message above. Nothing was pushed.
  pause
  exit /b 1
)
git push origin HEAD:main
echo.
echo Done. glenaven.com updates in about a minute.
pause
