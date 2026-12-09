# 停止 PaiSmart 依赖环境（容器停止，数据保留）
# 用法：powershell -ExecutionPolicy Bypass -File .\停止环境.ps1

Write-Host "===== 停止容器（保留数据卷）=====" -ForegroundColor Cyan
& wsl -d Ubuntu -e bash -c "cd /mnt/e/idea/program/PaiSmart/docs && docker compose stop 2>&1 | tail -8"

Write-Host "`n容器状态：" -ForegroundColor Cyan
& wsl -d Ubuntu -e bash -c "docker ps -a --format '{{.Names}}\t{{.Status}}'" 2>&1

Write-Host "`n提示：容器已停止但数据仍在（pai_smart_* 数据卷）。" -ForegroundColor Yellow
Write-Host "      下次运行 启动环境.ps1 即可恢复。"
