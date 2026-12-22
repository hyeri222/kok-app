#!/bin/bash
# 사용(Git Bash): bash open_link_and_shot.sh 이름 주소 [기다릴초]
#  에뮬레이터에서 KoK 검사 화면으로 링크를 열고, 기다린 뒤 화면을 찍어 android/screens/이름.png 로 저장
#  (Git Bash는 /sdcard 같은 경로를 바꿔 버리므로 MSYS_NO_PATHCONV=1 필수)
export MSYS_NO_PATHCONV=1
ADB="$LOCALAPPDATA/Android/Sdk/platform-tools/adb.exe"
DIR="$(cd "$(dirname "$0")/.." && pwd)/screens"
mkdir -p "$DIR"
"$ADB" shell am force-stop kr.team4.smishing
"$ADB" shell input keyevent HOME
sleep 1
"$ADB" shell am start -a android.intent.action.VIEW -d "$2" -n kr.team4.smishing/.LinkActivity >/dev/null
sleep "${3:-3}"
"$ADB" exec-out screencap -p > "$DIR/$1.png"
echo "$DIR/$1.png"
