#!/bin/bash
echo "--- python ---"
python3 --version
echo "--- boto3 ---"
python3 -c "import boto3; print('boto3 ok', boto3.__version__)" 2>&1 | head -2
echo "--- minio sdk ---"
python3 -c "import minio; print('minio sdk ok')" 2>&1 | head -2
echo "--- pip ---"
python3 -m pip --version 2>&1 | head -1
