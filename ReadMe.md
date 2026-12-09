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

Early development. Supports protocol versions 1.7 to 1.20.4. See [Version support](doc/VersionSupport.md).

## System requirements

- Linux, Windows or macOS (x64 or arm64)
- OpenGL 3.3+
- Java 25+ (bundled in the Linux packages)
- 1 GiB RAM

## Building

Needs JDK 25.

```sh
git clone https://github.com/360900/LibreBlock.git
cd LibreBlock
./gradlew run
```

## Documentation

- [Architecture](doc/Architecture.md)
- [Rendering](doc/rendering/ReadMe.md)
- [Headless mode](doc/Headless.md)
- [Singleplayer](doc/Singleplayer.md)
- [Contributing](Contributing.md)
- [Credits](Credits.md)

## License

[GPLv3](LICENSE.md)
