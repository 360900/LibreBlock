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
memory_kib () {
    sed -n 's/^MemTotal: *\([0-9]*\) kB$/\1/p' /proc/meminfo 2>/dev/null | grep . || echo $(( $(sysctl -n hw.memsize 2>/dev/null || echo 0) / 1024 ))
}

gc_option () {
    for option in $2; do
        case $option in -XX:+Use*GC|-Xmx*|-XX:MaxRAM*) return 0 ;; esac
    done
    [ "${1:-0}" -lt 10485760 ] || echo "-XX:+UseZGC"
}
