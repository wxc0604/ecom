@echo off
chcp 65001 >nul
setlocal

set REDIS_DIR=D:\redis\redis-5.0.14.1

if not exist "%REDIS_DIR%\redis-server.exe" (
    echo [错误] 没找到 Redis：%REDIS_DIR%\redis-server.exe
    echo 请下载 Windows 便携版 Redis，或修改本脚本里的 REDIS_DIR。
    pause
    exit /b 1
)

echo 启动 Redis（127.0.0.1:6379）...
start "Redis 6379" /D "%REDIS_DIR%" redis-server.exe redis.windows.conf
echo 已启动。可以用 redis-cli.exe ping 验证。
