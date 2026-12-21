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

package org.libreblock.gui.rendering.chunk.breaking

import de.bixilon.kmath.mat.mat4.f.Mat4f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.data.colors.DyeColors
import org.libreblock.data.entities.block.DecoratedPotBlockEntity
import org.libreblock.data.entities.block.banner.BannerBlockEntity
import org.libreblock.data.entities.block.container.storage.ChestBlockEntity
import org.libreblock.data.entities.block.skull.SkullBlockEntity
import org.libreblock.data.entities.entities.player.properties.textures.metadata.SkinModel
import org.libreblock.data.registries.blocks.properties.BlockProperties.getFacing
import org.libreblock.data.registries.blocks.properties.ChestTypes
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.chunk.entities.BlockEntityRenderSystem
import org.libreblock.gui.rendering.chunk.entities.model.BlockEntityModelRegistry
import org.libreblock.gui.rendering.chunk.entities.model.BlockEntityModels
import org.libreblock.gui.rendering.chunk.entities.model.BlockEntityRenderLogic
import org.libreblock.gui.rendering.chunk.entities.model.BlockStateForms
import org.libreblock.gui.rendering.chunk.entities.model.CodeModelRenderer
import org.libreblock.gui.rendering.chunk.entities.model.SpecialModel
import org.libreblock.gui.rendering.chunk.entities.renderer.banner.BannerBlockEntityRenderer
import org.libreblock.gui.rendering.chunk.entities.renderer.pot.DecoratedPotBlockEntityRenderer
import org.libreblock.gui.rendering.chunk.entities.renderer.skull.ProfileSkins
import org.libreblock.gui.rendering.chunk.entities.renderer.skull.SkullBlockEntityRenderer
import org.libreblock.gui.rendering.chunk.entities.renderer.storage.chest.ChestBlockEntityRenderer
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil
import org.libreblock.gui.rendering.models.loader.ModelLoader
import org.libreblock.gui.rendering.models.loader.SkeletalLoader
import org.libreblock.gui.rendering.skeletal.baked.BakedSkeletalModel
import org.libreblock.gui.rendering.skeletal.baked.BakedSkeletalTransform
import org.libreblock.gui.rendering.skeletal.instance.SkeletalInstance
import org.libreblock.gui.rendering.system.base.texture.TextureTransparencies
import org.libreblock.gui.rendering.system.base.texture.dynamic.DynamicTextureState
import org.libreblock.gui.rendering.system.base.texture.skin.ExpiringCache
import org.libreblock.gui.rendering.system.base.texture.skin.PlayerSkin
import org.libreblock.gui.rendering.system.dummy.DummyRenderSystem
import org.libreblock.gui.rendering.system.dummy.buffer.DummyVertexBuffer
import org.libreblock.gui.rendering.system.dummy.texture.DummyDynamicTexture
import org.libreblock.gui.rendering.system.dummy.texture.DummyTextureLoader
import org.libreblock.gui.rendering.system.dummy.texture.DummyTextureRenderData
import org.libreblock.gui.rendering.textures.TextureUtil.texture
import org.libreblock.gui.rendering.util.mesh.Mesh
import org.libreblock.gui.rendering.util.mesh.integrated.PositionOnlyMeshStruct
import org.libreblock.test.ITUtil.allocate
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNull
import org.testng.Assert.assertSame
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.util.concurrent.CompletableFuture
import kotlin.math.PI
import kotlin.math.abs

/** rendering/block-entity-models: the crumbling overlay uses the model, transform and poses the renderer draws this frame. */
@Suppress("UNCHECKED_CAST")
@Test(groups = ["rendering"])
class BlockEntityCrumblingTest {
    private val context: RenderContext = EntityRendererTestUtil.createContext()
    private val session = context.requireSession()

    private fun Any.set(owner: Class<*>, name: String, value: Any?) = owner.getDeclaredField(name).apply { isAccessible = true }.set(this, value)

    private fun assertMatrix(actual: Mat4f, expected: Mat4f) {
        for (row in 0 until 4) for (column in 0 until 4) assertEquals(actual[row, column], expected[row, column], 1.0E-5f, "$row $column")
    }

    fun `open chest crumbles with its lid open`() {
        val state = session.registries.block[minecraft("chest")]!!.states.default
        val chest = ChestBlockEntity(session, BlockPosition(4, 5, 6), state).apply { this::openness.forceSet(0.5f); this::previousOpenness.forceSet(0.5f) }
        val renderer = ChestBlockEntityRenderer::class.java.allocate()
        renderer.set(ChestBlockEntityRenderer::class.java, "entity", chest)
        renderer.set(CodeModelRenderer::class.java, "entity", chest)
        renderer.set(CodeModelRenderer::class.java, "context", context)
        CodeModelRenderer::class.java.getDeclaredField("position").apply { isAccessible = true }.setLong(renderer, chest.position.raw)
        renderer.set(CodeModelRenderer::class.java, "definition", BlockEntityRenderLogic.chestModel(ChestBlockEntityRenderer.type(chest)))

        val crumbling = renderer.crumbling().single()
        assertMatrix(crumbling.matrix, BlockStateForms.chestMatrix(state.getFacing()))
        assertEquals(crumbling.poses["lid"]!!.rotation!!.x, BlockEntityRenderLogic.chestAngle(0.5f, true), 1.0E-6f)
        assertFalse(crumbling.blending)
    }

    /** rendering/block-entity-models 10: the Christmas chest choice is the one cached at the last resource load, not today's date. */
    fun `chest crumbling uses the cached christmas choice`() {
        val state = session.registries.block[minecraft("chest")]!!.states.default
        val chest = ChestBlockEntity(session, BlockPosition(4, 5, 6), state)
        val renderer = ChestBlockEntityRenderer::class.java.allocate()
        renderer.set(ChestBlockEntityRenderer::class.java, "entity", chest)
        renderer.set(CodeModelRenderer::class.java, "entity", chest)
        renderer.set(CodeModelRenderer::class.java, "context", context)
        CodeModelRenderer::class.java.getDeclaredField("position").apply { isAccessible = true }.setLong(renderer, chest.position.raw)
        renderer.set(CodeModelRenderer::class.java, "definition", BlockEntityRenderLogic.chestModel(ChestBlockEntityRenderer.type(chest)))
        val christmas = ModelLoader::class.java.getDeclaredField("christmas").apply { isAccessible = true }
        val cached = christmas.getBoolean(context.models)
        try {
            for (value in listOf(true, false)) {
                christmas.setBoolean(context.models, value)
                assertEquals(renderer.crumbling().single().texture, SpecialModel.sprite(if (value) "entity/chest/christmas" else "entity/chest/normal"))
            }
        } finally {
            christmas.setBoolean(context.models, cached)
        }
    }

    private fun skull(profiled: Boolean): SkullBlockEntityRenderer {
        val head = SkullBlockEntity(session, BlockPosition(1, 2, 3), session.registries.block[minecraft("player_head")]!!.states.default)
        val renderer = SkullBlockEntityRenderer::class.java.allocate()
        renderer.set(SkullBlockEntityRenderer::class.java, "entity", head)
        renderer.set(SkullBlockEntityRenderer::class.java, "context", context)
        renderer.set(SkullBlockEntityRenderer::class.java, "kind", "player")
        renderer.set(SkullBlockEntityRenderer::class.java, "definition", BlockEntityModels.HUMANOID_HEAD)
        if (profiled) profile(head)
        return renderer
    }

    /** Gives [head] a profile whose skin lookup has already finished with no skin. */
    private fun profile(head: SkullBlockEntity) {
        val profile = mapOf("id" to intArrayOf(0, 0, 0, 1))
        val cache = ProfileSkins::class.java.getDeclaredField("cache").apply { isAccessible = true }.get(ProfileSkins) as ExpiringCache<Any, CompletableFuture<PlayerSkin?>?>
        cache.getOrPut(profile) { CompletableFuture.completedFuture(null) }
        head.profile = profile
    }

    fun `player head follows a profile that arrives after the renderer`() {
        val renderer = skull(false)
        assertFalse(renderer.crumbling().single().blending)
        profile(renderer.entity)
        assertTrue(renderer.crumbling().single().blending)
    }

    /** The loaded skin of a player head is drawn by the skeletal model of its default skin, so it keeps the default skin's shading and pose. */
    fun `player head draws its loaded skin over the default skin model`() {
        val renderer = skull(false)
        val profile = mapOf("id" to intArrayOf(0, 0, 0, 2))
        val skin = DummyDynamicTexture(profile)
        val cache = ProfileSkins::class.java.getDeclaredField("cache").apply { isAccessible = true }.get(ProfileSkins) as ExpiringCache<Any, CompletableFuture<PlayerSkin?>?>
        cache.getOrPut(profile) { CompletableFuture.completedFuture(PlayerSkin(skin, null, null, SkinModel.WIDE, false)) }
        renderer.entity.profile = profile
        context.textures.static.create(minecraft(BlockEntityModelRegistry.playerHeadTexture(BlockEntityRenderLogic.profileSkinIndex(profile))).texture()).apply {
            this::loader.forceSet(DummyTextureLoader); load(context); renderData = DummyTextureRenderData; transparency = TextureTransparencies.OPAQUE
        }

        assertNull(renderer.skinOverride())
        skin.state = DynamicTextureState.LOADED
        val override = renderer.skinOverride()!!
        assertSame(override.texture, skin)
        assertTrue(renderer.crumbling().single().blending)
    }

    private fun baked(name: ResourceLocation) {
        val baked = SkeletalLoader::class.java.getDeclaredField("baked").apply { isAccessible = true }.get(context.models.skeletal) as MutableMap<ResourceLocation, BakedSkeletalModel>
        val mesh = Mesh(DummyVertexBuffer(context.system as DummyRenderSystem, PositionOnlyMeshStruct)).apply { load() }
        baked[name] = BakedSkeletalModel(mesh, BakedSkeletalTransform(0, Vec3f.EMPTY, emptyMap()), 1, emptyMap())
    }

    fun `placed chests cull back faces`() {
        context::thread.forceSet(Thread.currentThread())
        for (material in BlockEntityRenderLogic.ChestMaterial.entries) baked(BlockEntityModelRegistry.chest(material, ChestTypes.SINGLE))
        val chest = ChestBlockEntity(session, BlockPosition(4, 5, 6), session.registries.block[minecraft("chest")]!!.states.default)
        ChestBlockEntityRenderer(chest, context).apply { load() }.draw()
        assertTrue(context.system.settings.faceCulling)
    }

    fun `a player head with a profile waits for the translucent draws`() {
        context::thread.forceSet(Thread.currentThread())
        val head = SkullBlockEntity(session, BlockPosition(1, 2, 3), session.registries.block[minecraft("player_head")]!!.states.default)
        profile(head)
        baked(BlockEntityModelRegistry.playerHead(BlockEntityRenderLogic.profileSkinIndex(head.profile)))
        val renderer = SkullBlockEntityRenderer(head, context)
        (SkullBlockEntityRenderer::class.java.getDeclaredMethod("instance").apply { isAccessible = true }.invoke(renderer) as SkeletalInstance).load()
        var draws = 0
        val system = BlockEntityRenderSystem.of(context)
        (context.system as DummyRenderSystem).onDraw = { draws++ }
        try {
            renderer.draw()
            assertEquals(draws, 0)
            system.models.single()()
            assertEquals(draws, 1)
            assertTrue(context.system.settings.blending)
        } finally {
            (context.system as DummyRenderSystem).onDraw = null
            system.clearTranslucent()
        }
    }

    fun `a pot pattern without a sprite falls back to the missing texture`() {
        baked(BlockEntityModelRegistry.potBase())
        val sides = BlockEntityRenderLogic.POT_SIDES.associateWith { BlockEntityModelRegistry.potSide(null, it) }
        sides.values.forEach { baked(it) }
        val pot = DecoratedPotBlockEntity(session, BlockPosition(1, 2, 3), session.registries.block[minecraft("decorated_pot")]!!.states.default)
        val renderer = DecoratedPotBlockEntityRenderer(pot, context)
        val side = DecoratedPotBlockEntityRenderer::class.java.declaredMethods.single { it.name == "side" }.apply { isAccessible = true }
        fun missing(name: ResourceLocation) = side.invoke(renderer, 0, name).let { pass -> pass.javaClass.getDeclaredField("missing").apply { isAccessible = true }.getBoolean(pass) }
        assertFalse(missing(sides.getValue("back")))
        assertTrue(missing(BlockEntityModelRegistry.potSide("pack:ship", "back")))
    }

    fun `banner follows patterns that arrive after the renderer`() {
        val banner = BannerBlockEntity(session, BlockPosition(0, 0, 25), session.registries.block[minecraft("white_banner")]!!.states.default)
        val renderer = BannerBlockEntityRenderer::class.java.allocate()
        renderer.set(BannerBlockEntityRenderer::class.java, "entity", banner)
        renderer.set(BannerBlockEntityRenderer::class.java, "context", context)
        renderer.set(BannerBlockEntityRenderer::class.java, "wall", false)
        renderer.set(BannerBlockEntityRenderer::class.java, "flagDefinition", BlockEntityModels.BANNER_FLAG_STANDING)
        val baked = SkeletalLoader::class.java.getDeclaredField("baked").apply { isAccessible = true }.get(context.models.skeletal) as MutableMap<ResourceLocation, BakedSkeletalModel>
        val mesh = Mesh(DummyVertexBuffer(context.system as DummyRenderSystem, PositionOnlyMeshStruct)).apply { load() }
        baked[BlockEntityModelRegistry.bannerFlag(false, "minecraft:creeper")] = BakedSkeletalModel(mesh, BakedSkeletalTransform(0, Vec3f.EMPTY, emptyMap()), 1, emptyMap())
        val layers = BannerBlockEntityRenderer::class.java.getDeclaredMethod("layers").apply { isAccessible = true }
        assertEquals((layers.invoke(renderer) as List<*>).size, 0)
        banner.patterns += BannerBlockEntity.Layer("minecraft:creeper", DyeColors.RED)
        assertEquals((layers.invoke(renderer) as List<*>).size, 1)
    }

    /** The overlay is translucent exactly when the base render type blends: entity translucent for a profiled player head, cutout otherwise. */
    fun `crumbling blends with the base render type`() {
        assertTrue(skull(true).crumbling().single().blending)
        assertFalse(skull(false).crumbling().single().blending)
    }

    /** The body and the flag crumble, the flag swaying as drawn. */
    fun `banner crumbles its body and swaying flag`() {
        val state = session.registries.block[minecraft("white_banner")]!!.states.default
        val position = BlockPosition(0, 0, 25)
        val banner = BannerBlockEntity(session, position, state)
        val renderer = BannerBlockEntityRenderer::class.java.allocate()
        renderer.set(BannerBlockEntityRenderer::class.java, "entity", banner)
        renderer.set(BannerBlockEntityRenderer::class.java, "context", context)
        renderer.set(BannerBlockEntityRenderer::class.java, "wall", false)
        renderer.set(BannerBlockEntityRenderer::class.java, "bodyDefinition", BlockEntityModels.BANNER_STANDING)
        renderer.set(BannerBlockEntityRenderer::class.java, "flagDefinition", BlockEntityModels.BANNER_FLAG_STANDING)

        val (body, flag) = renderer.crumbling()
        assertEquals(body.model, BlockEntityModels.BANNER_STANDING)
        assertEquals(flag.model, BlockEntityModels.BANNER_FLAG_STANDING)
        assertEquals(renderer.crumbling().size, 2)
        val age = session.world.time.age
        val rotation = flag.poses["flag"]!!.rotation!!.x
        val start = BlockEntityRenderLogic.bannerFlagXRotation(BlockEntityRenderLogic.bannerPhase(position.x, position.y, position.z, age, 0.0f))
        val end = BlockEntityRenderLogic.bannerFlagXRotation(BlockEntityRenderLogic.bannerPhase(position.x, position.y, position.z, age, 1.0f))
        assertTrue(rotation in minOf(start, end) - 1.0E-6f..maxOf(start, end) + 1.0E-6f, "$rotation")
        assertTrue(abs(rotation - BlockEntityRenderLogic.bannerFlagXRotation(0.0f)) > PI.toFloat() * 0.005f, "$rotation")
    }

    fun `banner crumbling order follows the pattern layers`() {
        val state = session.registries.block[minecraft("white_banner")]!!.states.default
        val banner = BannerBlockEntity(session, BlockPosition(0, 0, 25), state)
        repeat(3) { banner.patterns += BannerBlockEntity.Layer("minecraft:creeper", DyeColors.RED) }
        val renderer = BannerBlockEntityRenderer::class.java.allocate()
        renderer.set(BannerBlockEntityRenderer::class.java, "entity", banner)
        renderer.set(BannerBlockEntityRenderer::class.java, "context", context)
        renderer.set(BannerBlockEntityRenderer::class.java, "wall", false)
        renderer.set(BannerBlockEntityRenderer::class.java, "bodyDefinition", BlockEntityModels.BANNER_STANDING)
        renderer.set(BannerBlockEntityRenderer::class.java, "flagDefinition", BlockEntityModels.BANNER_FLAG_STANDING)
        assertTrue(renderer.crumbling().all { it.order == 5 && !it.blending })
        repeat(20) { banner.patterns += BannerBlockEntity.Layer("minecraft:creeper", DyeColors.RED) }
        assertTrue(renderer.crumbling().all { it.order == 18 })
    }

    fun `crumbling order defaults to one`() {
        val state = session.registries.block[minecraft("chest")]!!.states.default
        val chest = ChestBlockEntity(session, BlockPosition(4, 5, 6), state)
        val chestRenderer = ChestBlockEntityRenderer::class.java.allocate()
        chestRenderer.set(ChestBlockEntityRenderer::class.java, "entity", chest)
        chestRenderer.set(CodeModelRenderer::class.java, "entity", chest)
        chestRenderer.set(CodeModelRenderer::class.java, "context", context)
        CodeModelRenderer::class.java.getDeclaredField("position").apply { isAccessible = true }.setLong(chestRenderer, chest.position.raw)
        chestRenderer.set(CodeModelRenderer::class.java, "definition", BlockEntityRenderLogic.chestModel(ChestBlockEntityRenderer.type(chest)))
        val chestCrumbling = chestRenderer.crumbling().single()
        assertEquals(chestCrumbling.order, 1)
        assertFalse(chestCrumbling.blending)
    }
}
