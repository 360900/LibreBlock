#
# LibreBlock
# Copyright (C) 2020-2026 Moritz Zwerger
#
# This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
#
# This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
#
# You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
#
# This software is not affiliated with Mojang AB, the original developer of Minecraft.
#
# The limits of a control group and the groups above it, in bytes: version 2, then version 1; ROOT is for tests.
cgroup_limits () {
    for group in "/sys/fs/cgroup:memory.max:$(sed -n 's/^0:://p' "$1/proc/self/cgroup" 2>/dev/null)" \
                 "/sys/fs/cgroup/memory:memory.limit_in_bytes:$(sed -n 's/^[0-9]*:\([^:]*,\)*memory\(,[^:]*\)*://p' "$1/proc/self/cgroup" 2>/dev/null)" ; do
        base=$1${group%%:*} group=${group#*:}
        name=${group%%:*} path=${group#*:}
        while path=${path%/} ; do
            cat "$base$path/$name" 2>/dev/null
            [ -n "$path" ] || break
            path=${path%/*}
        done
    done
}

# memory_kib [ROOT]: the memory this process may use
memory_kib () {
    kib=$(sed -n 's/^MemTotal: *\([0-9]*\) kB$/\1/p' "$1/proc/meminfo" 2>/dev/null | grep . || echo $(( $(sysctl -n hw.memsize 2>/dev/null || echo 0) / 1024 )))
    for limit in $(cgroup_limits "$1"); do
        case $limit in *[!0-9]*|???????????????????*) continue ;; esac # max, in version 1 a number near 2^63
        limit=$(( limit / 1024 ))
        [ "$limit" -ge "$kib" ] || kib=$limit
    done
    echo "$kib"
}

gc_option () {
    for option in $2; do
        case $option in -XX:+Use*GC|-Xmx*|-XX:MaxRAM*) return 0 ;; esac
    done
    [ "${1:-0}" -lt 10485760 ] || echo "-XX:+UseZGC"
}
