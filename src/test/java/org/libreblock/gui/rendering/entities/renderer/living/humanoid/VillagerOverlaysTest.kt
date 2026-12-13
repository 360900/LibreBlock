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

package org.libreblock.gui.rendering.entities.renderer.living.humanoid

import de.bixilon.kutil.latch.AbstractLatch
import org.libreblock.assets.AssetsManager
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.gui.rendering.entities.renderer.living.humanoid.VillagerOverlays.Hat
import org.libreblock.gui.rendering.entities.renderer.living.humanoid.VillagerOverlays.Overlay
import java.io.ByteArrayInputStream
import java.io.FileNotFoundException
import java.io.InputStream
import kotlin.test.Test
import kotlin.test.assertEquals

/** rendering/entity-models behaviors 50 and 51: the hats come from the adult type and profession texture metadata. */
class VillagerOverlaysTest {
    private class MemoryAssets(private val files: Map<String, String>) : AssetsManager {
        override val loaded = true
        override fun get(path: ResourceLocation): InputStream = getOrNull(path) ?: throw FileNotFoundException(path.toString())
        override fun getOrNull(path: ResourceLocation): InputStream? = files[path.toString()]?.toByteArray()?.let { ByteArrayInputStream(it) }
        override fun load(latch: AbstractLatch?) = Unit
        override fun unload() = Unit
        override fun getAssetsManager(path: ResourceLocation): AssetsManager? = if (path.toString() in files) this else null
    }

    private fun meta(prefix: String, texture: String, hat: String) = "minecraft:textures/entity/$prefix/$texture.png.mcmeta" to """{"villager":{"hat":"$hat"}}"""

    private val assets = MemoryAssets(mapOf(
        meta("villager", "profession/farmer", "full"),
        meta("villager", "profession/cleric", "partial"),
        meta("villager", "type/desert", "full"),
        meta("villager", "type/swamp", "partial"),
        meta("zombie_villager", "profession/farmer", "full"),
        "minecraft:textures/entity/villager/type/taiga.png.mcmeta" to "{\"villager\":{\"hat\":\"tall\"}}",
    ))
    private val hats = VillagerOverlays.hats(assets)

    @Test
    fun `hat metadata`() {
        assertEquals(Hat.FULL, VillagerOverlays.hat(assets, "villager/profession/farmer"))
        assertEquals(Hat.PARTIAL, VillagerOverlays.hat(assets, "villager/type/swamp"))
        assertEquals(Hat.NONE, VillagerOverlays.hat(assets, "villager/type/plains"))
        assertEquals(Hat.NONE, VillagerOverlays.hat(assets, "villager/type/taiga"))
    }

    @Test
    fun `full profession hat selects the no-hat type body`() {
        val overlays = VillagerOverlays.overlays("villager", minecraft("desert"), minecraft("farmer"), 2, false, hats)
        assertEquals(listOf(Overlay("villager/type/desert", noHat = true), Overlay("villager/profession/farmer"), Overlay("villager/profession_level/iron")), overlays)
        assertEquals(Overlay("villager/type/plains", noHat = true), VillagerOverlays.overlays("villager", minecraft("plains"), minecraft("farmer"), 1, false, hats).first())
    }

    @Test
    fun `partial profession hat keeps the type hat unless the type hat is full`() {
        assertEquals(Overlay("villager/type/swamp"), VillagerOverlays.overlays("villager", minecraft("swamp"), minecraft("cleric"), 1, false, hats).first())
        assertEquals(Overlay("villager/type/desert", noHat = true), VillagerOverlays.overlays("villager", minecraft("desert"), minecraft("cleric"), 1, false, hats).first())
        assertEquals(Overlay("villager/type/desert"), VillagerOverlays.overlays("villager", minecraft("desert"), minecraft("mason"), 1, false, hats).first())
    }

    @Test
    fun `baby and zombie villager read the adult metadata of their prefix`() {
        assertEquals(listOf(Overlay("villager/baby/desert", noHat = true)), VillagerOverlays.overlays("villager", minecraft("desert"), minecraft("farmer"), 1, true, hats))
        assertEquals(Overlay("zombie_villager/type/plains", noHat = true), VillagerOverlays.overlays("zombie_villager", minecraft("plains"), minecraft("farmer"), 1, false, hats).first())
        assertEquals(Overlay("zombie_villager/type/plains"), VillagerOverlays.overlays("zombie_villager", minecraft("plains"), minecraft("cleric"), 1, false, hats).first())
    }
}
