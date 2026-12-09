#!/bin/bash
# ES 镜像重试拉取（已下载的层会复用）
SRC=docker.elastic.co/elasticsearch/elasticsearch:8.10.4
DST=elasticsearch:8.10.4
for i in 1 2 3 4 5 6 7 8; do
  echo "=== attempt $i ==="
  if timeout 2400 docker pull "$SRC"; then
    docker tag "$SRC" "$DST" && echo "ES-OK" && exit 0
  fi
  echo "attempt $i failed, retrying in 5s"
  sleep 5
done
echo "ES-FAILED"
exit 1
