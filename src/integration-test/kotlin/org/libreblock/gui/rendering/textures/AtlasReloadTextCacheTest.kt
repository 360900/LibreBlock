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

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kutil.concurrent.queue.Queue
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.assets.properties.manager.AssetsManagerProperties
import org.libreblock.assets.properties.manager.pack.PackProperties
import org.libreblock.assets.session.SessionAssetsManager
import org.libreblock.config.profile.ProfileTestUtil.createProfiles
import org.libreblock.config.profile.profiles.rendering.textures.TextureFiltering
import org.libreblock.data.entities.block.sign.SignBlockEntity
import org.libreblock.data.entities.entities.animal.Pig
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.text.ObjectComponent
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.RenderEnvironment
import org.libreblock.gui.rendering.RenderLoader.reloadTextures
import org.libreblock.gui.rendering.chunk.entities.BlockEntityRenderSystem
import org.libreblock.gui.rendering.chunk.entities.renderer.sign.SignTextRenderer
import org.libreblock.gui.rendering.entities.EntitiesRenderer
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil.create
import org.libreblock.gui.rendering.entities.draw.EntityDrawer
import org.libreblock.gui.rendering.entities.feature.text.BillboardTextFeature
import org.libreblock.gui.rendering.entities.visibility.EntityVisibilityLevels
import org.libreblock.gui.rendering.font.manager.FontManager
import org.libreblock.gui.rendering.font.renderer.code.ObjectCodePointRenderer
import org.libreblock.gui.rendering.framebuffer.FramebufferManager
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.text.TextElement
import org.libreblock.gui.rendering.gui.mesh.GuiMeshCache
import org.libreblock.gui.rendering.gui.test.GuiRenderTestUtil
import org.libreblock.gui.rendering.renderer.renderer.RendererManager
import org.libreblock.gui.rendering.system.dummy.DummyRenderSystem
import org.libreblock.gui.rendering.system.dummy.buffer.DummyVertexBuffer
import org.libreblock.gui.rendering.textures.TextureTestUtil.Pack
import org.libreblock.gui.rendering.textures.TextureTestUtil.argb
import org.libreblock.gui.rendering.textures.TextureTestUtil.draw
import org.libreblock.gui.rendering.textures.TextureTestUtil.png
import org.libreblock.gui.rendering.textures.TextureTestUtil.prepare
import org.libreblock.gui.rendering.textures.atlas.BuiltTextureAtlas
import org.libreblock.gui.rendering.textures.atlas.TextureAtlasRegistry
import org.libreblock.gui.rendering.textures.atlas.TextureAtlasType
import org.libreblock.gui.rendering.textures.atlas.TextureAtlasType.BLOCKS
import org.libreblock.test.ITUtil.allocate
import org.libreblock.util.KUtil.startInit
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNotSame
import org.testng.Assert.assertSame
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/** data/resource-packs rule 37: a reload changing only atlases redraws cached object text. */
@Test(groups = ["textures"])
class AtlasReloadTextCacheTest {
    private val red = 0xFFFF0000.toInt()
    private val blue = 0xFF0000FF.toInt()
    private val aliasSource = "item/icon"

    private fun source() = """{"sources":[{"type":"single","resource":"$aliasSource","sprite":"block/alias"}]}""".toByteArray()
    private fun icon(color: Int) = minecraft("textures/$aliasSource.png") to png(8, 8, color)

    private fun gui(): Pair<GUIRenderer, MutableMap<ResourceLocation, ByteArray>> {
        val gui = GuiRenderTestUtil.create()
        val context = gui.context
        val upper = mutableMapOf(BLOCKS.definitionPath to source(), icon(red))
        val assets = SessionAssetsManager(AssetsManagerProperties(PackProperties(0))).apply { this += Pack(upper) }
        context::queue.forceSet(Queue(runner = Runnable::run))
        context.environment = RenderEnvironment(createProfiles(), assets, null)
        context.profile = context.environment.profiles.rendering
        context.font = FontManager().apply { objects = ObjectCodePointRenderer.Provider(context)::get }
        context.textures.atlases = TextureAtlasRegistry.build(assets, 4, TextureFiltering.NONE, 2, 16384)
        context.textures.static.load(null)
        context.textures.static.upload(null)
        return gui to upper
    }

    private fun entities(): Pair<EntitiesRenderer, MutableMap<ResourceLocation, ByteArray>> {
        val entities = EntityRendererTestUtil.create()
        val context = entities.context
        context::thread.forceSet(Thread.currentThread())
        context::framebuffer.forceSet(FramebufferManager::class.java.allocate())
        context::renderer.forceSet(RendererManager(context))
        val upper = mutableMapOf(BLOCKS.definitionPath to source(), icon(red))
        context.prepare(mapOf(), upper)
        context.textures.static.load(null)
        context.textures.static.upload(null)
        context.font = FontManager().apply { objects = ObjectCodePointRenderer.Provider(context)::get }
        return entities to upper
    }

    private fun atlasGlyph(context: RenderContext, id: ObjectComponent.AtlasSprite) = context.font.getObject(id).draw()

    fun `an atlas-only reload rebuilds cached GUI object text`() {
        val (gui, upper) = gui()
        val context = gui.context
        val id = ObjectComponent.AtlasSprite(BLOCKS.atlasId, minecraft("block/alias"))
        val text = ObjectComponent(id, id.fallback)
        val element = TextElement(gui, text, background = null)

        fun render() {
            val target = GuiMeshCache(context, gui.halfSize)
            element.render(Vec2f(10.0f, 10.0f), target, null)
            context.queue.work()
        }

        render()
        val revision = context.fontRevision
        val cache = element.cache.revision
        assertTrue(element.cacheUpToDate)
        assertSame(atlasGlyph(context, id).sprite, context.textures.atlases!![BLOCKS]!!.sprites.getValue(id.sprite))
        assertEquals(atlasGlyph(context, id).argb(0, 0), red)

        upper[minecraft("textures/$aliasSource.png")] = png(8, 8, blue)
        context.reloadTextures()
        render()

        assertTrue(context.fontRevision > revision, "an atlas-only reload did not invalidate text caches")
        assertTrue(element.cache.revision != cache, "the cached GUI mesh was not rebuilt")
        assertEquals(element.cache.fonts, context.fontRevision)
        assertSame(atlasGlyph(context, id).sprite, context.textures.atlases!![BLOCKS]!!.sprites.getValue(id.sprite))
        assertEquals(atlasGlyph(context, id).argb(0, 0), blue)
    }

    /** A join lays out its HUD on workers while the atlases change under it */
    fun `a sprite read while the atlases change is not kept for the new ones`() {
        val (gui, _) = gui()
        val context = gui.context
        val atlases = context.textures.atlases!!
        val reading = CountDownLatch(1)
        val resume = CountDownLatch(1)
        val slow = object : Map<TextureAtlasType, BuiltTextureAtlas> by atlases.atlases {
            override fun get(key: TextureAtlasType): BuiltTextureAtlas? {
                reading.countDown()
                check(resume.await(30, TimeUnit.SECONDS))
                return atlases.atlases[key]
            }
        }
        val provider = ObjectCodePointRenderer.Provider(context)
        val sprite = ObjectComponent.AtlasSprite(BLOCKS.atlasId, minecraft("block/alias"))
        val other = ObjectComponent.AtlasSprite(BLOCKS.atlasId, minecraft("block/other"))
        context.textures.atlases = TextureAtlasRegistry(slow, atlases.assets)
        val old = CompletableFuture.supplyAsync { provider[sprite] }
        assertTrue(reading.await(30, TimeUnit.SECONDS))

        context.textures.atlases = atlases
        val next = thread { provider[other] }
        fun waits() = next.state == Thread.State.BLOCKED && next.stackTrace.firstOrNull()?.className == provider.javaClass.name
        while (next.isAlive && !waits()) Thread.sleep(1)
        resume.countDown()
        next.join()
        val stale = old.get(30, TimeUnit.SECONDS)
        assertNotSame(provider[sprite], stale)
    }

    fun `an atlas-only reload rebuilds cached sign object text`() {
        val (entities, upper) = entities()
        val context = entities.context
        val id = ObjectComponent.AtlasSprite(BLOCKS.atlasId, minecraft("block/alias"))
        val line = ObjectComponent(id, id.fallback)
        val signState = context.requireSession().registries.block[minecraft("oak_sign")]!!.states.default
        val entity = SignBlockEntity(context.requireSession(), BlockPosition.EMPTY, signState)
        entity.front.text[0] = line
        entity.front.filtered[0] = line
        val renderer = SignTextRenderer(entity, context)
        context.requireSession().player.startInit()
        val system = context.system as DummyRenderSystem
        val drawn = mutableListOf<DummyVertexBuffer>()
        system.onDraw = { drawn += it as DummyVertexBuffer }
        try {
            context.font.getObject(id)
            context.queue.work()
            assertSame(atlasGlyph(context, id).sprite, context.textures.atlases!![BLOCKS]!!.sprites.getValue(id.sprite))
            assertEquals(atlasGlyph(context, id).argb(0, 0), red)
            renderer.draw()
            val first = drawn.last()

            upper[minecraft("textures/$aliasSource.png")] = png(8, 8, blue)
            context.reloadTextures()
            drawn.clear()
            renderer.draw()
            val rebuilt = drawn.last()
            assertNotSame(rebuilt, first, "the cached sign mesh kept stale object glyphs")
            assertSame(atlasGlyph(context, id).sprite, context.textures.atlases!![BLOCKS]!!.sprites.getValue(id.sprite))
            assertEquals(atlasGlyph(context, id).argb(0, 0), blue)
        } finally {
            system.onDraw = null
            renderer.unload()
            BlockEntityRenderSystem.unload(context)
        }
    }

    fun `an atlas-only reload rebuilds cached name-tag object text`() {
        val (entities, upper) = entities()
        val context = entities.context
        val id = ObjectComponent.AtlasSprite(BLOCKS.atlasId, minecraft("block/alias"))
        val feature = BillboardTextFeature(entities.create(Pig), ObjectComponent(id, id.fallback))
        val system = context.system as DummyRenderSystem
        val drawn = mutableListOf<DummyVertexBuffer>()
        system.onDraw = { drawn += it as DummyVertexBuffer }
        fun frame(): DummyVertexBuffer {
            drawn.clear()
            feature.compute()
            feature.collect(EntityDrawer(entities))
            feature.faded.prepare()
            feature.faded.draw()
            return drawn.single()
        }
        try {
            feature.updateVisibility(EntityVisibilityLevels.VISIBLE)
            feature.compute()
            feature.collect(EntityDrawer(entities))
            context.queue.work()
            val first = frame()
            assertSame(frame(), first)
            assertEquals(atlasGlyph(context, id).argb(0, 0), red)

            upper[minecraft("textures/$aliasSource.png")] = png(8, 8, blue)
            context.reloadTextures()
            assertNotSame(frame(), first, "the cached name-tag mesh kept stale object glyphs")
            assertEquals(atlasGlyph(context, id).argb(0, 0), blue)
        } finally {
            system.onDraw = null
            feature.unload()
        }
    }
}
