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

# the oldest versions that have what the bundled natives need; GCC is the release that brought GLIBCXX and CXXABI
case $ARCH in
    amd64) GLIBC=2.28 GLIBCXX=3.4.22 CXXABI=1.3.11 GCC=7 loader=ld-linux-x86-64.so.2 machine='Advanced Micro Devices X86-64' ;;
    arm64) GLIBC=2.35 GLIBCXX=3.4.30 CXXABI=1.3.13 GCC=12 loader=ld-linux-aarch64.so.1 machine=AArch64 ;;
    *) echo "unknown architecture $ARCH" >&2; exit 1 ;;
esac
export GLIBC GLIBCXX CXXABI GCC

for program in nfpm readelf unzip; do command -v $program >/dev/null || { echo "$program is missing" >&2; exit 1; }; done
natives=$(mktemp -d)
trap 'rm -rf "$natives"' EXIT
trap 'exit 1' INT TERM HUP

[ -x "$image/runtime/bin/java" ] || { echo "$image/runtime/bin/java can not be started" >&2; exit 1; }
for file in "$image/runtime/bin/java" "$image/runtime/lib/server/libjvm.so"; do
    LC_ALL=C readelf -hlW "$file" >"$natives/header" 2>"$natives/errors" && [ ! -s "$natives/errors" ] && grep -q "^  Machine: *$machine\$" "$natives/header" ||
        { echo "$file is missing, broken or not for $ARCH" >&2; exit 1; }
done

# the Java in the image is the one of whoever builds it: it must not need more than the packages declare
for jar in "$image"/lib/*.jar; do
    unzip -qo "$jar" '*.so' '*.so.*' -d "$natives/${jar##*/}" 2>/dev/null || [ $? = 11 ] || { echo "$jar can not be read" >&2; exit 1; } # 11: it has none
done
bundled=$(find "$image" "$natives" -name '*.so*' -type f -exec basename {} \;)
depends() { # the libraries among the dependencies of the format $1, by the names programs load them with; only with the version that has what they need
    sed -n "/^  $1:/,/^  [a-z]/p" packaging/linux/nfpm.yaml | sed 's/ #.*//' | tr '\n' ' ' | sed 's/.* depends: \[\([^]]*\)\].*/\1/' | tr ',' '\n' | sed 's/^[ "]*//; s/[ "]*$//' |
        while read -r entry || [ -n "$entry" ]; do
            case $1:$entry in
                # all but the first are parts of it
                'deb:libc6 (>= ${GLIBC})' | 'rpm:libc.so.6(GLIBC_${GLIBC})(64bit)') echo "libc.so.6 libm.so.6 libdl.so.2 libpthread.so.0 librt.so.1 libutil.so.1 $loader" ;;
                'deb:libstdc++6 (>= ${GCC})') echo libstdc++.so.6 ;;
                'rpm:libstdc++.so.6(GLIBCXX_${GLIBCXX})(64bit)') echo GLIBCXX ;;
                'rpm:libstdc++.so.6(CXXABI_${CXXABI})(64bit)') echo CXXABI ;;
                deb:libgcc-s1) echo libgcc_s.so.1 ;;
                deb:libx11-6) echo libX11.so.6 ;;
                deb:libxext6) echo libXext.so.6 ;;
                deb:libxi6) echo libXi.so.6 ;;
                deb:libxrender1) echo libXrender.so.1 ;;
                deb:libxtst6) echo libXtst.so.6 ;;
                rpm:*'()(64bit)') echo "${entry%%(*}" ;;
            esac
        done
}
deb=$(depends deb) rpm=$(depends rpm)
case $rpm in *GLIBCXX*CXXABI* | *CXXABI*GLIBCXX*) rpm="$rpm libstdc++.so.6" ;; esac
find "$image" "$natives" -type f -exec env LC_ALL=C readelf -hdVW {} + 2>/dev/null | awk -v natives="$natives/" -v machine="$machine" -v glibc="$GLIBC" -v glibcxx="$GLIBCXX" -v cxxabi="$CXXABI" \
    -v bundled="$(echo $bundled)" -v deb="$(echo $deb)" -v rpm="$(echo $rpm)" '
    function newer(a, b,    i, x, y) { # a name that is no number, such as GLIBC_PRIVATE, is no version the packages could declare
        if (a !~ /^[0-9.]+$/) return 1
        split(a, x, "."); split(b, y, ".")
        for (i = 1; i <= 3; i++) if (x[i] + 0 != y[i] + 0) return x[i] + 0 > y[i] + 0
        return 0
    }
    function wrong(text) { print file " " text; failed = 1 }
    function know(format, libraries,    count, list, i) { count = split(libraries, list, " "); for (i = 1; i <= count; i++) known[format, list[i]] = 1 }
    function needs(format, name) { if (!((format, name) in known) && !(("image", name) in known)) wrong("needs " name ", which the " format " does not declare") }
    BEGIN { know("image", bundled); know("deb", deb); know("rpm", rpm); limit["GLIBC"] = glibc; limit["GLIBCXX"] = glibcxx; limit["CXXABI"] = cxxabi }
    /^File: / { file = substr($0, 7) }
    /^  Machine: / { name = $0; sub(/^  Machine: */, "", name); if (name != machine) wrong("is for " name); if (index(file, natives) == 1) found = 1 }
    /\(NEEDED\)/ {
        name = $0; sub(/.*\[/, "", name); sub(/\].*/, "", name)
        if (name == "libasound.so.2" && file ~ /\/runtime\/lib\/libjsound\.so$/) next # Java loads it only for its own sound, which the client does not use
        needs("deb", name); needs("rpm", name)
    }
    match($0, /Name: (GLIBC(XX)?|CXXABI)_[^ ]+/) {
        symbol = substr($0, RSTART + 6, RLENGTH - 6)
        if (symbol ~ /^CXXABI_[A-Z]/) next # such as CXXABI_TM_1, older than all of these
        library = symbol; sub(/_.*/, "", library)
        version = symbol == "GLIBC_ABI_DT_RELR" ? "2.36" : substr(symbol, length(library) + 2)
        if (newer(version, limit[library])) wrong("needs " symbol ", the packages declare " limit[library])
    }
    END { if (!found) { print "no natives in the jars of the image"; failed = 1 }; exit failed }
' >&2 || { echo "The packages would not start everywhere they can be installed: build the image with a portable JDK, such as Eclipse Temurin" >&2; exit 1; }

mkdir -p "$out"
for format in deb rpm; do nfpm package -f packaging/linux/nfpm.yaml -p $format -t "$out/"; done
