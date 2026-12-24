/*
 * LibreBlock
 * Copyright (C) 2020-2025 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.modding.loader.phase

import de.bixilon.kutil.cast.CastUtil.unsafeCast
import de.bixilon.kutil.latch.SimpleLatch
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import de.bixilon.kutil.reflection.ReflectionUtil.getFieldOrNull
import org.libreblock.modding.loader.ModLoader
import org.libreblock.modding.loader.ModOptions
import org.testng.Assert.assertEquals
import org.testng.annotations.Test
import java.io.File
import java.nio.file.Files


@Test(groups = ["mods"])
class LoadingPhaseTest {

    private fun create(path: String): LoadingPhase {
        ModLoader.mods.clear()
        val phase = LoadingPhase(path)
        val rootResources = LoadingPhaseTest::class.java.classLoader.getResource("mods/")

        phase::class.java.getFieldOrNull("path")!!.forceSet(phase, File(rootResources.path.removeSuffix(File.separator) + File.separator + path))

        return phase
    }

    private val LoadingPhase.latch: SimpleLatch get() = this::class.java.getFieldOrNull("latch")!!.get(this).unsafeCast()

    fun setup() {
        val phase = create("empty")
        assertEquals(phase.state, PhaseStates.WAITING)
        assertEquals(phase.latch.count, 1) // not started
    }

    fun `load but skip loading`() {
        val phase = create("empty")
        ModOptions.disabled = true
        phase.load()
        ModOptions.disabled = false
        phase.latch.await()
    }

    fun `load empty`() {
        val phase = create("empty")
        phase.load()
        assertEquals(phase.state, PhaseStates.COMPLETE)
        assertEquals(phase.latch.count, 0)
        phase.await()
        assertEquals(ModLoader.mods.mods.size, 0)
    }

    fun `broken mod`() {
        val phase = create("broken")
        phase.load()
        phase.await()
        assertEquals(ModLoader.mods.mods.size, 0)
    }

    fun `nocode mod`() {
        val phase = create("nocode")
        phase.load()
        phase.await()
        assertEquals(ModLoader.mods.mods.size, 0)
    }

    private fun ordered(vararg mods: Pair<String, String>): List<String> {
        val folder = Files.createTempDirectory("libreblock-mods").toFile()
        try {
            for ((name, extra) in mods) {
                val directory = File(folder, name).apply { mkdirs() }
                File(directory, "manifest.json").writeText("""{"name":"$name","version":"1","main":"${LoadOrder::class.java.name}$${name.replaceFirstChar { it.uppercase() }}"$extra}""")
            }
            LoadOrder.log.clear()
            val phase = create("empty")
            phase::class.java.getFieldOrNull("path")!!.forceSet(phase, folder)
            phase.load()
            phase.await()
            return LoadOrder.log.toList()
        } finally {
            folder.deleteRecursively()
        }
    }

    fun `a dependency in the same phase is loaded first`() {
        val log = ordered("first" to ""","packages":{"depends":["second"]}""", "second" to ""","packages":{"depends":["third"]}""", "third" to "")
        assertEquals(log, listOf("init third", "init second", "init first", "postInit third", "postInit second", "postInit first"))
        assertEquals(ModLoader.mods.mods.keys, setOf("first", "second", "third"))
    }

    fun `a mod is refused with the mod it needs`() {
        val log = ordered("first" to ""","packages":{"depends":["second"]}""", "second" to ""","packages":{"depends":["missing"]}""", "third" to "")
        assertEquals(log, listOf("init third", "postInit third"))
        assertEquals(ModLoader.mods.mods.keys, setOf("third"))
    }

    fun `a mod is refused when the mod it needs fails`() {
        val log = ordered("first" to ""","packages":{"depends":["failing"]}""", "failing" to "", "third" to "")
        assertEquals(log, listOf("init failing", "init third", "postInit third"))
        assertEquals(ModLoader.mods.mods.keys, setOf("third"))
    }

    fun `dummy mod`() {
        val phase = create("dummy")
        phase.load()
        phase.await()
        assertEquals(ModLoader.mods.mods.size, 1)
        val mod = ModLoader.mods["dummy"]!!.main!!
        assertEquals(mod::class.java.getFieldOrNull("dummy")!!.get(mod), 1)
        assertEquals(mod::class.java.getFieldOrNull("init")!!.get(mod), 1)
        assertEquals(mod::class.java.getFieldOrNull("postInit")!!.get(mod), 1)
        assertEquals(mod::class.java.getFieldOrNull("flag")!!.get(mod).unsafeCast<String>().replace("\n", "").replace("\r", ""), "hehe")
    }
}
