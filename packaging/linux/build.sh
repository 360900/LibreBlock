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
# deb and rpm from `./gradlew runtimeImage`; run from the repository root with nfpm, readelf and unzip on PATH:
# packaging/linux/build.sh <version> <amd64|arm64> <folder>
set -eu
export VERSION="$1" ARCH="$2"
out=$3 image=build/image/libreblock

# the oldest versions that have what the bundled natives need; GCC is the release that brought GLIBCXX
case $ARCH in
    amd64) GLIBC=2.28 GLIBCXX=3.4.22 GCC=6 loader=ld-linux-x86-64.so.2 ;;
    arm64) GLIBC=2.35 GLIBCXX=3.4.30 GCC=12 loader=ld-linux-aarch64.so.1 ;;
    *) echo "unknown architecture $ARCH" >&2; exit 1 ;;
esac
export GLIBC GLIBCXX GCC

for program in nfpm readelf unzip; do command -v $program >/dev/null || { echo "$program is missing" >&2; exit 1; }; done
natives=$(mktemp -d)
trap 'rm -rf "$natives"' EXIT
trap 'exit 1' INT TERM HUP

# the Java in the image is the one of whoever builds it: it must not need more than the packages declare
for jar in "$image"/lib/*.jar; do
    unzip -qo "$jar" '*.so' '*.so.*' -d "$natives/${jar##*/}" 2>/dev/null || [ $? = 11 ] || { echo "$jar can not be read" >&2; exit 1; } # 11: it has none
done
declared=$(sed -n '/^  rpm:/,$p' packaging/linux/nfpm.yaml | grep -o 'lib[^ ,"()]*\.so\.[0-9]*(' | tr -d '(')
bundled=$(find "$image" "$natives" -name '*.so*' -type f -exec basename {} \;)
# all but the last are parts of glibc; Java loads the one that needs ALSA only for its own sound, which the client does not use
system="libm.so.6 libdl.so.2 libpthread.so.0 librt.so.1 libutil.so.1 $loader libasound.so.2"
find "$image" "$natives" -type f -exec env LC_ALL=C readelf -dVW {} + 2>/dev/null | awk -v glibc="$GLIBC" -v glibcxx="$GLIBCXX" -v libraries="$(echo "$declared $bundled $system" | tr '\n' ' ')" '
    function newer(a, b,    i, x, y) { # a name that is no number, such as GLIBC_PRIVATE, is no version the packages could declare
        if (a !~ /^[0-9.]+$/) return 1
        split(a, x, "."); split(b, y, ".")
        for (i = 1; i <= 3; i++) if (x[i] + 0 != y[i] + 0) return x[i] + 0 > y[i] + 0
        return 0
    }
    function wrong(text) { print file " needs " text; failed = 1 }
    BEGIN { count = split(libraries, list, " "); for (i = 1; i <= count; i++) known[list[i]] = 1; limit["GLIBC"] = glibc; limit["GLIBCXX"] = glibcxx }
    /^File: / { file = substr($0, 7) }
    /\(NEEDED\)/ { name = $0; sub(/.*\[/, "", name); sub(/\].*/, "", name); found = 1; if (!(name in known)) wrong(name ", which the packages do not declare") }
    match($0, /Name: GLIBC(XX)?_[^ ]+/) {
        symbol = substr($0, RSTART + 6, RLENGTH - 6)
        library = symbol; sub(/_.*/, "", library)
        version = symbol == "GLIBC_ABI_DT_RELR" ? "2.36" : substr(symbol, length(library) + 2)
        if (newer(version, limit[library])) wrong(symbol ", the packages declare " limit[library])
    }
    END { if (!found) { print "no natives in the image"; failed = 1 }; exit failed }
' >&2 || { echo "The packages would not start everywhere they can be installed: build the image with a portable JDK, such as Eclipse Temurin" >&2; exit 1; }

mkdir -p "$out"
for format in deb rpm; do nfpm package -f packaging/linux/nfpm.yaml -p $format -t "$out/"; done
