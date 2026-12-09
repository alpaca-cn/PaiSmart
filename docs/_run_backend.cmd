@echo off
rem 用 JDK 17 + .env 环境变量启动 PaiSmart 后端（仅供命令行验证）
setlocal
set JAVA_HOME=E:\devtools\jdk17
set PATH=E:\devtools\jdk17\bin;%PATH%
cd /d E:\idea\program\PaiSmart

for /f "usebackq tokens=1,* delims==" %%a in (`findstr /v "^#" .env ^| findstr /v "^$"`) do (
  set "%%a=%%b"
)

call mvn -q spring-boot:run
