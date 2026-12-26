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
# /usr/bin/libreblock: starts the jar with the settings of the other packages' start script
lib=${LIBREBLOCK_LIB:-/usr/share/java/libreblock}
. "$lib/find-java.sh"
. "$lib/gc.sh"
. "$lib/malloc.sh"
. "$lib/locale.sh"
. "$lib/error-file.sh"
java=$(java_command 25) || exit 1
gc=$(gc_option "$(memory_kib)" "$JAVA_OPTS $LIBREBLOCK_OPTS")
malloc_limits
utf8_locale
# quotes in the options work like in the other packages
eval "set -- $(printf '%s\n' "-XX:MaxGCPauseMillis=10 $gc $(error_option "$@") $JAVA_OPTS $LIBREBLOCK_OPTS" | xargs -n1 | sed 's~[^-[:alnum:]+,./:=@_]~\\&~g' | tr '\n' ' ')" '-jar "$lib/libreblock.jar" "$@"'
exec "$java" "$@"
