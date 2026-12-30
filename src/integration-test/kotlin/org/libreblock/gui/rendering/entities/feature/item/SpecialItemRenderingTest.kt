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

package org.libreblock.gui.rendering.entities.feature.item

import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.kmath.mat.mat4.f.Mat4f
import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kmath.vec.vec4.f.Vec4f
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.data.colors.DyeColors
import org.libreblock.data.container.stack.ItemComponents
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.direction.Directions
import org.libreblock.data.entities.block.BellBlockEntity
import org.libreblock.data.entities.block.BlockEntity
import org.libreblock.data.entities.block.CampfireBlockEntity
import org.libreblock.data.entities.block.ConduitBlockEntity
import org.libreblock.data.entities.block.DecoratedPotBlockEntity
import org.libreblock.data.entities.block.EnchantingTableBlockEntity
import org.libreblock.data.entities.entities.decoration.ItemFrame
import org.libreblock.data.entities.entities.player.Arms
import org.libreblock.data.entities.entities.player.Hands
import org.libreblock.data.entities.entities.player.properties.textures.metadata.SkinModel
import org.libreblock.data.registries.blocks.properties.ChestTypes
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.item.items.Item
import org.libreblock.data.registries.registries.Registries
import org.libreblock.data.world.chunk.light.types.LightLevel
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.camera.CameraUtil
import org.libreblock.gui.rendering.camera.arm.ArmRenderer
import org.libreblock.gui.rendering.camera.arm.FirstPersonItemShader
import org.libreblock.gui.rendering.camera.view.person.FirstPersonView
import org.libreblock.gui.rendering.chunk.entities.BlockEntityRenderSystem
import org.libreblock.gui.rendering.chunk.entities.model.BlockEntityModelRegistry
import org.libreblock.gui.rendering.chunk.entities.model.BlockEntityRenderLogic
import org.libreblock.gui.rendering.chunk.entities.model.BlockStateForms
import org.libreblock.gui.rendering.chunk.entities.model.EndCubeEffect
import org.libreblock.gui.rendering.chunk.entities.model.SpecialModel
import org.libreblock.gui.rendering.chunk.entities.renderer.MeshBlockEntityRenderer
import org.libreblock.gui.rendering.chunk.entities.renderer.bell.BellBlockEntityRenderer
import org.libreblock.gui.rendering.chunk.entities.renderer.book.EnchantingTableBookRenderer
import org.libreblock.gui.rendering.chunk.entities.renderer.conduit.ConduitBlockEntityRenderer
import org.libreblock.gui.rendering.chunk.entities.renderer.end.EndCubeRenderer
import org.libreblock.gui.rendering.chunk.entities.renderer.pot.DecoratedPotBlockEntityRenderer
import org.libreblock.gui.rendering.chunk.entities.renderer.skull.ProfileSkins
import org.libreblock.gui.rendering.entities.EntitiesRenderer
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil.create
import org.libreblock.gui.rendering.entities.feature.DrawableEntityRenderFeature
import org.libreblock.gui.rendering.entities.feature.block.BlockFeature
import org.libreblock.gui.rendering.entities.feature.mesh.MeshedFeature
import org.libreblock.gui.rendering.entities.renderer.decoration.ItemFrameRenderer
import org.libreblock.gui.rendering.entities.visibility.EntityLayer
import org.libreblock.gui.rendering.models.block.state.baked.BakedModel
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.data.text.formatting.color.RGBArray
import org.libreblock.gui.rendering.chunk.mesh.BlockVertexConsumer
import org.libreblock.gui.rendering.entities.feature.block.BlockMeshBuilder
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.light.ao.AmbientOcclusionUtil
import org.libreblock.gui.rendering.models.item.DisplayContext
import org.libreblock.gui.rendering.models.item.ItemRender
import org.libreblock.gui.rendering.models.item.ItemStackDrawer
import org.libreblock.gui.rendering.models.item.ItemModelResolver
import org.libreblock.gui.rendering.models.item.ItemRenderState
import org.libreblock.gui.rendering.models.loader.SkeletalLoader
import org.libreblock.gui.rendering.models.raw.display.DisplayPositions
import org.libreblock.gui.rendering.skeletal.baked.BakedSkeletalModel
import org.libreblock.gui.rendering.skeletal.baked.BakedSkeletalTransform
import org.libreblock.gui.rendering.skeletal.instance.SkeletalInstance
import org.libreblock.gui.rendering.system.base.BlendingFunctions
import org.libreblock.gui.rendering.shader.pack.PackBackendFake
import org.libreblock.gui.rendering.shader.pack.PackBackendFake.Companion.packFrame
import org.libreblock.gui.rendering.shader.pack.PackBatch
import org.libreblock.gui.rendering.shader.pack.PackPart
import org.libreblock.gui.rendering.shader.pack.PackProgram
import org.libreblock.gui.rendering.shader.pack.PackSampled
import org.libreblock.gui.rendering.shader.pack.PackVertices
import org.libreblock.gui.rendering.shader.pack.model.PackModels
import org.libreblock.gui.rendering.system.base.settings.RenderSettings
import org.libreblock.gui.rendering.system.base.texture.dynamic.DynamicTextureState
import org.libreblock.gui.rendering.system.base.texture.skin.ExpiringCache
import org.libreblock.gui.rendering.system.base.texture.skin.PlayerSkin
import org.libreblock.gui.rendering.system.dummy.DummyRenderSystem
import org.libreblock.gui.rendering.system.dummy.buffer.DummyVertexBuffer
import org.libreblock.gui.rendering.system.dummy.shader.DummyNativeShader
import org.libreblock.gui.rendering.system.dummy.texture.DummyDynamicTexture
import org.libreblock.gui.rendering.textures.TextureTestUtil.png
import org.libreblock.gui.rendering.textures.TextureTestUtil.prepare
import org.libreblock.gui.rendering.textures.TextureTestUtil.upload
import org.libreblock.gui.rendering.tint.TintManager
import org.libreblock.gui.rendering.system.base.texture.texture.Texture
import org.libreblock.gui.rendering.util.mesh.Mesh
import org.libreblock.gui.rendering.util.mesh.uv.array.PackedUVArray
import org.libreblock.gui.rendering.util.mesh.integrated.PositionOnlyMeshStruct
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNotEquals
import org.testng.Assert.assertNotNull
import org.testng.Assert.assertNull
import org.testng.Assert.assertSame
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.util.concurrent.CompletableFuture
import kotlin.time.Duration

@Test(groups = ["rendering"])
class SpecialItemRenderingTest {
    private class DummyItem(name: String) : Item(minecraft(name))

    private val eye = Vec3d(10.0, 64.0, -5.0)

    private fun create(): EntitiesRenderer {
        val entities = EntityRendererTestUtil.create()
        val context = entities.context
        val white = png(16, 16, -1)
        val skeleton = ResourceLocation.of("minecraft:textures/entity/skeleton/skeleton.png")
        val steve = ResourceLocation.of("minecraft:textures/entity/player/slim/steve.png")
        val bell = ResourceLocation.of("minecraft:textures/entity/bell/bell_body.png")
        context.prepare(mapOf(
            minecraft("textures/item/apple.png") to white,
            minecraft("models/item/apple.json") to """{"parent":"builtin/generated","textures":{"layer0":"minecraft:item/apple"}}""".toByteArray(),
            minecraft("items/head.json") to """{"model":{"type":"minecraft:special","base":"minecraft:item/apple","model":{"type":"minecraft:head","kind":"skeleton","texture":"minecraft:skeleton/skeleton"}}}""".toByteArray(),
            minecraft("items/player_head.json") to """{"model":{"type":"minecraft:special","base":"minecraft:item/apple","model":{"type":"minecraft:player_head"}}}""".toByteArray(),
            minecraft("items/bell.json") to """{"model":{"type":"minecraft:special","base":"minecraft:item/apple","model":{"type":"minecraft:bell"}}}""".toByteArray(),
            minecraft("items/empty.json") to """{"model":{"type":"minecraft:empty"}}""".toByteArray(),
            skeleton to white,
            steve to white,
            bell to white,
        ), mutableMapOf())
        val models = context.models.item.models
        models.load(context.requireSession().assets, listOf(minecraft("head"), minecraft("player_head"), minecraft("bell"), minecraft("empty")))
        context.textures.static.create(steve)
        context.textures.static.create(bell)
        context.upload()
        models.bake()
        context::thread.forceSet(Thread.currentThread())
        (context.camera.view.view as FirstPersonView).eyePosition = eye
        return entities
    }

    private fun stack(name: String) = ItemStack(DummyItem(name))

    private fun assertMatrix(actual: Mat4f, expected: Mat4f) {
        for (row in 0 until 4) for (column in 0 until 4) assertEquals(actual[row, column], expected[row, column], 1.0E-5f, "$row $column")
    }

    private fun worldLayered(context: RenderContext, matrix: Mat4f): Mat4f {
        val camera = context.camera
        return MMat4f(CameraUtil.layering(1.0f, Vec3f(camera.view.view.eyePosition - camera.offset.offset))).apply { this *= matrix }.unsafe
    }

    private fun firstPersonLayered(matrix: Mat4f): Mat4f = MMat4f(CameraUtil.layering(1.0f, perspective = true)).apply { this *= matrix }.unsafe

    private fun drawCapture(context: RenderContext, draw: () -> Unit): Pair<Mat4f, RenderSettings> {
        val system = context.system as DummyRenderSystem
        var result: Pair<Mat4f, RenderSettings>? = null
        system.onDraw = {
            when (val shader = system.shader.shader) {
                is ItemShader -> result = shader.matrix to system.settings
                is FirstPersonItemShader -> result = shader.matrix to system.settings
                else -> Unit
            }
        }
        try {
            draw()
        } finally {
            system.onDraw = null
        }
        return result ?: error("No item draw")
    }

    fun `player head identity changes when the profile skin loads`() {
        val entities = create()
        val models = entities.context.models.item.models
        val profile = mapOf("name" to "special-item-rendering-test-profile")
        val skin = DummyDynamicTexture(profile)
        @Suppress("UNCHECKED_CAST")
        val cache = ProfileSkins::class.java.getDeclaredField("cache").apply { isAccessible = true }.get(ProfileSkins) as ExpiringCache<Any, CompletableFuture<PlayerSkin?>?>
        cache.getOrPut(profile) { CompletableFuture.completedFuture(PlayerSkin(skin, null, null, SkinModel.WIDE, false)) }
        val stack = ItemStack(DummyItem("player_head"), components = ItemComponents(mapOf(minecraft("profile") to profile)))
        fun resolve() = ItemModelResolver.resolve(stack, DisplayContext.GROUND, null, null, 0, models)
        val waiting = resolve()
        skin.state = DynamicTextureState.LOADED
        assertNotEquals(resolve().identity, waiting.identity)
    }

    fun `an item with an empty model has no mesh`() {
        val entities = create()
        val feature = ItemFeature(entities.create(ItemFrame), stack("bell"), DisplayPositions.GROUND)
        fun mesh(): Any? {
            feature.update(Duration.ZERO)
            return MeshedFeature::class.java.getDeclaredField("mesh").apply { isAccessible = true }.get(feature)
        }
        assertNotNull(mesh())
        feature.stack = stack("empty")
        assertNull(mesh())
        feature.stack = stack("bell")
        assertNotNull(mesh())
    }

    fun `special item models cull by their render type`() {
        val models = listOf(
            SpecialModel.Chest(ChestTypes.SINGLE, "entity/chest/normal") to true,
            SpecialModel.Shulker("entity/shulker/shulker") to false,
            SpecialModel.Head("skeleton") to false,
            SpecialModel.PlayerHead(ResourceLocation.of("minecraft:textures/entity/player/slim/steve.png")) to false,
            SpecialModel.Banner(false, DyeColors.WHITE) to true,
            SpecialModel.Bell to true,
            SpecialModel.Book(0.0f, 0.0f, 0.0f) to true,
            SpecialModel.Conduit to true,
            SpecialModel.Pot() to true,
            SpecialModel.Golem("standing", ResourceLocation.of("minecraft:textures/entity/copper_golem/copper_golem.png")) to false,
            SpecialModel.Shield(null) to true,
            SpecialModel.Trident to true,
            SpecialModel.EndCube(EndCubeEffect.PORTAL) to true,
        )
        for ((model, culled) in models) {
            val state = ItemRenderState(DisplayContext.GROUND).apply {
                layers += ItemRenderState.Layer(special = minecraft("special"), specialModel = model)
            }
            assertEquals(ItemFeature.culled(state), culled, model.toString())
        }
    }

    private fun ItemFrame.setItem(value: ItemStack?) {
        var registries: Registries? = session.registries
        while (registries != null) {
            registries.entityDataIndexMap.entries.firstOrNull { "ITEM_FRAME_ITEM" in it.key.names }?.let {
                data.set(it.value, value)
                return
            }
            registries = registries.parent
        }
        error("No ITEM_FRAME_ITEM data")
    }

    private fun frameDraw(entities: EntitiesRenderer, stack: ItemStack): Pair<Mat4f, RenderSettings> {
        val renderer = entities.create(ItemFrame) as ItemFrameRenderer<*>
        renderer.entity._id = 0
        renderer.entity.setItem(stack)
        renderer.matrix.set(MMat4f().apply {
            translateAssign(1.0f, 2.0f, 3.0f)
            rotateYAssign(0.5f)
            scaleAssign(0.5f)
        }.unsafe)
        val feature = ItemFrameRenderer::class.java.getDeclaredField("frameFeature").apply { isAccessible = true }.get(renderer) as DrawableEntityRenderFeature
        feature.update(Duration.ZERO)
        return drawCapture(entities.context) { feature.draw() }
    }

    fun `framed head items apply z offset layering`() {
        val entities = create()
        val head = frameDraw(entities, stack("head"))
        val playerHead = frameDraw(entities, stack("player_head"))
        assertMatrix(head.first, worldLayered(entities.context, playerHead.first))
    }

    private class MeshRenderer(context: RenderContext, entity: BlockEntity) : MeshBlockEntityRenderer<BlockEntity>(entity, context) {
        override fun draw(system: BlockEntityRenderSystem) = Unit
        fun resolve(stack: ItemStack) = item("item", stack, DisplayPositions.GROUND)
        fun render(item: MeshBlockEntityRenderer.ItemMesh, matrix: Mat4f) = drawItem(item, matrix, LightLevel.MAX)
    }

    private fun meshDraw(entities: EntitiesRenderer, stack: ItemStack, matrix: MMat4f): Pair<Mat4f, RenderSettings> {
        val session = entities.session
        val state = session.registries.block[minecraft("campfire")]!!.states.default
        val renderer = MeshRenderer(entities.context, CampfireBlockEntity(session, BlockPosition(0, 0, 0), state))
        val item = renderer.resolve(stack) ?: error("No item mesh")
        return drawCapture(entities.context) { renderer.render(item, matrix.unsafe) }
    }

    fun `mesh block entity head items layer and cull`() {
        val entities = create()
        val matrix = MMat4f().apply {
            translateAssign(1.0f, 2.0f, 3.0f)
            rotateYAssign(0.4f)
            scaleAssign(0.5f)
        }
        val head = meshDraw(entities, stack("head"), matrix)
        val playerHead = meshDraw(entities, stack("player_head"), matrix)
        assertMatrix(head.first, worldLayered(entities.context, playerHead.first))
        assertTrue(meshDraw(entities, stack("bell"), matrix).second.faceCulling)
        assertFalse(head.second.faceCulling)
    }

    private fun armDraw(entities: EntitiesRenderer, stack: ItemStack, matrix: MMat4f): Pair<Mat4f, RenderSettings> {
        return drawCapture(entities.context) { arm(entities, stack, matrix) }
    }

    private fun arm(entities: EntitiesRenderer, stack: ItemStack, matrix: MMat4f) {
        val context = entities.context
        val method = ArmRenderer::class.java.declaredMethods.single { it.name.startsWith("drawItem") && it.parameterCount == 7 }.apply { isAccessible = true }
        method.invoke(ArmRenderer(context), context.requireSession().player, Hands.MAIN, Arms.RIGHT, stack, matrix._0, Mat4f.EMPTY._0, LightLevel.MAX.raw)
    }

    fun `first person head items layer and cull`() {
        val entities = create()
        val matrix = MMat4f().apply {
            translateAssign(1.0f, 2.0f, 3.0f)
            rotateYAssign(0.4f)
            scaleAssign(0.5f)
        }
        val head = armDraw(entities, stack("head"), matrix)
        val playerHead = armDraw(entities, stack("player_head"), matrix)
        assertMatrix(head.first, firstPersonLayered(playerHead.first))
        assertTrue(armDraw(entities, stack("bell"), matrix).second.faceCulling)
        assertFalse(head.second.faceCulling)
    }

    fun `blended items cover what is below them by their alpha`() {
        val entities = create()
        val stack = stack("player_head")
        for ((_, settings) in listOf(armDraw(entities, stack, MMat4f()), meshDraw(entities, stack, MMat4f()))) {
            assertTrue(settings.blending)
            assertEquals(settings.sourceRGB, BlendingFunctions.SOURCE_ALPHA)
            assertEquals(settings.destinationRGB, BlendingFunctions.ONE_MINUS_SOURCE_ALPHA)
        }
    }

    private fun Any.field(name: String): Any? {
        var type: Class<*>? = javaClass
        while (type != null) {
            try {
                return type.getDeclaredField(name).apply { isAccessible = true }.get(this)
            } catch (_: NoSuchFieldException) {
                type = type.superclass
            }
        }
        error("No field $name on $javaClass")
    }

    private data class SolidDraw(val settings: RenderSettings, val cutout: Float, val perFace: Boolean)

    private fun RenderContext.bakeSkeletal(names: List<ResourceLocation>) {
        val baked = SkeletalLoader::class.java.getDeclaredField("baked").apply { isAccessible = true }.get(models.skeletal) as MutableMap<ResourceLocation, BakedSkeletalModel>
        for (name in names) {
            val mesh = Mesh(DummyVertexBuffer(system as DummyRenderSystem, PositionOnlyMeshStruct)).apply { load() }
            baked[name] = BakedSkeletalModel(mesh, BakedSkeletalTransform(0, Vec3f.EMPTY, emptyMap()), 1, emptyMap())
        }
    }

    private fun skeletalDraws(context: RenderContext, draw: () -> Unit): List<SolidDraw> {
        val system = context.system as DummyRenderSystem
        val shader = context.skeletal.lightmapShader
        val draws = ArrayList<SolidDraw>()
        system.onDraw = { draws += SolidDraw(system.settings, shader.cutout, shader.perFaceLight) }
        try {
            draw()
        } finally {
            system.onDraw = null
        }
        return draws
    }

    private fun assertSolid(draws: List<SolidDraw>, count: Int) {
        assertEquals(draws.size, count)
        for (draw in draws) {
            assertEquals(draw.settings, RenderSettings())
            assertEquals(draw.cutout, 0.0f)
            assertFalse(draw.perFace)
        }
    }

    fun `solid special block entity models use entity solid rendering`() {
        val context = EntityRendererTestUtil.createContext()
        context::thread.forceSet(Thread.currentThread())
        val session = context.requireSession()
        val sideNames = BlockEntityRenderLogic.POT_SIDES.map { BlockEntityModelRegistry.potSide(null, it) }
        context.bakeSkeletal(listOf(
            BlockEntityModelRegistry.bell(),
            BlockEntityModelRegistry.book(),
            BlockEntityModelRegistry.conduitShell(),
            BlockEntityModelRegistry.conduitCage(),
            BlockEntityModelRegistry.conduitWind(false),
            BlockEntityModelRegistry.conduitWind(true),
            BlockEntityModelRegistry.conduitEye(true),
            BlockEntityModelRegistry.conduitEye(false),
            BlockEntityModelRegistry.potBase(),
        ) + sideNames)

        val bell = BellBlockEntity(session, BlockPosition(0, 0, 0), session.registries.block[minecraft("bell")]!!.states.default)
        val bellRenderer = BellBlockEntityRenderer(bell, context).apply { load() }
        assertSolid(skeletalDraws(context) { bellRenderer.draw() }, 1)

        val table = EnchantingTableBlockEntity(session, BlockPosition(0, 0, 0), session.registries.block[minecraft("enchanting_table")]!!.states.default)
        val bookRenderer = EnchantingTableBookRenderer(table, context)
        (bookRenderer.field("instance") as SkeletalInstance).load()
        assertSolid(skeletalDraws(context) { bookRenderer.draw() }, 1)

        val conduit = ConduitBlockEntity(session, BlockPosition(0, 0, 0), session.registries.block[minecraft("conduit")]!!.states.default)
        val conduitRenderer = ConduitBlockEntityRenderer(conduit, context)
        (conduitRenderer.field("shell")!!.field("instance") as SkeletalInstance).load()
        assertSolid(skeletalDraws(context) { conduitRenderer.draw() }, 1)

        val pot = DecoratedPotBlockEntity(session, BlockPosition(0, 0, 0), session.registries.block[minecraft("decorated_pot")]!!.states.default)
        val potRenderer = DecoratedPotBlockEntityRenderer(pot, context)
        (potRenderer.field("base")!!.field("instance") as SkeletalInstance).load()
        val side = DecoratedPotBlockEntityRenderer::class.java.getDeclaredMethod("side", Int::class.javaPrimitiveType, ResourceLocation::class.java).apply { isAccessible = true }
        for ((index, name) in sideNames.withIndex()) (side.invoke(potRenderer, index, name)!!.field("instance") as SkeletalInstance).load()
        assertSolid(skeletalDraws(context) { potRenderer.draw() }, 5)
    }

    fun `world item shader binds a white color modulator for the patterned shield glint`() {
        val shader = EntityRendererTestUtil.create().features.block.item
        shader.load()
        assertEquals((shader.native as DummyNativeShader).vec4s["uColorModulator"], Vec4f(1.0f, 1.0f, 1.0f, 1.0f))
    }

    /** Counts the ids as the real one does */
    private class PackBackend : PackBackendFake() {
        private val used = IntArray(PackBatch.entries.size)
        val parts = ArrayList<Pair<PackBatch, Int>>()
        var fails = false
        var draws = 0

        private fun id(vertices: Int, stride: Int): Int {
            val first = (used[batch.ordinal] + stride - 1) / stride
            used[batch.ordinal] = (first + vertices) * stride
            return first
        }

        override fun skip(vertices: Int, stride: Int) { id(vertices, stride) }
        override fun upload(vertices: List<PackVertices>) = vertices.map { PackPart(0, id(it.quads * 4, it.stride), it.quads).also { part -> parts += Pair(batch, part.id) } }
        override fun draw(program: PackProgram, texture: PackSampled?, part: PackPart, order: IntArray?, start: Int, quads: Int, others: Map<String, PackSampled>): Boolean {
            draws++
            return !fails
        }
    }

    private fun RenderContext.pack() = PackBackend().also { backend -> packModels = PackModels(this, backend, packFrame(backend)) { PackBackendFake.Program(it) } }

    /** [quads] quads with [texture] */
    private class QuadModel(val texture: Texture, val quads: Int) : ItemRender {
        override fun render(gui: GUIRenderer, offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?, size: Vec2f, stack: ItemStack, tints: RGBArray?) = Unit
        override fun render(offset: Vec3f, consumer: BlockVertexConsumer, stack: ItemStack, tints: RGBArray?) = repeat(quads) { consumer.addQuad(offset, FloatArray(12) { it.toFloat() }, PackedUVArray(FloatArray(4)), texture, 0xFF, ChatColors.WHITE.rgb(), AmbientOcclusionUtil.EMPTY) }
    }

    /** What the client's own shader draws of [stack] on the ground, or in the hand */
    private fun stock(entities: EntitiesRenderer, stack: ItemStack, hand: Boolean): Int {
        val system = entities.context.system as DummyRenderSystem
        val feature = if (hand) null else ItemFeature(entities.create(ItemFrame), stack, DisplayPositions.GROUND).apply { update(Duration.ZERO); prepare() }
        var draws = 0
        system.onDraw = { draws++ }
        try {
            if (feature != null) feature.draw() else arm(entities, stack, MMat4f())
        } finally {
            system.onDraw = null
        }
        return draws
    }

    /** rendering/pack-shaders: things in one batch share a buffer, whoever draws them */
    fun `the ids of a resource pack's shaders go on behind an item that the client draws without its models`() {
        for (hand in listOf(false, true)) {
            val entities = create()
            val context = entities.context
            context::tints.forceSet(TintManager(context))
            @Suppress("UNCHECKED_CAST")
            (context.models.item.models.field("definitions") as MutableMap<ResourceLocation, *>).clear()
            val backend = context.pack()
            val texture = context.textures.static[ResourceLocation.of("minecraft:textures/entity/bell/bell_body.png")]!!
            val stack = stack("apple").apply { item.model = QuadModel(texture, 3) }
            assertEquals(stock(entities, stack, hand), 1)
            assertEquals(backend.draws, 0)
            val mesh = BlockMeshBuilder(context).also { QuadModel(texture, 1).render(Vec3f.EMPTY, it, stack, null) }.bake()
            assertTrue(ItemStackDrawer.drawPack(context, mesh, Mat4f(), Mat4f(), LightLevel.MAX, blending = false, culled = false, hand = if (hand) Mat4f() else null))
            assertEquals(backend.parts, listOf(Pair(if (hand) PackBatch.HAND else PackBatch.WORLD, 3 * 4)))
        }
    }

    fun `an item whose first draw with a resource pack fails is drawn once by the client`() {
        for (hand in listOf(false, true)) for (fails in listOf(false, true)) {
            val entities = create()
            val backend = entities.context.pack()
            backend.fails = fails
            assertEquals(stock(entities, stack("bell"), hand), if (fails) 1 else 0, "hand: $hand, fails: $fails")
            if (fails) assertEquals(backend.draws, 1) else assertTrue(backend.draws > 0)
        }
    }

    fun `block state forms propagate special model culling`() {
        val renderer = EntityRendererTestUtil.create().create(ItemFrame)
        val session = renderer.entity.session
        fun state(name: String) = session.registries.block[minecraft(name)]!!.states.default
        for (name in listOf("chest", "ender_chest", "white_banner", "bell", "enchanting_table", "conduit", "decorated_pot", "end_portal", "end_gateway")) {
            assertTrue(BlockFeature(renderer, state(name)).settings.faceCulling, name)
        }
        for (name in listOf("shulker_box", "white_shulker_box", "skeleton_skull", "skeleton_wall_skull", "player_head", "player_wall_head")) {
            assertFalse(BlockFeature(renderer, state(name)).settings.faceCulling, name)
        }
        assertTrue(BlockStateForms.culled(state("end_portal")) == true)
        assertTrue(BlockStateForms.culled(state("end_gateway")) == true)
        assertTrue(BlockStateForms.culled(state("stone")) == null)
        assertSame(BlockFeature(renderer, state("stone")).settings, EntityLayer.Opaque.settings)
        assertSame(BlockFeature(renderer, null).settings, EntityLayer.Opaque.settings)
        val feature = BlockFeature(renderer, state("chest"))
        assertTrue(feature.settings.faceCulling)
        feature.state = state("shulker_box")
        assertFalse(feature.settings.faceCulling)
    }

    fun `end gateway block display draws its cube without a mesh`() {
        val entities = EntityRendererTestUtil.create()
        val context = entities.context
        val textures = listOf(EndCubeRenderer.SKY, EndCubeRenderer.PORTAL)
        context.prepare(textures.associateWith { png(16, 16, -1) }, mutableMapOf())
        textures.forEach { context.textures.static.create(it) }
        context.upload()
        context::thread.forceSet(Thread.currentThread())
        context::tints.forceSet(TintManager(context))
        val renderer = entities.create(ItemFrame)
        val state = renderer.entity.session.registries.block[minecraft("end_gateway")]!!.states.default
        val previous = state.model
        state.model = BakedModel(Array(Directions.SIZE) { emptyArray() }, arrayOfNulls(Directions.SIZE), null, null)
        val system = context.system as DummyRenderSystem
        var draws = 0
        try {
            val feature = BlockFeature(renderer, state)
            feature.update(Duration.ZERO)
            assertNull(feature.field("mesh"))
            system.onDraw = { draws++ }
            feature.prepare()
            feature.draw()
        } finally {
            system.onDraw = null
            state.model = previous
        }
        assertEquals(draws, 1)
    }
}
