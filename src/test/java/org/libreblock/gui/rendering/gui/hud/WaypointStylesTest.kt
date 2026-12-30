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

package org.libreblock.gui.rendering.gui.hud

import de.bixilon.kutil.latch.AbstractLatch
import org.junit.jupiter.api.Test
import org.libreblock.assets.AssetsManager
import org.libreblock.assets.pack.AssetsManagerPackResources
import org.libreblock.assets.pack.PackSources
import org.libreblock.assets.pack.PackStackAssetsManager
import org.libreblock.assets.properties.manager.AssetsManagerProperties
import org.libreblock.assets.properties.manager.pack.PackProperties
import org.libreblock.assets.session.SessionAssetsManager
import org.libreblock.assets.session.packRevision
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.gui.rendering.gui.hud.spec.HudSpec
import java.io.ByteArrayInputStream
import java.io.FileNotFoundException
import java.io.InputStream
import java.lang.ref.WeakReference
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Spec world/waypoints statement 12. */
class WaypointStylesTest {

    private class MemoryAssets(private val files: Map<String, String>) : AssetsManager {
        override val namespaces get() = files.keys.mapTo(HashSet()) { it.substringBefore(':') }
        override val loaded = true
        override fun get(path: ResourceLocation): InputStream = getOrNull(path) ?: throw FileNotFoundException(path.toString())
        override fun getOrNull(path: ResourceLocation): InputStream? = files[path.toString()]?.toByteArray()?.let { ByteArrayInputStream(it) }
        override fun load(latch: AbstractLatch?) = Unit
        override fun unload() = Unit
        override fun getAssetsManager(path: ResourceLocation): AssetsManager? = if (path.toString() in files) this else null
    }

    @Test
    fun `resource pack styles`() {
        val styles = WaypointStyles(MemoryAssets(mapOf(
            "pack:waypoint_style/ring.json" to """{"near_distance": 10, "far_distance": 20, "sprites": ["pack:ring_near", "pack:ring_far"]}""",
            "pack:waypoint_style/broken.json" to """{"near_distance": 30, "far_distance": 20, "sprites": ["a"]}""",
            "pack:waypoint_style/invalid.json" to "{",
            "minecraft:waypoint_style/default.json" to """{"sprites": ["minecraft:custom"]}""",
        )))
        assertEquals(HudSpec.Style(10.0f, 20.0f, listOf("pack:ring_near", "pack:ring_far")), styles[ResourceLocation("pack", "ring")])
        assertEquals(HudSpec.MISSING_STYLE, styles[ResourceLocation("pack", "broken")])
        assertEquals(HudSpec.MISSING_STYLE, styles[ResourceLocation("pack", "invalid")])
        assertEquals(HudSpec.MISSING_STYLE, styles[ResourceLocation("pack", "absent")])
        assertEquals(HudSpec.Style(128.0f, 332.0f, listOf("custom")), styles[ResourceLocation("minecraft", "default")])
        assertEquals(HudSpec.BOWTIE_STYLE, styles[ResourceLocation("minecraft", "bowtie")])
    }

    /** A server can invent ids without end; the styles of the pack stay read. */
    @Test
    fun `styles without a file are kept up to a limit`() {
        var reads = 0
        val memory = MemoryAssets(mapOf("pack:waypoint_style/ring.json" to """{"sprites": ["pack:ring"]}"""))
        val styles = WaypointStyles(object : AssetsManager by memory {
            override fun getOrNull(path: ResourceLocation): InputStream? = memory.getOrNull(path).also { reads++ }
        })
        styles[ResourceLocation("pack", "ring")]
        for (id in 0 until 1000) assertEquals(HudSpec.MISSING_STYLE, styles[ResourceLocation("pack", "invented$id")])
        assertEquals(1001, reads)
        assertEquals(listOf("pack:ring"), styles[ResourceLocation("pack", "ring")].sprites)
        for (id in 1000 - 256 until 1000) styles[ResourceLocation("pack", "invented$id")]
        assertEquals(1001, reads) // the last ones are still known
        assertEquals(HudSpec.MISSING_STYLE, styles[ResourceLocation("pack", "invented0")])
        assertEquals(1002, reads)
    }

    @Test
    fun `a pack reload drops loaded styles`() {
        val files = HashMap(mapOf("pack:waypoint_style/ring.json" to """{"sprites": ["pack:old"]}"""))
        val base = MemoryAssets(files)
        val vanilla = listOf(PackSources.vanilla { AssetsManagerPackResources(base) })
        val packs = PackStackAssetsManager(base, vanilla).apply { load() }
        val assets = SessionAssetsManager(AssetsManagerProperties(PackProperties(0))).apply { this.packs = packs; this += packs }
        val styles = WaypointStyles(assets)
        assertEquals(listOf("pack:old"), styles[ResourceLocation("pack", "ring")].sprites)
        files["pack:waypoint_style/ring.json"] = """{"sprites": ["pack:new"]}"""
        assertEquals(listOf("pack:old"), styles[ResourceLocation("pack", "ring")].sprites)
        packs.reload(vanilla)
        assertEquals(listOf("pack:new"), styles[ResourceLocation("pack", "ring")].sprites)
    }

    /** The locator bar does not show again, so nobody asks for a style. */
    @Test
    fun `the packs before a reload are not kept`() {
        val base = MemoryAssets(mapOf("pack:waypoint_style/ring.json" to """{"sprites": ["pack:ring"]}"""))
        val vanilla = listOf(PackSources.vanilla { AssetsManagerPackResources(base) })
        val packs = PackStackAssetsManager(base, vanilla).apply { load() }
        val assets = SessionAssetsManager(AssetsManagerProperties(PackProperties(0))).apply { this.packs = packs; this += packs }
        val styles = WaypointStyles(assets)
        styles[ResourceLocation("pack", "ring")]
        val before = WeakReference(assets.packRevision)
        packs.reload(vanilla)
        for (attempt in 0 until 50) {
            if (before.get() == null) break
            System.gc()
            Thread.sleep(10)
        }
        assertNull(before.get())
        assertEquals(listOf("pack:ring"), styles[ResourceLocation("pack", "ring")].sprites)
    }
}
