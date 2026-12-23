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

package org.libreblock.gui.rendering.textures

import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kutil.latch.SimpleLatch
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.data.colors.DyeColors
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.registries.Registries
import org.libreblock.data.registries.registries.synced.KnownPackRepository
import org.libreblock.data.registries.registries.synced.SyncedData
import org.libreblock.data.registries.registries.synced.SyncedRegistries
import org.libreblock.data.registries.registries.synced.SyncedRegistryCollector
import org.libreblock.data.registries.registries.synced.SyncedSchemas
import org.libreblock.data.text.formatting.color.RGBColor
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.chunk.entities.model.BlockEntityModelRegistry
import org.libreblock.gui.rendering.chunk.entities.model.BlockEntityRenderLogic
import org.libreblock.gui.rendering.chunk.entities.model.SpecialModel
import org.libreblock.gui.rendering.chunk.mesh.BlockVertexConsumer
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil
import org.libreblock.gui.rendering.entities.model.code.EquipmentLayers
import org.libreblock.gui.rendering.entities.renderer.decoration.PaintingRenderer
import org.libreblock.gui.rendering.entities.renderer.living.aquatic.NautilusRenderer
import org.libreblock.gui.rendering.entities.renderer.living.creature.FrogRenderer
import org.libreblock.gui.rendering.entities.renderer.living.mount.TrimTextures
import org.libreblock.gui.rendering.entities.renderer.living.quadruped.CatRenderer
import org.libreblock.gui.rendering.entities.renderer.living.quadruped.FarmSkins
import org.libreblock.gui.rendering.entities.renderer.living.quadruped.WolfRenderer
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTexture
import org.libreblock.gui.rendering.system.base.texture.texture.Texture
import org.libreblock.gui.rendering.textures.TextureTestUtil.argb
import org.libreblock.gui.rendering.textures.TextureTestUtil.prepare
import org.libreblock.gui.rendering.textures.TextureTestUtil.upload
import org.libreblock.gui.rendering.textures.TextureUtil.texture
import org.libreblock.gui.rendering.textures.atlas.MissingTexture
import org.libreblock.gui.rendering.textures.atlas.TextureAtlasType
import org.libreblock.gui.rendering.models.block.element.FaceVertexData
import org.libreblock.gui.rendering.util.mesh.uv.array.PackedUVArray
import org.libreblock.tags.TagManager
import org.libreblock.test.IT
import org.libreblock.test.LogCapture
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNotNull
import org.testng.Assert.assertNull
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

/** Registry entries whose texture the client can not read draw the missing texture; only the entry is logged. */
@Test(groups = ["textures"])
class UnreadableTextureTest {
    private val textured = listOf(
        "painting_variant", "wolf_variant", "cat_variant", "cow_variant", "pig_variant", "chicken_variant", "frog_variant", "zombie_nautilus_variant",
        "trim_material", "trim_pattern", "banner_pattern", "decorated_pot_pattern",
    )
    private val name = minecraft("broken")

    private fun assertMissing(texture: Texture?) {
        val missing = MissingTexture.createImage()
        assertEquals(texture!!.size, missing.size)
        for ((x, y) in listOf(0 to 0, 15 to 0, 0 to 15)) {
            assertEquals(texture.argb(x, y), (missing.getA(x, y) shl 24) or (missing.getR(x, y) shl 16) or (missing.getG(x, y) shl 8) or missing.getB(x, y))
        }
    }

    private fun drawn(model: SpecialModel, context: RenderContext): List<ShaderTexture> {
        val drawn = ArrayList<ShaderTexture>()
        val consumer = object : BlockVertexConsumer {
            override fun ensureSize(primitives: Int) = Unit

            override fun addQuad(offset: Vec3f, positions: FaceVertexData, uv: PackedUVArray, texture: ShaderTexture, light: Int, tint: RGBColor, ao: IntArray) {
                drawn += texture
            }
        }
        model.emit(context.textures.static, MMat4f().unsafe, consumer)
        return drawn
    }

    fun `unreadable textures draw the missing texture and only their entries are logged`() {
        val context = EntityRendererTestUtil.createContext()
        context.prepare(mapOf(), mapOf())
        val static = context.textures.static
        val registries = Registries(version = IT.VERSION)
        val session = context.requireSession()
        session::registries.forceSet(registries)
        val placeholder = ResourceLocation.of(SyncedSchemas.UNREADABLE)
        val ids = textured.map { minecraft(it) }

        val warnings = LogCapture.warnings("nreadable") {
            SyncedRegistryCollector().apply {
                for (id in SyncedRegistries.NON_EMPTY.toSet() + ids) addEntries(id, listOf(name to emptyMap<String, Any>()))
            }.finish(registries, TagManager(), KnownPackRepository.EMPTY, emptySet())

            val loader = context.models
            PaintingRenderer.FACTORY.register(loader)
            for (skins in listOf(FarmSkins.COW_SKINS, FarmSkins.PIG_SKINS, FarmSkins.CHICKEN_SKINS, NautilusRenderer.ZOMBIE_SKINS, CatRenderer.SKINS, WolfRenderer.SKINS, FrogRenderer.SKINS)) skins.register(loader)
            loader.skeletal.load(SimpleLatch(0))
            static.sprite(TextureAtlasType.BANNER_PATTERNS, MissingTexture.ID)
            context.textures.missing()
            static.create(BlockEntityModelRegistry.BLANK_POT_SIDE.texture())
            context.upload()
            loader.skeletal.bake(null)

            val motif = registries.motif[name]!!
            for (model in PaintingRenderer.model(motif).names) assertNotNull(loader.skeletal[model])
            val models = listOf(
                FarmSkins.COW_SKINS[registries.cowVariants[name]]!!.models,
                FarmSkins.PIG_SKINS[registries.pigVariants[name]]!!.models,
                FarmSkins.CHICKEN_SKINS[registries.chickenVariants[name]]!!.models,
                CatRenderer.SKINS[registries.catVariants[name]]!!.models,
                NautilusRenderer.ZOMBIE_SKINS[registries.zombieNautilusVariants[name]]!!.models,
                WolfRenderer.SKINS[registries.wolfVariants[name]]!!.models,
            ).flatten() + FrogRenderer.SKINS[registries.frogVariants[name]]!!
            for (model in models) {
                assertEquals(model.resource, placeholder)
                assertNotNull(loader.skeletal[model.name], model.name.toString())
            }
            assertMissing(static[libreblock("textures/painting/unreadable.png")])
            assertMissing(static[libreblock("textures/unreadable.png")])

            val pattern = SyncedData.entry(registries, minecraft("trim_pattern"), name)!!["asset_id"].toString()
            val palette = SyncedData.entry(registries, minecraft("trim_material"), name)!!["palette_id"].toString()
            val trim = TrimTextures(context)[EquipmentLayers.trimTexture("humanoid", ResourceLocation.of(pattern)), ResourceLocation.of(palette)]
            context.queue.work()
            assertNull(trim.slot)
            assertMissing(trim.texture)

            val banner = SyncedData.bannerPatternAsset(registries, name)!!
            assertEquals(banner, SyncedSchemas.UNREADABLE)
            assertMissing(static.spriteOrMissing(TextureAtlasType.BANNER_PATTERNS, BlockEntityRenderLogic.bannerPatternSprite(banner)))
            assertTrue(drawn(SpecialModel.Banner(false, DyeColors.WHITE, listOf(banner to DyeColors.RED)), context).isNotEmpty())
            val pot = SyncedData.entry(registries, minecraft("decorated_pot_pattern"), name)!!["asset_id"].toString()
            val drawn = drawn(SpecialModel.Pot(listOf(pot, null, null, null)), context)
            assertEquals(drawn.size, 4)
            assertEquals(drawn.toSet().size, 2) // the pattern, and the blank side three times
            assertMissing(drawn.first() as Texture)
            assertEquals((drawn.first() as Texture).loader, context.textures.debugTexture.loader)
        }
        assertEquals(warnings.size, warnings.toSet().size, "$warnings")
        assertEquals(warnings.filter { "Unreadable" !in it || "in a synchronized registry" !in it }, emptyList<String>())
        for (id in ids) assertEquals(warnings.count { "Unreadable $id entry $name," in it }, 1, id.toString())
    }
}
