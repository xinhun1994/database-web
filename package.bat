@echo off
REM 数据库管理系统打包脚本（Windows版本）
REM 该脚本会自动构建前端并打包成可执行的jar文件

echo 开始打包数据库管理系统...

REM 检查Maven是否安装
where mvn >nul 2>nul
if %errorlevel% neq 0 (
    echo 错误: 未找到Maven，请先安装Maven
    exit /b 1
)

REM 清理之前的构建
echo 清理之前的构建...
call mvn clean

REM 打包项目（会自动构建前端）
echo 开始打包项目（包括前端构建）...
call mvn package -DskipTests

REM 检查打包是否成功
if %errorlevel% equ 0 (
    echo.
    echo ==========================================
    echo 打包成功！
    echo ==========================================
    echo 可执行jar文件位置: target\database-web-1.0.0.jar
    echo.
    echo 运行方式:
    echo   java -jar target\database-web-1.0.0.jar
    echo.
    echo 或者指定配置文件:
    echo   java -jar target\database-web-1.0.0.jar --spring.config.location=application.yml
    echo.
) else (
    echo 打包失败，请检查错误信息
    exit /b 1
)

