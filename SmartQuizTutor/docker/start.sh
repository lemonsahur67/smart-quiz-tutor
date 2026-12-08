#!/bin/sh
# Compiles the mounted source, then runs the app on a virtual screen shown at http://localhost:6080.
# "start.sh test" runs SelfTest instead (no screen needed).
set -e
cd /app

rm -rf /tmp/out
javac --release 17 -encoding UTF-8 -d /tmp/out $(find src -name "*.java")

if [ "$1" = "test" ]; then
    exec java -cp /tmp/out SelfTest
fi

export DISPLAY=:99
Xvfb :99 -screen 0 1366x800x24 -nolisten tcp &
sleep 1
fluxbox >/dev/null 2>&1 &
x11vnc -display :99 -forever -shared -nopw -quiet -localhost >/dev/null 2>&1 &
websockify --web /usr/share/novnc 6080 localhost:5900 >/dev/null 2>&1 &

echo "Smart Quiz Tutor is starting. Open http://localhost:6080/vnc.html?autoconnect=1&resize=scale"
exec java -Dfile.encoding=UTF-8 -cp /tmp/out gui.MainFrame
