#!/bin/sh
# AppImage from `./gradlew runtimeImage`; run from the repository root with appimagetool and file on PATH:
# packaging/appimage/build.sh <version> <x86_64|aarch64> <output>
set -eu
version=$1 arch=$2 out=$3
id=org.libreblock.LibreBlock
app=build/appimage/AppDir

rm -rf "$app"
mkdir -p "$app/usr/bin" "$app/usr/lib" "$app/usr/share/applications" "$app/usr/share/metainfo"
cp -r build/image/libreblock "$app/usr/lib/"
install -m755 packaging/linux/libreblock.sh "$app/usr/bin/libreblock"
ln -s usr/bin/libreblock "$app/AppRun"
cp packaging/linux/$id.desktop "$app/usr/share/applications/"
ln -s usr/share/applications/$id.desktop "$app/$id.desktop"
cp packaging/linux/$id.metainfo.xml "$app/usr/share/metainfo/"
install -Dm644 LICENSE.md "$app/usr/share/licenses/libreblock/LICENSE.md"
cp -r licenses "$app/usr/share/licenses/libreblock/"
for s in 16 32 48 64 128 256 512; do install -Dm644 packaging/linux/icons/$s.png "$app/usr/share/icons/hicolor/${s}x$s/apps/$id.png"; done
install -Dm644 packaging/linux/icons/scalable.svg "$app/usr/share/icons/hicolor/scalable/apps/$id.svg"
ln -s usr/share/icons/hicolor/256x256/apps/$id.png "$app/$id.png"
ln -s $id.png "$app/.DirIcon"

ARCH=$arch VERSION=$version appimagetool "$app" "$out"
