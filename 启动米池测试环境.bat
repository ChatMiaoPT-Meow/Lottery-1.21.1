@echo off
chcp 65001 >nul
title Lottery 0.5.0-michi-beta.3 Test Client
echo Starting Minecraft 1.21.1 Test Environment (Michi Gacha + Module-Shop + AtomLib)...
cd /d "%~dp0..\Module-Shop"
call gradlew.bat runClient --no-configuration-cache -I "%~dp0gradle\quickplay_michi.init.gradle"
pause
