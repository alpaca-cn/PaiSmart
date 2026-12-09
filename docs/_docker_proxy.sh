#!/bin/bash
set -e
sudo mkdir -p /etc/systemd/system/docker.service.d
sudo tee /etc/systemd/system/docker.service.d/http-proxy.conf > /dev/null <<'EOF'
[Service]
Environment="HTTP_PROXY=http://127.0.0.1:10808"
Environment="HTTPS_PROXY=http://127.0.0.1:10808"
Environment="NO_PROXY=localhost,127.0.0.1"
EOF
sudo systemctl daemon-reload
sudo systemctl restart docker
sleep 5
echo -n "docker active: "
sudo systemctl is-active docker
echo "--- 验证代理拉取 ---"
timeout 120 docker pull hello-world:latest 2>&1 | tail -3
