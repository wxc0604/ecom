@echo off
chcp 65001 >nul
setlocal

echo ==========================================
echo   电商智能客服 - 一键打包
echo ==========================================
echo.

REM 1. 构建前端
echo [1/3] 构建前端...
cd /d "%~dp0frontend"
if not exist node_modules (
    echo    首次运行，安装依赖...
    call npm install --no-audit --no-fund
    if errorlevel 1 goto :error
)
call npm run build
if errorlevel 1 goto :error

REM 2. 打包后端（会自动把 dist 复制进 jar）
echo.
echo [2/3] 打包后端...
cd /d "%~dp0backend"
call mvn -q -DskipTests package
if errorlevel 1 goto :error

REM 3. 完成
echo.
echo [3/3] 完成
echo.
echo   产物: %~dp0backend\target\ecom-ai-0.0.1-SNAPSHOT.jar
echo   启动: 双击 start.bat
echo.
pause
exit /b 0

:error
echo.
echo [失败] 上一步出错，请检查上面的输出。
pause
exit /b 1
