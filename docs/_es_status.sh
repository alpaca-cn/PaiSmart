#!/bin/bash
echo "--- status ---"
docker ps -a --filter name=es --format "{{.Status}}"
echo "--- last logs ---"
docker logs es --tail 40 2>&1 | tail -25
echo "--- health ---"
curl -s -u elastic:PaiSmart2025 --max-time 8 "http://localhost:9200/_cluster/health" 2>&1 | head -c 300
echo ""
