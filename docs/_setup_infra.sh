#!/bin/bash
# 用国内镜像源拉取 PaiSmart 所需镜像（带重试），然后 tag 回原名
MIRROR="hub.rat.dev"
LOG=/home/alpaca/mirror-pull2.log

pull_one() {
  local img="$1"
  local mirror_img="$MIRROR/$img"
  echo "=== $img ===" 
  for i in 1 2 3; do
    echo "-- attempt $i: $mirror_img"
    if timeout 1200 docker pull "$mirror_img"; then
      docker tag "$mirror_img" "$img" && echo "OK(mirror): $img" && return 0
    fi
    echo "-- attempt $i: direct $img"
    if timeout 1200 docker pull "$img"; then
      echo "OK(direct): $img" && return 0
    fi
    sleep 3
  done
  echo "FAILED: $img"
  return 1
}

pull_one bitnamilegacy/kafka:latest
pull_one minio/minio:RELEASE.2025-04-22T22-12-26Z
pull_one elasticsearch:8.10.4

echo "=== 最终镜像 ==="
docker images --format "{{.Repository}}:{{.Tag}} {{.Size}}"
