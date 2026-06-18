#!/bin/bash

# 数据库管理系统打包脚本
# 该脚本会自动构建前端并打包成可执行的jar文件

echo "开始打包数据库管理系统..."

# 检查Maven是否安装
if ! command -v mvn &> /dev/null; then
    echo "错误: 未找到Maven，请先安装Maven"
    exit 1
fi

# 设置 JDK 21 环境（可通过 JDK21_PATH 覆盖）
DEFAULT_JDK21_PATH="/Users/xuderong/Library/PhpWebStudy/app/static-openjdk-21.0.9/Contents/Home"
JDK21_PATH=${JDK21_PATH:-"$DEFAULT_JDK21_PATH"}

if [ ! -d "$JDK21_PATH" ]; then
    if command -v /usr/libexec/java_home &> /dev/null; then
        DETECTED_JDK21_PATH=$(/usr/libexec/java_home -v 21 2> /dev/null)
        if [ -n "$DETECTED_JDK21_PATH" ] && [ -d "$DETECTED_JDK21_PATH" ]; then
            JDK21_PATH="$DETECTED_JDK21_PATH"
            echo "检测到 JDK21: $JDK21_PATH"
        fi
    fi
fi

if [ ! -d "$JDK21_PATH" ]; then
    echo "错误: 未找到 JDK 21，请安装后设置 JDK21_PATH 环境变量"
    exit 1
fi

export JAVA_HOME="$JDK21_PATH"
export PATH="$JAVA_HOME/bin:$PATH"
echo "使用 JAVA_HOME=$JAVA_HOME"


# 清理之前的构建
echo "清理之前的构建..."
mvn clean

# 打包项目（会自动构建前端）
echo "开始打包项目（包括前端构建）..."
mvn package -DskipTests

# 检查打包是否成功
if [ $? -eq 0 ]; then
    echo ""
    echo "=========================================="
    echo "打包成功！"
    echo "=========================================="
    echo "可执行jar文件位置: target/database-web-1.0.5.jar"
    echo ""
    echo "运行方式:"
    echo "  java -jar target/database-web-1.0.5.jar"
    echo ""
    echo "或者指定配置文件:"
    echo "  java -jar target/database-web-1.0.5.jar --spring.config.location=application.yml"
    echo ""
else
    echo "打包失败，请检查错误信息"
    exit 1
fi
