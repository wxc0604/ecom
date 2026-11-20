@echo off
chcp 65001 >nul
setlocal

set JAR=%~dp0backend\target\ecom-ai-0.0.1-SNAPSHOT.jar

if not exist "%JAR%" (
    echo 找不到 %JAR%
    echo 请先双击 build.bat 打包。
    pause
    exit /b 1
)

echo ==========================================
echo   电商智能客服  启动中...
echo ==========================================
echo.
echo   访问地址: http://localhost:8080
echo   停止服务: 按 Ctrl+C
echo.

java -jar "%JAR%"

pause
