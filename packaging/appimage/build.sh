#!/bin/sh
# AppImage from `./gradlew runtimeImage`; run from the repository root with appimagetool, curl and file on PATH:
# packaging/appimage/build.sh <version> <x86_64|aarch64> <output>
set -eu
version=$1 arch=$2 out=$3
id=org.libreblock.LibreBlock
app=build/appimage/AppDir

# the program that starts the AppImage; licenses/components.json lists what is in this release of it
runtime=20251108
case $arch in
    x86_64) digest=2fca8b443c92510f1483a883f60061ad09b46b978b2631c807cd873a47ec260d ;;
    aarch64) digest=00cbdfcf917cc6c0ff6d3347d59e0ca1f7f45a6df1a428a0d6d8a78664d87444 ;;
    *) echo "unknown architecture $arch" >&2; exit 1 ;;
esac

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

start=build/appimage/runtime-$arch
mkdir -p "$(dirname "$out")"
curl -sSfLo "$start" "https://github.com/AppImage/type2-runtime/releases/download/$runtime/runtime-$arch"
echo "$digest  $start" | sha256sum -c -
ARCH=$arch VERSION=$version appimagetool --runtime-file "$start" "$app" "$out"
