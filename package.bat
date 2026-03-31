@echo off
set JAVA_HOME=D:\soft\java\jdk-21.0.9
set PATH=%JAVA_HOME%\bin;%PATH%
cd /d d:\traeCN\database-web
call mvn clean package -DskipTests
