@echo off
title SHI Server - 18099
cd /d "%~dp0shi-server"

echo ==========================================
echo  SHI 后台启动中   端口 18099
echo  已加载插件: demo / workflow
echo  关闭此窗口即停止服务
echo ==========================================
echo.

java "-Dloader.path=plugins" -jar target\shi-server-1.0.0.jar

echo.
echo 服务已停止，按任意键关闭窗口...
pause >nul