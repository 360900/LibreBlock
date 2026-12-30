<h1 align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="doc/img/banner-dark.svg">
    <img alt="LibreBlock" src="doc/img/banner-light.svg" width="460">
  </picture>
</h1>

LibreBlock is a free and open source game client compatible with Minecraft: Java Edition servers, written in Kotlin.

It is a fork of [Minosoft](https://github.com/Bixilon/Minosoft) by Moritz Zwerger.

NOT AN OFFICIAL MINECRAFT PRODUCT. NOT APPROVED BY OR ASSOCIATED WITH MOJANG OR MICROSOFT.

## Status

Early development. Made for 26.4 servers, joins servers of older releases through [ViaVersion](https://github.com/ViaVersion/ViaVersion).

## System requirements

- Linux (glibc), Windows or macOS (x64 or arm64); on Linux with musl only the Flatpak has a window and sound
- OpenGL 3.3+
- Java 25+ (bundled in the Linux packages except the AUR ones)
- 2 GiB RAM

## Building

Needs JDK 25.

```sh
git clone https://github.com/360900/LibreBlock.git
cd LibreBlock
./gradlew run
```

### Linux packages

All but the AUR recipes start from an image with its own Java runtime. The JDK that builds it is copied into it: one of a distribution needs the libraries of that distribution, so take a portable build (the releases use Eclipse Temurin).

```sh
./gradlew runtimeImage # build/image/libreblock, runs as it is: bin/libreblock

# deb and rpm, needs nfpm; ARCH is amd64 or arm64
mkdir -p build/distributions
VERSION=1.2.3 ARCH=amd64 nfpm package -f packaging/linux/nfpm.yaml -p deb -t build/distributions
VERSION=1.2.3 ARCH=amd64 nfpm package -f packaging/linux/nfpm.yaml -p rpm -t build/distributions

# AppImage, needs appimagetool, file and network access
packaging/appimage/build.sh 1.2.3 x86_64 build/distributions/libreblock.AppImage

# Flatpak of the master branch, needs flatpak-builder and the Flathub remote
flatpak-builder --user --install-deps-from=flathub --force-clean build/flatpak packaging/flatpak/org.libreblock.LibreBlock.yml
```

`packaging/aur` has the recipes for the source (`libreblock`) and the release jar (`libreblock-bin`).

An AppImage needs FUSE; without it, start it with `--appimage-extract-and-run`.

### JVM options

The start scripts pass the options in `JAVA_OPTS` and `LIBREBLOCK_OPTS` to Java, for example `LIBREBLOCK_OPTS=-Xmx4G libreblock`. The one of the packages without a bundled runtime looks for Java 25 or newer in `JAVA_HOME`, on `PATH` and in the usual folders.
From 10 GiB of memory (of the machine, or the limit of its container) they choose the ZGC collector, unless the options name a collector or a heap size.

## Documentation

- [Architecture](doc/Architecture.md)
- [Rendering](doc/rendering/ReadMe.md)
- [Headless mode](doc/Headless.md)
- [Singleplayer](doc/Singleplayer.md)
- [Contributing](Contributing.md)
- [Credits](Credits.md)

## License

[GPLv3](LICENSE.md)

[licenses](licenses) has the license texts of the libraries and other files from others that the packages contain, and [components.json](licenses/components.json) which text belongs to what.
