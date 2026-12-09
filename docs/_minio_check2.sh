#!/bin/bash
test_img() {
  echo "--- $1 ---"
  timeout 60 docker manifest inspect "$1" 2>&1 | head -2
}
test_img bitnamilegacy/minio:latest
test_img docker.m.daocloud.io/minio/minio:RELEASE.2025-04-22T22-12-26Z
test_img hub.rat.dev/minio/minio:RELEASE.2025-04-22T22-12-26Z
test_img registry.cn-hangzhou.aliyuncs.com/library/minio:latest
