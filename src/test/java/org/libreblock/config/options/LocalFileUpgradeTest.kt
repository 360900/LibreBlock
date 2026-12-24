/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.config.options

import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.libreblock.config.SettingsNotices
import org.libreblock.data.container.creative.HotbarFixer
import org.libreblock.data.container.creative.SavedHotbars
import org.libreblock.gui.rendering.gui.hud.elements.other.debug.DebugEntries
import org.libreblock.gui.rendering.gui.hud.elements.other.debug.DebugEntryOptions
import org.libreblock.gui.rendering.gui.hud.elements.other.debug.DebugEntryStatus
import org.libreblock.gui.rendering.gui.hud.elements.other.debug.DebugProfileFixer
import org.libreblock.protocol.protocol.buffers.OutByteBuffer
import java.io.File
import java.nio.file.Files
import java.nio.file.Path
import java.util.Locale
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Part 2 of spec other/gaps-9: upgrading the options, the debug profile and the saved hotbars. */
class LocalFileUpgradeTest {
    private fun options(vararg lines: String) = GameOptions(maxHeap = 2_000_000_000L, locale = Locale.ENGLISH, windows = false).apply { load(lines.toList()) }

    private fun raw(vararg lines: String): Map<String, String> {
        val raw = lines.associateTo(LinkedHashMap()) { it.substringBefore(':') to it.substringAfter(':') }
        OptionsFixer.upgrade(raw, OptionsFixer.version(raw))
        return raw
    }

    @Test
    fun `blurriness step and the later steps`() {
        val raw = raw("version:3900", "menuBackgroundBlurriness:0.25")
        assertEquals("3", raw["menuBackgroundBlurriness"])
        assertEquals("\"custom\"", raw["graphicsPreset"])
        assertEquals("\"default\"", raw["preferredGraphicsBackend"])
        assertEquals(3, options("version:3900", "menuBackgroundBlurriness:0.25").menuBackgroundBlurriness.value)
        assertEquals("5", raw("version:3000", "menuBackgroundBlurriness:abc")["menuBackgroundBlurriness"])
        assertEquals("10", raw("version:3000", "menuBackgroundBlurriness:1.0")["menuBackgroundBlurriness"])
        assertEquals("0", OptionsFixer.blurriness("NaN"))
        assertEquals("2147483647", OptionsFixer.blurriness("1e30"))
        assertEquals("-2147483648", OptionsFixer.blurriness("-1e30"))
        assertEquals("0.5", raw("version:3943", "menuBackgroundBlurriness:0.5")["menuBackgroundBlurriness"])
    }

    @Test
    fun `graphics mode split`() {
        val fast = raw("version:4600", "graphicsMode:0")
        assertEquals(listOf("false", "5", "false", "false", "\"custom\""), listOf("cutoutLeaves", "weatherRadius", "vignette", "improvedTransparency", "graphicsPreset").map { fast[it] })
        val fabulous = raw("version:4600", "graphicsMode:2")
        assertEquals(listOf("true", "10", "true", "true", "\"custom\""), listOf("cutoutLeaves", "weatherRadius", "vignette", "improvedTransparency", "graphicsPreset").map { fabulous[it] })
        val fancy = raw("version:4600")
        assertEquals(listOf("true", "10", "true", "false", "\"custom\""), listOf("cutoutLeaves", "weatherRadius", "vignette", "improvedTransparency", "graphicsPreset").map { fancy[it] })
    }

    @Test
    fun `music toast, backend and social key`() {
        val toast = raw("version:4655", "showNowPlayingToast:true")
        assertEquals("\"pause_and_toast\"", toast["musicToast"])
        assertEquals("\"default\"", toast["preferredGraphicsBackend"])
        assertEquals("\"never\"", raw("version:4655", "showNowPlayingToast:false")["musicToast"])
        assertEquals("\"vulkan\"", raw("version:5117", "preferredGraphicsBackend:\"vulkan\"")["preferredGraphicsBackend"])
        assertEquals("key.keyboard.p", raw("version:5120", "key_key.socialInteractions:key.keyboard.p")["key_key.otherPlayers"])
        assertEquals("key.keyboard.p", options("version:5120", "key_key.socialInteractions:key.keyboard.p").keys["key.otherPlayers"]!!.value)
    }

    @Test
    fun `current and newer options get no step`() {
        assertEquals(mapOf("version" to "5136", "menuBackgroundBlurriness" to "0.5"), raw("version:5136", "menuBackgroundBlurriness:0.5"))
        assertEquals(mapOf("version" to "6000", "graphicsMode" to "0"), raw("version:6000", "graphicsMode:0"))
        assertEquals(0, OptionsFixer.version(mapOf("version" to "abc")))
        assertEquals(0, OptionsFixer.version(emptyMap()))
    }

    private fun profile(vararg entries: Pair<String, Any?>): Map<String, Any?> {
        val json = entries.toMap(LinkedHashMap())
        DebugProfileFixer.upgrade(json)
        return json
    }

    @Test
    fun `debug profile upgrade`() {
        assertEquals(mapOf("minecraft:looking_at_block_state" to "inOverlay"), profile("custom" to mapOf("minecraft:looking_at_block" to "inF3"))["custom"])
        assertEquals(mapOf("minecraft:looking_at_block_state" to "alwaysOn"), profile("custom" to mapOf("minecraft:looking_at_block" to "never", "minecraft:looking_at_block_state" to "alwaysOn"))["custom"])
        assertEquals(mapOf("minecraft:post_effects" to "alwaysOn"), profile("DataVersion" to 4763, "custom" to mapOf("minecraft:post_effect" to "alwaysOn"))["custom"])
        assertEquals(mapOf("minecraft:post_effects" to "alwaysOn"), profile("DataVersion" to 4763, "custom" to mapOf("minecraft:post_effect" to "alwaysOn", "minecraft:post_effects" to "never"))["custom"])
        val bad = profile("DataVersion" to "abc", "custom" to mapOf("minecraft:looking_at_fluid" to "inF3", "minecraft:post_effect" to "never"))
        assertFalse("DataVersion" in bad)
        assertEquals(mapOf("minecraft:looking_at_fluid_state" to "inOverlay", "minecraft:post_effects" to "never"), bad["custom"])
        assertEquals(mapOf("minecraft:looking_at_block" to "inF3"), profile("DataVersion" to 5136, "custom" to mapOf("minecraft:looking_at_block" to "inF3"))["custom"])
    }

    @Test
    fun `debug profile file`(@TempDir directory: File) {
        val file = File(directory, "debug-profile.json")
        file.writeText("""{"custom": {"minecraft:looking_at_block": "inF3"}}""")
        val options = DebugEntryOptions(file)
        assertEquals(DebugEntryStatus.IN_OVERLAY, options[DebugEntries.LOOKING_AT_BLOCK_STATE])
        options.save()
        assertTrue(file.readText().contains("\"DataVersion\" : 5136"))
    }

    @Test
    fun `hotbar version`() {
        assertEquals(1343, SavedHotbars.version(null))
        assertEquals(3700, SavedHotbars.version(3700.9))
        assertEquals(-1, SavedHotbars.version(-0.5))
        assertEquals(3700, SavedHotbars.version(4294970996L))
        assertEquals(0, SavedHotbars.version(Double.NaN))
        assertEquals(Int.MAX_VALUE, SavedHotbars.version(1e20f))
        assertEquals(12, SavedHotbars.version(12.toByte()))
    }

    private fun write(path: Path, root: Map<String, Any>) {
        val buffer = OutByteBuffer()
        buffer.writeNBT(root, false, true)
        Files.write(path, buffer.toArray())
    }

    private fun stack(id: String) = mapOf<String, Any>("id" to id, "count" to 1)

    private fun hotbar(vararg stacks: Map<String, Any>) = List(9) { stacks.getOrElse(it) { emptyMap() } }

    @Test
    fun `old hotbar files are set aside`(@TempDir directory: Path) {
        for (root in listOf(mapOf<String, Any>("0" to hotbar(stack("minecraft:stone"))), mapOf("DataVersion" to 3700, "0" to hotbar(mapOf("id" to "minecraft:air", "Count" to 1.toByte()))), mapOf("DataVersion" to 3600, "0" to hotbar(mapOf("id" to "grass", "Count" to 1.toByte()))))) {
            val path = directory.resolve("hotbar.nbt")
            write(path, root)
            val hotbars = SavedHotbars(path)
            for (index in 0 until 9) assertTrue(hotbars.isEmpty(index))
            assertFalse(Files.exists(path))
            assertTrue(Files.exists(directory.resolve("hotbar.nbt.old")))
        }
    }

    @Test
    fun `hotbar id renames`() {
        assertEquals(stack("minecraft:iron_chain"), (HotbarFixer.upgrade(hotbar(stack("minecraft:chain")), 4500) as List<*>)[0])
        assertEquals(stack("minecraft:iron_chain"), (HotbarFixer.upgrade(hotbar(stack("chain")), 4500) as List<*>)[0])
        assertEquals(stack("minecraft:buried_trial_chambers_map"), (HotbarFixer.upgrade(hotbar(stack("minecraft:trial_explorer_map")), 5000) as List<*>)[0])
        assertEquals(stack("minecraft:chain"), (HotbarFixer.upgrade(hotbar(stack("minecraft:chain")), 4541) as List<*>)[0])
        val nested = mapOf("id" to "minecraft:bundle", "count" to 1, "components" to mapOf("minecraft:bundle_contents" to listOf(stack("minecraft:chain"))))
        assertEquals(listOf(stack("minecraft:iron_chain")), (((HotbarFixer.upgrade(hotbar(nested), 3818) as List<*>)[0] as Map<*, *>)["components"] as Map<*, *>)["minecraft:bundle_contents"])
        for (version in listOf(5136, 6000)) assertEquals(hotbar(stack("minecraft:chain")), HotbarFixer.upgrade(hotbar(stack("minecraft:chain")), version))
    }

    @Test
    fun `newer hotbar file is read as is`(@TempDir directory: Path) {
        val path = directory.resolve("hotbar.nbt")
        write(path, mapOf("DataVersion" to 6000, "0" to hotbar(stack("minecraft:chain"))))
        assertFalse(SavedHotbars(path).isEmpty(0))
        assertTrue(Files.exists(path))
    }

    @Test
    fun `a damaged debug profile is kept`(@TempDir directory: File) {
        val file = File(directory, "debug-profile.json")
        file.writeText("""{"custom": {""")
        val options = DebugEntryOptions(file)
        options.save()
        assertEquals("""{"custom": {""", File(directory, "debug-profile.json.corrupt").readText())
        assertEquals(DebugEntries.PRESETS["default"], DebugEntryOptions(file).statuses())
    }

    @Test
    fun `a debug profile is replaced in one step`(@TempDir directory: Path) {
        val file = Files.writeString(directory.resolve("debug-profile.json"), "{}")
        val earlier = Files.createLink(directory.resolve("earlier"), file) // sees every write into the old file
        DebugEntryOptions(file.toFile()).save()
        assertEquals("{}", Files.readString(earlier))
    }

    @Test
    fun `a damaged debug profile is reported at the first start only`(@TempDir directory: File) {
        val file = File(directory, "debug-profile.json")
        file.writeText("""{"custom": {""")
        fun notices(): List<String> {
            for (name in listOf("known", "waiting")) (SettingsNotices::class.java.getDeclaredField(name).apply { isAccessible = true }.get(SettingsNotices) as MutableCollection<*>).clear()
            val shown = ArrayList<String>()
            SettingsNotices.attach { shown += it.detail }
            try {
                DebugEntryOptions(file)
            } finally {
                SettingsNotices.attach(null)
            }
            return shown
        }
        assertEquals(listOf("debug-profile.json.corrupt"), notices())
        assertEquals(emptyList(), notices())
    }
}
