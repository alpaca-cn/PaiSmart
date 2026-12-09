#!/bin/bash
docker exec mysql mysql -uroot -pPaiSmart2025 -e "CREATE DATABASE IF NOT EXISTS PaiSmart CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci" 2>/dev/null
echo "create exit=$?"
echo "--- databases ---"
docker exec mysql mysql -uroot -pPaiSmart2025 -e "SHOW DATABASES" 2>/dev/null
