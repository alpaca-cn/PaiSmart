#!/bin/bash
P=http://127.0.0.1:10808
echo "--- quay minio tags ---"
curl -x $P -s --max-time 30 "https://quay.io/api/v1/repository/minio/minio/tag/?limit=25&onlyActiveTags=true" | tr ',' '\n' | grep '"name"' | head -25
echo "--- quay minio (no active filter) ---"
curl -x $P -s --max-time 30 "https://quay.io/api/v1/repository/minio/minio/tag/?limit=10" | head -c 600
