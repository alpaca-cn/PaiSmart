#!/bin/bash
P=http://127.0.0.1:10808
echo "using proxy: $P"
echo -n "docker hub /v2/ : "
curl -x "$P" -s -o /dev/null -w "http=%{http_code} time=%{time_total}\n" --max-time 20 https://registry-1.docker.io/v2/
echo -n "auth.docker.io : "
curl -x "$P" -s -o /dev/null -w "http=%{http_code} time=%{time_total}\n" --max-time 20 https://auth.docker.io/token
echo -n "hub.docker.com : "
curl -x "$P" -s -o /dev/null -w "http=%{http_code} time=%{time_total}\n" --max-time 20 https://hub.docker.com/
