# 用 JDK 17 + .env 环境变量启动 PaiSmart 后端
$ErrorActionPreference = "Continue"
$envFile = "E:\idea\program\PaiSmart\.env"
$proj = "E:\idea\program\PaiSmart"

Get-Content $envFile -Encoding UTF8 | ForEach-Object {
    $line = $_.Trim()
    if ($line -match '^([A-Za-z_][A-Za-z0-9_]*)=(.*)$') {
        $k = $Matches[1]
        $v = $Matches[2].Trim()
        [Environment]::SetEnvironmentVariable($k, $v, 'Process')
    }
}

$env:JAVA_HOME = "E:\devtools\jdk17"
$env:PATH = "E:\devtools\jdk17\bin;" + $env:PATH

"JDK: " + (& "E:\devtools\jdk17\bin\java.exe" -version 2>&1 | Select-Object -First 1)
"DB: $env:SPRING_DATASOURCE_URL"
"REDIS pw set: " + [bool]$env:SPRING_DATA_REDIS_PASSWORD
"MINIO: $env:MINIO_ENDPOINT"
"ES: $env:ELASTICSEARCH_HOST:$env:ELASTICSEARCH_PORT ($env:ELASTICSEARCH_SCHEME)"

Set-Location $proj
& mvn -q spring-boot:run 2>&1
