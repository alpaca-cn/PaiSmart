#!/bin/bash
echo "--- status ---"
docker ps -a --filter name=es --format "{{.Status}}"
echo "--- restart count ---"
docker inspect es --format '{{.RestartCount}} restarts, exit={{.State.ExitCode}}, oom={{.State.OOMKilled}}'
echo "--- error lines ---"
docker logs es 2>&1 | grep -aE '"log.level":"(ERROR|WARN|FATAL)"|exiting|bootstrap check|out of memory|Killed' | tail -15
