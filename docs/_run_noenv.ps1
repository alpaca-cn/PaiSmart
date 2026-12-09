# 仅设置 JDK 17，不注入任何环境变量，验证 spring.config.import 是否生效
$env:JAVA_HOME = "E:\devtools\jdk17"
$env:PATH = "E:\devtools\jdk17\bin;" + $env:PATH
Set-Location "E:\idea\program\PaiSmart"
& mvn -q spring-boot:run 2>&1
