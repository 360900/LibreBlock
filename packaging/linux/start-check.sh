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
# Starts the installed client without a real screen, with folders and an environment of its own: its window has to come, its title menu has to answer,
# the window has to stay on the screen, and the client has to end in time, without a crash. Needs Xvfb, xwininfo, xdotool and software OpenGL:
# packaging/linux/start-check.sh <command...>
# START_LIMIT (for the window and the menu), START_STAY and END_LIMIT are seconds.
set -eu
for program in Xvfb xwininfo xdotool; do command -v $program >/dev/null || { echo "$program is missing" >&2; exit 1; }; done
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
now() { # seconds; the clock of the day can be set meanwhile
    read -r up _ </proc/uptime
    echo "${up%.*}"
}
limit() { deadline=$(($(now) + $1)); }
late() { [ "$(now)" -ge "$deadline" ]; }
limited() { # the display may hang
    rest=$((deadline - $(now)))
    [ "$rest" -gt 0 ] || return 1
    [ "$rest" -lt 10 ] || rest=10
    timeout "$rest" "$@"
}
windows() { limited xwininfo -root -tree | grep '"LibreBlock' || :; }
visible() { # whether the window of the game is on the screen: one that is only named, or hidden, does not count
    for window in $(windows | grep -v '"LibreBlock crashed"' | sed 's/^ *\(0x[0-9a-f]*\) .*/\1/'); do
        size=$(limited xwininfo -id "$window") || continue
        case $size in *'Map State: IsViewable'*) return 0 ;; esac
    done
    return 1
}
check() {
    ! windows | grep -q '"LibreBlock crashed"' || fail "The client crashed"
    alive "$client" || fail "$1"
}
size() { echo "$size" | sed -n "s/^ *$1: *//p"; }
changed() { grep -qs '^allowServerListing:false' "$options"; }
user() { # does a step of the user, then waits for it to show
    ! late || return 1
    limited xdotool "$@" || :
    sleep "$pause"
    changed
}
answers() { # Options, its button for the server listing, and back, which saves; at a GUI scale of 1. The loading overlay takes no clicks.
    width=$(size Width) height=$(size Height)
    user mousemove --window "$window" $((width / 2 - 49)) $((height / 4 + 154)) click 1 ||
        user mousemove --window "$window" $((width / 2 + 79)) 39 click 1 ||
        user key Escape || user key Escape # one may have opened a screen in Options
}

for folder in run data data/libreblock config cache state java tmp; do mkdir -m 700 "$home/$folder"; done
options=$home/data/libreblock/options.txt
printf 'onboardAccessibility:false\nguiScale:1\n' >"$options" # no questions before the title screen
Xvfb -displayfd 3 -screen 0 1280x720x24 -nolisten tcp 3>"$home/display" >/dev/null 2>&1 &
server=$!
limit 30
while ! [ -s "$home/display" ]; do
    alive "$server" && ! late || fail "No Xvfb"
    sleep 0.1
done
DISPLAY=:$(cat "$home/display")
export DISPLAY HOME="$home" TMPDIR="$home/tmp"

# Nothing of the user's environment: it has options for Java and names files the client deletes. The D-Bus is not theirs either,
# and Java takes the home folder from the system's list of users, not from HOME. A group of its own, to end all of it.
setsid env -i PATH="$PATH" DISPLAY="$DISPLAY" HOME="$home" TMPDIR="$home/tmp" LC_ALL=C.UTF-8 \
    XDG_RUNTIME_DIR="$home/run" XDG_DATA_HOME="$home/data" XDG_CONFIG_HOME="$home/config" XDG_CACHE_HOME="$home/cache" XDG_STATE_HOME="$home/state" \
    DBUS_SESSION_BUS_ADDRESS="unix:path=$home/run/none" LIBGL_ALWAYS_SOFTWARE=true ALSOFT_DRIVERS=null LIBREBLOCK_NARRATOR=off \
    JAVA_TOOL_OPTIONS="\"-Duser.home=$home\" \"-Djava.io.tmpdir=$home/tmp\" \"-Djava.util.prefs.userRoot=$home/java\"" \
    "$@" >"$home/log" 2>&1 </dev/null &
client=$!
limit "${START_LIMIT:-300}"
until visible && grep -q 'Starting the in-game title screen' "$home/log"; do
    check "The client ended before its title screen"
    ! late || fail "No window with the title screen"
    sleep 1
done
pause=1
until answers; do
    check "The client ended before its menu answered"
    if late; then
        grep -qs '^startedCleanly:' "$options" || fail "The client has its data somewhere else"
        fail "The title menu does not answer"
    fi
    visible || fail "The window did not stay"
    [ "$pause" = 5 ] || pause=$((pause + 1)) # it may draw slowly
done
end=$(($(now) + ${START_STAY:-30})) # the other libraries
while [ "$(now)" -lt "$end" ]; do
    sleep 1
    limit 20
    check "The client did not stay"
    visible || fail "The window did not stay"
done

kill -TERM "$client"
limit "${END_LIMIT:-200}" # the client takes up to 185 to save its worlds
while alive "$client"; do
    ! late || fail "The client does not end"
    sleep 1
done
wait "$client" && code=0 || code=$?
[ "$code" = 143 ] || [ "$code" = 0 ] || fail "The client ended with $code"
grep -q 'Render window destroyed' "$home/log" || fail "The window hung: it was not closed" # its own thread does that
for report in "$home/data/libreblock/crash-reports"/*; do
    [ ! -f "$report" ] || { cat "$report" >>"$home/log"; fail "There is a crash report"; }
done
echo "The client starts and ends"
