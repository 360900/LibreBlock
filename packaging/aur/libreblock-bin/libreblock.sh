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
# /usr/bin/libreblock: starts the jar with the memory settings of the other packages' start script
lib=${LIBREBLOCK_LIB:-/usr/share/java/libreblock}
. "$lib/gc.sh"
. "$lib/malloc.sh"
malloc_limits
# shellcheck disable=SC2046,SC2086
exec java -XX:MaxGCPauseMillis=10 $(gc_option "$(memory_kib)" "$JAVA_OPTS $LIBREBLOCK_OPTS") $JAVA_OPTS $LIBREBLOCK_OPTS -jar "$lib/libreblock.jar" "$@"
