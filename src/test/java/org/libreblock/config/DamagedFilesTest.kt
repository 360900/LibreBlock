/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.config

import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertDoesNotThrow
import org.junit.jupiter.api.io.TempDir
import org.libreblock.assets.pack.SymlinkAllowList
import org.libreblock.client.server.ServerData
import org.libreblock.client.server.ServerList
import org.libreblock.config.options.GameOptions
import org.libreblock.data.chat.ChatHistory
import org.libreblock.data.container.creative.SavedHotbars
import org.libreblock.gui.rendering.gui.hud.elements.other.debug.DebugEntryOptions
import org.libreblock.gui.rendering.gui.hud.elements.other.debug.DebugEntryStatus
import org.libreblock.gui.rendering.system.base.texture.skin.NameStore
import org.libreblock.protocol.protocol.buffers.OutByteBuffer
import org.libreblock.singleplayer.StaleProcesses
import org.libreblock.singleplayer.WorldFiles
import org.libreblock.singleplayer.WorldLock
import org.libreblock.singleplayer.server.LevelData
import org.libreblock.singleplayer.server.ServerFiles
import org.libreblock.test.Damages
import java.io.IOException
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.util.UUID
import java.util.zip.GZIPOutputStream
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Every file of the player, damaged in every way: using it never fails, its neighbours stay, and what can not be read is kept before it is replaced. */
class DamagedFilesTest {
    /** [use] reads [name], changes something and saves. [kept]: the player's own, no cache, and unreadable as a whole. */
    private class Case(val name: String, val kept: Boolean, val healthy: (Path) -> Unit, val use: (Path) -> Unit)

    private fun nbt(root: Map<String, Any>) = OutByteBuffer().apply { writeNBT(root, false, true) }.toArray()

    private val cases = listOf(
        Case("options.txt", true, { GameOptions(it).save() }) { file ->
            GameOptions(file).apply { load(); beginStartup(); fov.set(80); save(); finishStartup() }
        },
        Case("servers.dat", true, { file -> ServerList(file.parent).apply { add(ServerData("A", "a.example"), false); add(ServerData("B", "b.example"), true) }.save() }) { file ->
            ServerList(file.parent).apply { load(); add(ServerData("C", "c.example"), false); save() }
        },
        Case("command_history.txt", true, { Files.writeString(it, "/time set day\n/weather clear\n") }) { ChatHistory.Commands(it).add("/list") },
        Case("hotbar.nbt", true, { file -> Files.write(file, nbt(mapOf("DataVersion" to SavedHotbars.VERSION) + (0 until 9).associate { index -> "$index" to List(9) { mapOf("id" to "minecraft:stone", "count" to 1) } })) }) { SavedHotbars(it).isEmpty(0) },
        Case("debug-profile.json", true, { DebugEntryOptions(it.toFile()).save() }) { DebugEntryOptions(it.toFile()).save() },
        Case("usercache.json", false, { NameStore(it.toFile()).put("a", UUID(1, 2), "A") }) { NameStore(it.toFile()).put("b", UUID(3, 4), "B") },
        Case(SymlinkAllowList.FILE, true, { Files.writeString(it, "[prefix]/a\n") }) { SymlinkAllowList.read(it) },
        Case(StaleProcesses.FILE, false, { Files.writeString(it, "server.pid=1\nserver.port=2\nserver.command=a\nserver.started=3\n") }) { StaleProcesses.busy(it.parent) },
        Case(WorldLock.FILE, false, { Files.writeString(it, "pid=1\nstarted=2\n") }) { WorldLock.readOwner(it.parent) },
        Case(ServerFiles.OPERATORS, true, { ServerFiles.operators(it.parent, "Player", true) }) { file -> orUnwritable(file) { ServerFiles.operators(file.parent, "Other", true) } },
        Case(ServerFiles.PROPERTIES, false, // most bytes are valid properties, and stay in the file
            { ServerFiles.properties(it.parent, mapOf("motd" to "a", "view-distance" to "8")) }) { file ->
            orUnwritable(file) { ServerFiles.properties(file.parent, mapOf("view-distance" to "9")); assertEquals("9", ServerFiles.read(file.parent)["view-distance"]) }
        },
        Case("${ServerFiles.MODS}/${ServerFiles.MANAGED_MODS}", false, { Files.createDirectories(it.parent); Files.writeString(it, "a.jar\nb.jar\n") }) { file -> orUnwritable(file) { ServerFiles.mods(file.parent.parent, emptyList()) } },
        Case(LevelData.FILE, true, { file -> GZIPOutputStream(Files.newOutputStream(file)).use { it.write(nbt(mapOf("Data" to mapOf("LevelName" to "A", "version" to 19133)))) } }) { file ->
            LevelData.name(file.parent)
            assertTrue(WorldFiles.summary(null, "A", file.parent, file.parent, SymlinkAllowList.NONE) != null || Files.notExists(file) || !Files.isRegularFile(file))
        },
    )

    /** Only a folder or link that nothing can be written to may stop the start of a world, with an error that names it. */
    private fun orUnwritable(file: Path, action: () -> Unit) = try {
        action()
    } catch (error: IOException) {
        if (Files.isRegularFile(file)) throw error
        assertTrue(file.fileName.toString() in "$error", "$error")
    }

    private fun contents(folder: Path) = Files.walk(folder).use { files -> files.filter { Files.isRegularFile(it, LinkOption.NOFOLLOW_LINKS) }.toList() }.associate { folder.relativize(it).toString() to Files.readAllBytes(it).toList() }

    @Test
    fun `damaged files never stop the client`(@TempDir temp: Path) {
        for ((number, case) in cases.withIndex()) for ((index, damage) in Damages(SEED).all(ROUNDS).withIndex()) {
            val folder = Files.createDirectories(temp.resolve("$number-$index"))
            val file = folder.resolve(case.name)
            case.healthy(file)
            Files.writeString(folder.resolve("neighbour"), "mine")
            damage.apply(file)
            val before = file.takeIf { Files.isRegularFile(it) }?.let(Files::readAllBytes)?.toList()
            val label = "${case.name}: ${damage.name}, seed $SEED"
            repeat(2) { assertDoesNotThrow(label) { case.use(file) } }
            val after = contents(folder)
            assertEquals("mine", Files.readString(folder.resolve("neighbour")), label)
            if (case.kept && damage.total && before != null) assertTrue(after.values.any { it == before }, "$label: nothing keeps the damaged file, only ${after.keys}")
            if (damage.name == "folder") assertTrue(Files.isDirectory(file.resolve("inner")), label)
        }
    }

    /** One part of [name] that can not be read, put in place of [part]; what is around it [stays]. */
    private fun partial(folder: Path, name: String, damage: (Path) -> Unit, stays: String) {
        val case = cases.single { it.name == name }
        val file = folder.resolve(name)
        case.healthy(file)
        damage(file)
        val before = Files.readAllBytes(file).toList()
        assertTrue(stays in String(Files.readAllBytes(file), Charsets.ISO_8859_1), "$name: the damage took \"$stays\" with it")
        repeat(2) { case.use(file) }
        val after = contents(folder)
        assertTrue(after.any { (path, bytes) -> path != name && bytes == before }, "$name: nothing keeps the damaged part, only ${after.keys}")
        assertTrue(stays in String(Files.readAllBytes(file), Charsets.ISO_8859_1), "$name: \"$stays\" is lost")
    }

    private fun replace(part: Regex, by: String) = { file: Path ->
        val text = Files.readString(file)
        assertTrue(part.containsMatchIn(text), "$file has no $part")
        Files.writeString(file, part.replaceFirst(text, Regex.escapeReplacement(by)))
        Unit
    }

    @Test
    fun `a file that loses a part keeps the rest and a copy`(@TempDir temp: Path) {
        var number = 0
        fun check(name: String, stays: String, damage: (Path) -> Unit) = partial(Files.createDirectories(temp.resolve("${number++}")), name, damage, stays)

        check("options.txt", "guiScale:", replace(Regex("(?m)^maxFps:.*$"), "maxFps:many"))
        val good = mapOf("name" to "Good", "ip" to "good.example")
        check("servers.dat", "good.example") { Files.write(it, nbt(mapOf("servers" to listOf(good, mapOf("name" to 5, "ip" to "bad.example"))))) }
        check("servers.dat", "good.example") { Files.write(it, nbt(mapOf("servers" to listOf(good, mapOf("name" to "Bad", "ip" to listOf(1)))))) }
        check("command_history.txt", "/weather clear", replace(Regex("/time set day"), "/time \u0000\u0000"))
        check("hotbar.nbt", "minecraft:stone") { Files.write(it, nbt(mapOf("DataVersion" to SavedHotbars.VERSION, "1" to "none") + listOf(0, 2, 3, 4, 5, 6, 7, 8).associate { index -> "$index" to List(9) { mapOf("id" to "minecraft:stone", "count" to 1) } })) }
        check("debug-profile.json", "minecraft:fps") { Files.writeString(it, "{\"DataVersion\": 5136, \"custom\": {\"minecraft:fps\": \"${DebugEntryStatus.ALWAYS_ON.serialized}\", \"minecraft:tps\": \"sometimes\"}}") }
        check(ServerFiles.OPERATORS, "Player") { file -> Files.writeString(file, Files.readString(file).trim().removeSuffix("]") + ", {\"uuid\": \"no id\", \"name\": \"Friend\"}]") }
    }

    private companion object {
        const val SEED = 26L
        const val ROUNDS = 25
    }
}
