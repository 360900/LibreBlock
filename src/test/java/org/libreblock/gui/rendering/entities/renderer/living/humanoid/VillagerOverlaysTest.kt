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
import org.libreblock.assets.pack.AssetsManagerPackResources
import org.libreblock.assets.pack.Pack
import org.libreblock.assets.pack.PackMetadata
import org.libreblock.assets.pack.PackPosition
import org.libreblock.assets.pack.PackReloads
import org.libreblock.assets.pack.PackRepository
import org.libreblock.assets.pack.PackSource
import org.libreblock.assets.pack.PackSourceProvider
import org.libreblock.assets.pack.PackSources
import org.libreblock.assets.pack.PackStackAssetsManager
import org.libreblock.assets.pack.ReloadHooks
import org.libreblock.assets.pack.ResourceFilter
import org.libreblock.assets.properties.manager.AssetsManagerProperties
import org.libreblock.assets.properties.manager.pack.PackProperties
import org.libreblock.assets.session.SessionAssetsManager
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.gui.rendering.entities.renderer.living.humanoid.VillagerOverlays.Hat
import org.libreblock.gui.rendering.entities.renderer.living.humanoid.VillagerOverlays.Overlay
import org.libreblock.gui.rendering.textures.atlas.encodePng
import java.io.FileNotFoundException
import java.io.InputStream
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals

/** rendering/entity-models behaviors 50 and 51: the hats come from the adult type and profession texture metadata. */
class VillagerOverlaysTest {
    private class MemoryAssets(private val files: Map<String, ByteArray>) : AssetsManager {
        var lookups = 0
            private set

        private fun lookup(path: ResourceLocation): ByteArray? {
            lookups++
            return files[path.toString()]
        }

        override val loaded = true
        override fun get(path: ResourceLocation): InputStream = getOrNull(path) ?: throw FileNotFoundException(path.toString())
        override fun getOrNull(path: ResourceLocation): InputStream? = lookup(path)?.inputStream()
        override fun load(latch: AbstractLatch?) = Unit
        override fun unload() = Unit
        override fun getAssetsManager(path: ResourceLocation): AssetsManager? = if (lookup(path) != null) this else null
    }

    private fun meta(prefix: String, texture: String, hat: String) = "minecraft:textures/entity/$prefix/$texture.png.mcmeta" to """{"villager":{"hat":"$hat"}}""".toByteArray()

    private fun png(prefix: String, texture: String, argb: Int = 0xFF123456.toInt()) = "minecraft:textures/entity/$prefix/$texture.png" to encodePng(1, 1) { _, _ -> argb }

    private fun hatPack(filter: ResourceFilter? = null, files: () -> Map<String, ByteArray>): Pack {
        val metadata = PackMetadata("hats", PackSources.VANILLA_METADATA.range, filter = filter)
        return Pack("file/hats", "hats", PackSource.FOLDER, false, PackPosition.TOP, false, null, metadata) {
            AssetsManagerPackResources(MemoryAssets(files()))
        }
    }

    private fun session(base: AssetsManager, selected: List<Pack> = emptyList()) = SessionAssetsManager(AssetsManagerProperties(PackProperties(0))).apply {
        this += PackStackAssetsManager(base, selected).also { packs = it }
        load()
    }

    private val assets = MemoryAssets(mapOf(
        meta("villager", "profession/farmer", "full"),
        meta("villager", "profession/cleric", "partial"),
        meta("villager", "type/desert", "full"),
        meta("villager", "type/swamp", "partial"),
        meta("zombie_villager", "profession/farmer", "full"),
        meta("villager", "type/taiga", "tall"),
    ))
    private val hats = VillagerOverlays.hats(assets)

    @Test
    fun `hat metadata`() {
        assertEquals(Hat.FULL, VillagerOverlays.hat(assets, "villager/profession/farmer"))
        assertEquals(Hat.PARTIAL, VillagerOverlays.hat(assets, "villager/type/swamp"))
        assertEquals(Hat.NONE, VillagerOverlays.hat(assets, "villager/type/plains"))
        assertEquals(Hat.NONE, VillagerOverlays.hat(assets, "villager/type/taiga"))
    }

    /** data/resource-packs 31–32, rendering/textures 13: the winning PNG sets the lower bound for metadata. */
    @Test
    fun `replacement PNG excludes lower hats but a higher sidecar overrides an existing PNG`() {
        val original = png("villager", "profession/farmer")
        val base = MemoryAssets(mapOf(original, meta("villager", "profession/farmer", "full")))
        val vanilla = PackSources.vanilla { AssetsManagerPackResources(base) }
        val replacement = png("villager", "profession/farmer", 0xFFABCDEF.toInt())
        val session = session(base, listOf(vanilla, hatPack { mapOf(replacement) }))
        val packs = session.packs!!
        val cached = VillagerOverlays.hats(session)
        val texture = "villager/profession/farmer"

        fun checkHat(expected: Hat, png: ByteArray) {
            assertContentEquals(png, session[minecraft("textures/entity/$texture.png")].use { it.readBytes() })
            assertEquals(expected, VillagerOverlays.hat(session, texture))
            assertEquals(expected, VillagerOverlays.hat(packs, texture))
            assertEquals(expected, cached(texture))
        }

        checkHat(Hat.NONE, replacement.second)
        packs.reload(listOf(vanilla, hatPack { mapOf(meta("villager", "profession/farmer", "partial")) }))
        checkHat(Hat.PARTIAL, original.second)
        val filter = ResourceFilter(listOf(null to Regex("\\.mcmeta$")))
        packs.reload(listOf(vanilla, hatPack(filter) { emptyMap() }))
        checkHat(Hat.NONE, original.second)
        packs.reload(listOf(vanilla))
        checkHat(Hat.FULL, original.second)
        session.unload()
    }

    @Test
    fun `a stack sidecar needs a PNG and becomes usable when it returns`() {
        val files = mutableMapOf(meta("zombie_villager", "type/desert", "full"))
        val manager = PackStackAssetsManager(MemoryAssets(files), emptyList())
        // A session can also wrap a single stack without setting its optional packs reference.
        val session = SessionAssetsManager(AssetsManagerProperties(PackProperties(0))).apply {
            this += manager
            load()
        }
        val direct = VillagerOverlays.hats(manager)
        val cached = VillagerOverlays.hats(session)
        val texture = "zombie_villager/type/desert"

        assertEquals(Hat.NONE, direct(texture))
        assertEquals(Hat.NONE, VillagerOverlays.hat(session, texture))
        assertEquals(Hat.NONE, cached(texture))
        files += png("zombie_villager", "type/desert")
        manager.reload(manager.packs)
        assertEquals(Hat.FULL, direct(texture))
        assertEquals(Hat.FULL, cached(texture))
        session.unload()
        assertEquals(Hat.NONE, direct(texture))
    }

    /** data/resource-packs 35, 37: even reopening the same selection replaces the lookup. */
    @Test
    fun `reload refreshes cached hits and misses for both texture prefixes`() {
        val files = mutableMapOf(
            png("villager", "profession/farmer"),
            meta("villager", "profession/farmer", "full"),
            png("zombie_villager", "profession/farmer"),
        )
        val base = MemoryAssets(files)
        val session = session(base)
        val packs = session.packs!!
        val cached = VillagerOverlays.hats(session)
        val direct = VillagerOverlays.hats(packs)
        fun farmers(hat: (String) -> Hat) = hat("villager/profession/farmer") to hat("zombie_villager/profession/farmer")

        assertEquals(Hat.FULL to Hat.NONE, farmers(cached))
        val warm = base.lookups
        assertEquals(Hat.FULL to Hat.NONE, farmers(VillagerOverlays.hats(session)))
        assertEquals(warm, base.lookups)
        assertEquals(Hat.FULL to Hat.NONE, farmers(direct))

        files += meta("villager", "profession/farmer", "partial")
        files += meta("zombie_villager", "profession/farmer", "full")
        packs.reload(packs.packs)
        assertEquals(Hat.PARTIAL to Hat.FULL, farmers { VillagerOverlays.hat(session, it) })
        assertEquals(Hat.PARTIAL to Hat.FULL, farmers(VillagerOverlays.hats(session)))
        assertEquals(Hat.PARTIAL to Hat.FULL, farmers(cached))
        assertEquals(Hat.PARTIAL to Hat.FULL, farmers(direct))
        session.unload()
    }

    @Test
    fun `recovery and reselecting a pack refresh only that session's type hat`() {
        val files = mapOf(
            png("villager", "profession/cleric"),
            meta("villager", "profession/cleric", "partial"),
            png("villager", "type/desert"),
        )
        val base = MemoryAssets(files)
        val vanilla = PackSources.vanilla { AssetsManagerPackResources(base) }
        var broken = false
        val pack = hatPack {
            check(!broken) { "Cannot reopen hats" }
            mapOf(meta("villager", "type/desert", "full"))
        }
        val repository = PackRepository(listOf(PackSourceProvider { consumer ->
            consumer(vanilla)
            consumer(pack)
        }))
        repository.refresh()
        repository.select(listOf(pack.id))
        val first = session(base, repository.selected)
        val other = MemoryAssets(files)
        val second = session(other)
        val reloads = PackReloads(repository, object : ReloadHooks {
            override fun apply(packs: List<Pack>) = first.packs!!.reload(packs)
        })
        fun baby(session: SessionAssetsManager) = VillagerOverlays.overlays("villager", minecraft("desert"), minecraft("cleric"), 1, true, VillagerOverlays.hats(session)).single()

        assertEquals(Overlay("villager/baby/desert", noHat = true), baby(first))
        assertEquals(Overlay("villager/baby/desert"), baby(second))
        val warm = other.lookups

        broken = true
        reloads.reload()
        assertEquals(listOf(vanilla.id), repository.selectedIds)
        assertEquals(Overlay("villager/baby/desert"), baby(first))

        broken = false
        repository.select(listOf(pack.id))
        reloads.reload()
        assertEquals(Overlay("villager/baby/desert", noHat = true), baby(first))
        first.unload()
        assertEquals(Overlay("villager/baby/desert"), baby(second))
        assertEquals(warm, other.lookups)
        second.unload()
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

    @Test
    fun `unregistered type and profession draw the missing texture with hat none`() {
        val missing = VillagerOverlays.MISSING
        assertEquals(
            listOf(Overlay("villager/type/$missing"), Overlay("villager/profession/$missing"), Overlay("villager/profession_level/iron")),
            VillagerOverlays.overlays("villager", minecraft("moon"), minecraft("astronaut"), 2, false, hats),
        )
        assertEquals(listOf(Overlay("villager/baby/$missing", noHat = true)), VillagerOverlays.overlays("villager", minecraft("moon"), minecraft("farmer"), 1, true, hats))
        assertEquals(Overlay("villager/type/desert"), VillagerOverlays.overlays("villager", minecraft("desert"), minecraft("astronaut"), 1, false, hats).first())
        assertEquals(listOf(Overlay("villager/type/desert")), VillagerOverlays.overlays("villager", minecraft("desert"), minecraft(VillagerOverlays.NONE), 1, false, hats))
        val layer = VillagerOverlays.Layer("villager", "villager", HumanoidMeshes.villager(), HumanoidMeshes.babyVillager())
        for (overlay in listOf(Overlay("villager/type/$missing"), Overlay("villager/type/$missing", true), Overlay("villager/baby/$missing"), Overlay("villager/profession/$missing"))) {
            assertEquals(org.libreblock.gui.rendering.textures.atlas.MissingTexture.ID, layer[overlay]!!.resource)
        }
    }
}
