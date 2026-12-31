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

import de.bixilon.kmath.vec.vec2.i.Vec2i
import de.bixilon.kutil.latch.SimpleLatch
import org.libreblock.assets.AssetsManager
import org.libreblock.assets.session.SessionAssetsManager
import org.libreblock.config.profile.profiles.rendering.textures.TextureFiltering
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.state.BlockStateFlags
import org.libreblock.data.registries.fluid.fluids.PixLyzerFluid
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.particle.data.BlockParticleData
import org.libreblock.data.text.ObjectComponent
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.RenderEnvironment
import org.libreblock.gui.rendering.RenderLoader.reloadTextures
import org.libreblock.gui.rendering.chunk.entities.model.BlockEntityModels
import org.libreblock.gui.rendering.chunk.entities.model.SkeletalModelBuilder
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil
import org.libreblock.gui.rendering.entities.feature.flame.FlameRegister
import org.libreblock.gui.rendering.entities.feature.shadow.ShadowRegister
import org.libreblock.gui.rendering.font.renderer.code.ObjectCodePointRenderer
import org.libreblock.gui.rendering.map.MapDecorationsAtlas
import org.libreblock.gui.rendering.models.block.BlockModel
import org.libreblock.gui.rendering.models.block.state.apply.SingleBlockStateApply
import org.libreblock.gui.rendering.models.fluid.fluids.LavaFluidModel
import org.libreblock.gui.rendering.models.fluid.fluids.WaterFluidModel
import org.libreblock.gui.rendering.particle.ParticleRenderer
import org.libreblock.gui.rendering.particle.ParticleSprites
import org.libreblock.gui.rendering.particle.ParticleTestUtil
import org.libreblock.gui.rendering.particle.mesh.ParticleConsumer
import org.libreblock.gui.rendering.particle.types.BillboardParticle
import org.libreblock.gui.rendering.particle.types.TerrainParticle
import org.libreblock.gui.rendering.system.base.texture.TextureSampler
import org.libreblock.gui.rendering.system.base.texture.TextureTransparencies
import org.libreblock.gui.rendering.system.base.texture.loader.SpriteTextureLoader
import org.libreblock.gui.rendering.system.base.texture.texture.Texture
import org.libreblock.gui.rendering.system.dummy.texture.DummyStaticTextureArray
import org.libreblock.gui.rendering.textures.TextureTestUtil.argb
import org.libreblock.gui.rendering.textures.TextureTestUtil.draw
import org.libreblock.gui.rendering.textures.TextureTestUtil.png
import org.libreblock.gui.rendering.textures.TextureTestUtil.prepare
import org.libreblock.gui.rendering.textures.TextureTestUtil.upload
import org.libreblock.gui.rendering.textures.atlas.EarlyAtlases
import org.libreblock.gui.rendering.textures.atlas.TextureAtlasRegistry
import org.libreblock.gui.rendering.textures.atlas.TextureAtlasType
import org.libreblock.gui.rendering.textures.atlas.TextureAtlasType.BLOCKS
import org.libreblock.gui.rendering.textures.atlas.TextureAtlasType.MAP_DECORATIONS
import org.libreblock.gui.rendering.textures.atlas.TextureAtlasType.ITEMS
import org.libreblock.gui.rendering.textures.atlas.TextureAtlasType.PARTICLES
import org.libreblock.gui.rendering.textures.atlas.TextureMemory
import org.libreblock.protocol.network.session.play.PlaySession
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNotNull
import org.testng.Assert.assertNull
import org.testng.Assert.assertSame
import org.testng.Assert.assertTrue
import org.testng.Assert.fail
import org.testng.annotations.Test
import java.util.concurrent.CompletableFuture

@Test(groups = ["textures"])
class AtlasOwnershipTest {
    private val red = 0xFFFF0000.toInt()
    private val blue = 0xFF0000FF.toInt()

    private fun alias(resource: String, id: String) = """{"sources":[{"type":"single","resource":"$resource","sprite":"$id"}]}""".toByteArray()

    /** rendering/textures rules 2 and 43: unknown sprite ids all draw the one missing texture; a pack supplying one of them recovers only that id. */
    fun `missing object ids share the missing texture and recover separately`() {
        val context = EntityRendererTestUtil.createContext()
        val upper = mutableMapOf<ResourceLocation, ByteArray>()
        context.prepare(mapOf(minecraft("textures/misc/blue.png") to png(8, 8, blue)), upper)
        val static = context.textures.static
        val provider = ObjectCodePointRenderer.Provider(context)
        fun id(index: Int) = ObjectComponent.AtlasSprite(BLOCKS.atlasId, minecraft("block/absent_$index"))
        val base = static.uploaded().size
        val glyphs = (0 until 500).map { provider[id(it)] }
        context.queue.work()
        for (glyph in glyphs) assertSame(glyph.draw(), context.textures.debugTexture)
        assertEquals(static.uploaded().size, base)

        upper[BLOCKS.definitionPath] = alias("misc/blue", "block/absent_0")
        context.reloadTextures()
        val recovered = provider[id(0)]
        context.queue.work()
        assertEquals(recovered.draw().argb(0, 0), blue)
        assertSame(recovered.draw().sprite, context.textures.atlases!![BLOCKS]!!.sprites.getValue(id(0).sprite))
        assertSame(provider[id(1)].draw(), context.textures.debugTexture)
        assertEquals(static.uploaded().size, base + 1)
    }

    private val stone = ObjectComponent.AtlasSprite(BLOCKS.atlasId, minecraft("block/stone"))
    private val dirt = ObjectComponent.AtlasSprite(BLOCKS.atlasId, minecraft("block/dirt"))

    private fun early(assets: AssetsManager) = EarlyAtlases.build(EarlyAtlases.Settings(4, TextureFiltering.NONE, 2, 16384), assets, TextureMemory())

    private fun red(id: String) = minecraft("textures/block/$id.png") to png(16, 16, red)

    /** A context on the menus, which draw text without the atlases of a session: before a join, during a pack prompt, after a refused login */
    private fun menus(vararg files: Pair<ResourceLocation, ByteArray>, test: RenderContext.(PlaySession, ObjectCodePointRenderer.Provider) -> Unit) {
        val context = EntityRendererTestUtil.createContext()
        val session = context.session!!
        context.prepare(mapOf(*files), mapOf(), atlases = false)
        context.session = null
        context.test(session, ObjectCodePointRenderer.Provider(context))
    }

    fun `checking prepared atlases and resolving a glyph see the same early future`() = menus(red("stone")) { _, provider ->
        fun next(argb: Int) = early(TextureTestUtil.Pack(mapOf(minecraft("textures/block/stone.png") to png(16, 16, argb))))
        val first = next(red)
        textures.early = { CompletableFuture.completedFuture(first) }
        val initial = provider[stone] as ObjectCodePointRenderer
        queue.work()
        assertEquals(initial.draw().argb(0, 0), red)

        val second = next(blue)
        val third = next(0xFF00FF00.toInt())
        var calls = 0
        textures.early = { CompletableFuture.completedFuture(if (calls++ == 0) second else third) }
        val replaced = provider[stone] as ObjectCodePointRenderer
        queue.work()
        assertEquals(calls, 1, "the early future was read more than once")
        assertEquals(replaced.draw().argb(0, 0), blue)
    }

    private fun RenderContext.drawn(provider: ObjectCodePointRenderer.Provider, sprite: ObjectComponent.ObjectSprite): Texture {
        provider[sprite]
        queue.work()
        val glyph = provider[sprite] as ObjectCodePointRenderer
        assertFalse(glyph.pending)
        return glyph.draw()
    }

    /** What attaching a session does to the textures of texts; [assets] can have other packs than the menus. SessionAssetLifetimeTest has a whole join. */
    private fun RenderContext.join(session: PlaySession, provider: ObjectCodePointRenderer.Provider, assets: SessionAssetsManager, atlases: TextureAtlasRegistry) {
        preparing = session
        environment = RenderEnvironment(environment.profiles, assets, null)
        textures.atlases = atlases
        this.session = session
        preparing = null
        provider.sync()
    }

    /** The end of a session, or of a join that is rolled back */
    private fun RenderContext.leave(menu: RenderEnvironment) {
        textures.static.unloadSession()
        textures.atlases = null
        session = null
        preparing = null
        environment = menu
    }

    fun `an object sprite takes the atlases of the next join before a session exists`() = menus(red("stone")) { _, provider ->
        val coming = CompletableFuture<EarlyAtlases>()
        textures.early = { coming }
        assertTrue((provider[stone] as ObjectCodePointRenderer).pending)
        assertSame(provider[ObjectComponent.AtlasSprite(minecraft("nothing"), stone.sprite)], ObjectCodePointRenderer.MISSING)

        val atlases = early(environment.assets)
        coming.complete(atlases)
        assertEquals(drawn(provider, stone).argb(0, 0), red)
        assertSame(drawn(provider, stone).sprite, atlases.registry[BLOCKS]!!.sprites.getValue(stone.sprite))
        assertSame(drawn(provider, ObjectComponent.AtlasSprite(BLOCKS.atlasId, minecraft("block/absent"))), textures.debugTexture)
        assertNull(textures.atlases)
    }

    fun `an object sprite is the missing texture when no atlases will come`() = menus(red("stone")) { _, provider ->
        assertSame(drawn(provider, stone), textures.debugTexture)
        textures.early = { CompletableFuture.failedFuture(IllegalStateException("broken pack")) }
        assertSame(drawn(provider, dirt), textures.debugTexture)
        // given up for others, which come later
        textures.early = { CompletableFuture<EarlyAtlases>().apply { cancel(false) } }
        assertTrue((provider[ObjectComponent.AtlasSprite(BLOCKS.atlasId, minecraft("block/sand"))] as ObjectCodePointRenderer).pending)
    }

    fun `a GUI sprite of the menus comes from their GUI atlas`() = menus(minecraft("textures/gui/sprites/icon/test.png") to png(8, 8, blue)) { _, provider ->
        textures.early = { fail("not needed"); null }
        textures.gui = early(environment.assets).registry[TextureAtlasType.GUI]
        val icon = ObjectComponent.AtlasSprite(TextureAtlasType.GUI.atlasId, minecraft("icon/test"))
        assertEquals(drawn(provider, icon).argb(0, 0), blue)
    }

    fun `a join with another pack replaces the sprites of the menus`() = menus(red("stone")) { session, provider ->
        val menu = environment
        val atlases = early(menu.assets)
        textures.early = { CompletableFuture.completedFuture(atlases) }
        val before = drawn(provider, stone)
        assertEquals(before.argb(0, 0), red)

        val packs = SessionAssetsManager(menu.assets.properties!!).apply { this += TextureTestUtil.Pack(mapOf(minecraft("textures/block/stone.png") to png(16, 16, blue))) }
        join(session, provider, packs, early(packs).registry)
        assertEquals(drawn(provider, stone).argb(0, 0), blue)
        assertFalse(before in textures.static.uploaded())

        leave(menu)
        assertEquals(drawn(provider, stone).argb(0, 0), red)
    }

    fun `a join that is rolled back leaves no late texture`() = menus(red("stone"), red("dirt")) { session, provider ->
        val menu = environment
        val atlases = early(menu.assets)
        textures.early = { CompletableFuture.completedFuture(atlases) }
        drawn(provider, stone)
        val layers = textures.static.uploaded().size

        preparing = session
        provider[dirt] // its upload still waits when the join stops
        leave(menu)
        queue.work()
        assertEquals(textures.static.uploaded().size, layers - 1)
        assertEquals(drawn(provider, stone).argb(0, 0), red)
        assertEquals(textures.static.uploaded().size, layers)
    }

    fun `atlases that are made again replace the sprites, those that are only gone do not`() = menus(red("stone")) { _, provider ->
        fun next(argb: Int) = early(SessionAssetsManager(environment.assets.properties!!).apply { this += TextureTestUtil.Pack(mapOf(minecraft("textures/block/stone.png") to png(16, 16, argb))) })
        fun frame(): Int {
            provider.sync()
            queue.work()
            return textures.static.revision
        }
        // none yet: the missing texture, which is no texture of the provider
        assertSame(drawn(provider, stone), textures.debugTexture)
        val none = frame()
        val first = next(red)
        textures.early = { CompletableFuture.completedFuture(first) }
        assertTrue(frame() > none, "nothing is drawn again")
        val before = drawn(provider, stone)
        assertEquals(before.argb(0, 0), red)

        val shown = frame()
        textures.early = { CompletableFuture() }
        assertEquals(frame(), shown)
        assertSame(drawn(provider, stone), before)
        textures.early = { null }
        assertEquals(frame(), shown)

        val second = next(blue)
        textures.early = { CompletableFuture.completedFuture(second) }
        assertTrue(frame() > shown, "nothing is drawn again")
        assertFalse(before in textures.static.uploaded())
        assertEquals(drawn(provider, stone).argb(0, 0), blue)
        assertEquals(frame(), textures.static.revision)
    }

    fun `unknown ids take one layer, not one each`() = menus { session, provider ->
        fun draw() = TextureAtlasType.ALL.flatMapTo(HashSet()) { type -> List(20) { drawn(provider, ObjectComponent.AtlasSprite(type.atlasId, minecraft("absent_$it"))) } }
        val atlases = early(environment.assets)
        textures.early = { CompletableFuture.completedFuture(atlases) }
        val layers = textures.static.uploaded().size
        assertEquals(draw(), setOf(textures.debugTexture))
        assertEquals(textures.static.uploaded().size, layers)
        // each atlas of a session has a missing sprite of its own, that of the blocks is the missing texture
        join(session, provider, environment.assets, atlases.registry)
        assertEquals(draw().size, TextureAtlasType.ALL.size)
        assertEquals(textures.static.uploaded().size, layers + TextureAtlasType.ALL.size - 1)
    }

    fun `a texture removed while it loads registers no animation`() {
        val frames = arrayOf(minecraft("textures/block/lamp.png") to png(16, 32, red, blue), minecraft("textures/block/lamp.png.mcmeta") to """{"animation":{}}""".toByteArray())
        menus(*frames) { _, _ ->
            val sprite = early(environment.assets).registry[BLOCKS]!!.sprites.getValue(minecraft("block/lamp"))
            val static = textures.static
            val texture = Texture(SpriteTextureLoader(BLOCKS, sprite.id, sprite))
            static.push(texture)
            static.unloadSession()
            texture.load(this) // the worker is only done now
            assertNotNull(texture.animation)
            assertEquals(static.animator.size, 0)
            upload()
            assertFalse(texture in static.uploaded())

            val kept = Texture(SpriteTextureLoader(BLOCKS, sprite.id, sprite))
            static.push(kept)
            kept.load(this)
            assertEquals(static.animator.size, 1)
        }
    }

    fun `twenty joins leave no layer and no animation behind`() {
        val animated = arrayOf(minecraft("textures/block/lamp.png") to png(16, 32, red, blue), minecraft("textures/block/lamp.png.mcmeta") to """{"animation":{}}""".toByteArray())
        menus(red("stone"), *animated) { session, provider ->
            val menu = environment
            val lamp = ObjectComponent.AtlasSprite(BLOCKS.atlasId, minecraft("block/lamp"))
            val counts = List(20) {
                val atlases = early(menu.assets)
                textures.early = { CompletableFuture.completedFuture(atlases) }
                drawn(provider, stone)
                drawn(provider, lamp)
                val menus = Pair(textures.static.uploaded().size, textures.static.animator.size)
                join(session, provider, menu.assets, atlases.registry)
                queue.work()
                val joined = Pair(textures.static.uploaded().size, textures.static.animator.size)
                drawn(provider, lamp)
                leave(menu)
                listOf(menus, joined, Pair(textures.static.uploaded().size, textures.static.animator.size))
            }
            assertEquals(counts.toSet().size, 1, "$counts")
            val (menus, joined, left) = counts[0]
            assertEquals(menus.first - joined.first, 2)
            assertEquals(menus.second, 1)
            assertEquals(joined, left)
        }
    }

    fun `an animated sprite of the menus moves, one frame for each tick`() {
        val frames = arrayOf(minecraft("textures/block/lamp.png") to png(16, 32, red, blue), minecraft("textures/block/lamp.png.mcmeta") to """{"animation":{}}""".toByteArray())
        menus(*frames) { session, provider ->
            val atlases = early(environment.assets)
            textures.early = { CompletableFuture.completedFuture(atlases) }
            val lamp = ObjectComponent.AtlasSprite(BLOCKS.atlasId, minecraft("block/lamp"))
            val texture = drawn(provider, lamp)
            fun colors() = List(4) { texture.argb(0, 0).also { textures.static.animator.tick(1) } }
            assertEquals(colors(), listOf(red, blue, red, blue))
            // stepped once as well when the join took the same atlases, whose animations step with them
            textures.atlases = atlases.registry
            assertEquals(colors(), listOf(red, blue, red, blue))
        }
    }

    private fun RenderContext.bakeStone(): BlockState {
        val stone = requireSession().registries.block[minecraft("stone")]!!
        val model = BlockModel.deserialize(null, mapOf("textures" to mapOf("particle" to "block/stone")))
        val apply = SingleBlockStateApply(model)
        apply.load(textures)
        upload()
        return BlockState(stone, emptyMap(), BlockStateFlags.of(stone)).also { it.model = apply.bake()!! }
    }

    private fun RenderContext.spawn(state: BlockState): Texture {
        val session = requireSession()
        val data = BlockParticleData(state, ParticleTestUtil.type(session, "block"))
        return (ParticleTestUtil.create(session, "block", 0.5, 64.5, 0.5, data = data) as TerrainParticle).texture!!
    }

    /** rendering/textures rules 2, 42 and 43: a retained model texture resolves items then blocks on every reload, like a cold load; an items glyph stays bound to the items atlas. */
    fun `a retained model follows the winning atlas while an item glyph stays bound`() {
        val files = mapOf(
            minecraft("textures/block/stone.png") to png(16, 16, blue),
            minecraft("textures/misc/higher.png") to png(16, 16, red),
        )
        val source = alias("misc/higher", "block/stone")
        val upper = mutableMapOf(ITEMS.definitionPath to source)
        val context = EntityRendererTestUtil.createContext()
        context.prepare(files, upper)
        val state = context.bakeStone()
        val retained = context.spawn(state)
        val id = ObjectComponent.AtlasSprite(ITEMS.atlasId, minecraft("block/stone"))
        val bound = ObjectCodePointRenderer.Provider(context)[id]
        context.queue.work()
        assertEquals(retained.argb(0, 0), red)
        assertSame(bound.draw().sprite, retained.sprite)

        upper.clear()
        context.reloadTextures()
        val cold = EntityRendererTestUtil.createContext()
        cold.prepare(files, upper)
        assertEquals(cold.spawn(cold.bakeStone()).argb(0, 0), blue)
        assertSame(context.spawn(state), retained)
        assertEquals(retained.argb(0, 0), blue)
        assertSame(retained.sprite, context.textures.atlases!![BLOCKS]!!.sprites.getValue(id.sprite))
        assertSame(bound.draw().sprite, context.textures.atlases!![ITEMS]!!.missingSprite)

        upper[ITEMS.definitionPath] = source
        context.reloadTextures()
        assertEquals(retained.argb(0, 0), red)
        assertSame(bound.draw().sprite, retained.sprite)
    }

    /** rendering/textures rules 2 and 41: a glyph whose sprite was too large for any array is placed once a reload makes it fit. */
    fun `a rejected glyph alias recovers when retargeted to a small sprite`() {
        val context = EntityRendererTestUtil.createContext()
        val id = ObjectComponent.AtlasSprite(BLOCKS.atlasId, minecraft("block/alias"))
        val upper = mutableMapOf(BLOCKS.definitionPath to alias("misc/tall", id.sprite.path))
        context.prepare(mapOf(
            minecraft("textures/misc/tall.png") to png(16, DummyStaticTextureArray.MAX_RESOLUTION + 16, red),
            minecraft("textures/misc/small.png") to png(8, 8, blue),
        ), upper)
        val provider = ObjectCodePointRenderer.Provider(context)
        val glyph = provider[id] as ObjectCodePointRenderer
        context.queue.work()
        assertTrue(glyph.pending)

        upper[BLOCKS.definitionPath] = alias("misc/small", id.sprite.path)
        context.reloadTextures()
        assertFalse(glyph.pending)
        assertSame(provider[id].draw(), glyph.draw())
        assertEquals(glyph.draw().size, Vec2i(8, 8))
        assertEquals(glyph.draw().argb(0, 0), blue)
    }

    /** rendering/textures rules 2, 14 and 41: a filtered or rejected particle sprite draws the particles atlas missing sprite, never its file. */
    fun `particle renderer keeps filtered and rejected sprites in the particles atlas`() {
        val context = EntityRendererTestUtil.createContext()
        val file = minecraft("textures/particle/heart.png")
        val filter = """{"sources":[{"type":"filter","pattern":{"path":"^heart$"}}]}""".toByteArray()
        val upper = mutableMapOf(PARTICLES.definitionPath to filter)
        context.prepare(mapOf(
            file to png(8, 8, red),
            minecraft("textures/particle/angry.png") to png(16, 40, red),
            minecraft("textures/particle/angry.png.mcmeta") to """{"animation":{"width":16,"height":16}}""".toByteArray(),
        ), upper)
        val renderer = ParticleRenderer(context.requireSession(), context)
        try {
            val image = context.textures.static.create(file)
            renderer.init(SimpleLatch(0))
            context.upload()
            assertEquals(image.argb(0, 0), red)
            val drawn = mutableListOf<Texture>()
            val particle = object : BillboardParticle(context.requireSession(), 0.0, 0.0, 0.0) {
                override fun render(consumer: ParticleConsumer, partial: Float) {
                    drawn += consumer.texture(this)!!
                }
            }
            renderer.engine.add(particle)
            renderer.engine.tick()
            fun draw(set: ParticleSprites, missing: Boolean) {
                particle.sprites = set
                drawn.clear()
                renderer.prepareDrawAsync()
                val texture = drawn.single()
                val atlas = context.textures.atlases!![PARTICLES]!!
                assertTrue(texture.uploaded)
                assertEquals(texture.argb(0, 0), if (missing) 0xFF000000.toInt() else red)
                assertSame(texture.sprite, if (missing) atlas.missingSprite else atlas.sprites.getValue(set.names.single()))
            }
            val heart = ParticleSprites(listOf(minecraft("heart")))
            draw(heart, true)
            draw(ParticleSprites(listOf(minecraft("angry"))), true)
            upper.clear()
            context.reloadTextures()
            draw(heart, false)
            upper[PARTICLES.definitionPath] = filter
            context.reloadTextures()
            draw(heart, true)
            assertEquals(image.argb(0, 0), red)
        } finally {
            renderer.unload()
        }
    }

    /** Map decoration sprites come from the map_decorations atlas, follow pack definitions and filters and use its missing sprite. */
    fun `map decorations use the map decorations atlas and honor pack filters`() {
        val context = EntityRendererTestUtil.createContext()
        val file = minecraft("textures/map/decorations/red_x.png")
        val upper = mutableMapOf<ResourceLocation, ByteArray>()
        context.prepare(mapOf(file to png(8, 8, red)), upper)
        val atlas = MapDecorationsAtlas(context)
        try {
            atlas.load()
            val decoration = atlas.sprite(minecraft("red_x"))
            val missing = atlas.sprite(minecraft("absent"))
            context.upload()
            assertEquals(decoration.argb(0, 0), red)
            assertSame(decoration.sprite, context.textures.atlases!![MAP_DECORATIONS]!!.sprites.getValue(minecraft("red_x")))
            assertSame(missing.sprite, context.textures.atlases!![MAP_DECORATIONS]!!.missingSprite)

            upper[MAP_DECORATIONS.definitionPath] = """{"sources":[{"type":"filter","pattern":{"path":"^red_x$"}}]}""".toByteArray()
            context.reloadTextures()
            assertSame(decoration.sprite, context.textures.atlases!![MAP_DECORATIONS]!!.missingSprite)
            assertEquals(decoration.argb(0, 0), 0xFF000000.toInt())
        } finally {
            atlas.unload()
        }
    }

    /** rendering/textures rules 52 to 54, rendering/entity-light-shadows B11: the shadow stays its own full-size, unanimated file whatever atlas aliases it. */
    fun `standalone shadow registered before its atlas alias`() = shadow(true)
    fun `standalone shadow registered after its atlas alias`() = shadow(false)

    private fun shadow(first: Boolean) {
        val entities = EntityRendererTestUtil.create()
        val context = entities.context
        val source = """{"sources":[{"type":"single","resource":"misc/shadow","sprite":"block/alias"}]}""".toByteArray()
        val upper = mutableMapOf(BLOCKS.definitionPath to source)
        context.prepare(mapOf(
            ShadowRegister.TEXTURE to png(8, 16, red, blue),
            minecraft("textures/misc/shadow.png.mcmeta") to """{"texture":{"blur":true,"clamp":true},"animation":{}}""".toByteArray(),
        ), upper)
        val static = context.textures.static
        val base = static.uploaded().toSet()
        if (first) entities.features.shadow.init()
        val alias = context.textures.model(minecraft("textures/block/alias.png"))
        if (!first) entities.features.shadow.init()
        context.upload()

        val added = static.uploaded() - base
        assertEquals(added.size, 2)
        val shadow = added.single { it !== alias }
        fun checkShadow() {
            assertEquals(shadow.size, Vec2i(8, 16))
            assertEquals(shadow.argb(0, 0), red)
            assertEquals(shadow.argb(0, 8), blue)
            assertNull(shadow.animation)
            assertNull(shadow.sprite)
            assertEquals(shadow.sampler, TextureSampler(linear = true, addressing = TextureSampler.Addressing.CLAMP))
        }
        fun checkAlias() {
            assertSame(alias.sprite, context.textures.atlases!![BLOCKS]!!.sprites.getValue(minecraft("block/alias")))
            assertEquals(alias.size, Vec2i(8, 8))
            assertNotNull(alias.animation)
            assertEquals(alias.sampler, TextureSampler.SPRITE)
        }
        checkShadow()
        checkAlias()
        upper.clear()
        context.reloadTextures()
        checkShadow()
        assertSame(alias.sprite, context.textures.atlases!![BLOCKS]!!.missingSprite)
        assertEquals(static.animator.size, 0)
        upper[BLOCKS.definitionPath] = source
        context.reloadTextures()
        checkShadow()
        checkAlias()
    }

    /** A standalone file id stays its own image, ignores animation metadata and keeps blur. */
    fun `standalone file keeps its subrectangle transparency and ignores animation`() {
        val context = EntityRendererTestUtil.createContext()
        val file = minecraft("textures/block/sheet.png")
        val upper = mutableMapOf<ResourceLocation, ByteArray>()
        context.prepare(mapOf(
            file to png(8, 16, red, blue),
            minecraft("textures/block/sheet.png.mcmeta") to """{"animation":{},"texture":{"blur":true}}""".toByteArray(),
        ), upper)
        val texture = context.textures.static.create(file)
        context.upload()
        assertNull(texture.animation)
        assertNull(texture.sprite)
        assertEquals(texture.sampler, TextureSampler(linear = true, addressing = TextureSampler.Addressing.REPEAT))
        assertEquals(texture.getTransparency(0f, 0f, 0.5f, 0.5f), TextureTransparencies.OPAQUE)
        upper[file] = png(8, 16, red, 0x800000FF.toInt())
        upper[minecraft("textures/block/sheet.png.mcmeta")] = """{"texture":{"blur":true}}""".toByteArray()
        context.reloadTextures()
        assertEquals(texture.size, Vec2i(8, 16))
        assertEquals(texture.sampler, TextureSampler(linear = true, addressing = TextureSampler.Addressing.REPEAT))
        assertNull(texture.animation)
        assertEquals(texture.getTransparency(0f, 0f, 0.5f, 0.5f), TextureTransparencies.TRANSLUCENT)
        assertNull(texture.sprite)
    }

    /** rendering/textures rules 2, 42 and 43: an object glyph follows its own atlas and id across reloads, as the winning file sprite does. */
    fun `object glyph and winning item sprite follow their own atlas across reloads`() {
        val context = EntityRendererTestUtil.createContext()
        val file = minecraft("textures/item/sheet.png")
        val meta = minecraft("textures/item/sheet.png.mcmeta")
        val upper = mutableMapOf(BLOCKS.definitionPath to """{"sources":[{"type":"single","resource":"item/sheet","sprite":"block/alias"}]}""".toByteArray())
        context.prepare(mapOf(file to png(8, 16, red, blue), meta to """{"animation":{"frames":[0,0]}}""".toByteArray()), upper)
        val winner = context.textures.static.model(minecraft("item/sheet"))
        context.upload()
        val provider = ObjectCodePointRenderer.Provider(context)
        val id = ObjectComponent.AtlasSprite(BLOCKS.atlasId, minecraft("block/alias"))
        val glyph = provider[id]
        val absentInItems = provider[id.copy(atlas = ITEMS.atlasId)]
        context.queue.work()
        assertSame(absentInItems.draw().sprite, context.textures.atlases!![ITEMS]!!.missingSprite)
        val alias = glyph.draw()
        fun checkFrames(color: Int) {
            val atlases = context.textures.atlases!!
            assertSame(winner.sprite, atlases[ITEMS]!!.sprites.getValue(minecraft("item/sheet")))
            assertEquals(winner.argb(0, 0), color)
            assertEquals(alias.argb(0, 0), color)
            assertSame(alias.sprite, atlases[BLOCKS]!!.sprites.getValue(id.sprite))
            assertSame(glyph.draw(), alias)
            assertEquals(context.textures.static.animator.size, 2)
        }
        checkFrames(red)
        upper[meta] = """{"animation":{"frames":[1,1]}}""".toByteArray()
        context.reloadTextures()
        val refreshed = provider[id]
        context.queue.work()
        assertSame(refreshed.draw(), alias)
        checkFrames(blue)

        upper.remove(BLOCKS.definitionPath)
        context.reloadTextures()
        val missing = provider[id]
        context.queue.work()
        assertSame(missing.draw().sprite, context.textures.atlases!![BLOCKS]!!.missingSprite)
        assertSame(provider[id.copy(atlas = minecraft("unknown"))], ObjectCodePointRenderer.MISSING)
    }

    /** A glyph loaded but not yet uploaded at a reload is loaded again from the new atlases. */
    fun `reload between glyph load and queued upload uses the new first frame`() {
        val context = EntityRendererTestUtil.createContext()
        val file = minecraft("textures/item/sheet.png")
        val meta = minecraft("textures/item/sheet.png.mcmeta")
        val upper = mutableMapOf<ResourceLocation, ByteArray>()
        context.prepare(mapOf(file to png(8, 16, red, blue), meta to """{"animation":{"frames":[0,0]}}""".toByteArray()), upper)
        val named = context.textures.static.model(minecraft("item/sheet"))
        val id = ObjectComponent.AtlasSprite(ITEMS.atlasId, minecraft("item/sheet"))
        val glyph = ObjectCodePointRenderer.Provider(context)[id]
        context.textures.static.load(null)
        assertEquals(named.argb(0, 0), red)
        assertTrue((glyph as ObjectCodePointRenderer).pending)

        upper[meta] = """{"animation":{"frames":[1,1]}}""".toByteArray()
        context.reloadTextures()
        context.queue.work()
        for (texture in listOf(glyph.draw(), named)) {
            assertEquals(texture.argb(0, 0), blue)
            assertSame(texture.sprite, context.textures.atlases!![ITEMS]!![id.sprite])
        }
    }

    fun `flame register uses the animated blocks atlas fire sprites`() {
        val entities = EntityRendererTestUtil.create()
        val context = entities.context
        val upper = mutableMapOf(
            minecraft("textures/block/fire_0.png") to png(16, 32, red, blue),
            minecraft("textures/block/fire_0.png.mcmeta") to """{"animation":{}}""".toByteArray(),
            minecraft("textures/block/fire_1.png") to png(16, 32, blue, red),
            minecraft("textures/block/fire_1.png.mcmeta") to """{"animation":{}}""".toByteArray(),
        )
        context.prepare(mapOf(), upper)
        entities.features.flame.init()
        context.upload()
        val sprites = FlameRegister::class.java.getDeclaredField("sprites").apply { isAccessible = true }.get(entities.features.flame) as List<*>
        assertEquals(sprites.size, 2)
        val blocks = context.textures.atlases!![BLOCKS]!!
        for ((index, texture) in sprites.withIndex()) {
            texture as Texture
            val id = minecraft("block/fire_$index")
            assertSame(texture.sprite, blocks.sprites.getValue(id))
            assertNotNull(texture.animation)
        }
    }

    fun `fluid other than water or lava uses the missing fluid model`() {
        val context = EntityRendererTestUtil.createContext()
        context.prepare(mapOf(), mutableMapOf())
        val fluid = PixLyzerFluid(minecraft("test_fluid"))
        context.requireSession().registries.fluid[fluid.identifier] = fluid
        context.models.fluids.load(SimpleLatch(0))
        context.upload()
        val model = fluid.model
        assertNotNull(model)
        model!!
        val missing = context.textures.atlases!![BLOCKS]!!.missingSprite
        assertSame(model.still.sprite, missing)
        assertSame(model.flowing.sprite, missing)
        assertNull(model.overlay)
        assertNull(model.tint)
        assertEquals(model.still.transparency, TextureTransparencies.OPAQUE)
        assertEquals(model.flowing.transparency, TextureTransparencies.OPAQUE)
    }

    fun `fluid models use animated blocks atlas sprites`() {
        val context = EntityRendererTestUtil.createContext()
        val upper = mutableMapOf(
            minecraft("textures/block/water_still.png") to png(16, 32, red, blue),
            minecraft("textures/block/water_still.png.mcmeta") to """{"animation":{}}""".toByteArray(),
            minecraft("textures/block/water_flow.png") to png(16, 32, blue, red),
            minecraft("textures/block/water_flow.png.mcmeta") to """{"animation":{}}""".toByteArray(),
            minecraft("textures/block/water_overlay.png") to png(16, 16, blue),
            minecraft("textures/block/lava_still.png") to png(16, 32, red, blue),
            minecraft("textures/block/lava_still.png.mcmeta") to """{"animation":{}}""".toByteArray(),
            minecraft("textures/block/lava_flow.png") to png(16, 32, blue, red),
            minecraft("textures/block/lava_flow.png.mcmeta") to """{"animation":{}}""".toByteArray(),
        )
        context.prepare(mapOf(), upper)
        val water = WaterFluidModel().apply { load(context) }
        val lava = LavaFluidModel().apply { load(context) }
        context.upload()
        val blocks = context.textures.atlases!![BLOCKS]!!
        for ((texture, id) in listOf(
            water.still to minecraft("block/water_still"),
            water.flowing to minecraft("block/water_flow"),
            water.overlay!! to minecraft("block/water_overlay"),
            lava.still to minecraft("block/lava_still"),
            lava.flowing to minecraft("block/lava_flow"),
        )) {
            assertSame(texture.sprite, blocks.sprites.getValue(id))
        }
        assertNotNull(water.still.animation)
        assertNotNull(water.flowing.animation)
        assertNull(water.overlay!!.animation)
        assertNotNull(lava.still.animation)
        assertNotNull(lava.flowing.animation)
    }

    fun `skeletal block entity textures come from their atlases`() {
        val context = EntityRendererTestUtil.createContext()
        context.prepare(mapOf(minecraft("textures/entity/chest/normal.png") to png(64, 64, red)), mutableMapOf())
        val model = SkeletalModelBuilder.build(BlockEntityModels.CHEST_SINGLE)
        model.load(context, emptySet())
        context.upload()
        val name = minecraft("entity/chest/normal")
        val texture = model.loadedTextures.getValue(name).texture as Texture
        assertSame(texture.sprite, context.textures.atlases!![TextureAtlasType.CHESTS]!!.sprites.getValue(name))
        assertSame(context.textures.static[minecraft("textures/entity/chest/normal.png")], texture)
    }

}
