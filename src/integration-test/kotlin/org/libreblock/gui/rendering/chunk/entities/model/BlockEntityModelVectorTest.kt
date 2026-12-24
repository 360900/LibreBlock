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

package org.libreblock.gui.rendering.chunk.entities.model

import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.kmath.vec.vec2.i.Vec2i
import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kutil.enums.inline.enums.IntInlineEnumSet
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import de.bixilon.kutil.time.DateUtil
import org.libreblock.data.builtin.CorePackTable
import org.libreblock.data.colors.DyeColors
import org.libreblock.data.container.stack.ItemComponents
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.config.profile.profiles.rendering.RenderingProfile
import org.libreblock.data.direction.Directions
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.block.BlockEntityRenderGate
import org.libreblock.data.entities.block.DecoratedPotBlockEntity
import org.libreblock.data.entities.block.banner.BannerBlockEntity
import org.libreblock.data.entities.block.container.storage.StorageBlockEntity
import org.libreblock.data.entities.entities.item.FallingBlockEntity
import org.libreblock.data.registries.biomes.Biome
import org.libreblock.data.registries.blocks.settings.BlockSettings
import org.libreblock.data.registries.blocks.types.Block
import org.libreblock.data.registries.blocks.properties.BlockProperties
import org.libreblock.data.registries.blocks.properties.ChestTypes
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.state.BlockStateFlags
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.registries.Registries
import org.libreblock.data.registries.registries.synced.SyncedData
import org.libreblock.data.text.formatting.color.RGBColor
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.RenderConstants
import org.libreblock.gui.rendering.camera.view.person.CameraPlacement
import org.libreblock.gui.rendering.chunk.entities.renderer.conduit.ConduitBlockEntityRenderer
import org.libreblock.gui.rendering.chunk.entities.renderer.end.EndCubeRenderer
import org.libreblock.gui.rendering.chunk.entities.renderer.skull.SkullBlockEntityRenderer
import org.libreblock.gui.rendering.chunk.entities.renderer.storage.chest.ChestBlockEntityRenderer
import org.libreblock.gui.rendering.chunk.mesh.BlockVertexConsumer
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil.create
import org.libreblock.gui.rendering.entities.feature.block.BlockFeature
import org.libreblock.gui.rendering.entities.feature.block.BlockMeshBuilder
import org.libreblock.gui.rendering.entities.feature.block.MovingBlockFeature
import org.libreblock.gui.rendering.entities.feature.mesh.MeshedFeature
import org.libreblock.gui.rendering.glint.GlintTexture
import org.libreblock.gui.rendering.glint.ItemGlint
import org.libreblock.gui.rendering.models.block.element.FaceVertexData
import org.libreblock.gui.rendering.models.block.state.baked.BakedFace
import org.libreblock.gui.rendering.models.block.state.baked.BakedModel
import org.libreblock.gui.rendering.models.block.state.baked.Shades.Companion.shade
import org.libreblock.gui.rendering.models.item.special.ItemDefinitionNode
import org.libreblock.gui.rendering.models.item.special.SpecialItemModels
import org.libreblock.gui.rendering.models.loader.ModelLoader
import org.libreblock.gui.rendering.models.loader.SkeletalLoader
import org.libreblock.gui.rendering.models.util.CuboidUtil
import org.libreblock.gui.rendering.skeletal.model.SkeletalModel
import org.libreblock.gui.rendering.skeletal.model.elements.SkeletalElement
import org.libreblock.gui.rendering.skeletal.model.elements.SkeletalFace
import org.libreblock.gui.rendering.system.base.texture.TextureStates
import org.libreblock.gui.rendering.system.base.texture.TextureTransparencies
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTexture
import org.libreblock.gui.rendering.system.base.texture.shader.TextureSurface
import org.libreblock.gui.rendering.system.dummy.buffer.DummyVertexBuffer
import org.libreblock.gui.rendering.system.dummy.texture.DummyTexture
import org.libreblock.gui.rendering.system.dummy.texture.DummyTextureLoader
import org.libreblock.gui.rendering.system.dummy.texture.DummyTextureRenderData
import org.libreblock.gui.rendering.textures.atlas.MissingTexture
import org.libreblock.gui.rendering.textures.atlas.TextureAtlasType
import org.libreblock.gui.rendering.tint.TintManager
import org.libreblock.gui.rendering.tint.TintProvider
import org.libreblock.gui.rendering.tint.TintProviderFlags
import org.libreblock.gui.rendering.tint.TintedBlock
import org.libreblock.gui.rendering.util.mesh.Mesh
import org.libreblock.gui.rendering.util.mesh.uv.array.PackedUVArray
import org.libreblock.gui.rendering.util.mesh.uv.array.UnpackedUVArray
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.protocol.protocol.buffers.codec.Codecs
import org.libreblock.protocol.protocol.buffers.play.ItemStackTemplate
import org.libreblock.test.IT
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNotSame
import org.testng.Assert.assertNull
import org.testng.Assert.assertSame
import org.testng.Assert.assertTrue
import org.testng.SkipException
import org.testng.annotations.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.time.Duration

/** The test vectors of rendering/block-entity-models, run through the code-built models, transforms and item forms. */
@Test(groups = ["block_entity_rendering"])
class BlockEntityModelVectorTest {

    private fun assertClose(expected: Float, actual: Float, epsilon: Float = 0.00001f) {
        assertTrue(abs(expected - actual) < epsilon, "expected $expected, got $actual")
    }

    private fun assertVertex(quad: CodeModelEmitter.EmittedQuad, vertex: Int, x: Float, y: Float, z: Float, epsilon: Float = 0.00001f) {
        assertClose(x, quad.positions[vertex * 3], epsilon)
        assertClose(y, quad.positions[vertex * 3 + 1], epsilon)
        assertClose(z, quad.positions[vertex * 3 + 2], epsilon)
    }

    private fun assertUV(quad: CodeModelEmitter.EmittedQuad, vertex: Int, u: Float, v: Float) {
        assertClose(u, quad.uvs[vertex * 2])
        assertClose(v, quad.uvs[vertex * 2 + 1])
    }

    private fun state(id: String, vararg properties: Pair<org.libreblock.data.registries.blocks.properties.BlockProperty<*>, Any>): BlockState {
        val default = IT.REGISTRIES.block["minecraft:$id"]?.states?.default ?: throw SkipException("Missing block $id")
        return if (properties.isEmpty()) default else default.withProperties(*properties)
    }

    private fun form(state: BlockState, christmas: Boolean = false) = BlockStateForms.form(state, christmas) ?: throw AssertionError("No form for $state")

    private fun quads(form: BlockStateForms.Form, submission: Int = 0): List<CodeModelEmitter.EmittedQuad> {
        val it = form.model.submissions()[submission]
        return CodeModelEmitter.quads(it.model, form.matrix, it.poses, it.texture)
    }

    private fun quads(model: SpecialModel, submission: Int = 0): List<CodeModelEmitter.EmittedQuad> {
        val it = model.submissions()[submission]
        return CodeModelEmitter.quads(it.model, MMat4f().unsafe, it.poses, it.texture)
    }

    private fun List<CodeModelEmitter.EmittedQuad>.face(part: String, direction: Directions, index: Int = 0) = filter { it.part == part && it.direction == direction }[index]

    private fun sprite(path: String) = SpecialModel.sprite(path)

    fun `chest single facing south closed and open`() {
        val closed = quads(form(state("chest", BlockProperties.FACING to Directions.SOUTH))).face("lid", Directions.NORTH)
        assertVertex(closed, 0, 0.9375f, 0.5625f, 0.0625f)
        assertUV(closed, 0, 0.4375f, 0.21875f)

        val open = quads(SpecialModel.Chest(ChestTypes.SINGLE, "entity/chest/normal", 1.0f)).face("lid", Directions.NORTH)
        assertVertex(open, 3, 0.9375f, 0.5625f, -0.25f)
        assertUV(open, 3, 0.4375f, 0.296875f)
    }

    fun `chest block display facing north`() {
        val form = form(state("chest", BlockProperties.FACING to Directions.NORTH, BlockProperties.CHEST_TYPE to ChestTypes.SINGLE))
        val lid = quads(form).face("lid", Directions.NORTH)
        assertVertex(lid, 0, 0.0625f, 0.5625f, 0.9375f)
        assertUV(lid, 0, 0.4375f, 0.21875f)
        assertEquals(form.model.submissions().single().texture, sprite("entity/chest/normal"))
    }

    fun `chest sprites by material and date`() {
        assertEquals(BlockEntityRenderLogic.chestSprite(BlockEntityRenderLogic.chestMaterial(null, false, true, true), ChestTypes.SINGLE), "entity/chest/christmas")
        val trapped = form(state("trapped_chest", BlockProperties.FACING to Directions.SOUTH, BlockProperties.CHEST_TYPE to ChestTypes.LEFT), christmas = true)
        assertEquals(trapped.model, SpecialModel.Chest(ChestTypes.LEFT, "entity/chest/christmas_left"))
        assertEquals(trapped.model.submissions().single().model, BlockEntityModels.CHEST_LEFT)
        val ender = form(state("ender_chest"), christmas = true)
        assertEquals(ender.model, SpecialModel.Chest(ChestTypes.SINGLE, "entity/chest/ender"))
        assertEquals(BlockEntityRenderLogic.chestSprite(BlockStateForms.chestMaterial("waxed_exposed_copper_chest", true), ChestTypes.RIGHT), "entity/chest/copper_exposed_right")
        assertEquals(BlockEntityRenderLogic.chestSprite(BlockStateForms.chestMaterial("copper_chest", true), ChestTypes.SINGLE), "entity/chest/copper")
        assertEquals(BlockStateForms.chestMaterial("chest", false), BlockEntityRenderLogic.ChestMaterial.REGULAR)
    }

    fun `double chests pair with the half their type connects to`() {
        val session = createSession(1)
        fun chest(x: Int, type: ChestTypes): StorageBlockEntity {
            val position = BlockPosition(x, 64, 0)
            session.world[position] = state("chest", BlockProperties.FACING to Directions.NORTH, BlockProperties.CHEST_TYPE to type)
            return session.world.getBlockEntity(position) as StorageBlockEntity
        }
        val first = listOf(chest(0, ChestTypes.LEFT), chest(1, ChestTypes.RIGHT))
        val second = listOf(chest(2, ChestTypes.LEFT), chest(3, ChestTypes.RIGHT))
        for ((left, right) in listOf(first, second)) {
            assertSame(ChestBlockEntityRenderer.neighbour(left), right)
            assertSame(ChestBlockEntityRenderer.neighbour(right), left)
        }
    }

    fun `conduit eye faces the camera`() {
        fun front(yaw: Float, pitch: Float): Vec3f {
            val matrix = ConduitBlockEntityRenderer.eyeMatrix(Vec3f.EMPTY, yaw, pitch).unsafe
            val scale = 1.0f / (0.5f * 4.0f / 3.0f)
            return Vec3f(-matrix[0, 2] * scale, -matrix[1, 2] * scale, -matrix[2, 2] * scale)
        }
        fun assertFront(actual: Vec3f, x: Float, y: Float, z: Float) {
            assertClose(x, actual.x, 0.0001f); assertClose(y, actual.y, 0.0001f); assertClose(z, actual.z, 0.0001f)
        }
        assertFront(front(0.0f, 0.0f), 0.0f, 0.0f, -1.0f)
        assertFront(front(90.0f, 0.0f), 1.0f, 0.0f, 0.0f)
        assertFront(front(0.0f, 90.0f), 0.0f, 1.0f, 0.0f)
        assertFront(front(90.0f, 90.0f), 0.0f, 1.0f, 0.0f)
        val mirrored = CameraPlacement.front(EntityRotation(90.0f, 30.0f))
        assertFront(front(mirrored.yaw, mirrored.pitch), -0.8660254f, -0.5f, 0.0f)
    }

    fun `block display chest checks the date every frame`() {
        val renderer = EntityRendererTestUtil.create().create(FallingBlockEntity)
        renderer.renderer.context.apply { this::tints.forceSet(TintManager(this)) }
        val mesh = MeshedFeature::class.java.getDeclaredField("mesh").apply { isAccessible = true }
        val christmas = BlockFeature::class.java.getDeclaredField("christmas").apply { isAccessible = true }
        for ((id, rebuilt) in listOf("chest" to true, "ender_chest" to false)) {
            val feature = BlockFeature(renderer, state(id))
            feature.update(Duration.ZERO)
            val built = mesh.get(feature) ?: throw AssertionError("No mesh for $id")
            christmas.setBoolean(feature, !DateUtil.christmas)
            feature.update(Duration.ZERO)
            assertEquals(mesh.get(feature) !== built, rebuilt, id)
        }
    }

    fun `block state forms are shaded by their normal in the shader`() {
        val renderer = EntityRendererTestUtil.create().create(FallingBlockEntity)
        val context = renderer.renderer.context.apply { this::tints.forceSet(TintManager(this)) }
        context.textures.static.create(sprite("entity/chest/ender")).apply {
            this::loader.forceSet(DummyTextureLoader); load(context); renderData = DummyTextureRenderData; transparency = TextureTransparencies.OPAQUE; state = TextureStates.LOADED
        }
        val feature = BlockFeature(renderer, state("ender_chest"))
        feature.update(Duration.ZERO)
        val mesh = MeshedFeature::class.java.getDeclaredField("mesh").apply { isAccessible = true }.get(feature) as Mesh
        val data = (mesh.buffer as DummyVertexBuffer).data
        val tints = (5 until data.size step BlockMeshBuilder.BlockMeshStruct.floats).mapTo(HashSet()) { data[it].toRawBits() }
        assertEquals(tints, setOf(BlockMeshBuilder.DIFFUSE or 0xFFFFFF))
    }

    fun `an end portal without a block entity leaves out the missing texture of its block model`() {
        val renderer = EntityRendererTestUtil.create().create(FallingBlockEntity)
        val missing = DummyTexture()
        val context = renderer.renderer.context.apply { this::tints.forceSet(TintManager(this)); textures::debugTexture.forceSet(missing) }
        val other = DummyTexture()
        val faces = Array(Directions.SIZE) {
            val direction = Directions[it]
            arrayOf(BakedFace(CuboidUtil.positions(direction, Vec3f.EMPTY, Vec3f(1.0f)), UnpackedUVArray(FloatArray(8)), direction.shade, -1, null, if (direction == Directions.UP) other else missing, direction = direction))
        }
        fun quads(id: String): Int {
            val state = state(id)
            val previous = state.block.model
            state.block.model = BakedModel(faces, arrayOfNulls(Directions.SIZE), null, null)
            try {
                val feature = BlockFeature(renderer, state)
                feature.update(Duration.ZERO)
                val mesh = MeshedFeature::class.java.getDeclaredField("mesh").apply { isAccessible = true }.get(feature) as Mesh
                return (mesh.buffer as DummyVertexBuffer).data.size / (4 * BlockMeshBuilder.BlockMeshStruct.floats)
            } finally {
                state.block.model = previous
            }
        }
        assertEquals(quads("end_portal"), 1)
        assertEquals(quads("stone"), 6)
    }

    fun `only moving blocks bake the face shade`() {
        val renderer = EntityRendererTestUtil.create(createSession(1, light = true)).create(FallingBlockEntity)
        val context = renderer.renderer.context.apply { this::tints.forceSet(TintManager(this)); profile = RenderingProfile() }
        val faces = Array(Directions.SIZE) {
            val direction = Directions[it]
            arrayOf(BakedFace(CuboidUtil.positions(direction, Vec3f.EMPTY, Vec3f(1.0f)), UnpackedUVArray(FloatArray(8)), direction.shade, -1, null, DummyTexture(), direction = direction))
        }
        val state = state("stone")
        val previous = state.block.model
        state.block.model = BakedModel(faces, arrayOfNulls(Directions.SIZE), null, null)
        try {
            fun buffer(feature: BlockFeature): DummyVertexBuffer {
                feature.update(Duration.ZERO)
                return (MeshedFeature::class.java.getDeclaredField("mesh").apply { isAccessible = true }.get(feature) as Mesh).buffer as DummyVertexBuffer
            }
            val standalone = buffer(BlockFeature(renderer, state))
            assertEquals(List(Directions.SIZE) { standalone.data[it * 4 * standalone.struct.floats + 5].toRawBits() }, List(Directions.SIZE) { BlockMeshBuilder.DIFFUSE or 0xFFFFFF })

            val session = renderer.renderer.session
            val lookup = BlockPosition(3, 5, 3)
            for (direction in Directions.VALUES) session.world[lookup + direction] = state
            for (smooth in listOf(false, true)) {
                context.profile.light.ambientOcclusion = smooth
                val moving = buffer(MovingBlockFeature(renderer).apply { this.state = state; this.lookup = lookup; seedPosition = BlockPosition(3, 9, 3) })
                val brightness = moving.data.toList().chunked(moving.struct.floats).chunked(4).map { quad -> quad.map { (it[8] * 255.0f).toInt() }.toSet() }
                assertEquals(brightness, listOf(127, 255, 204, 204, 153, 153).map { setOf(it) })
            }
        } finally {
            state.block.model = previous
        }
    }

    fun `a falling block keeps its mesh between cells with equal light and tint`() {
        val renderer = EntityRendererTestUtil.create(createSession(1, light = true)).create(FallingBlockEntity)
        val context = renderer.renderer.context.apply { this::tints.forceSet(TintManager(this)); profile = RenderingProfile() }
        val world = renderer.renderer.session.world
        world[BlockPosition(3, 20, 3)] = state("glowstone")
        world.light.run()
        val block = object : Block(minecraft("moving_tint"), BlockSettings.of(IT.VERSION, IT.REGISTRIES, emptyMap())), TintedBlock {
            override val tintProvider = object : TintProvider {
                override val flags = IntInlineEnumSet<TintProviderFlags>()
                override fun getBlockTint(state: BlockState, biome: Biome?, position: BlockPosition, tintIndex: Int) = RGBColor(position.x)
            }
        }
        val state = BlockState(block, emptyMap(), BlockStateFlags.of(block))
        val faces = Array(Directions.SIZE) {
            val direction = Directions[it]
            arrayOf(BakedFace(CuboidUtil.positions(direction, Vec3f.EMPTY, Vec3f(1.0f)), UnpackedUVArray(FloatArray(8)), direction.shade, 0, null, DummyTexture(), direction = direction))
        }
        block.model = BakedModel(faces, arrayOfNulls(Directions.SIZE), null, null)

        val field = MeshedFeature::class.java.getDeclaredField("mesh").apply { isAccessible = true }
        fun MovingBlockFeature.bake(position: BlockPosition): Mesh {
            this.state = state
            lookup = position
            seedPosition = BlockPosition(3, 90, 3)
            update(Duration.ZERO)
            return field.get(this) as Mesh
        }
        fun Mesh.data() = (buffer as DummyVertexBuffer).data.toList()

        for (smooth in listOf(false, true)) {
            context.profile.light.ambientOcclusion = smooth
            val feature = MovingBlockFeature(renderer)
            val meshes = (60 downTo 21).map { y ->
                val position = BlockPosition(3, y, 3)
                feature.bake(position).also { assertEquals(it.data(), MovingBlockFeature(renderer).bake(position).data(), "$smooth $y") }
            }
            for (index in 1..20) assertSame(meshes[index], meshes[0])
            assertEquals(meshes.takeLast(10).distinct().size, 10)

            val moved = feature.bake(BlockPosition(3, 60, 3))
            val tinted = feature.bake(BlockPosition(4, 60, 3))
            assertNotSame(tinted, moved)
            assertEquals(tinted.data(), MovingBlockFeature(renderer).bake(BlockPosition(4, 60, 3)).data())
        }
    }

    fun `chest lid angles item and block`() {
        val item = SpecialModel.Chest(ChestTypes.SINGLE, "entity/chest/normal", 0.5f).submissions().single().poses["lid"]!!.rotation!!
        assertClose(-0.785398f, item.x)
        assertClose(-1.374447f, BlockEntityRenderLogic.chestAngle(0.5f, true))
    }

    fun `shulker facing up and down`() {
        val up = quads(form(state("shulker_box", BlockProperties.FACING to Directions.UP))).face("lid", Directions.UP)
        assertVertex(up, 0, 0.99975f, 0.250125f, 0.99975f)
        assertUV(up, 0, 0.75f, 0.25f)

        val down = quads(form(state("shulker_box", BlockProperties.FACING to Directions.DOWN))).face("lid", Directions.UP)
        assertVertex(down, 0, 0.99975f, 0.749875f, 0.00025f)
        assertUV(down, 0, 0.75f, 0.25f)
    }

    fun `shulker lid at progress 1`() {
        val pose = SpecialModel.Shulker("entity/shulker/shulker", 1.0f).submissions().single().poses["lid"]!!
        assertClose(16.0f, BlockEntityModels.SHULKER.parts["lid"]!!.pivot.y + pose.translation!!.y)
        assertClose(Math.toRadians(270.0).toFloat(), pose.rotation!!.y)
    }

    fun `shulker sprites`() {
        assertEquals(form(state("white_shulker_box")).model, SpecialModel.Shulker("entity/shulker/shulker_white"))
        val plain = form(state("shulker_box", BlockProperties.FACING to Directions.UP))
        assertEquals(plain.model, SpecialModel.Shulker("entity/shulker/shulker"))
        assertTrue(plain.model.submissions().single().poses["lid"]!!.translation!!.y == 0.0f)
    }

    fun `banner standing segment 0 flag vertices at phase 0`() {
        val matrix = MMat4f().apply {
            translateAssign(Vec3f(0.5f, 0.0f, 0.5f))
            scaleAssign(0.6666667f, -0.6666667f, -0.6666667f)
        }
        val flag = CodeModelEmitter.quads(BlockEntityModels.BANNER_FLAG_STANDING, matrix.unsafe, mapOf("flag" to CodeModelRenderer.PartPose(rotation = Vec3f(BlockEntityRenderLogic.bannerFlagXRotation(0.0f), 0.0f, 0.0f)))).face("flag", Directions.NORTH)
        assertVertex(flag, 0, 0.916667f, 1.833988f, 0.583331f)
        assertUV(flag, 0, 0.328125f, 0.015625f)
        assertVertex(flag, 1, 0.083333f, 1.833988f, 0.583331f)
        assertUV(flag, 1, 0.015625f, 0.015625f)
    }

    fun `banner pattern pass orders and tints`() {
        val layers = List(17) { Pair("minecraft:creeper", DyeColors.RED) }
        val submissions = SpecialModel.Banner(false, DyeColors.WHITE, layers).submissions()
        assertEquals(submissions.size, 2 + 1 + 16)
        assertEquals(submissions[2].texture, sprite("entity/banner/base"))
        assertEquals(submissions[2].tint.rgb, -393218 and 0xFFFFFF)
        assertEquals(submissions[3].texture, sprite("entity/banner/creeper"))
        assertEquals(submissions[3].tint.rgb, -5231066 and 0xFFFFFF)
    }

    fun `banner block display rotation 4`() {
        val form = form(state("red_banner", BlockProperties.ROTATION to 4))
        val submissions = form.model.submissions()
        assertEquals(submissions.size, 3)
        assertEquals(submissions[2].tint.rgb, -5231066 and 0xFFFFFF)
        val bar = quads(form, 0).filter { it.part == "body" && it.direction == Directions.NORTH }[1]
        assertVertex(bar, 0, 0.458333f, 1.833333f, 0.916667f)
        assertUV(bar, 0, 0.34375f, 0.6875f)
        assertClose(-0.0078540f, submissions[1].poses["flag"]!!.rotation!!.x, 0.0000001f)
    }

    fun `banner item ignores the stack base color`() {
        val components = ItemComponents(mapOf(ResourceLocation.of("minecraft:base_color") to DyeColors.BLUE.ordinal))
        val model = SpecialItemModels.create("banner", mapOf("color" to "red"), components, null)
        assertEquals(model, SpecialModel.Banner(false, DyeColors.RED))
        assertEquals(model!!.submissions().size, 3)
        assertEquals(model.submissions()[2].tint.rgb, -5231066 and 0xFFFFFF)
    }

    fun `banner pattern layers draw the registry entry's asset id`() {
        val session = createSession(1)
        val name = ResourceLocation.of("lb:cross2")
        val data = mapOf("asset_id" to "minecraft:cross", "translation_key" to "lb.banner.cross2")
        session.registries.putSynced(ResourceLocation.of("minecraft:banner_pattern"), listOf(name to data))
        session.registries.bannerPattern.addItem(name, 0)
        val components = ItemComponents(mapOf(ResourceLocation.of("minecraft:banner_patterns") to listOf(mapOf("pattern" to Codecs.IdOr(0, null), "color" to DyeColors.RED.ordinal))))
        assertEquals(SpecialItemModels.patterns(components, session.registries), listOf("minecraft:cross" to DyeColors.RED))
        val inline = ItemComponents(mapOf(ResourceLocation.of("minecraft:banner_patterns") to listOf(mapOf("pattern" to Codecs.IdOr(-1, mapOf("asset_id" to "lb:flower")), "color" to 0))))
        val layers = SpecialItemModels.patterns(inline, null)
        assertEquals(layers, listOf("lb:flower" to DyeColors.WHITE))
        assertEquals(SpecialModel.Banner(false, DyeColors.WHITE, layers).submissions().last().texture, sprite("lb:entity/banner/flower"))
        assertEquals(SpecialModel.Shield(null, layers).submissions().last().texture, sprite("lb:entity/shield/flower"))

        val banner = BannerBlockEntity(session, BlockPosition(0, 0, 0), state("white_banner"))
        banner.load(mapOf("patterns" to listOf(mapOf("pattern" to "lb:cross2", "color" to "red"), mapOf("pattern" to "minecraft:stripe_top", "color" to "blue"))))
        assertEquals(banner.patterns.map { it.pattern }, listOf("minecraft:cross", "minecraft:stripe_top"))
    }

    fun `banner and shield items draw missing patterns with their dye`() {
        val context = EntityRendererTestUtil.createContext()
        val textures = context.textures.static
        val layers = listOf("pack:absent" to DyeColors.RED, "minecraft:cross" to DyeColors.BLUE)
        for ((model, atlas, folder) in listOf(
            Triple(SpecialModel.Banner(false, DyeColors.WHITE, layers), TextureAtlasType.BANNER_PATTERNS, "banner"),
            Triple(SpecialModel.Shield(DyeColors.WHITE, layers), TextureAtlasType.SHIELD_PATTERNS, "shield"),
        )) {
            fun texture(id: ResourceLocation) = textures.sprite(atlas, id, file = sprite(id.toString())).apply { load(context); renderData = DummyTextureRenderData }
            val missing = textures.sprite(atlas, MissingTexture.ID).apply { load(context); renderData = DummyTextureRenderData }
            val base = texture(minecraft("entity/$folder/base"))
            val cross = texture(minecraft("entity/$folder/cross"))
            val drawn = ArrayList<Pair<ShaderTexture, Int>>()
            val consumer = object : BlockVertexConsumer {
                override fun ensureSize(primitives: Int) = Unit
                override fun addQuad(offset: Vec3f, positions: FaceVertexData, uv: PackedUVArray, texture: ShaderTexture, light: Int, tint: RGBColor, ao: IntArray) {
                    drawn += (texture as TextureSurface.Texture).texture to tint.rgb
                }
            }
            model.emit(textures, MMat4f().unsafe, consumer, shade = false)
            val quads = if (folder == "banner") 6 else 12
            assertEquals(drawn.takeLast(quads * 3), listOf(base to (-393218 and 0xFFFFFF), missing to (-5231066 and 0xFFFFFF), cross to (-12827478 and 0xFFFFFF)).flatMap { pass -> List(quads) { pass } })
        }
    }

    fun `banner and shield bodies ignore alpha and patterns blend without cutout`() {
        val layers = listOf("minecraft:creeper" to DyeColors.RED, "minecraft:cross" to DyeColors.BLUE, "minecraft:border" to DyeColors.LIME)
        fun surfaces(model: SpecialModel) = model.submissions().map { it.surface }
        assertEquals(surfaces(SpecialModel.Banner(false, DyeColors.WHITE, layers)), List(2) { TextureSurface.OPAQUE } + List(4) { TextureSurface.BLENDED })
        assertEquals(surfaces(SpecialModel.Shield(null)), listOf(TextureSurface.OPAQUE))
        assertEquals(surfaces(SpecialModel.Shield(DyeColors.WHITE, layers)), listOf(TextureSurface.OPAQUE) + List(4) { TextureSurface.BLENDED })
    }

    fun `an enchanted shield draws its body, base colour, patterns and glint in order`() {
        val context = EntityRendererTestUtil.createContext()
        val textures = context.textures.static
        fun file(name: String) = textures.create(sprite("entity/shield/$name")).apply { this::loader.forceSet(DummyTextureLoader); renderData = DummyTextureRenderData; state = TextureStates.LOADED }
        fun pattern(name: String) = minecraft("entity/shield/$name").let { textures.sprite(TextureAtlasType.SHIELD_PATTERNS, it, file = sprite(it.toString())) }.apply { load(context); renderData = DummyTextureRenderData }
        val body = file("shield_base")
        val patterns = listOf("base", "creeper", "cross", "border").map { pattern(it) }
        val drawn = ArrayList<ShaderTexture>()
        val consumer = object : BlockVertexConsumer {
            override fun ensureSize(primitives: Int) = Unit
            override fun addQuad(offset: Vec3f, positions: FaceVertexData, uv: PackedUVArray, texture: ShaderTexture, light: Int, tint: RGBColor, ao: IntArray) {
                drawn += texture
            }
        }
        val glint = ItemGlint.STANDARD or ItemGlint.ENTITY or ItemGlint.OVERLAY
        SpecialModel.Shield(DyeColors.WHITE, listOf("creeper", "cross", "border").map { "minecraft:$it" to DyeColors.RED }).emit(textures, MMat4f().unsafe, consumer, glint = glint)
        val passes = drawn.chunked(12)
        assertEquals(passes.size, 6)
        for ((index, texture) in (listOf(body) + patterns).withIndex()) assertTrue(passes[index].all { (it as TextureSurface.Texture).texture == texture }, "order $index")
        assertTrue(passes[5].all { it is GlintTexture && it.mode == glint && it.texture == body })
    }

    fun `bell body vertices`() {
        val form = form(state("bell"))
        val north = quads(form).face("body", Directions.NORTH)
        assertVertex(north, 0, 0.6875f, 0.375f, 0.3125f)
        assertUV(north, 0, 0.375f, 0.1875f)
        assertVertex(quads(form).face("body", Directions.SOUTH), 0, 0.3125f, 0.375f, 0.6875f)
    }

    fun `skulls`() {
        val skeleton = quads(form(state("skeleton_skull", BlockProperties.ROTATION to 0))).face("head", Directions.NORTH)
        assertVertex(skeleton, 0, 0.25f, 0.5f, 0.25f)
        assertUV(skeleton, 0, 0.25f, 0.25f)

        val zombie = quads(form(state("zombie_wall_head", BlockProperties.FACING to Directions.NORTH))).face("head", Directions.NORTH)
        assertVertex(zombie, 1, 0.75f, 0.75f, 0.5f)

        val dragon = form(state("dragon_head", BlockProperties.ROTATION to 0)).model.submissions().single()
        assertClose(0.2f, dragon.poses["head.jaw"]!!.rotation!!.x)
        val piglin = SpecialModel.Head("piglin").submissions().single()
        assertClose(-0.7f, piglin.poses["head.left_ear"]!!.rotation!!.z)
        assertClose(0.7f, piglin.poses["head.right_ear"]!!.rotation!!.z)
    }

    fun `player heads`() {
        val steve = ResourceLocation.of("minecraft:textures/entity/player/slim/steve.png")
        assertEquals(form(state("player_head")).model, SpecialModel.PlayerHead(steve))
        assertEquals(SpecialItemModels.create("player_head", emptyMap(), ItemComponents.EMPTY, null), SpecialModel.PlayerHead(steve))

        val profile = ResourceLocation.of("minecraft:profile")
        val ari = SpecialItemModels.create("player_head", emptyMap(), ItemComponents(mapOf(profile to mapOf("uuid" to java.util.UUID(0L, 1L)))), null)
        assertEquals(ari, SpecialModel.PlayerHead(ResourceLocation.of("minecraft:textures/entity/player/slim/ari.png")))
        assertEquals(BlockEntityRenderLogic.profileSkinIndex(mapOf("id" to intArrayOf(0, 0, 0, 1))), 1)
        assertEquals(BlockEntityRenderLogic.profileSkinIndex(mapOf("id" to intArrayOf(0, 0, 0, -1))), 17)
        assertEquals(BlockEntityRenderLogic.playerSkin(17), "textures/entity/player/wide/zuri.png")

        val custom = SpecialItemModels.create("player_head", emptyMap(), ItemComponents(mapOf(profile to mapOf("body" to "minecraft:entity/custom"))), null)
        assertEquals(custom, SpecialModel.PlayerHead(ResourceLocation.of("minecraft:textures/entity/custom.png")))
        assertEquals(BlockEntityRenderLogic.profileSkinIndex(emptyMap<String, Any>()), 0)
    }

    fun `head items`() {
        val player = SpecialItemModels.create("head", mapOf("kind" to "player"), ItemComponents.EMPTY, null)!!
        assertEquals(player.submissions().single().texture, ResourceLocation.of("minecraft:textures/entity/player/slim/steve.png"))
        val skeleton = SpecialItemModels.create("head", mapOf("kind" to "skeleton", "texture" to "minecraft:foo/bar"), ItemComponents.EMPTY, null)!!
        assertEquals(skeleton.submissions().single().texture, ResourceLocation.of("minecraft:textures/entity/foo/bar.png"))
        assertNull(SpecialItemModels.create("head", emptyMap(), ItemComponents.EMPTY, null))
    }

    fun `conduit shell`() {
        val form = form(state("conduit"))
        val shell = quads(form).face("shell", Directions.NORTH)
        assertVertex(shell, 0, 0.6875f, 0.3125f, 0.3125f)
        assertUV(shell, 0, 0.375f, 0.375f)
        assertEquals(shell.texture, sprite("entity/conduit/base"))
        assertEquals(BlockEntityModelRegistry.conduitWind(BlockEntityRenderLogic.conduitPhase(66) == 1), BlockEntityModelRegistry.conduitWind(true))
        assertEquals(BlockEntityModelRegistry.conduitWind(BlockEntityRenderLogic.conduitPhase(0) == 1), BlockEntityModelRegistry.conduitWind(false))
    }

    fun `decorated pot`() {
        val form = form(state("decorated_pot", BlockProperties.FACING to Directions.NORTH))
        assertVertex(quads(form).face("bottom", Directions.DOWN), 2, 0.0625f, 0.0f, 0.0625f)
        val sides = form.model.submissions().drop(1)
        assertEquals(sides.size, 4)
        for (side in sides) assertEquals(CodeModelEmitter.quads(side.model, form.matrix, side.poses, side.texture).single().texture, sprite("entity/decorated_pot/decorated_pot_side"))
        assertEquals(BlockEntityRenderLogic.potPatternSprite("minecraft:angler_pottery_pattern"), ResourceLocation.of("minecraft:entity/decorated_pot/angler_pottery_pattern"))
    }

    private fun Registries.potPatterns() = putSynced(minecraft("decorated_pot_pattern"), CorePackTable.entries("decorated_pot_pattern").map { (name, data) -> minecraft(name) to data })

    fun `pot patterns without data have no asset and show the missing texture`() {
        val registries = createSession(1).registries
        val sherd = ItemStack(registries.item[ResourceLocation.of("minecraft:angler_pottery_sherd")]!!)
        val brick = ItemStack(registries.item[ResourceLocation.of("minecraft:brick")]!!)
        assertNull(SyncedData.potPatternAsset(registries, sherd))
        assertEquals(DecoratedPotBlockEntity.pattern(registries, sherd), "minecraft:missingno")
        assertNull(DecoratedPotBlockEntity.pattern(registries, brick))
        registries.potPatterns()
        assertEquals(SyncedData.potPatternAsset(registries, sherd), "minecraft:angler_pottery_pattern")
        assertEquals(DecoratedPotBlockEntity.pattern(registries, sherd), "minecraft:angler_pottery_pattern")
    }

    fun `a pot item pattern without a sprite is drawn with the missing texture`() {
        val textures = EntityRendererTestUtil.createContext().textures.static
        fun texture(name: ResourceLocation) = textures.create(name).apply { this::loader.forceSet(DummyTextureLoader); renderData = DummyTextureRenderData; state = TextureStates.LOADED }
        val missing = texture(RenderConstants.DEBUG_TEXTURE_RESOURCE_LOCATION)
        val side = texture(sprite("entity/decorated_pot/decorated_pot_side"))
        val drawn = ArrayList<ShaderTexture>()
        val consumer = object : BlockVertexConsumer {
            override fun ensureSize(primitives: Int) = Unit

            override fun addQuad(offset: Vec3f, positions: FaceVertexData, uv: PackedUVArray, texture: ShaderTexture, light: Int, tint: RGBColor, ao: IntArray) {
                drawn += texture
            }
        }
        SpecialModel.Pot(listOf("pack:ship", MissingTexture.ID.toString(), null, null)).emit(textures, MMat4f().unsafe, consumer)
        assertEquals(drawn, listOf(missing, missing, side, side))
    }

    private fun assertCounterClockwise(positions: FloatArray, normal: Vec3f, label: String) {
        fun point(vertex: Int) = Vec3f(positions[vertex * 3], positions[vertex * 3 + 1], positions[vertex * 3 + 2])
        val a = point(1) - point(0)
        val b = point(2) - point(0)
        val x = a.y * b.z - a.z * b.y; val y = a.z * b.x - a.x * b.z; val z = a.x * b.y - a.y * b.x
        assertTrue(x * normal.x + y * normal.y + z * normal.z > 0.0f, "$label: face is clockwise from outside")
    }

    fun `built cube faces are counter-clockwise from outside`() {
        val cube = ModelCube(minecraft("test"), Vec2i(16, 16), Vec2i(0, 0), Vec3f(-8.0f), Vec3f(16.0f))
        val model = BlockEntityModel(mapOf("cube" to ModelPart(cubes = listOf(cube))))
        fun faces(element: SkeletalElement): List<SkeletalFace> = element.faces.values.toList() + element.children.values.flatMap { faces(it) }
        val faces = SkeletalModelBuilder.build(model).elements.values.flatMap { faces(it) }

        assertEquals(faces.size, 6)
        for (face in faces) assertCounterClockwise(face.customPositions!!, face.customNormal!!, face.customNormal.toString())
    }

    /** Chests and banner patterns keep back-face culling with the models' own outward faces, not a flip. */
    fun `chest and banner models keep back face culling`() {
        val loader = ModelLoader(EntityRendererTestUtil.createContext())
        BlockEntityModelRegistry.register(loader)
        val models = SkeletalLoader::class.java.getDeclaredField("custom").apply { isAccessible = true }.get(loader.skeletal) as Map<*, *>
        val chests = ChestTypes.entries.associate { BlockEntityModelRegistry.chest(BlockEntityRenderLogic.ChestMaterial.REGULAR, it) to BlockEntityRenderLogic.chestModel(it) }
        val flags = mapOf(BlockEntityModelRegistry.bannerFlag(false, "base") to BlockEntityModels.BANNER_FLAG_STANDING, BlockEntityModelRegistry.bannerFlag(true, "minecraft:creeper") to BlockEntityModels.BANNER_FLAG_WALL)
        fun faces(element: SkeletalElement): List<SkeletalFace> = element.faces.values.toList() + element.children.values.flatMap { faces(it) }
        for ((name, definition) in chests + flags) {
            val faces = (models[name] as SkeletalModel).elements.values.flatMap { faces(it) }
            assertTrue(faces.isNotEmpty())
            val plain = SkeletalModelBuilder.build(definition).elements.values.flatMap { faces(it) }
            assertEquals(faces.map { it.customPositions!!.toList() }, plain.map { it.customPositions!!.toList() }, name.toString())
            assertEquals(faces.map { it.customUvs!!.toList() }, plain.map { it.customUvs!!.toList() }, name.toString())
            for (face in faces) assertCounterClockwise(face.customPositions!!, face.customNormal!!, name.toString())
        }
    }

    fun `decorated pot items use the pattern their decorations provide`() {
        val registries = createSession(1).registries.apply { potPatterns() }
        fun id(name: String) = registries.item.getId(registries.item[ResourceLocation.of(name)]!!)
        val custom = ItemComponents(linkedMapOf(ResourceLocation.of("minecraft:provides_pottery_pattern") to mapOf("asset_id" to "pack:ship")))
        val components = ItemComponents(linkedMapOf(ResourceLocation.of("minecraft:pot_decorations") to mapOf(
            "back" to ItemStackTemplate(id("minecraft:stick"), 1, custom),
            "left" to ItemStackTemplate(id("minecraft:angler_pottery_sherd"), 1, ItemComponents.EMPTY),
            "front" to ItemStackTemplate(id("minecraft:brick"), 1, ItemComponents.EMPTY),
        )))
        val pot = SpecialItemModels.create("decorated_pot", emptyMap(), components, registries)!!
        assertEquals(pot, SpecialModel.Pot(listOf("pack:ship", "minecraft:angler_pottery_pattern", null, null)))
        assertEquals(pot.submissions()[1].texture, ResourceLocation.of("pack:textures/entity/decorated_pot/ship.png"))
    }

    fun `decorated pot sides follow a later data update`() {
        val pot = DecoratedPotBlockEntity(createSession(1).apply { registries.potPatterns() }, BlockPosition(0, 0, 0), state("decorated_pot"))
        val blank = BlockEntityRenderLogic.POT_SIDES.map { BlockEntityModelRegistry.potSide(null, it) }
        assertEquals(BlockEntityRenderLogic.potSides(pot), blank)
        pot.updateNBT(mapOf("sherds" to mapOf("back" to mapOf("id" to "minecraft:angler_pottery_sherd"), "left" to mapOf("id" to "minecraft:brick"), "front" to mapOf("id" to "minecraft:skull_pottery_sherd"))))
        assertEquals(BlockEntityRenderLogic.potSides(pot), listOf(
            BlockEntityModelRegistry.potSide("minecraft:angler_pottery_pattern", "back"),
            BlockEntityModelRegistry.potSide(null, "left"),
            BlockEntityModelRegistry.potSide(null, "right"),
            BlockEntityModelRegistry.potSide("minecraft:skull_pottery_pattern", "front"),
        ))
        pot.updateNBT(emptyMap())
        assertEquals(BlockEntityRenderLogic.potSides(pot), blank)
    }

    fun `decorated pot wobble`() {
        val pot = DecoratedPotBlockEntity(createSession(1), BlockPosition(0, 0, 0), state("decorated_pot"))
        pot.wobble = DecoratedPotBlockEntity.Wobble.POSITIVE
        pot.wobbleStart = 0L
        val positive = pot.wobbleTransform(3L, 0.5f)!!
        assertClose(0.015625f * 1.5f * (kotlin.math.cos(PI.toFloat()) + 0.5f) * kotlin.math.sin(PI.toFloat() / 2), positive.x, 0.0001f)
        assertClose(0.0f, positive.z, 0.0001f)
        pot.wobble = DecoratedPotBlockEntity.Wobble.NEGATIVE
        val negative = pot.wobbleTransform(5L, 0.0f)!!
        assertClose(0.125f * kotlin.math.sin(1.5f * PI.toFloat()) * 0.5f, negative.y, 0.0001f)
        assertNull(pot.wobbleTransform(11L, 0.0f))
    }

    fun `enchanting table book`() {
        val form = form(state("enchanting_table"))
        val pages = quads(form).face("right_pages", Directions.SOUTH)
        assertVertex(pages, 2, 0.1875f, 0.874375f, 0.75f)
        assertUV(pages, 2, 0.296875f, 0.59375f)
        assertClose(0.625f, BlockEntityRenderLogic.bookOpenness(0.0f, 0.5f))
        val poses = BlockEntityRenderLogic.bookPoses(0.625f, 0.0f, 0.0f)
        assertClose(PI.toFloat() + 0.625f, poses["left_lid"]!!.rotation!!.y)
        assertClose(-0.625f, poses["right_lid"]!!.rotation!!.y)
        assertClose(kotlin.math.sin(0.625f), poses["flip1"]!!.translation!!.x)
    }

    fun `copper golem statue standing facing north`() {
        val texture = BlockStateForms.golemTexture("waxed_copper_golem_statue")
        assertEquals(texture, ResourceLocation.of("minecraft:textures/entity/copper_golem/copper_golem.png"))
        assertEquals(BlockStateForms.golemTexture("exposed_copper_golem_statue"), ResourceLocation.of("minecraft:textures/entity/copper_golem/copper_golem_exposed.png"))
        val quads = quads(BlockStateForms.Form(SpecialModel.Golem("standing", texture), BlockStateForms.golemMatrix(Directions.NORTH)))
        val body = quads.face("root.body", Directions.NORTH)
        assertVertex(body, 0, 0.25f, 0.6875f, 0.3125f)
        assertUV(body, 0, 0.21875f, 0.328125f)
        val nose = quads.filter { it.part == "root.body.head" && it.direction == Directions.NORTH }[1]
        assertVertex(nose, 0, 0.4375f, 0.8125f, 0.125f)
        assertUV(nose, 0, 0.9375f, 0.03125f)
        val arm = quads.face("root.body.right_arm", Directions.NORTH)
        assertVertex(arm, 0, 0.75f, 0.75f, 0.375f)
        assertUV(arm, 0, 0.671875f, 0.3125f)
        assertClose(-PI.toFloat() / 2, BlockEntityRenderLogic.golemAngle(Directions.EAST))
    }

    fun `copper golem statue item texture is used unchanged`() {
        val model = SpecialItemModels.create("copper_golem_statue", mapOf("pose" to "star", "texture" to "minecraft:textures/entity/copper_golem/copper_golem.png"), ItemComponents.EMPTY, null)
        assertEquals(model, SpecialModel.Golem("star", ResourceLocation.of("minecraft:textures/entity/copper_golem/copper_golem.png")))
    }

    fun `chest and shulker item sprites`() {
        val chest = SpecialItemModels.create("chest", mapOf("texture" to "minecraft:normal", "chest_type" to "left"), ItemComponents.EMPTY, null)
        assertEquals(chest, SpecialModel.Chest(ChestTypes.LEFT, "minecraft:entity/chest/normal"))
        assertEquals(chest!!.submissions().single().model, BlockEntityModels.CHEST_LEFT)
        assertEquals(chest.submissions().single().texture, sprite("minecraft:entity/chest/normal"))
        val shulker = SpecialItemModels.create("shulker_box", mapOf("texture" to "minecraft:shulker_white"), ItemComponents.EMPTY, null)
        assertEquals(shulker, SpecialModel.Shulker("minecraft:entity/shulker/shulker_white"))
        assertNull(SpecialItemModels.create("chest", emptyMap(), ItemComponents.EMPTY, null))
    }

    fun `shields`() {
        val plain = SpecialModel.Shield(null).submissions()
        assertEquals(plain.size, 1)
        assertEquals(plain[0].texture, sprite("entity/shield/shield_base_nopattern"))
        assertEquals(plain[0].tint, CodeModelEmitter.WHITE)

        val white = SpecialModel.Shield(DyeColors.WHITE).submissions()
        assertEquals(white.map { it.texture }, listOf(sprite("entity/shield/shield_base"), sprite("entity/shield/base")))
        assertEquals(white[0].tint, CodeModelEmitter.WHITE)
        assertEquals(white[1].tint.rgb, -393218 and 0xFFFFFF)

        val red = SpecialModel.Shield(DyeColors.WHITE, listOf(Pair("minecraft:creeper", DyeColors.RED))).submissions()
        assertEquals(red.size, 3)
        assertEquals(red[2].texture, sprite("entity/shield/creeper"))
        assertEquals(red[2].tint.rgb, -5231066 and 0xFFFFFF)

        val pattern = SpecialModel.Shield(null, listOf(Pair("minecraft:creeper", DyeColors.WHITE))).submissions()
        assertEquals(pattern[1].tint.rgb, -393218 and 0xFFFFFF)
        assertEquals(BlockEntityModels.SHIELD.parts.keys, setOf("plate", "handle"))
    }

    fun `trident item draws the entity trident`() {
        assertEquals(SpecialItemModels.create("trident", emptyMap(), ItemComponents.EMPTY, null), SpecialModel.Trident)
        val quads = quads(SpecialModel.Trident)
        assertEquals(quads.size, 5 * 6)
        assertTrue(quads.all { it.texture == sprite("entity/trident/trident") })
        assertTrue(sprite("entity/trident/trident") in SpecialModel.TEXTURES)
        val ys = quads.flatMap { quad -> (0 until 4).map { quad.positions[it * 3 + 1] } }
        assertClose(-0.25f, ys.min())
        assertClose(1.6875f, ys.max())
        assertEquals(quads.map { it.part }.toSet(), setOf("pole", "pole.base", "pole.left_spike", "pole.middle_spike", "pole.right_spike"))
    }

    fun `signs`() {
        assertEquals(BlockEntityRenderLogic.signText(DyeColors.WHITE, true, true), BlockEntityRenderLogic.SignText(-1, -10066330, true))
        assertEquals(BlockEntityRenderLogic.signText(DyeColors.WHITE, true, false), BlockEntityRenderLogic.SignText(-1, null, true))
        assertEquals(BlockEntityRenderLogic.signText(DyeColors.BLACK, true, true), BlockEntityRenderLogic.SignText(-16777216, -988212, true))
        assertEquals(BlockEntityRenderLogic.signText(DyeColors.RED, false, true), BlockEntityRenderLogic.SignText(-10092544, null, false))
        assertTrue(!BlockEntityRenderLogic.signOutlineVisible(256.0))
        assertTrue(BlockEntityRenderLogic.signOutlineVisible(255.99))
        assertEquals(BlockEntityRenderLogic.signLineX(41), -20)
        assertEquals(BlockEntityRenderLogic.signLineX(40), -20)
    }

    fun `beacon sections`() {
        val sections = BlockEntityRenderLogic.beaconSections(listOf(10), listOf(-1))
        assertEquals(sections, listOf(BlockEntityRenderLogic.BeamSection(0, 2048, -1)))
        val two = BlockEntityRenderLogic.beaconSections(listOf(3, 4), listOf(-1, -65536))
        assertEquals(two[0], BlockEntityRenderLogic.BeamSection(0, 3, -1))
        assertEquals(two[1], BlockEntityRenderLogic.BeamSection(3, 2048, -65536))
        assertEquals(BlockEntityRenderLogic.glowColor(-1), (32 shl 24) or 0xFFFFFF)
    }

    fun `end portal cube`() {
        val down = BlockEntityRenderLogic.END_CUBE_FACES[Directions.DOWN]!!
        assertEquals(Triple(down[0], down[1], down[2]), Triple(0.0f, 0.0f, 1.0f))
        assertClose(0.375f, BlockEntityRenderLogic.endPortalY(down[1]))
        assertClose(0.75f, BlockEntityRenderLogic.endPortalY(1.0f))
    }

    fun `gateway colors`() {
        val spawning = BlockEntityRenderLogic.gatewayBeam(100, 0, 0.5f, 320)!!
        assertClose(0.99997f, spawning.amount, 0.0001f)
        assertEquals(spawning.height, 319)
    }

    fun `shelf placements`() {
        val first = BlockEntityRenderLogic.shelfOffset(0, false)
        assertEquals(first, Vec3f(-0.3125f, 0.0f, -0.25f))
        assertClose(-0.5f, BlockEntityRenderLogic.shelfItemY(false, 0.0f, 1.0f))
        val aligned = BlockEntityRenderLogic.shelfOffset(2, true)
        assertEquals(aligned, Vec3f(0.3125f, -0.25f, -0.25f))
        val itemY = BlockEntityRenderLogic.shelfItemY(true, 0.25f, 1.0f)
        assertClose(-0.25f, itemY)
        assertClose(-0.3125f, aligned.y + itemY * 0.25f)
        assertClose(0.1875f, 0.5f + aligned.y + itemY * 0.25f)
    }

    fun `vault cluster`() {
        val flat = BlockEntityRenderLogic.clusterOffsets(3, 0.0625f, 187L)
        assertClose(-0.09375f, flat[0].z)
        assertEquals(flat[0].x, 0.0f)
        assertClose(0.0f, flat[1].z)
        assertClose(0.09375f, flat[2].z)
        for (offset in flat.drop(1)) {
            assertTrue(abs(offset.x) <= 0.075f && abs(offset.y) <= 0.075f)
        }
        val random = java.util.Random(187L)
        assertClose(0.075f * (random.nextFloat() * 2 - 1), flat[1].x)
        val deep = BlockEntityRenderLogic.clusterOffsets(2, 0.5f, 1L)
        assertEquals(deep[0], Vec3f.EMPTY)
        assertTrue(abs(deep[1].x) <= 0.15f && abs(deep[1].z) <= 0.15f)
        assertEquals(BlockEntityRenderLogic.spin(0.0f, 45.0f, 1.0f), 45.0f)
    }

    fun `campfire slot direction`() {
        assertEquals(BlockEntityRenderLogic.campfireDirection(2, Directions.NORTH), Directions.SOUTH)
    }

    fun `structure box and cells`() {
        val edges = BlockEntityRenderLogic.structureEdges(Vec3f(0.0f), Vec3f(1.0f))
        assertEquals(edges.size, 12)
        assertEquals(edges[0].to, Vec3f(1.0f, 0.0f, 0.0f))
        assertEquals(edges[0].color, 0xFFE56A6A.toInt())
        assertEquals(edges[1].color, 0xFF6AE56A.toInt())
        assertEquals(edges[2].color, 0xFF6A6AE5.toInt())
        for (edge in edges.drop(3)) assertEquals(edge.color, 0xFFE5E5E5.toInt())
        assertEquals(BlockEntityRenderLogic.structureCellIndex(1, 2, 3, 4, 5), 3 * 4 * 5 + 2 * 4 + 1)
    }

    /** A rotated or mirrored structure box has its corners swapped; the tinted edges still leave the minimum corner. */
    fun `structure box tints the minimum corner of swapped corners`() {
        val edges = BlockEntityRenderLogic.structureEdges(Vec3f(3.0f, 0.0f, 2.0f), Vec3f(1.0f, 1.0f, 0.0f))
        assertEquals(edges[0].from, Vec3f(1.0f, 0.0f, 0.0f))
        assertEquals(edges[0].to, Vec3f(3.0f, 0.0f, 0.0f))
        assertEquals(edges[1].to, Vec3f(1.0f, 1.0f, 0.0f))
        assertEquals(edges[2].to, Vec3f(1.0f, 0.0f, 2.0f))
    }

    fun `test instance two part gate`() {
        val origin = BlockPosition(0, 0, 0)
        assertTrue(BlockEntityRenderGate.passes("test_instance_block", origin, Vec3d(0.5, 500.5, 0.5), 12))
        assertTrue(BlockEntityRenderGate.passes("test_instance_block", origin, Vec3d(50.5, 0.5, 0.5), 2))
        assertTrue(!BlockEntityRenderGate.passes("test_instance_block", origin, Vec3d(100.5, 0.5, 0.5), 2))
        assertTrue(!BlockEntityRenderGate.passes("structure_block", origin, Vec3d(0.5, 500.5, 0.5), 12))
    }

    fun `item definition transformation`() {
        val translation = ItemDefinitionNode.transformation(mapOf("translation" to listOf(0.5, 0.5, 0.5), "scale" to listOf(1.0, 1.0, 1.0), "left_rotation" to listOf(0.0, 0.0, 0.0, 1.0), "right_rotation" to listOf(0.0, 0.0, 0.0, 1.0)))
        assertEquals(CodeModelEmitter.transform(translation, 0.0f, 0.0f, 0.0f), Vec3f(0.5f))
        val quarter = ItemDefinitionNode.rotation(mapOf("axis" to listOf(0.0, 1.0, 0.0), "angle" to PI / 2))!!
        val rotated = CodeModelEmitter.transform(quarter, 1.0f, 0.0f, 0.0f)
        assertClose(0.0f, rotated.x)
        assertClose(-1.0f, rotated.z)
        val quaternion = ItemDefinitionNode.rotation(listOf(0.0, kotlin.math.sin(PI / 4), 0.0, kotlin.math.cos(PI / 4)))!!
        assertClose(-1.0f, CodeModelEmitter.transform(quaternion, 1.0f, 0.0f, 0.0f).z)
        val special = ItemDefinitionNode.parse(mapOf("type" to "minecraft:special", "base" to "minecraft:item/conduit", "model" to mapOf("type" to "minecraft:conduit")))
        assertEquals((special as ItemDefinitionNode.Special).type, "conduit")
        val select = ItemDefinitionNode.parse(mapOf("type" to "minecraft:select", "property" to "minecraft:unknown", "cases" to emptyList<Any>(), "fallback" to mapOf("type" to "minecraft:special", "model" to mapOf("type" to "minecraft:bell"))))
        assertEquals(select.all().single().type, "bell")
    }

    fun `block player head profiles`() {
        assertEquals(BlockEntityRenderLogic.playerSkin(BlockEntityRenderLogic.profileSkinIndex(mapOf("id" to intArrayOf(0, 0, 0, 1)))), "textures/entity/player/slim/ari.png")
        val custom = mapOf("texture" to "minecraft:entity/custom")
        assertEquals(BlockEntityRenderLogic.profileSkinIndex(custom), 0)
        assertEquals(BlockEntityRenderLogic.profileOverride(custom), "minecraft:textures/entity/custom.png")
        assertEquals(BlockEntityRenderLogic.profileOverride(mapOf("body" to "minecraft:entity/custom")), "minecraft:textures/entity/custom.png")
        assertNull(BlockEntityRenderLogic.profileOverride(mapOf("name" to "a")))
        val signed = mapOf("properties" to listOf(mapOf("name" to "other", "value" to "x"), mapOf("name" to "textures", "value" to "v", "signature" to "s")))
        assertEquals(BlockEntityRenderLogic.profileTextures(signed), Pair("v", "s"))
        assertNull(BlockEntityRenderLogic.profileTextures(mapOf("properties" to listOf(mapOf("name" to "textures", "value" to "v")))))
        assertEquals(BlockEntityRenderLogic.profileUuid("Steve"), BlockEntityRenderLogic.offlineId("Steve"))
    }

    fun `spawner display placement`() {
        assertClose(15.0f, BlockEntityRenderLogic.spawnerSpin(1.0, 2.0, 0.5f))
        assertEquals(BlockEntityRenderLogic.spawnerSpin(274.42082968485914, 274.4313599516147, 0.44538718f), 2744.2551f)
        val transform = BlockEntityRenderLogic.spawnerTransform(0.0f, 0.6f, 1.8f)
        val origin = CodeModelEmitter.transform(transform, 0.0f, 0.0f, 0.0f)
        assertEquals(origin, Vec3f(0.0f, -0.2f, 0.0f))
        val up = CodeModelEmitter.transform(transform, 0.0f, 1.0f, 0.0f)
        val scale = 0.2951389f
        assertClose(-0.2f + scale * kotlin.math.cos(PI.toFloat() / 6), up.y, 0.0001f)
        assertClose(-scale * kotlin.math.sin(PI.toFloat() / 6), up.z, 0.0001f)
        val turned = CodeModelEmitter.transform(BlockEntityRenderLogic.spawnerTransform(90.0f, 0.5f, 0.5f), 1.0f, 0.0f, 0.0f)
        assertClose(-0.53125f, turned.z, 0.0001f)
    }

    fun `crumbling decal`() {
        val north = floatArrayOf(1.0f, 0.0f, 0.25f, 0.0f, 0.0f, 0.25f, 0.0f, 1.0f, 0.25f, 1.0f, 1.0f, 0.25f)
        assertEquals(BlockEntityRenderLogic.decalUVs(north).toList(), listOf(1.0f, 1.0f, 0.0f, 1.0f, 0.0f, 0.0f, 1.0f, 0.0f))
        val tall = floatArrayOf(0.0f, 0.0f, 0.5f, 0.0f, 2.0f, 0.5f, 1.0f, 2.0f, 0.5f, 1.0f, 0.0f, 0.5f)
        for (value in BlockEntityRenderLogic.decalUVs(tall)) assertTrue(value in 0.0f..1.0f)
    }

    fun `packed light`() {
        assertEquals(BlockEntityRenderLogic.packedLight(org.libreblock.data.world.chunk.light.types.LightLevel(7, 15)), 15728752)
        assertEquals(BlockEntityRenderLogic.packedLight(org.libreblock.data.world.chunk.light.types.LightLevel(0, 15)), 15728640)
        assertEquals(BlockEntityRenderLogic.combineLight(BlockEntityRenderLogic.packedLight(org.libreblock.data.world.chunk.light.types.LightLevel(15, 0)), BlockEntityRenderLogic.packedLight(org.libreblock.data.world.chunk.light.types.LightLevel(0, 15))), 15728880)
    }

    fun `block display light uses the state emission`() {
        fun light(block: Int, sky: Int, state: BlockState) = BlockEntityRenderLogic.packedLight(BlockStateForms.light(org.libreblock.data.world.chunk.light.types.LightLevel(block, sky), state))
        assertEquals(light(3, 15, state("enchanting_table")), 15728752)
        assertEquals(light(0, 10, state("conduit")), 10486000)
        assertEquals(light(0, 10, state("chest")), 10485760)
        assertEquals(light(0, 0, state("magma_block")), 15728880)
    }

    fun `block display end portal and gateway`() {
        val portal = BlockStateForms.endCube(state("end_portal"))!!
        val down = BlockEntityRenderLogic.END_CUBE_FACES[Directions.DOWN]!!
        assertEquals(CodeModelEmitter.transform(portal, down[0], down[1], down[2]), Vec3f(0.0f, 0.375f, 1.0f))
        val north = BlockEntityRenderLogic.END_CUBE_FACES[Directions.NORTH]!!
        assertEquals(CodeModelEmitter.transform(portal, north[0], north[1], north[2]), Vec3f(1.0f, 0.75f, 0.0f))
        assertEquals(BlockEntityRenderLogic.END_CUBE_FACES.size, 6)
        val gateway = BlockStateForms.endCube(state("end_gateway"))!!
        assertEquals(CodeModelEmitter.transform(gateway, 1.0f, 1.0f, 1.0f), Vec3f(1.0f))
        assertNull(BlockStateForms.endCube(state("stone")))
    }

    fun `campfire item seed`() {
        val position = BlockPosition(1, 2, 3)
        assertEquals(12292, BlockEntityRenderLogic.campfireSeed(position, 2))
        assertEquals(BlockEntityRenderLogic.campfireSeed(BlockPosition(-1, -1, -1), 0), -1)
    }

    fun `block state model seed 42`() {
        assertEquals(42, BlockStateForms.MODEL_SEED)
        assertEquals(130, BlockStateForms.modelRandom().nextInt(1000))
    }

    fun `skull crumbling texture, overlay and z offset`() {
        val steve = ResourceLocation.of("minecraft:textures/entity/player/slim/steve.png")
        assertEquals(steve, SkullBlockEntityRenderer.crumblingTexture("player", null))
        assertEquals(ResourceLocation.of("minecraft:textures/entity/player/slim/ari.png"), SkullBlockEntityRenderer.crumblingTexture("player", mapOf("id" to intArrayOf(0, 0, 0, 1))))
        assertEquals(ResourceLocation.of("minecraft:textures/entity/custom.png"), SkullBlockEntityRenderer.crumblingTexture("player", mapOf("texture" to "minecraft:entity/custom")))
        assertTrue(SkullBlockEntityRenderer.usesZOffset("skeleton", true))
        assertTrue(!SkullBlockEntityRenderer.usesZOffset("player", true))
        assertTrue(SkullBlockEntityRenderer.usesZOffset("player", false))
        assertEquals(655360, BlockStateForms.overlay(state("skeleton_skull"), 655375))
        assertEquals(655375, BlockStateForms.overlay(state("chest"), 655375))
        assertTrue(BlockStateForms.zOffset(state("zombie_wall_head")))
        assertTrue(!BlockStateForms.zOffset(state("player_head")))
    }
    fun `end cube item effect`() {
        val portal = SpecialItemModels.create("end_cube", mapOf("effect" to "portal"), ItemComponents.EMPTY, null)
        val gateway = SpecialItemModels.create("end_cube", mapOf("effect" to "gateway"), ItemComponents.EMPTY, null)
        assertEquals(portal, SpecialModel.EndCube(EndCubeEffect.PORTAL))
        assertEquals(gateway, SpecialModel.EndCube(EndCubeEffect.GATEWAY))
        assertTrue(portal != gateway)
        assertNull(SpecialItemModels.create("end_cube", mapOf("effect" to "other"), ItemComponents.EMPTY, null))
        assertNull(SpecialItemModels.create("end_cube", emptyMap(), ItemComponents.EMPTY, null))
        assertEquals(EndCubeEffect.PORTAL.layers, 15)
        assertEquals(EndCubeEffect.GATEWAY.layers, 16)
        assertEquals(SpecialItemModels.textures("end_cube", mapOf("effect" to "portal")), listOf(EndCubeRenderer.SKY, EndCubeRenderer.PORTAL))
    }

    fun `special model pattern submissions`() {
        val banner = SpecialModel.Banner(false, DyeColors.WHITE, listOf("minecraft:creeper" to DyeColors.RED)).submissions()
        assertEquals(4, banner.size)
        val shield = SpecialModel.Shield(DyeColors.WHITE, listOf("minecraft:creeper" to DyeColors.RED)).submissions()
        assertEquals(3, shield.size)
        assertEquals(1, SpecialModel.Chest(ChestTypes.SINGLE, "entity/chest/normal").submissions().size)
    }
}
