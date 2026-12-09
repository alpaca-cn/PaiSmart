# 启动 PaiSmart 依赖环境（WSL + Docker）
# 用法：右键“使用 PowerShell 运行”，或在终端执行 powershell -ExecutionPolicy Bypass -File .\启动环境.ps1

$ErrorActionPreference = "Continue"
$ProjectDir = Split-Path -Parent $MyInvocation.MyCommand.Path

Write-Host "===== 1/4 启动 WSL 与 Docker 守护进程 =====" -ForegroundColor Cyan
& wsl -d Ubuntu -e bash -c "sudo systemctl start docker 2>/dev/null; docker info >/dev/null 2>&1 && echo 'docker 已在运行' || echo 'docker 启动失败'" 2>&1

Write-Host "`n===== 2/4 启动依赖容器 =====" -ForegroundColor Cyan
& wsl -d Ubuntu -e bash -c "cd /mnt/e/idea/program/PaiSmart/docs && docker compose up -d 2>&1 | tail -8"

Write-Host "`n===== 3/4 等待服务就绪（约 45 秒）=====" -ForegroundColor Cyan
Start-Sleep -Seconds 45

Write-Host "`n===== 4/4 容器与端口状态 =====" -ForegroundColor Cyan
& wsl -d Ubuntu -e bash -c "docker ps --format '{{.Names}}\t{{.Status}}'" 2>&1

$ports = @{ 3307 = 'MySQL'; 6379 = 'Redis'; 9200 = 'Elasticsearch'; 9092 = 'Kafka'; 19000 = 'MinIO API'; 19001 = 'MinIO 控制台' }
foreach ($p in $ports.Keys | Sort-Object) {
    $ok = $false
    try {
        $c = New-Object System.Net.Sockets.TcpClient
        $c.Connect('127.0.0.1', [int]$p)
        $ok = $c.Connected
        $c.Close()
    } catch { $ok = $false }
    $mark = if ($ok) { 'OK  ' } else { 'FAIL' }
    Write-Host ("  [{0}] {1,-5} {2}" -f $mark, $p, $ports[$p])
}

Write-Host "`n说明：" -ForegroundColor Yellow
Write-Host "  - Elasticsearch 启动后约需 30-60 秒才能响应 9200"
Write-Host "  - 依赖就绪后，在 IDEA 里运行 SmartPaiApplication（JDK 17）"
Write-Host "  - 后端地址 http://localhost:8081 （根路径 403 属正常）"
Write-Host "  - 前端：cd frontend; pnpm install; pnpm dev"
