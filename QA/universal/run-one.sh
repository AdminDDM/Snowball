#!/bin/bash
set -euo pipefail
R="$(cd "$(dirname "$0")" && pwd)"
V="$1";P="$2"; D="$R/paper/$V"; J="$R/jdk25/bin/java"; [[ "$V" == 1.20.1 ]] && J="$R/jdk17/bin/java"
[[ "$V" == 1.20.5 || "$V" == 1.20.6 || "$V" == 1.21* ]] && J=/usr/lib/jvm/java-21-openjdk-amd64/bin/java
cd "$D";mkdir -p plugins
cp "$R/Snowball-1.1.1-Paper-Universal.jar" plugins/
cp "${QA_FIXTURE:-$R/fixture/SnowballQA.jar}" plugins/SnowballQA.jar
echo eula=true > eula.txt
cat > server.properties <<PROPS
server-port=$P
server-ip=127.0.0.1
online-mode=false
white-list=false
enforce-whitelist=false
enforce-secure-profile=false
level-type=minecraft:flat
generate-structures=false
spawn-protection=0
view-distance=3
simulation-distance=3
max-players=5
difficulty=peaceful
gamemode=survival
allow-nether=false
motd=Snowball compatibility QA
network-compression-threshold=-1
PROPS
# new round logs and same world kept; test clears scene and config.
rm -f control;mkfifo control;exec 9<>control
"$J" -Xms256m -Xmx1250m -XX:ActiveProcessorCount=3 -Dcom.mojang.eula.agree=true -jar paper.jar nogui <&9 > server-qa.log 2>&1 &
SP=$!
BP=""
cleanup(){ [ -z "$BP" ] || kill "$BP" 2>/dev/null || true; if kill -0 "$SP" 2>/dev/null;then echo stop >&9; wait "$SP" || true;fi; }
trap cleanup EXIT
for i in $(seq 1 100);do
 if grep -q 'Done (' server-qa.log;then break;fi
 if ! kill -0 "$SP" 2>/dev/null;then tail -30 server-qa.log;exit 1;fi;sleep 1
done
if ! grep -q 'Done (' server-qa.log;then echo "BOOT TIMEOUT $V";exit 1;fi
if [[ "$V" == 1.20.1 ]];then node "$R/netqa/old-client.js" "$P" "$D/net.log" > net.log 2>&1 & else python -u "$R/modern-client.py" "$V" "$P" > net.log 2>&1 & fi
BP=$!
for i in $(seq 1 100);do
 if grep -q 'QA_DONE' server-qa.log; then echo "PASS $V $(grep 'QA_DONE' server-qa.log |tail -1)";grep 'QA_PASS' server-qa.log |tail -4;exit 0;fi
 if grep -q 'QA_FAIL' server-qa.log;then echo "FAIL $V";grep 'QA_PASS\|QA_FAIL' server-qa.log|tail -12;exit 1;fi
 if ! kill -0 "$SP" 2>/dev/null || ! kill -0 "$BP" 2>/dev/null;then echo "PROCESS FAILED $V";tail -20 server-qa.log; tail -10 net.log;exit 1;fi
 sleep 1
done
echo "TIMEOUT $V";tail -20 server-qa.log;tail -10 net.log;exit 1
