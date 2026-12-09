#!/bin/bash
docker run --rm --network host \
  -e HTTP_PROXY=http://127.0.0.1:10808 \
  -e HTTPS_PROXY=http://127.0.0.1:10808 \
  -v /mnt/e/idea/program/PaiSmart/docs/_mkbucket.py:/mk.py:ro \
  python:3-slim sh -c "pip install --quiet minio && python /mk.py"
