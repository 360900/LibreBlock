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
import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.data.colors.DyeColors
import org.libreblock.data.direction.Directions
import org.libreblock.data.entities.block.ConduitBlockEntity
import org.libreblock.data.entities.block.DecoratedPotBlockEntity
import org.libreblock.data.entities.block.banner.BannerBlockEntity
import org.libreblock.data.entities.block.container.storage.ChestBlockEntity
import org.libreblock.data.entities.block.skull.SkullBlockEntity
import org.libreblock.data.entities.entities.player.properties.textures.metadata.SkinModel
import org.libreblock.data.registries.blocks.properties.BlockProperties
import org.libreblock.data.registries.blocks.properties.BlockProperties.getFacing
import org.libreblock.data.registries.blocks.properties.ChestTypes
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.item.behavior.BlockTransformerBehavior
import org.libreblock.data.world.chunk.light.types.LightLevel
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
import org.libreblock.gui.rendering.chunk.entities.renderer.conduit.ConduitBlockEntityRenderer
import org.libreblock.gui.rendering.chunk.entities.renderer.pot.DecoratedPotBlockEntityRenderer
import org.libreblock.gui.rendering.chunk.entities.renderer.skull.ProfileSkins
import org.libreblock.gui.rendering.chunk.entities.renderer.skull.SkullBlockEntityRenderer
import org.libreblock.gui.rendering.chunk.entities.renderer.storage.chest.ChestBlockEntityRenderer
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil
import org.libreblock.gui.rendering.models.loader.ModelLoader
import org.libreblock.gui.rendering.models.loader.SkeletalLoader
import org.libreblock.gui.rendering.skeletal.baked.BakedSkeletalModel
import org.libreblock.gui.rendering.skeletal.baked.BakedSkeletalTransform
import org.libreblock.gui.rendering.system.base.buffer.uniform.FloatUniformBuffer
import org.libreblock.gui.rendering.system.base.texture.TextureTransparencies
import org.libreblock.gui.rendering.system.base.texture.texture.Texture
import org.libreblock.gui.rendering.system.base.texture.texture.TextureRenderData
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
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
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
import kotlin.math.cos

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
    private fun profile(head: SkullBlockEntity, index: Int = 1) {
        val profile = mapOf("id" to intArrayOf(0, 0, 0, index))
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

    private fun baked(name: ResourceLocation, target: RenderContext = context, vararg parts: String): DummyVertexBuffer {
        val baked = SkeletalLoader::class.java.getDeclaredField("baked").apply { isAccessible = true }.get(target.models.skeletal) as MutableMap<ResourceLocation, BakedSkeletalModel>
        val buffer = DummyVertexBuffer(target.system as DummyRenderSystem, PositionOnlyMeshStruct)
        val mesh = Mesh(buffer).apply { load() }
        val children = parts.withIndex().associate { (index, part) -> part to BakedSkeletalTransform(index + 1, Vec3f.EMPTY, emptyMap()) }
        baked[name] = BakedSkeletalModel(mesh, BakedSkeletalTransform(0, Vec3f.EMPTY, children), parts.size + 1, emptyMap())
        return buffer
    }

    fun `placed chests cull back faces`() {
        context::thread.forceSet(Thread.currentThread())
        for (material in BlockEntityRenderLogic.ChestMaterial.entries) baked(BlockEntityModelRegistry.chest(material, ChestTypes.SINGLE))
        val chest = ChestBlockEntity(session, BlockPosition(4, 5, 6), session.registries.block[minecraft("chest")]!!.states.default)
        ChestBlockEntityRenderer(chest, context).apply { load() }.draw()
        assertTrue(context.system.settings.faceCulling)
    }

    fun `lid poses are kept while the lid does not move`() {
        for (material in BlockEntityRenderLogic.ChestMaterial.entries) baked(BlockEntityModelRegistry.chest(material, ChestTypes.SINGLE))
        val chest = ChestBlockEntity(session, BlockPosition(4, 5, 6), session.registries.block[minecraft("chest")]!!.states.default)
        val renderer = ChestBlockEntityRenderer(chest, context)
        val closed = renderer.crumbling().single().poses
        assertSame(renderer.crumbling().single().poses, closed)
        chest::openness.forceSet(0.5f)
        chest::previousOpenness.forceSet(0.5f)
        assertEquals(renderer.crumbling().single().poses.getValue("lid").rotation!!.x, (-0.4375 * PI).toFloat(), 1.0e-6f)
    }

    fun `profiled heads wait for translucency and only successive equal skins join`() {
        val target = EntityRendererTestUtil.createContext()
        val session = target.requireSession()
        val state = session.registries.block[minecraft("player_head")]!!.states.default
        val heads = listOf(1, 1, 2, 1).mapIndexed { x, skin ->
            SkullBlockEntity(session, BlockPosition(x, 2, 3), state).also { profile(it, skin) }
        }
        val names = heads.map { BlockEntityModelRegistry.playerHead(BlockEntityRenderLogic.profileSkinIndex(it.profile)) }
        val buffers = names.distinct().associateWith { baked(it, target) }
        val draws = ArrayList<Pair<DummyVertexBuffer, Int>>()
        val system = BlockEntityRenderSystem.of(target)
        val dummy = target.system as DummyRenderSystem
        dummy.onDraw = { draws += (it as DummyVertexBuffer) to it.instanced.last() }
        try {
            target.skeletal.batch.load()
            for (head in heads) SkullBlockEntityRenderer(head, target).draw()
            assertTrue(draws.isEmpty())
            val expected = listOf(buffers.getValue(names[0]) to 2, buffers.getValue(names[2]) to 1, buffers.getValue(names[3]) to 1)
            repeat(3) { for (draw in system.models) draw() }
            assertEquals(draws, expected + expected + expected)
            assertTrue(dummy.settings.blending)
            system.beginFrame()
            assertTrue(system.models.isEmpty())
        } finally {
            dummy.onDraw = null
            BlockEntityRenderSystem.unload(target)
        }
    }

    fun `batched double chest uses the more open lid and the brighter channel of each half`() {
        val session = createSession(worldSize = 1, light = true)
        val target = EntityRendererTestUtil.createContext(session)
        val block = session.registries.block[minecraft("chest")]!!
        val left = block.states.withProperties(BlockProperties.FACING to Directions.SOUTH, BlockProperties.CHEST_TYPE to ChestTypes.LEFT)
        val right = block.states.withProperties(BlockProperties.FACING to Directions.SOUTH, BlockProperties.CHEST_TYPE to ChestTypes.RIGHT)
        val position = BlockPosition(4, 5, 6)
        val other = BlockTransformerBehavior.connectedChest(position, left)!!
        session.world[position] = left
        session.world[other] = right
        val chest = session.world.getBlockEntity(position) as ChestBlockEntity
        val neighbour = session.world.getBlockEntity(other) as ChestBlockEntity
        neighbour::openness.forceSet(0.5f)
        neighbour::previousOpenness.forceSet(0.5f)
        val material = ChestBlockEntityRenderer.material(chest, target.models.christmas)
        val buffer = baked(BlockEntityModelRegistry.chest(material, ChestTypes.LEFT), target, "lid")
        val renderer = ChestBlockEntityRenderer(chest, target).apply { load(); update(LightLevel(12, 1)) }
        val batch = target.skeletal.blockEntityBatch
        try {
            assertEquals(BlockEntityRenderSystem.of(target).light(other), LightLevel(0, 15))
            target.skeletal.batch.load()
            batch.begin()
            renderer.draw()
            assertTrue(batch.pending)
            batch.end()

            val written = (target.skeletal.batch.shader.skeletalBuffer as FloatUniformBuffer).data
            val angle = -0.4375 * PI
            assertEquals(buffer.instanced, listOf(1))
            assertEquals(written.get(8), LightLevel(12, 15).index.toFloat())
            assertEquals(written.get(2 * 16 + 5), cos(angle).toFloat(), 1.0e-6f)
            assertEquals(renderer.crumbling().single().poses.getValue("lid").rotation!!.x, angle.toFloat(), 1.0e-6f)
        } finally {
            batch.end()
            renderer.unload()
            BlockEntityRenderSystem.unload(target)
        }
    }

    fun `an active conduit packs both poses of the same wind mesh`() {
        val target = EntityRendererTestUtil.createContext()
        val session = target.requireSession()
        val entity = ConduitBlockEntity(session, BlockPosition(4, 5, 6), session.registries.block[minecraft("conduit")]!!.states.default)
        entity.set(ConduitBlockEntity::class.java, "active", true)
        entity.ticks = 66
        for (name in listOf(BlockEntityModelRegistry.conduitShell(), BlockEntityModelRegistry.conduitCage(), BlockEntityModelRegistry.conduitWind(false),
            BlockEntityModelRegistry.conduitEye(false), BlockEntityModelRegistry.conduitEye(true))) baked(name, target)
        val wind = baked(BlockEntityModelRegistry.conduitWind(true), target)
        val renderer = ConduitBlockEntityRenderer(entity, target)
        val batch = target.skeletal.blockEntityBatch
        val dummy = target.system as DummyRenderSystem
        dummy.onDraw = {
            if (it === wind) {
                val data = (target.skeletal.batch.shader.skeletalBuffer as FloatUniformBuffer).data
                assertEquals(data.get(16), 1.0f, 1.0e-6f, "the outer shell rotates about X")
                assertEquals(data.get(3 * 16), -0.875f, 1.0e-6f, "the inner shell retains its smaller flipped pose")
            }
        }
        try {
            target.skeletal.batch.load()
            batch.begin()
            renderer.draw()
            assertTrue(batch.pending)
            batch.end()
            assertEquals(wind.instanced, listOf(2))
            assertSame(renderer.crumbling().single().model, BlockEntityModels.CONDUIT_CAGE)
        } finally {
            dummy.onDraw = null
            batch.end()
            BlockEntityRenderSystem.unload(target)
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

    fun `pot missing side refreshes its texture override when the base sprite changes`() {
        val fresh = EntityRendererTestUtil.createContext()
        val static = fresh.textures.static
        fun baked(name: ResourceLocation) {
            val map = SkeletalLoader::class.java.getDeclaredField("baked").apply { isAccessible = true }.get(fresh.models.skeletal) as MutableMap<ResourceLocation, BakedSkeletalModel>
            val mesh = Mesh(DummyVertexBuffer(fresh.system as DummyRenderSystem, PositionOnlyMeshStruct)).apply { load() }
            map[name] = BakedSkeletalModel(mesh, BakedSkeletalTransform(0, Vec3f.EMPTY, emptyMap()), 1, emptyMap())
        }
        baked(BlockEntityModelRegistry.potBase())
        for (side in listOf("front", "back", "left", "right")) baked(BlockEntityModelRegistry.potSide(null, side))
        val debug = Texture(DummyTextureLoader).apply { renderData = DummyTextureRenderData }
        fresh.textures::debugTexture.forceSet(debug)
        static.create(BlockEntityModelRegistry.BLANK_POT_SIDE.texture(), mipmaps = false, loader = DummyTextureLoader).apply { renderData = DummyTextureRenderData }

        val pot = DecoratedPotBlockEntity(fresh.requireSession(), BlockPosition(1, 2, 3), fresh.requireSession().registries.block[minecraft("decorated_pot")]!!.states.default)
        val renderer = DecoratedPotBlockEntityRenderer(pot, fresh)
        val side = DecoratedPotBlockEntityRenderer::class.java.declaredMethods.single { it.name == "side" }.apply { isAccessible = true }
        val pass = side.invoke(renderer, 0, BlockEntityModelRegistry.potSide("pack:ship", "back"))!!
        val material = DecoratedPotBlockEntityRenderer::class.java.declaredMethods.single { it.name == "material" }.apply { isAccessible = true }
        val first = material.invoke(renderer, pass) as org.libreblock.gui.rendering.skeletal.SkeletalBatch.Material
        assertEquals(first.scale, Vec2f(1.0f, 1.0f))

        debug.renderData = object : TextureRenderData by DummyTextureRenderData {
            override fun transformUV(uv: Vec2f) = Vec2f(uv.x * 0.5f, uv.y * 0.25f)
        }
        val second = material.invoke(renderer, pass) as org.libreblock.gui.rendering.skeletal.SkeletalBatch.Material
        assertEquals(second.scale, Vec2f(0.5f, 0.25f), "the cached missing side override follows a texture reload")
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
