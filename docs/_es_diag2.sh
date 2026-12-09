#!/bin/bash
echo "--- all containers ---"
docker ps -a --format '{{.Names}}\t{{.Status}}\t{{.Image}}'
echo "--- es uptime ---"
docker inspect es --format 'StartedAt={{.State.StartedAt}} RestartCount={{.RestartCount}} ExitCode={{.State.ExitCode}}'
echo "--- es logs: startup/shutdown markers ---"
docker logs es 2>&1 | grep -aE 'started|shutting down|publish_address|initialized' | tail -8
