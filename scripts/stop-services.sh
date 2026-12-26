#!/bin/bash
# Stops the Java services started by start-services.sh (infrastructure containers keep running).
found=0
for pid in $(ps -eo pid,args | awk '/^ *[0-9]+ java .*(discovery-server|api-gateway|skeleton-service|user-profile-service|job-discovery-service|scheduler-service|ai-analysis-service)-0\.1\.0-SNAPSHOT\.jar/{print $1}'); do
  kill "$pid" && echo "stopped pid $pid" && found=1
done
[ "$found" = 1 ] || echo "No services were running."
