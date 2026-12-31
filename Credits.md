# Credits

- [Minosoft](https://github.com/Bixilon/Minosoft) by Moritz Zwerger, which LibreBlock is forked from. The thanks below up to `#mcdevs` are from Minosoft.

## Thanks to the following projects:

- [Mojang](https://mojang.com) For the original game. Many people (including me) blame mojang for making "bad decisions". imho that is kind of true. I know the protocol is a mess at some point, but also genius on the other side. The thing is, minecraft is more than a protocol. While reversing the game, I saw so much stuff. The original game has around 20 Mib of code. That is immense. Every different particle behaves different and has so much thinking in it. It is incredible, that somebody thought, that the campfire particle has a velocity of 0.81 in y direction, etc
  (just an example, not quite true). I never thought of it. I learned so much while writing minosoft and want to thank mojang for it. The game is just fascinating, in players view and even more in developer view.
- [PixLyzer](https://gitlab.bixilon.de/bixilon/pixlyzer) (For providing data)
- [Burger](https://github.com/Pokechu22/Burger) (For generating protocol diffs in old versions)
- [wiki.vg](https://wiki.vg) (For providing a lot of documentation about old versions)
- [yarn](https://github.com/fabricmc/yarn) For providing better mappings than mojang thus letting me easier reverse the protocol
- `#mcdevs` for being available when I needed help
- [Pixel Perfection Legacy](https://modrinth.com/resourcepack/pixel-perfection-legacy) by NovaWostra, based on [Pixel Perfection](https://www.planetminecraft.com/texture_pack/131pixel-perfection/) by XSSheep, licensed under [CC BY-SA 4.0](https://creativecommons.org/licenses/by-sa/4.0/). Merged into the default resource pack, recolored.
- [Pixel Perfection Fidelity](https://modrinth.com/resourcepack/pixel-perfection-fidelity) by SourAlien, licensed under [CC BY-SA 4.0](https://creativecommons.org/licenses/by-sa/4.0/). Selected files merged into the default resource pack, recolored.
- [End Poem](https://en.wikisource.org/wiki/End_Poem) by Julian Gough, dedicated to the public domain under [CC0 1.0](https://creativecommons.org/publicdomain/zero/1.0/). Included in the default resource pack.
- Default sounds from [Mineclonia](https://codeberg.org/mineclonia/mineclonia) and [VoxeLibre](https://git.minetest.land/VoxeLibre/VoxeLibre). See [SOUNDS.md](SOUNDS.md) for every file, author and license.
- [Galmuri7](https://github.com/quiple/galmuri) by Lee Minseo (quiple), licensed under the [SIL Open Font License 1.1](https://openfontlicense.org). Rasterized into LibreBlock's default font.
- [GNU Unifont](https://unifoundry.com/unifont/) by Roman Czyborra, Paul Hardy and contributors, dual-licensed under the [SIL Open Font License 1.1](https://openfontlicense.org) and [GPL-2.0-or-later](https://www.gnu.org/licenses/old-licenses/gpl-2.0.html) with the font embedding exception. Used as the fallback for characters missing from Galmuri7 and rasterized into the accented and non-Latin European sheets.
- The averaging of colors for mipmaps is by jonathan2520, from [MC-114265](https://bugs.mojang.com/browse/MC-114265).
- [ViaVersion](https://github.com/ViaVersion/ViaVersion), which translates the protocol so LibreBlock can join servers of older releases, licensed under [GPL-3.0-or-later](https://www.gnu.org/licenses/gpl-3.0.html), its API under [MIT](https://opensource.org/license/mit). Embedded unmodified, with ViaNBT, MCStructs, Gson, SnakeYAML and fastutil in it.
- [Shaderc](https://github.com/google/shaderc) by Google, with [glslang](https://github.com/KhronosGroup/glslang) and [SPIRV-Tools](https://github.com/KhronosGroup/SPIRV-Tools) by the Khronos Group, which compiles and checks the shaders of resource packs, licensed under [Apache-2.0](https://www.apache.org/licenses/LICENSE-2.0); parts of glslang under [BSD-3-Clause](https://opensource.org/license/bsd-3-clause) and [MIT](https://opensource.org/license/mit). Embedded unmodified as built by [LWJGL](https://www.lwjgl.org), licensed under [BSD-3-Clause](https://opensource.org/license/bsd-3-clause).
- [SPIRV-Cross](https://github.com/KhronosGroup/SPIRV-Cross) by the Khronos Group, which translates these shaders for OpenGL, licensed under [Apache-2.0](https://www.apache.org/licenses/LICENSE-2.0). Embedded unmodified as built by LWJGL.
- [Fabric Loader](https://github.com/FabricMC/fabric-loader), which runs the singleplayer server, licensed under [Apache-2.0](https://www.apache.org/licenses/LICENSE-2.0). Downloaded unmodified at runtime.
- [Lithium](https://github.com/CaffeineMC/lithium-fabric) by CaffeineMC, a server optimization mod for singleplayer, licensed under [LGPL-3.0](https://www.gnu.org/licenses/lgpl-3.0.html). Downloaded unmodified at runtime.
- [FerriteCore](https://github.com/malte0811/FerriteCore) by malte0811, a memory optimization mod for singleplayer, licensed under [MIT](https://opensource.org/license/mit). Downloaded unmodified at runtime.

## Libraries

LibreBlock contains these. The texts of their licenses are in the folder [licenses](licenses) of every package, with a list of what belongs to what.

- [LWJGL](https://github.com/LWJGL/lwjgl3), the bindings to the native libraries, licensed under [BSD-3-Clause](https://opensource.org/license/bsd-3-clause). It contains [libffi](https://github.com/libffi/libffi), [liburing](https://github.com/axboe/liburing) and [miniz](https://github.com/richgel999/miniz), licensed under [MIT](https://opensource.org/license/mit).
- [GLFW](https://github.com/glfw/glfw) by Marcus Geelnard and Camilla Löwy, for the window and its input, licensed under [zlib](https://opensource.org/license/zlib).
- [OpenAL Soft](https://github.com/kcat/openal-soft) by Christopher Robinson and contributors, for the sound, licensed under [LGPL-2.0-or-later](https://www.gnu.org/licenses/old-licenses/lgpl-2.0.html). It contains [fmt](https://github.com/fmtlib/fmt) and [GSL](https://github.com/microsoft/GSL), licensed under [MIT](https://opensource.org/license/mit).
- [FreeType](https://freetype.org), for the fonts of resource packs, licensed under the [FreeType License](https://freetype.org/license.html). Portions of this software are copyright © 2025 The FreeType Project. All rights reserved. It contains [HarfBuzz](https://github.com/harfbuzz/harfbuzz), [libpng](http://www.libpng.org/pub/png/libpng.html) and [zlib](https://zlib.net), licensed under their own permissive licenses.
- [stb](https://github.com/nothings/stb) by Sean Barrett, for pictures and sounds, licensed under [MIT](https://opensource.org/license/mit).
- [OpenJDK](https://openjdk.org), the Java runtime of the Linux packages that bring their own, licensed under [GPL-2.0 with the Classpath exception](https://openjdk.org/legal/gplv2+ce.html). The licenses of its parts are in `runtime/legal`.
- [Kotlin](https://kotlinlang.org) by JetBrains, licensed under [Apache-2.0](https://www.apache.org/licenses/LICENSE-2.0).
- [Netty](https://netty.io), for the network, licensed under [Apache-2.0](https://www.apache.org/licenses/LICENSE-2.0).
- [Jackson](https://github.com/FasterXML/jackson) by Tatu Saloranta and contributors, for JSON, licensed under [Apache-2.0](https://www.apache.org/licenses/LICENSE-2.0). It contains FastDoubleParser by Werner Randelshofer and Schubfach by Raffaello Giulietti, licensed under [MIT](https://opensource.org/license/mit).
- [KUtil](https://gitlab.bixilon.de/bixilon/kutil), [MBF](https://gitlab.bixilon.de/bixilon/mbf-kotlin) and [Jiibles](https://gitlab.bixilon.de/bixilon/jiibles) by Moritz Zwerger, licensed under [GPL-3.0-or-later](https://www.gnu.org/licenses/gpl-3.0.html).
- [ICU4J](https://icu.unicode.org) by Unicode and IBM, for the text of all languages, licensed under the [Unicode License](https://www.unicode.org/license.txt).
- [Zstandard](https://github.com/facebook/zstd) by Meta, licensed under [BSD-3-Clause](https://opensource.org/license/bsd-3-clause), and [zstd-jni](https://github.com/luben/zstd-jni) by Luben Karavelov, licensed under [BSD-2-Clause](https://opensource.org/license/bsd-2-clause).
- [fastutil](https://github.com/vigna/fastutil) by Sebastiano Vigna, [Guava](https://github.com/google/guava) with its annotation libraries by Google, [Objenesis](https://github.com/easymock/objenesis) and [JTar](https://github.com/kamranzafar/jtar) by Kamran Zafar, licensed under [Apache-2.0](https://www.apache.org/licenses/LICENSE-2.0).
- [Clikt](https://github.com/ajalt/clikt) and [Mordant](https://github.com/ajalt/mordant), licensed under [Apache-2.0](https://www.apache.org/licenses/LICENSE-2.0), and [Colormath](https://github.com/ajalt/colormath), licensed under [MIT](https://opensource.org/license/mit), all by AJ Alt, and [JLine](https://github.com/jline/jline3), licensed under [BSD-3-Clause](https://opensource.org/license/bsd-3-clause), for the terminal.
- [OSHI](https://github.com/oshi/oshi), licensed under [MIT](https://opensource.org/license/mit), and [JNA](https://github.com/java-native-access/jna), licensed under [Apache-2.0](https://www.apache.org/licenses/LICENSE-2.0), for the facts about the computer.
- [dnsjava](https://github.com/dnsjava/dnsjava) by Brian Wellington and contributors, licensed under [BSD-3-Clause](https://opensource.org/license/bsd-3-clause).
- [PNGDecoder](https://github.com/iamtakingiteasy/org.l33tlabs.twl.pngdecoder) by Matthias Mann, licensed under [BSD-3-Clause](https://opensource.org/license/bsd-3-clause).
- [SLF4J](https://www.slf4j.org) by QOS.ch, licensed under [MIT](https://opensource.org/license/mit).
