#!/bin/sh
# <prefix>/bin/libreblock: runs <prefix>/lib/libreblock with its bundled runtime
lib=$(dirname "$(readlink -f "$0")")/../lib/libreblock
export JAVA_HOME="$lib/runtime"
[ -n "${APPIMAGE:-}" ] || [ -e /.flatpak-info ] || exec "$lib/bin/libreblock" "$@"

# The files of these two go away with this process, so it stays. The crash window asks for each new start of the client with a file of its own,
# and names the process that still holds a copied report after the window was closed, with its start time: the number may get another process.
unset LIBREBLOCK_START_SCRIPT
if state=$(mktemp -d "${XDG_RUNTIME_DIR:-${TMPDIR:-/tmp}}/libreblock.XXXXXX"); then
    export LIBREBLOCK_START_SCRIPT="$state"
    trap 'rm -rf "$state"' EXIT
fi

alive() { # whether process $1 runs, and is the one that started at $2 if that is given
    fields=$(cat "/proc/$1/stat" 2>/dev/null) || return 1
    set -- "${2:-}" ${fields##*") "}
    [ "$2" != Z ] && [ "${1:-${21}}" = "${21}" ]
}

finish() { # ends process $1 that started at $2, by force after $3 seconds
    alive "$1" "$2" && kill -TERM "$1" 2>/dev/null || return 0
    left=$3
    while [ "$left" -gt 0 ] && alive "$1" "$2"; do
        sleep 1
        left=$((left - 1))
    done
    ! alive "$1" "$2" || kill -KILL "$1" 2>/dev/null
}

# A background command in sh gets no stdin. Use a free descriptor, leaving all inherited ones alone.
saved_input=
for fd in 9 8 7 6 5 4 3; do
    [ ! -L "/proc/$$/fd/$fd" ] || continue
    saved_input=$fd
    eval "exec $fd<&0"
    break
done
tty_in= tty_out= tty_error=
[ ! -t 0 ] || tty_in=true
[ ! -t 1 ] || tty_out=true
[ ! -t 2 ] || tty_error=true
ended=
process= # that gets the signals
hangup=
interrupted=
trap 'ended=true; [ -z "$process" ] || kill -TERM "$process" 2>/dev/null' TERM INT
trap 'hangup=true; interrupted=true; [ -z "$process" ] || kill -HUP "$process" 2>/dev/null' HUP
while :; do
    if [ -n "$saved_input" ]; then
        eval "\"\$lib/bin/libreblock\" \"\$@\" <&$saved_input $saved_input<&- &"
    else
        "$lib/bin/libreblock" "$@" & # without stdin
    fi
    process=$!
    [ -z "$ended" ] || kill -TERM "$process" 2>/dev/null # one came before there was a process
    [ -z "$hangup" ] || kill -HUP "$process" 2>/dev/null
    code=127
    while :; do
        interrupted=
        wait "$process" && last=0 || last=$?
        [ "$last" = 127 ] || code=$last # a previous wait may have had the exit status already
        [ -z "$ended" ] && [ -n "$interrupted" ] || break
    done
    if [ -n "$ended" ]; then # a signal ends the wait
        finish "$process" "" 200 # the client takes up to 185 to save its worlds
        wait "$process" 2>/dev/null && last=0 || last=$?
        [ "$last" = 127 ] || code=$last # 127: the first wait had it already
    fi
    process=
    [ -z "$ended" ] && [ -n "$state" ] && rm "$state/restart" 2>/dev/null || break
    if [ -n "$hangup" ]; then
        if [ -n "$tty_in" ]; then
            exec </dev/null
            [ -z "$saved_input" ] || eval "exec $saved_input<&0"
        fi
        [ -z "$tty_out" ] || exec >/dev/null
        [ -z "$tty_error" ] || exec 2>/dev/null
        hangup=
    fi
    export LIBREBLOCK_RESTARTED=true
done
exec </dev/null >/dev/null 2>&1 # nobody has to wait for the end of the output meanwhile
[ -z "$saved_input" ] || eval "exec $saved_input<&-"
holder=
[ -z "$state" ] || read -r holder started <"$state/clipboard" || :
if [ -n "$holder" ]; then
    left=310 # seconds: the window holds the report for five minutes
    while [ -z "$ended" ] && [ "$left" -gt 0 ] && alive "$holder" "$started"; do
        sleep 1
        left=$((left - 1))
    done
    finish "$holder" "$started" 5
fi
exit "$code"
