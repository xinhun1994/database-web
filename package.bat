@echo off
set JAVA_HOME=D:\soft\java\jdk-17.0.20.1
set PATH=%JAVA_HOME%\bin;%PATH%
cd /d d:\traeCN\database-web
call mvn clean package -DskipTests
