#!/bin/bash
test_img() {
  echo "--- $1 ---"
  timeout 60 docker manifest inspect "$1" 2>&1 | head -2
}
test_img quay.io/minio/minio:latest
test_img bitnami/minio:latest
test_img minio/minio:latest
test_img docker.io/minio/minio:latest
