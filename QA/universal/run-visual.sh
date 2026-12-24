#!/bin/bash
set -euo pipefail
R="$(cd "$(dirname "$0")" && pwd)"; V="$1"; P="$2"; D="$R/visual/$V"; C="$R/clients/$V"; S="$R/paper/$V"; mkdir -p "$D"/{plugins,game,screenshots}
cd "$D";for f in cache libraries versions;do [[ -e "$f" ]]||ln -s "$S/$f" "$f";done
# Copy only the already-generated QA world and remapper cache; each visual run is isolated.
for f in world world_the_end;do if [[ ! -e "$D/$f" && -d "$S/$f" ]];then cp -a "$S/$f" "$D/$f";fi;done
if [[ ! -d "$D/plugins/.paper-remapped" && -d "$S/plugins/.paper-remapped" ]];then cp -a "$S/plugins/.paper-remapped" "$D/plugins/";fi

cp "$R/Snowball-1.1.1-Paper-Universal.jar" "$R/fixture/SnowballVisualQA.jar" plugins/
echo eula=true > eula.txt; rm -f visual-phase.txt;rm -f screenshots/*.png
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
gamemode=creative
allow-nether=false
motd=Snowball Visual QA
network-compression-threshold=-1
PROPS
# No music; client uses only local visual assets with null audio output.
cat > game/options.txt <<'OPTIONS'
renderDistance:3
simulationDistance:5
maxFps:25
enableVsync:false
fullscreen:false
guiScale:2
fov:0.0
graphicsMode:0
ao:false
entityShadows:false
particles:0
soundCategory_master:0.0
soundCategory_music:0.0
pauseOnLostFocus:false
skipMultiplayerWarning:true
tutorialStep:none
onboardAccessibility:false
lang:en_us
chatVisibility:2
OPTIONS
DISP=${3:-99};export DISPLAY=127.0.0.1:$DISP LIBGL_ALWAYS_SOFTWARE=1 GALLIUM_DRIVER=llvmpipe ALSOFT_DRIVERS=null
export SDL_VIDEODRIVER=x11
export VK_ICD_FILENAMES="$R/mesa/lvp.json" VK_DRIVER_FILES="$R/mesa/lvp.json"
export MESA_SHADER_CACHE_DIR="$R/mesa/cache" XDG_CACHE_HOME="$R/mesa/cache"
export LD_LIBRARY_PATH="$R/mesa/root/usr/lib/x86_64-linux-gnu${LD_LIBRARY_PATH:+:$LD_LIBRARY_PATH}"
export HOME="$D/home";export XDG_RUNTIME_DIR="$D/xdg";mkdir -p "$HOME" "$XDG_RUNTIME_DIR";chmod 700 "$XDG_RUNTIME_DIR"
/usr/lib/xorg/Xorg :$DISP -config "$R/xorg.conf" -logfile "$D/Xorg.log" -ac -noreset -nolisten unix -listen tcp > "$D/xorg-stdout.log" 2>&1 &
XP=$!;SP="";BP="";CP=""
cleanup(){
 if [[ -n "$CP" ]];then kill "$CP" 2>/dev/null||true;fi
 if [[ -n "$BP" ]];then kill "$BP" 2>/dev/null||true;fi
 if [[ -n "$SP" ]] && kill -0 "$SP" 2>/dev/null;then echo stop >&9;wait "$SP"||true;fi
 kill "$XP" 2>/dev/null||true
}
trap cleanup EXIT
sleep 2
if ! kill -0 "$XP";then cat xorg-stdout.log;exit 1;fi
rm -f control;mkfifo control;exec 9<>control
J="$R/jdk25/bin/java";[[ "$V" == 1.20.1 ]]&&J="$R/jdk17/bin/java";if [[ "$V" == 1.20.5 || "$V" == 1.20.6 || "$V" == 1.21* ]];then J=/usr/lib/jvm/java-21-openjdk-amd64/bin/java;fi
"$J" -Xms256m -Xmx1g -XX:ActiveProcessorCount=2 -Dcom.mojang.eula.agree=true -jar "$S/paper.jar" nogui <&9 > server.log 2>&1 &
SP=$!
for i in $(seq 1 100);do
 grep -q 'Done (' server.log&&break
 kill -0 "$SP" 2>/dev/null||{ tail -30 server.log;exit 1; };sleep 1
done
grep -q 'Done (' server.log || exit 1
if [[ "$V" == 1.20.1 ]];then node "$R/netqa/old-client.js" "$P" "$D/net.log" > net.log 2>&1 & else python -u "$R/modern-client.py" "$V" "$P" > net.log 2>&1 & fi
BP=$!
# launch genuine vanilla client, never install add-on or QA code in client
CJ="$J";if [[ "$V" == 1.20.5 || "$V" == 1.20.6 || "$V" == 1.21* ]];then CJ=/usr/lib/jvm/java-21-openjdk-amd64/bin/java;fi
UUID=$(python -c 'import hashlib,uuid;print(uuid.UUID(bytes=hashlib.md5(b"OfflinePlayer:SnowVisual").digest(),version=3).hex)')
"$CJ" -Drenderpearl.vulkan.allowcpudevice=true --enable-native-access=ALL-UNNAMED -Xmx1600m -XX:ActiveProcessorCount=3 -Djava.library.path="$C/natives" -Dorg.lwjgl.librarypath="$C/natives" -cp "$(cat "$C/classpath.txt")" net.minecraft.client.main.Main --username SnowVisual --version "$V" --gameDir "$D/game" --assetsDir "$R/clients/assets" --assetIndex "$(cat "$C/assetid.txt")" --uuid "$UUID" --accessToken 0 --userType legacy --width 960 --height 540 --quickPlayMultiplayer "127.0.0.1:$P" > client.log 2>&1 &
CP=$!
last=""
for i in $(seq 1 360);do
 if grep -q 'VISUAL_FAIL' server.log;then grep 'VISUAL_FAIL' server.log;exit 1;fi
 if ! kill -0 "$CP" 2>/dev/null;then tail -30 client.log;exit 1;fi
 if ! kill -0 "$SP" 2>/dev/null;then tail -30 server.log;exit 1;fi
 if [[ -f visual-phase.txt ]];then phase=$(cat visual-phase.txt);if [[ "$phase" != "$last" ]];then
  if [[ "$phase" == DONE ]];then echo "PASS visualize $V";exit 0;fi
  sleep .5
  WIN=$(xwininfo -root -tree 2>/dev/null|awk '/Minecraft/ {print $1;exit}')
  if [[ -n "$WIN" ]];then import -window "$WIN" "$D/screenshots/$phase.png";else import -window root "$D/screenshots/$phase.png";fi
  echo "CAPTURE $V $phase $WIN";last="$phase"
 fi;fi
 sleep 0.3
done
echo "VISUAL TIMEOUT $V";tail -20 client.log;tail -15 server.log;exit 1
