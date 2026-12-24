/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.assets.pack

import de.bixilon.kutil.os.OSTypes
import de.bixilon.kutil.os.PlatformInfo
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeFalse
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import java.io.IOException
import java.net.StandardProtocolFamily
import java.net.UnixDomainSocketAddress
import java.nio.channels.ServerSocketChannel
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.attribute.BasicFileAttributes
import kotlin.io.path.div

class SymlinkAllowListTest {
    private val root: Path = Files.createTempDirectory("libreblock-symlinks").toRealPath()

    @AfterEach
    fun teardown() {
        root.toFile().deleteRecursively()
    }

    @Test
    fun `missing, empty or broken allow lists disallow every link`() {
        val target = Path.of("/opt/packs/a.zip")
        assertFalse(SymlinkAllowList.read(root / "missing.txt").allows(target))
        Files.writeString(root / "empty.txt", "")
        assertFalse(SymlinkAllowList.read(root / "empty.txt").allows(target))
        assertFalse(SymlinkAllowList.parse(listOf("/opt/", "[bad]x")).allows(target))
        assertFalse(SymlinkAllowList.parse(listOf("/opt/", "[prefix")).allows(target))
    }

    @Test
    fun `entry types`() {
        val list = SymlinkAllowList.parse(listOf("# comment", "", "/opt/packs/", "[prefix]/tmp/p", "[glob]/srv/*.zip", "[regex]/data/[0-9]+"))
        assertTrue(list.allows(Path.of("/opt/packs/a.zip")))
        assertTrue(list.allows(Path.of("/srv/my.zip")))
        assertTrue(list.allows(Path.of("/data/42")))
        assertTrue(list.allows(Path.of("/tmp/pack")))
        assertFalse(list.allows(Path.of("/data/x")))
        assertFalse(list.allows(Path.of("/srv/sub/my.zip")))
    }

    private fun detector() = PackDetector(SymlinkAllowList.parse(listOf("[prefix]$root/opt/")))

    @Test
    fun `symlink to a file without zip name is ignored`() {
        Files.createDirectories(root / "opt")
        Files.writeString(root / "opt" / "a", "")
        Files.createDirectories(root / "packs")
        Files.createSymbolicLink(root / "packs" / "p.zip", root / "opt" / "a")
        assertNull(detector().detect(root / "packs" / "p.zip"))
    }

    @Test
    fun `symlink to a zip is a pack`() {
        TestPacks.zip(root / "opt" / "a.zip", mapOf("pack.mcmeta" to TestPacks.META))
        val folder = Files.createDirectories(root / "packs")
        Files.createSymbolicLink(folder / "p", root / "opt" / "a.zip")
        assertEquals(root / "opt" / "a.zip", detector().detect(folder / "p"))
        val ids = mutableListOf<String>()
        PackSources.folder(folder, detector()).discover { ids += it.id }
        assertEquals(listOf("file/p"), ids)
    }

    @Test
    fun `only one symlink hop is resolved`() {
        Files.createDirectories(root / "opt")
        Files.writeString(root / "opt" / "real.zip", "")
        Files.createSymbolicLink(root / "opt" / "link2", root / "opt" / "real.zip")
        Files.createDirectories(root / "packs")
        Files.createSymbolicLink(root / "packs" / "p", root / "opt" / "link2")
        assertNull(detector().detect(root / "packs" / "p"))
    }

    @Test
    fun `disallowed symlinks inside a directory pack skip it`() {
        val pack = Files.createDirectories(root / "packs" / "dir")
        Files.writeString(pack / "pack.mcmeta", "{}")
        assertEquals(pack, detector().detect(pack))
        Files.createSymbolicLink(pack / "link", root / "elsewhere")
        assertNull(detector().detect(pack))
    }

    @Test
    fun `a relative link target is used as stored, not against the link folder`() {
        TestPacks.zip(root / "opt" / "a.zip", mapOf("pack.mcmeta" to TestPacks.META))
        val folder = Files.createDirectories(root / "packs")
        val stored = Path.of("").toAbsolutePath().relativize(root / "opt" / "a.zip")
        Files.createSymbolicLink(folder / "p", stored)
        assertEquals(stored, PackDetector(SymlinkAllowList.parse(listOf("[regex].*a\\.zip"))).detect(folder / "p"))
    }

    /** A Unix domain socket file: a special file elsewhere, a reparse point that is not a link on Windows; null where the JDK can not create one. Bound by its relative path: a socket's path is limited to about 100 bytes */
    private fun socket(path: Path): Path? = try {
        ServerSocketChannel.open(StandardProtocolFamily.UNIX).use { it.bind(UnixDomainSocketAddress.of(short(path))) }
        path
    } catch (error: UnsupportedOperationException) {
        null
    } catch (error: IOException) {
        null
    }

    private fun short(path: Path): Path {
        val here = Path.of("").toRealPath()
        return if (here.root == path.root) here.relativize(path) else path
    }

    private fun packWithSocket(): Pair<Path, Path> {
        val pack = Files.createDirectories(root / "packs" / "dir")
        Files.writeString(pack / "pack.mcmeta", "{}")
        val socket = socket(pack / "s")
        assumeTrue(socket != null, "Unix domain sockets are not available")
        return Pair(pack, socket!!)
    }

    @Test
    fun `special files are no links outside Windows`() {
        assumeFalse(PlatformInfo.OS == OSTypes.WINDOWS)
        val (pack, socket) = packWithSocket()
        assertTrue(Files.readAttributes(socket, BasicFileAttributes::class.java, LinkOption.NOFOLLOW_LINKS).isOther)
        assertEquals(pack, PackDetector(SymlinkAllowList.NONE).detectOrThrow(pack))
        assertNull(PackDetector(SymlinkAllowList.NONE).detectOrThrow(socket))
    }

    @Test
    fun `non-link reparse points warn on Windows`() {
        assumeTrue(PlatformInfo.OS == OSTypes.WINDOWS)
        val (pack, socket) = packWithSocket()
        assertThrows(SymlinkNotAllowedException::class.java) { PackDetector(SymlinkAllowList.NONE).detectOrThrow(pack) }
        assertThrows(SymlinkNotAllowedException::class.java) { PackDetector(SymlinkAllowList.NONE).detectOrThrow(socket) }
    }

    @Test
    fun `zip names are case sensitive`() {
        Files.createDirectories(root / "packs")
        Files.writeString(root / "packs" / "a.ZIP", "")
        Files.createDirectories(root / "packs" / "no-meta")
        assertNull(detector().detect(root / "packs" / "a.ZIP"))
        assertNull(detector().detect(root / "packs" / "no-meta"))
    }
}
