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

package org.libreblock.client

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec2.i.Vec2i
import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.cast.CastUtil.unsafeCast
import de.bixilon.kutil.latch.AbstractLatch
import de.bixilon.kutil.latch.SimpleLatch
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import kotlin.io.path.div
import org.libreblock.LibreBlockSIT
import org.libreblock.assets.AssetsLoader
import org.libreblock.assets.AssetsManager
import org.libreblock.assets.MemoryAssetsManager
import org.libreblock.assets.multi.PriorityAssetsManager
import org.libreblock.assets.pack.DefinitionAssets
import org.libreblock.assets.pack.DirectoryPackResources
import org.libreblock.assets.pack.Pack
import org.libreblock.assets.pack.PackMemoryError
import org.libreblock.assets.pack.PackPosition
import org.libreblock.assets.pack.PackReloads
import org.libreblock.assets.pack.PackSource
import org.libreblock.assets.pack.PackSources
import org.libreblock.assets.pack.PackStackAssetsManager
import org.libreblock.assets.session.packRevision
import org.libreblock.client.resourcepack.PackService
import org.libreblock.config.profile.ProfileTestUtil.createProfiles
import org.libreblock.data.container.equipment.EquipmentSlots
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.direction.Directions
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.entities.decoration.ItemFrame
import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.data.registries.blocks.TestBlocks.TestBlock
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.data.world.view.WorldView
import org.libreblock.gui.rendering.entities.EntitiesRenderer
import org.libreblock.gui.rendering.entities.feature.OutlinedMeshFeature
import org.libreblock.gui.rendering.entities.feature.block.BlockMeshBuilder
import org.libreblock.gui.rendering.entities.feature.item.ItemFeature
import org.libreblock.gui.rendering.entities.feature.mesh.SharedMeshes
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.Rendering
import org.libreblock.gui.rendering.chunk.ChunkRenderer
import org.libreblock.gui.rendering.chunk.entities.model.BlockEntityModelRegistry
import org.libreblock.gui.rendering.chunk.mesh.TerrainPacking
import org.libreblock.gui.rendering.chunk.mesh.cache.ChunkMeshCache
import org.libreblock.gui.rendering.chunk.mesh.types.ChunkMeshTypes
import org.libreblock.gui.rendering.entities.factory.DefaultEntityModels
import org.libreblock.gui.rendering.entities.renderer.decoration.ItemFrameRenderer
import org.libreblock.gui.rendering.entities.renderer.living.humanoid.HumanoidArmor
import org.libreblock.gui.rendering.entities.renderer.living.mount.MountEquipment
import org.libreblock.gui.rendering.entities.renderer.living.quadruped.FarmSkins
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenText
import org.libreblock.gui.rendering.gui.mesh.DummyGuiVertexConsumer
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.GuiBlend
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.models.block.state.DirectBlockModel
import org.libreblock.gui.rendering.models.block.state.baked.BakedModel
import org.libreblock.gui.rendering.models.item.DisplayContext
import org.libreblock.gui.rendering.models.item.EntityItemOwner
import org.libreblock.gui.rendering.models.item.FlatItemRender
import org.libreblock.gui.rendering.models.item.ItemStackDrawer
import org.libreblock.gui.rendering.models.item.special.SpecialItemRender
import org.libreblock.gui.rendering.models.loader.ModelTextureProblems
import org.libreblock.gui.rendering.models.loader.legacy.ModelChooser
import org.libreblock.gui.rendering.particle.ParticleRenderer
import org.libreblock.gui.rendering.particle.types.BillboardParticle
import org.libreblock.gui.rendering.post.PostEffectManager
import org.libreblock.gui.rendering.prepareReload
import org.libreblock.gui.rendering.reload.ReloadFrames
import org.libreblock.gui.rendering.reload.ResourceReloadManager.ReloadReason
import org.libreblock.gui.rendering.shader.Shader
import org.libreblock.gui.rendering.shader.pack.PackBackendFake
import org.libreblock.gui.rendering.shader.pack.PackShaders
import org.libreblock.gui.rendering.system.base.shader.NativeShader
import org.libreblock.gui.rendering.system.base.texture.loader.SpriteTextureLoader
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTexture
import org.libreblock.gui.rendering.system.base.texture.texture.Texture
import org.libreblock.gui.rendering.system.dummy.buffer.DummyTexelBuffer
import org.libreblock.gui.rendering.system.dummy.buffer.DummyVertexBuffer
import org.libreblock.gui.rendering.system.dummy.shader.DummyNativeShader
import org.libreblock.gui.rendering.system.dummy.shader.DummyShaderManagement
import org.libreblock.gui.rendering.textures.TextureUtil.texture
import org.libreblock.gui.rendering.textures.atlas.TextureAtlasType
import org.libreblock.gui.rendering.util.mesh.Mesh
import org.libreblock.gui.rendering.util.mesh.uv.array.PackedUVArray
import org.libreblock.properties.LibreBlockPropertiesLoader
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.protocol.network.session.play.util.SessionUtil
import org.testng.Assert.*
import org.libreblock.util.KUtil.startInit
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNotEquals
import org.testng.Assert.assertNotNull
import org.testng.Assert.assertNull
import org.testng.Assert.assertSame
import org.testng.Assert.assertTrue
import org.testng.SkipException
import org.testng.annotations.Test
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.FileNotFoundException
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.Path
import java.util.TreeSet
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CountDownLatch
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import javax.imageio.ImageIO

/** data/resource-packs 37, 38 and 40: a live pack reload rebakes block and item models like a cold join of the same stack. */
@Test(groups = ["rendering"], singleThreaded = true)
class ModelPackReloadTest {
    private val position = BlockPosition(1, 2, 3)
    private val postAssets = PostEffectManager::class.java.getDeclaredField("assets").apply { isAccessible = true }
    private val base = listOf("file/base")
    private val changed = base + "file/change"

    /** Installs its default state, then throws while [failures] is positive. */
    private class StagedBlock : TestBlock(libreblock("staged")), ModelChooser {
        val failures = AtomicInteger()
        var baking: () -> Unit = {}

        override fun bakeModel(context: RenderContext, model: DirectBlockModel) {
            baking()
            ModelChooser.fallback(model, this, context)
            if (failures.getAndDecrement() > 0) throw IllegalStateException("staged bake failure")
        }
    }

    private fun pack(root: Path, tint: Boolean, rotated: Boolean = true) {
        Files.createDirectories(root)
        Files.writeString(root / "pack.mcmeta", """{"pack":{"description":"probe","min_format":104,"max_format":104}}""")
        fun json(path: String, text: String, namespace: String = "minecraft") {
            val file = root / "assets/$namespace/$path.json"
            Files.createDirectories(file.parent)
            Files.writeString(file, text)
        }
        fun image(path: String, width: Int, height: Int, color: (Int) -> Int) {
            val file = root / "assets/minecraft/textures/$path.png"
            Files.createDirectories(file.parent)
            val image = BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB)
            for (x in 0 until width) for (y in 0 until height) image.setRGB(x, y, color(x))
            ImageIO.write(image, "png", file.toFile())
        }
        fun guiTransform(yaw: Int) = if (rotated) ""","display":{"gui":{"rotation":[25,$yaw,0],"scale":[0.7,0.7,0.7]}}""" else ""

        if (!tint) {
            json("blockstates/grass_block", """{"variants":{"":{"model":"block/grass_block"}}}""")
            json("models/block/grass_block", """{"parent":"block/probe"}""")
            json("items/grass_block", """{"model":{"type":"minecraft:model","model":"block/grass_block","tints":[{"type":"minecraft:grass","temperature":1.0,"downfall":1.0}]}}""")
            json("items/apple", """{"model":{"type":"minecraft:model","model":"item/apple"}}""")
            json("models/item/apple", """{"parent":"builtin/generated","textures":{"layer0":"item/probe"}${guiTransform(30)}}""")
            json("models/item/stick", """{"textures":{"layer0":"item/probe"}}""")
            json("blockstates/staged", """{"variants":{"":{"model":"minecraft:block/probe"}}}""", "libreblock")
        } else {
            json("items/stick", """{"model":{"type":"minecraft:special","base":"item/stick","model":{"type":"minecraft:shield"}}}""")
            json("items/paper", """{"model":{"type":"minecraft:model","model":"item/apple","tints":[{"type":"minecraft:constant","value":1193046}]}}""")
        }
        val side = if (tint) "blue" else "orange"
        val index = if (tint) ""","tintindex":0""" else ""
        json("models/block/probe", """{"textures":{"top":"block/top","side":"block/$side"}${guiTransform(0)},"elements":[{"from":[0,0,0],"to":[16,16,16],"faces":{"up":{"texture":"#top"$index},"south":{"texture":"#side"}}}]}""")
        image("block/top", 16, 16) { -1 }
        image("block/$side", 16, 16) { if (tint) 0xFF2051FF.toInt() else 0xFFFF8300.toInt() }
        image("colormap/grass", 256, 256) { if (tint) 0x001BFC49 else 0xFFFF2771.toInt() }
        // A changed extent and a transparent stripe change the generated silhouette.
        image("item/probe", 16, if (tint) 8 else 16) { if (!tint) 0xFFFCCC09.toInt() else if (it in 5..10) 0 else 0xFF06FFFF.toInt() }
    }

    private data class Quad(val color: Int, val sprite: Int, val positions: List<Float>, val uv: List<Float>)
    private data class ItemDrawing(val modelFaces: Int, val visible: List<Quad>)
    private data class Sample(val terrain: List<Int>, val grass: ItemDrawing, val apple: ItemDrawing, val paper: Int?, val stick: String?, val staged: Boolean)

    private inner class Scene(val client: Client, val session: PlaySession, val staged: StagedBlock) {
        val context = client.context
        val grass = ItemStack(session.registries.item[minecraft("grass_block")]!!)
        val apple = ItemStack(session.registries.item[minecraft("apple")]!!)
        val paper = ItemStack(session.registries.item[minecraft("paper")]!!)
        val stick = session.registries.item[minecraft("stick")]!!

        fun draw(stack: ItemStack): ItemDrawing {
            val state = context.models.item.models.resolve(stack, DisplayContext.GUI, session.player, 0)
            val quads = ArrayList<Quad>()
            val consumer = object : GuiVertexConsumer by DummyGuiVertexConsumer() {
                override fun addQuad(positions: FloatArray, uv: PackedUVArray, texture: ShaderTexture, tint: RGBAColor, options: GUIVertexOptions?, glintUV: FloatArray?) {
                    val texture = (texture as GuiBlend.Cutout).texture as Texture
                    val sprite = texture.sprite!!
                    assertTrue(texture.uploaded)
                    quads += Quad(tint.argb, sprite.mipChain[0].getRGB(0, 0).rgb, positions.toList(), uv.raw.toList())
                }
            }
            ItemStackDrawer.gui(context, state, stack, Vec2f.EMPTY, Vec2f(16.0f), consumer, null)
            return ItemDrawing(state.layers.sumOf { it.quads.size }, quads)
        }

        private fun terrain(): List<Int> {
            val section = session.world.chunks[position.chunkPosition]!![position.sectionHeight]!!
            val meshes = context.renderer[ChunkRenderer]!!.mesher.mesh(ChunkMeshCache(context), section)!!
            try {
                val mesh = meshes.meshes[ChunkMeshTypes.OPAQUE]!!
                val data = (mesh.buffer as DummyTexelBuffer).data
                return List(mesh.faces) { data[it * TerrainPacking.FACE_INTS + 1] }.sorted()
            } finally {
                meshes.drop()
            }
        }

        fun sample(): Sample {
            var sample: Sample? = null
            client.rendering.runOnRenderThread {
                sample = Sample(terrain(), draw(grass), draw(apple), context.tints.getItemTint(paper)?.get(0)?.rgb, stick.model?.javaClass?.simpleName, staged.states.default.model is BakedModel)
            }
            return sample!!
        }

        fun top() = (session.world[position]!!.model as BakedModel).faces[Directions.UP.ordinal].single().tintIndex
    }

    private fun Scene.assertStack(tinted: Boolean, sample: Sample = sample(), rotated: Boolean = true) {
        assertEquals(top(), if (tinted) 0 else -1)
        assertEquals(sample.terrain, listOf(TerrainPacking.color(0xFFFFFF), TerrainPacking.color(if (tinted) 0x1BFC49 else 0xFFFFFF)).sorted())
        assertEquals(sample.grass.modelFaces, 2)
        val side = if (tinted) 0x2051FF else 0xFF8300
        if (rotated) {
            assertEquals(sample.grass.visible.map { it.sprite }.sorted(), listOf(side, 0xFFFFFF))
            val color = sample.grass.visible.single { it.sprite == 0xFFFFFF }.color
            assertEquals((color shr 8 and 255) > (color shr 16 and 255), tinted, "grass item top tint")
            assertEquals(color ushr 24, 0xFF, "grass item top tint alpha")
        } else {
            assertEquals(sample.grass.visible.single().sprite, side)
        }
        assertEquals(sample.apple.modelFaces, if (tinted) 10 else 6)
        assertEquals(sample.apple.visible.size, if (!rotated) 1 else if (tinted) 5 else 3)
        assertEquals(sample.stick, if (tinted) SpecialItemRender::class.simpleName else FlatItemRender::class.simpleName)
        assertEquals(sample.paper, if (tinted) 0x123456 else null)
    }

    private fun Client.play(ids: List<String>, attach: (PlaySession) -> Unit = ::enterPlay, defaultPack: Pair<AssetsManager, AssetsManager>? = null, test: (Scene) -> Unit) {
        PackService.repository.select(ids)
        val session = createSession(worldSize = 1, light = true)
        session::sessionId.forceSet(UUID.randomUUID())
        session::util.forceSet(SessionUtil(session))
        session.registries.parent = session.version.load(session.profiles.resources, SimpleLatch(0))
        val staged = StagedBlock()
        session.registries.block.add(null, staged)
        session.world::view.forceSet(WorldView(session).apply { viewDistance = 2 })
        val integrated = AssetsLoader.createIntegrated(session.profiles.resources, session.version)
        val packs = if (defaultPack == null) PackStackAssetsManager(integrated, PackService.repository.selected) else {
            val (own, plain) = defaultPack
            PackStackAssetsManager(PriorityAssetsManager(own, plain, integrated), PackService.repository.selected, PriorityAssetsManager(plain, integrated))
        }
        PackService.managers += packs
        session.assets.packs = packs
        session.assets.add(packs)
        try {
            session.assets.load()
            session.world[position] = session.registries.block[minecraft("grass_block")]!!.states.default
            attach(session)
            test(Scene(this, session, staged))
        } finally {
            leavePlay()
            if (context.session === session) rendering.detachSession()
            PackService.managers -= packs
            session.assets.unload()
        }
        assertFalse(context.models.item.models.loaded)
    }

    private fun run(rotated: Boolean = true, test: (Client, Path, MutableList<String>) -> Unit) {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        IntegratedLanguage.load("en_us")
        val folder = Files.createTempDirectory("libreblock-models").toRealPath()
        val previous = PackService.folder
        val selected = PackService.repository.selectedIds
        val managers = PackService.managers.toList()
        val client = Client(createProfiles())
        try {
            PackService.managers.clear()
            pack(folder / "base", false, rotated)
            pack(folder / "change", true, rotated)
            PackService.folder = folder
            client.start(audio = false, assets = false)
            val toasts = ArrayList<String>()
            val toast = PackService.toast
            PackService.toast = { title, message -> synchronized(toasts) { toasts += title }; toast(title, message) }
            PackService.reloads.reload()
            test(client, folder, toasts)
        } finally {
            client.stop()
            PackService.managers.addAll(managers)
            PackService.folder = previous
            PackService.refresh()
            PackService.repository.select(selected)
            folder.toFile().deleteRecursively()
        }
    }

    fun `a live reload matches a cold join in both directions`() = compareReload(rotated = false)

    fun `a live reload of rotated GUI models matches a cold join`() = compareReload(rotated = true)

    private fun compareReload(rotated: Boolean) = run(rotated) { client, _, _ ->
        lateinit var cold: Sample
        lateinit var live: Sample
        client.play(base) { scene ->
            cold = scene.sample()
            scene.assertStack(false, cold, rotated)
            PackService.repository.select(changed)
            PackService.reloads.reload()
            live = scene.sample()
            scene.assertStack(true, live, rotated)
            val count = scene.context.textures.static.textureCount()
            PackService.reloads.reload()
            assertEquals(scene.sample(), live)
            assertEquals(scene.context.textures.static.textureCount(), count)
        }
        client.play(changed) { scene ->
            assertEquals(scene.sample(), live)
            PackService.repository.select(base)
            PackService.reloads.reload()
            assertEquals(scene.sample(), cold)
        }
    }

    /** The pack makes the textures larger, so they move to other layers. */
    fun `an item frame is drawn with the textures of a reloaded pack`() = run { client, folder, _ ->
        fun pack(name: String, size: Int, model: String? = null) {
            val assets = folder / name / "assets/minecraft"
            for (path in listOf("block/frame", "item/probe")) {
                val file = assets / "textures/$path.png"
                Files.createDirectories(file.parent)
                val image = BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB)
                for (x in 0 until size) for (y in 0 until size) image.setRGB(x, y, -1)
                ImageIO.write(image, "png", file.toFile())
            }
            Files.writeString(folder / name / "pack.mcmeta", """{"pack":{"description":"probe","min_format":104,"max_format":104}}""")
            Files.createDirectories(assets / "models/block")
            if (model != null) Files.writeString(assets / "models/block/item_frame.json", model)
        }
        val model = """{"textures":{"wood":"block/frame"},"elements":[{"from":[2,2,15],"to":[14,14,16],"faces":{"north":{"texture":"#wood"}}}]}"""
        pack("frame", 16, model)
        pack("large", 32)
        PackService.refresh()
        val small = base + "file/frame"
        client.play(small) { scene ->
            val session = scene.session
            val type = session.registries.entityType[ItemFrame.identifier]!!
            val entity = ItemFrame(session, type, EntityData(session), Vec3d(1.5, 400.5, 3.5), EntityRotation.EMPTY)
            entity.startInit()
            val index = generateSequence(session.registries) { it.parent }.firstNotNullOf { registries ->
                registries.entityDataIndexMap.entries.firstOrNull { "ITEM_FRAME_ITEM" in it.key.names }
            }
            entity.data.set(index.value, scene.apple)
            session.world.entities.add(77, UUID(7L, 7L), entity)
            session.player.attachment.vehicle = entity // drawn wherever the camera looks

            /** What the frame draws, and what a frame that is new now would draw */
            fun drawn(): Pair<List<List<Float>>, List<List<Float>>> {
                val result = CompletableFuture<Pair<List<List<Float>>, List<List<Float>>>>()
                client.rendering.runOnRenderThread {
                    val entities = scene.context.renderer[EntitiesRenderer]!!
                    entities.queue.work()
                    entities.prepareDrawAsync()
                    val renderer = entity.renderer!!
                    assertTrue(renderer.isVisible())
                    val feature = renderer.features.filterIsInstance<OutlinedMeshFeature>().single()
                    fun mesh(name: String) = feature::class.java.getDeclaredField(name).apply { isAccessible = true }.get(feature) as Mesh
                    fun Mesh.data() = (buffer as DummyVertexBuffer).data.toList()
                    val state = scene.context.models.item.models.resolve(scene.apple, DisplayContext.FIXED, EntityItemOwner(entity), 77)
                    val frame = ItemFrameRenderer.getFrameModel(isGlow = false, mapVariant = false)!!
                    val fresh = listOf(
                        BlockMeshBuilder(scene.context).apply { ItemFrameRenderer.frame(this, frame) }.bake(),
                        ItemFeature.shared(scene.context, SharedMeshes { it.drop() }, scene.apple, state).mesh!!,
                    )
                    result.complete(Pair(listOf(mesh("frameMesh").data(), mesh("itemMesh").data()), fresh.map { it.data() }))
                }
                return result.get(30, TimeUnit.SECONDS)
            }
            fun textures(meshes: List<List<Float>>) = meshes.map { it[BLOCK_TEXTURE].toRawBits() }

            val (before, _) = drawn().also { (drawn, fresh) -> assertEquals(drawn, fresh) }
            PackService.repository.select(small + "file/large")
            PackService.reloads.reload()
            val (after, _) = drawn().also { (drawn, fresh) -> assertEquals(drawn, fresh) }
            for ((old, new) in textures(before) zip textures(after)) assertNotEquals(old, new)
            PackService.repository.select(small)
            PackService.reloads.reload()
            drawn().let { (drawn, fresh) -> assertEquals(drawn, fresh) }
        }
    }

    /** Nothing draws the sprites here: the join and the reload upload them. */
    fun `GUI sprites are uploaded by the join and by a live reload that adds some`() = run { client, folder, _ ->
        for ((name, sprite) in listOf("first" to "hud/first", "second" to "container/second")) {
            val root = folder / name
            val file = root / "assets/minecraft/textures/gui/sprites/$sprite.png"
            Files.createDirectories(file.parent)
            Files.writeString(root / "pack.mcmeta", """{"pack":{"description":"probe","min_format":104,"max_format":104}}""")
            ImageIO.write(BufferedImage(8, 8, BufferedImage.TYPE_INT_ARGB), "png", file.toFile())
        }
        PackService.refresh()
        val first = base + "file/first"
        client.play(first) { scene ->
            fun uploaded(): Set<String> {
                val sprites = HashSet<String>()
                client.rendering.runOnRenderThread { scene.context.textures.static.uploaded().mapNotNullTo(sprites) { texture -> texture.sprite?.id?.path?.takeIf { texture.uploaded && texture.atlas == TextureAtlasType.GUI } } }
                return sprites
            }
            assertTrue("hud/first" in uploaded())
            assertFalse("container/second" in uploaded())
            PackService.repository.select(first + "file/second")
            PackService.reloads.reload()
            assertTrue(uploaded().containsAll(listOf("hud/first", "container/second")))
            PackService.repository.select(base)
            PackService.reloads.reload()
            assertTrue(uploaded().none { it == "hud/first" || it == "container/second" })
        }
    }

    /** Nothing can tell what a file has that can not be read, so its pack is dropped as with any shader that does not compile */
    fun `a shader file that can not be read drops the pack`() = run { client, folder, toasts ->
        val root = folder / "locked"
        val file = root / "assets/minecraft/shaders/core/stars.fsh"
        Files.createDirectories(file.parent)
        Files.writeString(root / "pack.mcmeta", """{"pack":{"description":"probe","min_format":104,"max_format":104}}""")
        Files.writeString(file, PackShaders.builtin(minecraft("shaders/core/stars.fsh"))!!.text!!)
        PackService.refresh()
        val with = base + "file/locked"
        fun selected() = PackService.repository.selected.map { it.id }.filter { it.startsWith("file/") }
        client.play(base) { scene ->
            val shaders = PackShaders(scene.context, PackBackendFake())
            scene.context::packShaders.forceSet(shaders)
            PackService.repository.select(with)
            PackService.reloads.reload()
            assertEquals(selected(), with)
            assertNotNull(scene.context.packSky)

            Files.setPosixFilePermissions(file, emptySet())
            if (Files.isReadable(file)) throw SkipException("Every file can be read")
            PackService.reloads.reload()
            assertEquals(selected(), emptyList<String>())
            assertEquals(toasts, listOf(PackReloads.LOAD_FAIL))
            assertNull(scene.context.packSky)
            assertFalse(shaders.supplied)
        }
    }

    /** Only what uses a broken file is affected: the pack stays and its other files apply. */
    private fun keepsPack(vararg files: Pair<String, String>) = run { client, folder, toasts ->
        val root = folder / "broken"
        Files.createDirectories(root)
        Files.writeString(root / "pack.mcmeta", """{"pack":{"description":"probe","min_format":104,"max_format":104}}""")
        for ((path, text) in files.toList() + ("items/paper" to """{"model":{"type":"minecraft:model","model":"item/apple","tints":[{"type":"minecraft:constant","value":1193046}]}}""")) {
            val file = root / "assets/minecraft/$path.json"
            Files.createDirectories(file.parent)
            Files.writeString(file, text)
        }
        PackService.refresh()
        val with = base + "file/broken"
        client.play(base) { scene ->
            PackService.repository.select(with)
            PackService.reloads.reload()
            assertEquals(PackService.repository.selected.map { it.id }.filter { it.startsWith("file/") }, with)
            assertEquals(toasts, emptyList<String>())
            assertEquals(scene.sample().paper, 0x123456)
        }
    }

    private fun special(base: String, extra: String = "") = """{"model":{"type":"minecraft:special","base":"$base","model":{"type":"minecraft:shield"}$extra}}"""

    fun `a base model whose parents loop does not drop the pack`() = keepsPack(
        "items/stick" to special("item/loop_a"),
        "models/item/loop_a" to """{"parent":"item/loop_b"}""",
        "models/item/loop_b" to """{"parent":"item/loop_a"}""",
    )

    fun `an unreadable base model does not drop the pack`() = keepsPack("items/stick" to special("item/cut"), "models/item/cut" to """{"parent":"item/st""")

    fun `a base model with an invalid parent name does not drop the pack`() = keepsPack("items/stick" to special("item/named"), "models/item/named" to """{"parent":"NOT A NAME"}""")

    fun `an item definition with a wrong transformation does not drop the pack`() =
        keepsPack("items/stick" to special("item/stick", ""","transformation":["x",0,0,0,0,1,0,0,0,0,1,0,0,0,0,1]"""), "models/item/stick" to """{"textures":{"layer0":"item/probe"}}""")

    fun `an unreadable item definition does not drop the pack`() = keepsPack("items/stick" to """{"model":{"type":"minecraft:sp""")

    fun `an item definition with an invalid base name does not drop the pack`() = keepsPack("items/stick" to special("NOT A NAME"))

    /** Whichever way an equipment asset arrives, its layers have their models, with the textures of its pack. */
    fun `equipment assets of a pack have layer models after a live reload and a cold join`() = run { client, folder, _ ->
        val root = folder / "equipment"
        Files.createDirectories(root / "assets/minecraft/equipment")
        Files.writeString(root / "pack.mcmeta", """{"pack":{"description":"probe","min_format":104,"max_format":104}}""")
        Files.writeString(root / "assets/minecraft/equipment/probe.json", """{"layers":{"pig_saddle":[{"texture":"probe"}],"humanoid":[{"texture":"probe"}]}}""")
        for (type in listOf("pig_saddle", "humanoid")) {
            val file = root / "assets/minecraft/textures/entity/equipment/$type/probe.png"
            Files.createDirectories(file.parent)
            ImageIO.write(BufferedImage(64, 32, BufferedImage.TYPE_INT_ARGB), "png", file.toFile())
        }
        PackService.refresh()
        val with = base + "file/equipment"
        val probe = minecraft("probe")
        val uses = listOf(FarmSkins.PIG_SADDLE, HumanoidArmor.PLAYER.use(EquipmentSlots.CHEST, false)!!)
        fun Scene.models() = uses.map { context.models.skeletal[MountEquipment.name(it.model, it.type, probe)] }
        fun Scene.assertModels() {
            for ((use, model) in uses zip models()) {
                assertNotNull(model, use.model)
                assertEquals(MountEquipment.draws(probe, use.type, use.model).map { it.name }, listOf(MountEquipment.name(use.model, use.type, probe)))
                assertEquals(context.textures.static[MountEquipment.texture(use.type, probe).texture()]!!.size, Vec2i(64, 32))
            }
        }
        try {
            client.play(base) { scene ->
                assertEquals(scene.models(), listOf(null, null))
                PackService.repository.select(with)
                PackService.reloads.reload()
                scene.assertModels()
                val models = scene.models()
                PackService.reloads.reload()
                for ((model, previous) in scene.models() zip models) assertSame(model, previous)
                PackService.repository.select(base)
                PackService.reloads.reload()
                for (use in uses) assertTrue(MountEquipment.draws(probe, use.type, use.model).isEmpty())
            }
            client.play(with) { it.assertModels() }
        } finally {
            MountEquipment.applyReload(MountEquipment.Reloaded(emptyMap(), emptyMap()))
        }
    }

    fun `block models of a pack may lie outside of the block folder`() = run { client, folder, _ ->
        val assets = folder / "own/assets"
        Files.createDirectories(assets / "probe/models/wide")
        Files.createDirectories(assets / "minecraft/blockstates")
        Files.writeString(folder / "own/pack.mcmeta", """{"pack":{"description":"probe","min_format":104,"max_format":104}}""")
        Files.writeString(assets / "minecraft/blockstates/grass_block.json", """{"variants":{"":{"model":"probe:wide/top"}}}""")
        Files.writeString(assets / "probe/models/wide/top.json", """{"parent":"probe:root"}""")
        Files.writeString(assets / "probe/models/root.json", """{"textures":{"top":"block/top"},"elements":[{"from":[0,0,0],"to":[16,16,16],"faces":{"up":{"texture":"#top","tintindex":3}}}]}""")
        Files.createDirectories(assets / "minecraft/models/block")
        Files.writeString(assets / "minecraft/models/block/item_frame.json", """{"parent":"probe:root"}""")
        PackService.refresh()
        client.play(base + "file/own") {
            assertEquals(it.top(), 3)
            assertEquals(ItemFrameRenderer.getFrameModel(isGlow = false, mapVariant = false)!!.faces.sumOf { side -> side.size }, 1)
        }
    }

    /** The replacement of a selected pack shows everywhere, also where the default pack has definitions of its own. */
    fun `a pack texture shows on all variants and models the default pack made its own`() = run { client, folder, _ ->
        fun png(color: Int) = ByteArrayOutputStream().also { ImageIO.write(BufferedImage(16, 16, BufferedImage.TYPE_INT_RGB).apply { for (x in 0 until 16) for (y in 0 until 16) setRGB(x, y, color) }, "png", it) }.toByteArray()
        val blocks = listOf("stone", "dirt", "gold_block")
        fun assets(color: Int, own: Boolean) = MemoryAssetsManager().apply {
            fun model(name: String, texture: String) {
                push(minecraft("models/block/$name.json"), """{"textures":{"all":"block/$texture","particle":"block/${if (own) "own" else "plain"}_none"},"elements":[{"from":[0,0,0],"to":[16,16,16],"faces":{"up":{"texture":"#all"},"south":{"texture":"#all"}}}]}""")
                push(minecraft("textures/block/$texture.png"), png(color))
            }
            for (name in blocks) {
                val gold = name == "gold_block"
                model(name, if (own && gold) "own_gold" else name)
                push(minecraft("blockstates/$name.json"), if (own && !gold) """{"variants":{"":[{"model":"block/$name"},{"model":"block/own_$name"}]}}""" else """{"variants":{"":{"model":"block/$name"}}}""")
                push(minecraft("items/$name.json"), """{"model":{"type":"minecraft:model","model":"block/$name"}}""")
                if (own && !gold) model("own_$name", "own_$name")
            }
            model("item_frame", if (own) "own_frame" else "item_frame")
            model("glow_item_frame", if (own) "own_glow_frame" else "glow_item_frame")
        }
        val root = folder / "server"
        Files.createDirectories(root / "assets/minecraft/textures/block")
        Files.writeString(root / "pack.mcmeta", """{"pack":{"description":"probe","min_format":104,"max_format":104}}""")
        for (name in listOf("stone", "gold_block", "item_frame")) Files.write(root / "assets/minecraft/textures/block/$name.png", png(0x00FFFF))
        PackService.refresh()

        fun frames() = listOf(false, true).map { glow -> ItemFrameRenderer.getFrameModel(glow, false)!!.faces.flatten().map { it.texture.sprite!!.mipChain[0].getRGB(0, 0).rgb }.distinct().single() }
        val defaultPack = Pair(assets(0xFF0000, true), assets(0x0000FF, false))
        client.play(base + "file/server", defaultPack = defaultPack) { client.rendering.runOnRenderThread { assertEquals(frames(), listOf(0x00FFFF, 0xFF0000)) } }

        client.play(base, defaultPack = defaultPack) { scene ->
            val registries = scene.session.registries
            fun single() = blocks.map { registries.block[minecraft(it)]!!.states.default.model is BakedModel }
            fun colors() = blocks.map { name -> scene.draw(ItemStack(registries.item[minecraft(name)]!!)).visible.map { it.sprite }.distinct().single() }
            fun select(ids: List<String>) {
                PackService.repository.select(ids)
                PackService.reloads.reload()
            }
            /** The models the loaders warn about, by their missing texture. */
            fun warned(): Pair<Map<String, Set<String>>, Map<String, Set<String>>> {
                val models = scene.context.models
                fun missing(problems: List<Map<ResourceLocation, ModelTextureProblems>>) = listOf("own", "plain").associateWith { source ->
                    problems.flatMap { it.entries }.filter { "minecraft:block/${source}_none" in it.value.textures }.mapTo(TreeSet()) { it.key.path.removePrefix("block/") }
                }
                val definitions = DefinitionAssets(scene.session.assets)
                var warned: Pair<Map<String, Set<String>>, Map<String, Set<String>>>? = null
                client.rendering.runOnRenderThread {
                    models.block.load(definitions, null)
                    models.item.load(definitions, null)
                    models.item.bake(null)
                    warned = Pair(missing(models.block.problems()), missing(listOf(models.item.problems)))
                    models.block.cleanup()
                    models.item.cleanup()
                }
                return warned!!
            }
            val untouched = Pair(mapOf("own" to setOf("dirt", "gold_block", "own_dirt", "own_stone", "stone"), "plain" to emptySet()), mapOf("own" to setOf("dirt", "gold_block", "stone"), "plain" to emptySet<String>()))
            assertEquals(warned(), untouched)
            assertEquals(single(), listOf(false, false, true))
            select(base + "file/server")
            assertEquals(warned(), Pair(mapOf("own" to setOf("dirt", "own_dirt"), "plain" to setOf("gold_block", "stone")), mapOf("own" to setOf("dirt"), "plain" to setOf("gold_block", "stone"))))
            assertEquals(single(), listOf(true, false, true))
            client.rendering.runOnRenderThread { assertEquals(colors(), listOf(0x00FFFF, 0xFF0000, 0x00FFFF)); assertEquals(frames(), listOf(0x00FFFF, 0xFF0000)) }
            select(base)
            assertEquals(warned(), untouched)
            assertEquals(single(), listOf(false, false, true))
            client.rendering.runOnRenderThread { assertEquals(colors(), listOf(0xFF0000, 0xFF0000, 0xFF0000)); assertEquals(frames(), listOf(0xFF0000, 0xFF0000)) }
        }
    }

    fun `a reload clears live particles`() = run { client, _, _ ->
        client.play(base) { scene ->
            val particle = object : BillboardParticle(scene.session, 0.0, 0.0, 0.0) {}
            scene.context.renderer[ParticleRenderer]!!.engine.add(particle)
            PackService.reloads.reload()
            assertTrue(particle.removed)
        }
    }

    /** The reload starts once the join prepares and reaches the fence while it runs; it must not apply before the join ended, attached ([cancel] false) or undone. */
    private fun Client.reloadDuringJoin(cancel: Boolean): (PlaySession) -> Unit = { session ->
        PackService.repository.select(changed)
        val awaitOverlay = PackService.awaitOverlay
        val overlay = PackService.overlay
        val fence = PackService.fence
        val reached = CountDownLatch(1)
        val joining = AtomicBoolean(true)
        var overlapped = false
        PackService.awaitOverlay = {}
        PackService.overlay = { {} }
        PackService.fence = { action -> reached.countDown(); fence { overlapped = joining.get(); action() } }
        val reload = Thread { PackService.reloads.reload() }
        var steps = 0
        try {
            // The commit step still holds the fence, so a fenced reload never sees joining set.
            val attached = rendering.attachSession(session, onAttached = { joining.set(false); !cancel }) {
                when (steps++) {
                    0 -> reload.start()
                    1 -> assertTrue(reached.await(30, TimeUnit.SECONDS))
                }
                false
            }
            assertEquals(attached, !cancel)
            reload.join()
            assertFalse(overlapped, "the reload applied during the join")
        } finally {
            PackService.awaitOverlay = awaitOverlay
            PackService.overlay = overlay
            PackService.fence = fence
        }
    }

    fun `a pack reload during a join applies after it`() = run { client, _, _ ->
        client.play(base, client.reloadDuringJoin(false)) { scene ->
            assertEquals(PackService.repository.selectedIds, listOf("vanilla") + changed)
            scene.assertStack(true)
        }
    }

    fun `a cancelled join releases a waiting pack reload`() = run { client, _, _ ->
        client.play(base, client.reloadDuringJoin(true)) { scene ->
            assertNull(scene.context.session)
            client.enterPlay(scene.session)
            scene.assertStack(true)
        }
    }

    /** Waits until the render loop ended [count] more frames; false if it does not */
    private fun frames(context: RenderContext, count: Int): Boolean {
        repeat(count) {
            val frame = CountDownLatch(1)
            context.afterFrame += { frame.countDown() }
            if (!frame.await(5, TimeUnit.SECONDS)) return false
        }
        return true
    }

    fun `frames go on while a pack reload bakes and draw nothing but its overlay`() = run { client, _, _ ->
        client.play(base) { scene ->
            var drawn = false
            var applying = false
            scene.staged.baking = {
                drawn = frames(scene.context, 3)
                applying = scene.context.applyingReload
            }
            PackService.repository.select(changed)
            PackService.reloads.reload()
            assertTrue(drawn, "the bake held up the render thread")
            assertTrue(applying)
            assertFalse(scene.context.applyingReload)
            scene.staged.baking = {}
            scene.assertStack(true)
        }
    }

    fun `leaving the world while a pack reload bakes ends both`() = run { client, _, toasts ->
        client.play(base) { scene ->
            val left = CountDownLatch(1)
            scene.staged.baking = {
                scene.staged.baking = {}
                Thread { client.leavePlay(); left.countDown() }.start()
                Thread.sleep(200)
            }
            PackService.repository.select(changed)
            PackService.reloads.reload()
            assertTrue(left.await(30, TimeUnit.SECONDS))
            assertNull(scene.context.session)
            assertFalse(scene.context.models.item.models.loaded)
            assertFalse(scene.context.applyingReload)
            assertNull(scene.context.textures.atlases)
            assertEquals(toasts, emptyList<String>())
        }
        client.play(changed) { it.assertStack(true) }
    }

    /** The render thread waits for the models a reload is at: they end early instead */
    fun `leaving the world stops the models a pack reload loads`() = run { client, _, _ ->
        client.play(base) { scene ->
            val models = scene.context.models
            val left = CountDownLatch(1)
            var stopped = false
            scene.staged.baking = {
                scene.staged.baking = {}
                val reload = models.Reload()
                Thread { client.leavePlay(); left.countDown() }.start()
                val end = System.nanoTime() + TimeUnit.SECONDS.toNanos(10)
                while (reload.active && System.nanoTime() < end) Thread.sleep(5)
                stopped = !reload.active
            }
            PackService.repository.select(changed)
            PackService.reloads.reload()
            assertTrue(left.await(30, TimeUnit.SECONDS))
            assertTrue(stopped, "the bake is not told that the world is left")
        }
    }

    fun `models of a world that was left are not loaded or baked`() = run { client, _, _ ->
        client.play(base) { scene ->
            var baked = 0
            scene.staged.baking = { baked++ }
            val models = scene.context.models
            val items = models.item.models
            val definitions = DefinitionAssets(scene.session.assets)
            client.rendering.runOnRenderThread {
                for ((load, bake) in listOf(false to true, true to false)) {
                    models.block.load(definitions, null) { load }
                    models.block.bake(null) { bake }
                    assertEquals(baked, 0)
                }
                models.item.load(definitions, null) { false }
                models.item.bake(null)
                assertSame(models.item.models, items)
                models.block.cleanup()
                models.item.cleanup()
            }
        }
    }

    /** A reload drops the language the menus had before the world; read by the render thread, it would hold up the frame that shows them */
    fun `the language of the menus is read before the world is left`() = run { client, _, _ ->
        client.play(base) { scene ->
            val menus = ScreenText::class.java.getDeclaredField("menus").apply { isAccessible = true }
            val environment = client.rendering.environment
            val code = environment.profiles.eros.general.language
            environment.assets.add(MemoryAssetsManager().apply { push(minecraft("lang/en_us.json"), """{"menu.test":"Menus"}"""); push(minecraft("lang/$code.json"), """{"menu.test":"Menus"}""") })
            ScreenText.invalidate()
            val go = CountDownLatch(1)
            scene.context.queue += { go.await(30, TimeUnit.SECONDS) }
            val left = Thread { client.leavePlay() }.apply { start() }
            try {
                val end = System.nanoTime() + TimeUnit.SECONDS.toNanos(10)
                while (menus.get(null) == null && System.nanoTime() < end) Thread.sleep(5)
                assertNotNull(menus.get(null), "the render thread has to read it")
            } finally {
                go.countDown()
                left.join()
            }
        }
    }

    /** The models are unloaded some steps before the session is gone. */
    fun `a reload that starts while the world is being left is one for the menus`() = run { client, _, _ ->
        client.play(base) { scene ->
            val leaving = CountDownLatch(1)
            val go = CountDownLatch(1)
            // the shaders go after the models and before the session
            val shader = object : Shader(object : NativeShader by DummyNativeShader(scene.context) {
                override fun unload() {
                    leaving.countDown()
                    go.await(30, TimeUnit.SECONDS)
                }
            }) {}
            scene.context.system.shader += shader
            val shaders = Rendering::class.java.getDeclaredField("playShaders").apply { isAccessible = true }
            @Suppress("UNCHECKED_CAST")
            shaders.set(client.rendering, shaders.get(client.rendering) as Set<Shader> + shader)
            val left = Thread { client.leavePlay() }.apply { start() }
            try {
                assertTrue(leaving.await(30, TimeUnit.SECONDS))
                assertSame(scene.context.session, scene.session)
                val frames = ReloadFrames { action -> assertTrue(client.rendering.runOnRenderThread(action)) }
                val reload = FutureTask { scene.context.prepareReload(frames = frames) }
                Thread(reload).start()
                try {
                    reload.get(500, TimeUnit.MILLISECONDS)
                } catch (_: TimeoutException) {
                }
                go.countDown()
                left.join()
                reload.get(30, TimeUnit.SECONDS).use {
                    it.prepare()
                    it.apply()
                }
            } finally {
                go.countDown()
            }
            assertNull(scene.context.session)
            assertFalse(scene.context.models.item.models.loaded)
            assertFalse(scene.context.applyingReload)
        }
    }

    /** Whatever a frame in between loads takes its sprite from the published atlases. */
    fun `textures and the published atlases change in the same frame`() = run { client, _, _ ->
        client.play(base) { scene ->
            val textures = scene.context.textures
            var frames = 0
            var mixed = 0
            fun check() {
                val texture = textures.static[minecraft("block/top")]!!
                if (texture.uploaded && scene.context.session != null) {
                    if (scene.context.applyingReload) frames++
                    if ((texture.loader as SpriteTextureLoader).sprite(scene.context, textures.atlases) !== texture.sprite) mixed++
                }
                scene.context.afterFrame += ::check
            }
            scene.context.afterFrame += ::check
            PackService.repository.select(changed)
            PackService.reloads.reload()
            assertTrue(frames > 0)
            assertEquals(mixed, 0)
            scene.assertStack(true)
        }
    }

    /** Linking the shaders of a pack can take a driver seconds. */
    fun `a pack reload draws frames while the workers compile its shaders`() = run { client, _, _ ->
        client.play(base) { scene ->
            val shaders = scene.context.system.shader as DummyShaderManagement
            val started = HashSet<NativeShader>()
            var asked = 0
            val drawn = HashSet<Long>()
            shaders.onRecompile = { started += it }
            shaders.onCompiling = {
                assertTrue(scene.context.applyingReload)
                drawn += scene.context.renderStats.totalFrames
                ++asked < 5
            }
            try {
                PackService.reloads.reload()
            } finally {
                shaders.onRecompile = null
                shaders.onCompiling = null
            }
            assertTrue(started.isNotEmpty())
            assertTrue(drawn.size >= 5)
            scene.assertStack(false)
        }
    }

    fun `a reload asked for while one applies follows it`() = run { client, _, _ ->
        client.play(base) { scene ->
            lateinit var second: Thread
            scene.staged.baking = {
                scene.staged.baking = {}
                PackService.repository.select(base)
                second = Thread { PackService.reloads.reload() }.apply { start() }
                frames(scene.context, 2)
            }
            PackService.repository.select(changed)
            PackService.reloads.reload()
            second.join()
            scene.assertStack(false)
        }
    }

    fun `a pack reload that fails while baking draws the world again`() = run { client, _, _ ->
        client.play(base) { scene ->
            scene.staged.failures.set(1)
            PackService.reloads.reload()
            assertTrue(frames(scene.context, 1))
            assertFalse(scene.context.applyingReload)
        }
    }

    fun `a failed pack reload recovers to the remaining stack`() = run { client, _, toasts ->
        client.play(changed) { scene ->
            val tinted = scene.sample()
            scene.staged.failures.set(1)
            PackService.reloads.reload()
            assertEquals(PackService.repository.selectedIds, listOf("vanilla"))
            assertEquals(toasts, listOf("resourcePack.load_fail"))
            val missing = checkNotNull(scene.context.models.block.missing)
            assertSame(scene.session.world[position]!!.model, missing)
            assertSame(scene.staged.states.default.model, missing)
            assertNull(scene.stick.model)
            assertNull(scene.context.models.item.models.definition(minecraft("apple")))

            PackService.repository.select(changed)
            PackService.reloads.reload()
            assertEquals(scene.sample(), tinted)
        }
    }

    fun `a broken particle file drops the packs, one of a type without textures does not`() = run { client, folder, toasts ->
        client.play(base) { scene ->
            val flame = minecraft("flame")
            fun select(name: String, vararg files: Pair<String, String>) {
                pack(folder / name, false)
                for ((path, text) in files) {
                    val file = folder / name / "assets/minecraft/particles/$path.json"
                    Files.createDirectories(file.parent)
                    Files.writeString(file, text)
                }
                PackService.refresh()
                PackService.repository.select(base + "file/$name")
                PackService.reloads.reload()
            }
            select("sprites", "flame" to """{"textures":["heart","glow"]}""", "block" to "{")
            assertEquals(toasts, emptyList<String>())
            assertEquals(scene.context.particles.require(flame).names, listOf(minecraft("heart"), minecraft("glow")))

            select("null_sprites", "flame" to """{"textures":null}""")
            assertEquals(toasts, listOf("resourcePack.load_fail"))
            assertEquals(PackService.repository.selectedIds, listOf("vanilla"))
            // the integrated assets have no file for it, so the last list stays
            assertEquals(scene.context.particles.require(flame).names, listOf(minecraft("heart"), minecraft("glow")))
        }
    }

    fun `a failed atlas preparation recovers cleanly and leaves no half-applied pack`() = run { client, folder, toasts ->
        client.play(base) { scene ->
            val bad = folder / "bad_atlas"
            pack(bad, false)
            val atlas = bad / "assets/minecraft/atlases/blocks.json"
            Files.createDirectories(atlas.parent)
            Files.writeString(atlas, """{"sources":[{"type":"directory","source":"block/","prefix":"block/"}]}""")
            PackService.refresh()
            PackService.repository.select(base + "file/bad_atlas")
            PackService.reloads.reload()
            assertEquals(listOf("vanilla"), PackService.repository.selectedIds)
            assertEquals(listOf("resourcePack.load_fail"), toasts)
            assertNull(scene.context.models.item.models.definition(minecraft("apple")))
            assertNull(scene.stick.model)

            PackService.repository.select(changed)
            PackService.reloads.reload()
            scene.assertStack(true)
        }
    }

    fun `atlases that can not be built at the join drop the packs and the world opens`() = run { client, folder, toasts ->
        val bad = folder / "bad_atlas"
        pack(bad, false)
        val atlas = bad / "assets/minecraft/atlases/blocks.json"
        Files.createDirectories(atlas.parent)
        Files.writeString(atlas, """{"sources":[{"type":"directory","source":"block/","prefix":"block/"}]}""")
        PackService.refresh()
        client.play(base + "file/bad_atlas") { scene ->
            val recovered = CountDownLatch(1)
            PackService.run { recovered.countDown() }
            assertTrue(recovered.await(30, TimeUnit.SECONDS))
            assertSame(scene.context.session, scene.session)
            assertEquals(PackService.repository.selectedIds, listOf("vanilla"))
            assertEquals(toasts, listOf("resourcePack.load_fail"))
        }
    }

    fun `a broken own pack at the join leaves the active pack of the server`() = run { client, folder, toasts ->
        val atlas = folder / "bad_atlas/assets/minecraft/atlases/blocks.json"
        pack(folder / "bad_atlas", false)
        Files.createDirectories(atlas.parent)
        Files.writeString(atlas, """{"sources":[{"type":"directory","source":"block/","prefix":"block/"}]}""")
        val previous = PackService.server.packs
        pack(folder / "server_pack", false)
        val server = Pack("server/00000000/test", "test", PackSource.SERVER, true, PackPosition.TOP, true, null, PackSources.VANILLA_METADATA) { DirectoryPackResources(folder / "server_pack") }
        PackService.server.packs = listOf(server)
        try {
            PackService.refresh()
            client.play(base + "file/bad_atlas") {
                val recovered = CountDownLatch(1)
                PackService.run { recovered.countDown() }
                assertTrue(recovered.await(30, TimeUnit.SECONDS))
                assertEquals(PackService.repository.selectedIds, listOf("vanilla", server.id))
                assertEquals(toasts, listOf("resourcePack.load_fail"))
            }
        } finally {
            PackService.server.packs = previous
        }
    }

    fun `particle files count from the join on and a broken one drops the packs`() = run { client, folder, toasts ->
        val flame = minecraft("flame")
        val file = folder / "sprites/assets/minecraft/particles/flame.json"
        pack(folder / "sprites", false)
        Files.createDirectories(file.parent)
        Files.writeString(file, """{"textures":["heart"]}""")
        PackService.refresh()
        client.play(base + "file/sprites") { scene ->
            assertEquals(scene.context.particles.require(flame).names, listOf(minecraft("heart")))
            assertEquals(toasts, emptyList<String>())
        }
        Files.writeString(file, """{"textures":null}""")
        client.play(base + "file/sprites") { scene ->
            val recovered = CountDownLatch(1)
            PackService.run { recovered.countDown() }
            assertTrue(recovered.await(30, TimeUnit.SECONDS))
            assertSame(scene.context.session, scene.session)
            assertEquals(PackService.repository.selectedIds, listOf("vanilla"))
            assertEquals(toasts, listOf("resourcePack.load_fail"))
        }
    }

    /** Has no memory for the models of the selected packs, like a budget that is used up: not for the first one the entities ask for either, but theirs fit alone. */
    private class Exhausted : AssetsManager {
        private val frames = AtomicInteger()
        val failed = AtomicBoolean()
        override val loaded get() = true

        override fun getOrNull(path: ResourceLocation): InputStream? {
            if (PackService.repository.selected.size <= 1 || !path.path.startsWith("models/")) return null
            if (path.path.endsWith("item_frame_map.json") || path.path.endsWith("item_frame.json") && frames.getAndIncrement() > 0) return null
            failed.set(true)
            throw PackMemoryError("models")
        }

        override fun get(path: ResourceLocation) = getOrNull(path) ?: throw FileNotFoundException(path.toString())
        override fun load(latch: AbstractLatch?) = Unit
        override fun unload() = Unit
        override fun getAssetsManager(path: ResourceLocation): AssetsManager? = null
    }

    fun `packs whose models need too much memory at the join leave every entity its renderer`() = run { client, _, toasts ->
        val exhausted = Exhausted()
        val enter: (PlaySession) -> Unit = { session ->
            for (type in session.registries.entityType) type.modelFactory = null
            val managers = PriorityAssetsManager::class.java.getDeclaredField("managers").apply { isAccessible = true }.get(session.assets).unsafeCast<MutableSet<AssetsManager>>()
            val others = managers.toList()
            managers.clear()
            managers += exhausted
            managers += others
            client.enterPlay(session)
        }
        client.play(base, enter) { scene ->
            val recovered = CountDownLatch(1)
            PackService.run { recovered.countDown() }
            assertTrue(recovered.await(60, TimeUnit.SECONDS))
            assertTrue(exhausted.failed.get())
            assertEquals(toasts, listOf("resourcePack.load_fail"))
            val without = scene.session.registries.entityType.filter { DefaultEntityModels[it.identifier] != null && it.modelFactory == null }
            assertEquals(without.map { it.identifier }, emptyList<ResourceLocation>())
            assertNotNull(scene.context.models.skeletal[BlockEntityModelRegistry.bell()])
            assertNotNull(scene.context.models.skeletal[BlockEntityModelRegistry.shulker(null)])
        }
    }

    fun `a failed video reload recovers to the remaining stack`() = run { client, _, toasts ->
        client.play(changed) { scene ->
            val tinted = scene.sample()
            scene.staged.failures.set(1)
            val reload = CompletableFuture<CompletableFuture<Unit>>()
            client.rendering.runOnRenderThread { reload.complete(scene.context.reloadManager.requestReload(ReloadReason.VIDEO)) }
            reload.get(30, TimeUnit.SECONDS).get(30, TimeUnit.SECONDS)
            val recovered = CountDownLatch(1)
            PackService.run { recovered.countDown() }
            assertTrue(recovered.await(30, TimeUnit.SECONDS))
            assertEquals(PackService.repository.selectedIds, listOf("vanilla"))
            assertEquals(toasts, listOf("resourcePack.load_fail"))
            assertSame(scene.staged.states.default.model, checkNotNull(scene.context.models.block.missing))

            PackService.repository.select(changed)
            PackService.reloads.reload()
            assertEquals(scene.sample(), tinted)
        }
    }

    /** A pack reload drops the cached post effects. */
    fun `a pack reload resets the post effects`() = run { client, _, _ ->
        client.play(base) { scene ->
            val post = scene.context.framebuffer.post
            postAssets[post] = null
            PackService.reloads.reload()
            assertSame(postAssets[post], scene.context.environment.assets.packRevision)
        }
    }

    /** A pack reload without a world, as on the title screen, drops the cached post effects too. */
    fun `a pack reload without a world resets the post effects`() = run { client, _, _ ->
        val context = client.context
        assertNull(context.session)
        val post = context.framebuffer.post
        postAssets[post] = null
        PackService.reloads.reload()
        assertSame(postAssets[post], context.environment.assets.packRevision)
    }

    private companion object {
        /** The texture of a block vertex, after its position and packed UV */
        const val BLOCK_TEXTURE = 4
    }
}
