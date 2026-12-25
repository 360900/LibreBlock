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
# Inlined into bin/libreblock by the startScripts task (build.gradle.kts), read by the start script of the AUR package.
# java_command MIN [APP]: the java command to use: of JAVA_HOME, bundled in APP, on PATH, installed.
java_command () {
    find_java "$1" ${JAVA_HOME:+"$JAVA_HOME/bin/java"} ${2:+"$2/runtime/bin/java"} "$(command -v java || true)" /usr/lib/jvm/*/bin/java /usr/lib64/jvm/*/bin/java /Library/Java/JavaVirtualMachines/*/Contents/Home/bin/java
}

# find_java MIN CANDIDATE...: prints the first candidate java command of feature version MIN or newer, or fails naming MIN.
find_java () {
    min=$1 seen=
    shift
    for candidate do
        [ -f "$candidate" ] && [ -x "$candidate" ] || continue
        feature=$("$candidate" -version 2>&1 | sed -n 's/.* version "\([0-9]*\).*/\1/p' | head -n 1)
        if [ "${feature:-0}" -ge "$min" ] ; then
            echo "$candidate"
            return 0
        fi
        if [ -n "$feature" ] ; then
            seen=${seen:-, but found Java $feature at $candidate}
        else
            seen=${seen:-, but the one at $candidate does not start}
        fi
    done
    echo "ERROR: LibreBlock needs Java $min or newer$seen. Install Java $min and put it on PATH, or set JAVA_HOME to it." >&2
    return 1
}
