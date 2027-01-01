#!/bin/sh
#
# LibreBlock
# Copyright (C) 2026 LibreBlock contributors
#
# This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
#
# This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
#
# You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
#
# This software is not affiliated with Mojang AB, the original developer of Minecraft.
#
# Inlined into bin/libreblock by the startScripts task (build.gradle.kts), read by the start script of the AUR package.
#
# Starts the installed client without a real screen and with folders of its own: its window has to come and stay on the screen, with the title screen in it,
# and it has to end in time, without a crash. Needs Xvfb, xwininfo and software OpenGL:
# packaging/linux/start-check.sh <command...>
# START_LIMIT, START_STAY and END_LIMIT are seconds.
set -eu
home=$(mktemp -d)
client='' server=''
trap '[ -z "$client" ] || kill -KILL "-$client" 2>/dev/null || :; [ -z "$server" ] || kill "$server" 2>/dev/null || :; rm -rf "$home"' EXIT
trap 'exit 1' INT TERM HUP
fail() {
    echo "$1" >&2
    cat "$home/log" >&2 2>/dev/null || :
    exit 1
}
alive() { # a process that ended stays as a zombie until this script waits for it
    state=$(sed 's/.*) //' "/proc/$1/stat" 2>/dev/null) && [ -n "$state" ] && [ "${state%% *}" != Z ]
}
windows() { timeout 10 xwininfo -root -tree | grep '"LibreBlock' || :; }
visible() { # whether the window of the game is on the screen: one that is only named, or hidden, does not count
    for window in $(windows | grep -v '"LibreBlock crashed"' | sed 's/^ *\(0x[0-9a-f]*\) .*/\1/'); do
        ! timeout 10 xwininfo -id "$window" | grep -q 'Map State: IsViewable' || return 0
    done
    return 1
}
check() {
    ! windows | grep -q '"LibreBlock crashed"' || fail "The client crashed"
    alive "$client" || fail "$1"
}

for folder in run data config cache state java tmp; do mkdir -m 700 "$home/$folder"; done
Xvfb -displayfd 3 -screen 0 1280x720x24 -nolisten tcp 3>"$home/display" >/dev/null 2>&1 &
server=$!
left=300
while ! [ -s "$home/display" ]; do
    alive "$server" && [ "$left" -gt 0 ] || fail "No Xvfb"
    sleep 0.1
    left=$((left - 1))
done

DISPLAY=:$(cat "$home/display")
export DISPLAY LC_ALL=C.UTF-8 LIBGL_ALWAYS_SOFTWARE=true ALSOFT_DRIVERS=null LIBREBLOCK_NARRATOR=off
export HOME="$home" TMPDIR="$home/tmp" XDG_RUNTIME_DIR="$home/run" XDG_DATA_HOME="$home/data" XDG_CONFIG_HOME="$home/config" XDG_CACHE_HOME="$home/cache" XDG_STATE_HOME="$home/state"
export DBUS_SESSION_BUS_ADDRESS="unix:path=$home/run/none" # not the one of the user
# Java takes the home folder from the system's list of users, not from HOME
export JAVA_TOOL_OPTIONS="\"-Duser.home=$home\" \"-Djava.io.tmpdir=$home/tmp\" \"-Djava.util.prefs.userRoot=$home/java\""
unset WAYLAND_DISPLAY _JAVA_OPTIONS JDK_JAVA_OPTIONS

setsid "$@" >"$home/log" 2>&1 </dev/null & # a group of its own, to end all of it
client=$!
left=${START_LIMIT:-300}
until visible && grep -q 'Starting the in-game title screen' "$home/log"; do
    check "The client ended before its title screen"
    [ "$left" -gt 0 ] || fail "No window with the title screen"
    sleep 1
    left=$((left - 1))
done
left=${START_STAY:-30} # the other libraries and the menu
while [ "$left" -gt 0 ]; do
    sleep 1
    left=$((left - 1))
    check "The client did not stay"
    visible || fail "The window did not stay"
done

kill -TERM "$client"
left=${END_LIMIT:-200} # the client takes up to 185 to save its worlds
while alive "$client"; do
    [ "$left" -gt 0 ] || fail "The client does not end"
    sleep 1
    left=$((left - 1))
done
wait "$client" && code=0 || code=$?
[ "$code" = 143 ] || [ "$code" = 0 ] || fail "The client ended with $code"
grep -q 'Render window destroyed' "$home/log" || fail "The window hung: it was not closed" # its own thread does that
[ -d "$XDG_DATA_HOME/libreblock" ] || fail "The client has its data somewhere else"
for report in "$XDG_DATA_HOME/libreblock/crash-reports"/*; do
    [ ! -f "$report" ] || { cat "$report" >>"$home/log"; fail "There is a crash report"; }
done
echo "The client starts and ends"
