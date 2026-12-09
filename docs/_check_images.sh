#!/bin/bash
echo "--- minio dockerhub ---"
timeout 60 docker manifest inspect minio/minio:RELEASE.2025-04-22T22-12-26Z 2>&1 | head -3
echo "--- minio quay ---"
timeout 60 docker manifest inspect quay.io/minio/minio:RELEASE.2025-04-22T22-12-26Z 2>&1 | head -3
echo "--- elasticsearch 8.10.4 (dockerhub) ---"
timeout 60 docker manifest inspect elasticsearch:8.10.4 2>&1 | head -3
echo "--- elasticsearch 8.10.4 (elastic registry) ---"
timeout 60 docker manifest inspect docker.elastic.co/elasticsearch/elasticsearch:8.10.4 2>&1 | head -3
