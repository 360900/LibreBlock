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
import de.bixilon.kutil.latch.AbstractLatch
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.assets.AssetsManager
import org.libreblock.assets.MemoryAssetsManager
import org.libreblock.assets.pack.AssetsManagerPackResources
import org.libreblock.assets.pack.Pack as ResourcePack
import org.libreblock.assets.pack.PackMetadata
import org.libreblock.assets.pack.PackPosition
import org.libreblock.assets.pack.PackSource
import org.libreblock.assets.pack.PackSources
import org.libreblock.assets.pack.PackStackAssetsManager
import org.libreblock.assets.properties.manager.AssetsManagerProperties
import org.libreblock.assets.properties.manager.pack.PackProperties
import org.libreblock.assets.session.SessionAssetsManager
import org.libreblock.config.profile.ProfileTestUtil.createProfiles
import org.libreblock.config.profile.SelectedProfiles
import org.libreblock.config.profile.profiles.rendering.textures.TextureFiltering
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.RenderEnvironment
import org.libreblock.gui.rendering.RenderLoader.reloadTextures
import org.libreblock.gui.rendering.reload.ReloadFrames
import org.libreblock.gui.rendering.shader.Shader
import org.libreblock.gui.rendering.shader.types.TextureShader
import org.libreblock.gui.rendering.system.base.RenderSystem
import org.libreblock.gui.rendering.system.base.texture.TextureSampler
import org.libreblock.gui.rendering.system.base.texture.TextureTransparencies
import org.libreblock.gui.rendering.system.base.texture.data.buffer.RGBA8Buffer
import org.libreblock.gui.rendering.system.base.texture.loader.SpriteTextureLoader
import org.libreblock.gui.rendering.system.base.texture.loader.TextureLoader
import org.libreblock.gui.rendering.system.base.texture.loader.TextureLoaderResult
import org.libreblock.gui.rendering.system.base.texture.loader.file.PNGTextureLoader
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTextureIds
import org.libreblock.gui.rendering.system.base.texture.texture.Texture
import org.libreblock.gui.rendering.system.dummy.DummyRenderSystem
import org.libreblock.gui.rendering.system.dummy.shader.DummyNativeShader
import org.libreblock.gui.rendering.system.dummy.texture.DummyTextureManager
import org.libreblock.gui.rendering.textures.TextureTestUtil.upload
import org.libreblock.gui.rendering.textures.atlas.TextureAssetAccess
import org.libreblock.gui.rendering.textures.atlas.TextureAtlasRegistry
import org.libreblock.gui.rendering.textures.atlas.TextureAtlasType
import org.libreblock.test.ITUtil.allocate
import org.libreblock.test.LogCapture
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNotNull
import org.testng.Assert.assertNotSame
import org.testng.Assert.assertNull
import org.testng.Assert.assertSame
import org.testng.Assert.assertThrows
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.FileNotFoundException
import java.io.InputStream
import javax.imageio.ImageIO

@Test(groups = ["textures"])
class TextureLoadingTest {

    private class Pack(val files: Map<ResourceLocation, ByteArray>) : AssetsManager {
        override val loaded = true
        override fun get(path: ResourceLocation): InputStream = getOrNull(path) ?: throw FileNotFoundException(path.toString())
        override fun getOrNull(path: ResourceLocation): InputStream? = files[path]?.let(::ByteArrayInputStream)
        override fun load(latch: AbstractLatch?) = Unit
        override fun unload() = Unit
        override fun getAssetsManager(path: ResourceLocation): AssetsManager? = if (path in files) this else null
        override fun listAssets(prefix: String, suffix: String) = files.keys.filterTo(linkedSetOf()) { it.path.startsWith(prefix) && it.path.endsWith(suffix) }
    }

    private fun png(width: Int, height: Int, argb: Int, bottom: Int = argb) = ByteArrayOutputStream().also { out ->
        ImageIO.write(BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB).apply { for (y in 0 until height) for (x in 0 until width) setRGB(x, y, if (y < height / 2) argb else bottom) }, "png", out)
    }.toByteArray()

    private fun context(atlases: Boolean): RenderContext {
        val assets = SessionAssetsManager(AssetsManagerProperties(PackProperties(0)))
        assets += Pack(mapOf(
            minecraft("textures/entity/plain.png") to png(4, 4, 0x80FF0000.toInt()),
            minecraft("textures/entity/broken.png") to png(4, 4, 0xFFFFFFFF.toInt()),
            minecraft("textures/entity/broken.png.mcmeta") to """{"texture":{"clamp":1}}""".toByteArray(),
            minecraft("textures/block/stone.png") to png(16, 16, 0xFF7F7F7F.toInt()),
            minecraft("textures/block/lamp.png") to png(16, 32, 0xFFFFFF00.toInt()),
            minecraft("textures/block/lamp.png.mcmeta") to """{"animation":{}}""".toByteArray(),
            minecraft("textures/misc/blurred.png") to png(4, 4, 0xFFFFFFFF.toInt()),
            minecraft("textures/misc/blurred.png.mcmeta") to """{"texture":{"blur":true}}""".toByteArray(),
            minecraft("textures/misc/clamped.png") to png(4, 4, 0xFFFFFFFF.toInt()),
            minecraft("textures/misc/clamped.png.mcmeta") to """{"texture":{"blur":false,"clamp":true}}""".toByteArray(),
            minecraft("textures/misc/forcefield.png") to png(24, 24, 0xFFFFFFFF.toInt()),
            minecraft("textures/misc/forcefield.png.mcmeta") to """{"texture":{"mipmap_strategy":"mean","alpha_cutoff_bias":0.5}}""".toByteArray(),
            minecraft("textures/gui/sprites/widget/plain.png") to png(20, 4, 0xFFFFFFFF.toInt()),
            minecraft("textures/gui/sprites/widget/plain.png.mcmeta") to """{"texture":{"blur":true}}""".toByteArray(),
        ))
        return context(assets, atlases)
    }

    /** Also for the textures of post effects */
    fun `an absent, broken or invalid standalone image is the missing image`() {
        val good = minecraft("textures/effect/good.png")
        val broken = minecraft("textures/effect/broken.png")
        val invalid = minecraft("textures/effect/invalid.png")
        val assets = Pack(mapOf(good to png(4, 4, 0xFFFF0000.toInt()), broken to byteArrayOf(1), invalid to png(4, 4, 0xFFFF0000.toInt()), minecraft("textures/effect/invalid.png.mcmeta") to "{".toByteArray()))
        assertEquals(TextureAssetAccess.standalone(assets, good).getR(0, 0), 0xFF)
        for (file in listOf(broken, invalid, minecraft("textures/effect/absent.png"))) {
            val image = TextureAssetAccess.standalone(assets, file)
            assertEquals(image.size, Vec2i(16, 16))
            assertEquals(image.getR(8, 0), 0xF8)
        }
    }

    private fun context(assets: SessionAssetsManager, atlases: Boolean): RenderContext {
        val context = RenderContext::class.java.allocate()
        context::system.forceSet(DummyRenderSystem(context))
        context::textures.forceSet(DummyTextureManager(context))
        context.environment = RenderEnvironment(SelectedProfiles::class.java.allocate(), assets, null)
        context::profile.forceSet(createProfiles().rendering)
        if (atlases) context.textures.atlases = TextureAtlasRegistry.build(assets, 4, TextureFiltering.NONE, 2, 16384)
        return context
    }

    private fun load(context: RenderContext, path: String) = Texture(PNGTextureLoader(minecraft(path))).apply { load(context) }

    private fun Texture.argb(x: Int, y: Int) = data.collect()[0].let { (it.getA(x, y) shl 24) or (it.getR(x, y) shl 16) or (it.getG(x, y) shl 8) or it.getB(x, y) }

    fun `absent standalone texture is the missing image`() {
        val texture = load(context(false), "textures/entity/none.png")
        assertEquals(texture.size.x, 16)
        assertEquals(texture.argb(8, 0), 0xFFF800F8.toInt())
        assertEquals(texture.argb(0, 0), 0xFF000000.toInt())
        assertNull(texture.sprite)
    }

    fun `invalid texture section is the missing image`() {
        assertEquals(load(context(false), "textures/entity/broken.png").argb(8, 0), 0xFFF800F8.toInt())
    }

    fun `standalone texture keeps its pixels`() {
        val texture = load(context(true), "textures/entity/plain.png")
        assertEquals(texture.size.x, 4)
        assertEquals(texture.argb(1, 1), 0x80FF0000.toInt())
        assertEquals(texture.transparency, TextureTransparencies.TRANSLUCENT)
        assertNull(texture.sprite)
    }

    fun `standalone texture sampler follows its texture section`() {
        val context = context(true)
        assertEquals(load(context, "textures/misc/blurred.png").sampler, TextureSampler(linear = true, addressing = TextureSampler.Addressing.REPEAT))
        assertEquals(load(context, "textures/misc/clamped.png").sampler, TextureSampler(linear = false, addressing = TextureSampler.Addressing.CLAMP))
        assertEquals(load(context, "textures/entity/plain.png").sampler, TextureSampler.STANDALONE)
    }

    fun `missing or invalid standalone texture is nearest and repeat`() {
        assertEquals(load(context(false), "textures/entity/none.png").sampler, TextureSampler.STANDALONE)
        assertEquals(load(context(false), "textures/entity/broken.png").sampler, TextureSampler.STANDALONE)
    }

    fun `atlas sprites ignore blur and clamp, gui sprites clamp`() {
        val context = context(true)
        val stone = Texture(SpriteTextureLoader(TextureAtlasType.BLOCKS, minecraft("block/stone"))).apply { load(context) }
        assertEquals(stone.sampler, TextureSampler.SPRITE)
        val gui = Texture(SpriteTextureLoader(TextureAtlasType.GUI, minecraft("widget/plain"))).apply { load(context) }
        assertEquals(gui.sprite?.id, minecraft("widget/plain"))
        assertEquals(gui.sampler, TextureSampler.GUI)
        assertEquals(load(context, "textures/gui/sprites/widget/plain.png").sampler, TextureSampler(linear = true, addressing = TextureSampler.Addressing.REPEAT))
    }

    fun `standalone file ids load the exact file while sprite ids load atlas sprites`() {
        val context = context(true)
        context.textures.static.load(null)
        context.textures.static.upload(null)
        context.textures.static.rebuild(4)
        val gui = Texture(SpriteTextureLoader(TextureAtlasType.GUI, minecraft("widget/plain"))).apply { load(context) }
        assertEquals(gui.data.collect().size, 1)
        val stoneFile = load(context, "textures/block/stone.png")
        assertNull(stoneFile.sprite)
        assertEquals(stoneFile.size, Vec2i(16, 16))
        assertEquals(stoneFile.argb(3, 3), 0xFF7F7F7F.toInt())
        assertEquals(stoneFile.sampler, TextureSampler.STANDALONE)
        val lampFile = load(context, "textures/block/lamp.png")
        assertNull(lampFile.sprite)
        assertNull(lampFile.animation)
        assertEquals(lampFile.size, Vec2i(16, 32))
        val stone = Texture(SpriteTextureLoader(TextureAtlasType.BLOCKS, minecraft("block/stone"))).apply { load(context) }
        assertEquals(stone.sprite?.id, minecraft("block/stone"))
        assertEquals(stone.argb(3, 3), 0xFF7F7F7F.toInt())
        assertEquals(stone.data.collect().size, 5)
        val lamp = Texture(SpriteTextureLoader(TextureAtlasType.BLOCKS, minecraft("block/lamp"))).apply { load(context) }
        assertNotNull(lamp.animation)
        assertEquals(lamp.size, Vec2i(16, 16))
        assertEquals(context.textures.static.animator.size, 1)
    }

    /** Only the render thread may look at the layers, it changes them without a lock. */
    fun `a rebuild takes its textures in a frame`() {
        val context = context(false)
        val static = context.textures.static
        var loads = 0
        val late = Texture(object : TextureLoader {
            override fun load(context: RenderContext) = TextureLoaderResult(RGBA8Buffer(Vec2i(16, 16))).also { loads++ }
        }, 0)
        context.upload()
        val frames = ReloadFrames { action ->
            if (loads == 0) {
                static.push(late)
                context.upload()
                assertEquals(loads, 1)
            }
            action()
        }
        assertNotNull(static.prepareRebuild(0, frames = frames))
        assertEquals(loads, 2)
    }

    fun `atlas maximum side is limited by the single allocation size`() {
        val context = context(true)
        val system = context.system
        context::system.forceSet(object : RenderSystem by system {
            override val maxSingleAllocationBytes: Long = 4L * 16 * 16
        })
        assertThrows(IllegalStateException::class.java) { context.reloadTextures() }
    }

    fun `world border mip chain follows trailing zero bits and ignores metadata`() {
        val texture = load(context(true), "textures/misc/forcefield.png")
        assertEquals(texture.size, Vec2i(24, 24))
        assertEquals(texture.data.collect().map { it.size.x }, listOf(24, 12, 6, 3))
    }

    fun `reload fails on invalid already loaded standalone texture and uses missing image when absent`() {
        val assets = SessionAssetsManager(AssetsManagerProperties(PackProperties(0)))
        val pack = MemoryAssetsManager()
        val file = minecraft("textures/entity/reload.png")
        val meta = minecraft("textures/entity/reload.png.mcmeta")
        pack.push(file, png(4, 4, 0xFFFFFFFF.toInt()))
        assets += pack
        val context = context(assets, false)
        val static = context.textures.static
        val texture = static.create(file)
        static.load(null)
        static.upload(null)
        assertTrue(texture.uploaded)
        pack.push(meta, """{"texture":{"clamp":1}}""")
        assertThrows(IllegalArgumentException::class.java) { static.rebuild(0) }
        assertTrue(texture.uploaded)
        assertEquals(texture.size, Vec2i(4, 4))
        assertThrows(IllegalArgumentException::class.java) { static.rebuild(0) }
        pack.remove(meta)
        pack.remove(file)
        val lines = LogCapture.errors { static.rebuild(0) } // read on a worker
        assertEquals(lines.filter { "WARN" in it && "reload.png" in it }, emptyList<String>()) // it left with its pack
        assertEquals(texture.size, Vec2i(16, 16))
        assertEquals(texture.argb(8, 0), 0xFFF800F8.toInt())
    }

    fun `rebuild reloads every uploaded texture from the current atlases with the new mipmap levels`() {
        val context = context(true)
        val static = context.textures.static
        val stone = static.model(minecraft("block/stone"))
        val lamp = static.model(minecraft("block/lamp"))
        static.load(null)
        static.upload(null)
        val animation = lamp.animation!!
        val sprite = stone.sprite!!
        assertEquals(stone.data.collect().size, 5)

        context.textures.atlases = TextureAtlasRegistry.build(context.environment.assets, 2, TextureFiltering.NONE, 2, 16384)
        static.rebuild(2)

        assertEquals(static.mipmaps, 2)
        assertNotSame(stone.sprite, sprite)
        assertEquals(stone.data.collect().map { it.size.x }, listOf(16, 8, 4))
        assertEquals(lamp.data.collect().size, 3)
        assertNotSame(lamp.animation, animation)
        assertEquals(static.animator.size, 1)
    }

    /** A 24 texel wide sprite lowers the blocks atlas to 3 levels below 4, and no sprite gets a level 4. */
    fun `the arrays keep no more mipmap levels than the blocks atlas`() {
        val assets = SessionAssetsManager(AssetsManagerProperties(PackProperties(0)))
        assets += Pack(mapOf(
            minecraft("textures/block/stone.png") to png(16, 16, 0xFF7F7F7F.toInt()),
            minecraft("textures/block/wide.png") to png(24, 24, 0xFF7F7F7F.toInt()),
        ))
        val context = context(assets, true)
        val static = context.textures.static
        val stone = static.model(minecraft("block/stone"))
        static.load(null)
        static.upload(null)
        static.rebuild(4)

        assertEquals(context.textures.atlases!![TextureAtlasType.BLOCKS]!!.mipLevel, 3)
        assertEquals(static.mipmaps, 3)
        assertEquals(stone.data.collect().map { it.size.x }, listOf(16, 8, 4, 2))

        val sprite = stone.sprite
        static.rebuild(4, reload = false)
        assertSame(stone.sprite, sprite)
    }

    private fun Texture.checkPixels(width: Int, height: Int, top: Int, bottom: Int = top) {
        assertEquals(size, Vec2i(width, height))
        val levels = data.collect()
        assertEquals(levels.size, 1)
        for ((level, image) in levels.withIndex()) {
            assertEquals(image.size, Vec2i(width shr level, height shr level))
            for (y in 0 until image.size.y) for (x in 0 until image.size.x) {
                assertEquals(image.getRGBA(x, y).argb, if (y < image.size.y / 2) top else bottom, "$loader level $level at $x,$y")
            }
        }
    }

    /** A 16x32 animated particle sheet whose metadata a higher pack can filter out. */
    private inner class ParticlePacks {
        val sheet = minecraft("textures/particle/angry.png")
        val small = minecraft("textures/particle/bubble.png")
        val large = minecraft("textures/particle/bubble_white.png")
        val sheetSprite = minecraft("angry")
        val smallSprite = minecraft("bubble")
        val largeSprite = minecraft("bubble_white")
        val green = 0xFF00FF00.toInt()
        val blue = 0xFF0000FF.toInt()
        private val files = Pack(mapOf(
            sheet to png(16, 32, green, blue),
            sheet.suffix(".mcmeta") to """{"animation":{}}""".toByteArray(),
            small to png(16, 16, 0xFFFFFF00.toInt()),
            large to png(32, 32, 0xFFFF0000.toInt()),
        ))
        private val base = PackSources.vanilla { AssetsManagerPackResources(files) }
        private val metadata = PackMetadata.read("""{"pack":{"description":"Filter","min_format":104,"max_format":104},"filter":{"block":[{"namespace":"minecraft","path":"^textures/particle/angry\\.png\\.mcmeta$"}]}}""".toByteArray())!!
        private val filter = ResourcePack("filter", "Filter", PackSource.FOLDER, false, PackPosition.TOP, false, null, metadata) { AssetsManagerPackResources(Pack(emptyMap())) }

        private fun packs(filtered: Boolean) = if (filtered) listOf(base, filter) else listOf(base)

        fun cold(filtered: Boolean, large: Boolean = true): RenderContext {
            val assets = SessionAssetsManager(AssetsManagerProperties(PackProperties(104)))
            val stack = PackStackAssetsManager(files, packs(filtered))
            assets.packs = stack
            assets += stack
            assets.load()
            val context = context(assets, true)
            val static = context.textures.static
            static.load(null)
            static.upload(null)
            static.rebuild(4)
            static.sprite(TextureAtlasType.PARTICLES, smallSprite)
            if (large) static.sprite(TextureAtlasType.PARTICLES, largeSprite)
            static.sprite(TextureAtlasType.PARTICLES, sheetSprite)
            static.load(null)
            static.upload(null)
            return context
        }

        fun reload(context: RenderContext, filtered: Boolean) {
            val assets = context.environment.assets
            assets.packs!!.reload(packs(filtered))
            context.textures.atlases = TextureAtlasRegistry.build(assets, 4, TextureFiltering.NONE, 2, 16384)
            context.textures.static.rebuild(4)
        }
    }

    /** Without its metadata the whole sheet is one sprite, which needs a 32x32 layer. */
    fun `a reload that grows a sprite moves it to a fitting layer like a cold start`() = with(ParticlePacks()) {
        val live = cold(false)
        val static = live.textures.static
        val particle = static.sprite(TextureAtlasType.PARTICLES, sheetSprite)
        val frameId = particle.shaderId
        val smallId = static.sprite(TextureAtlasType.PARTICLES, smallSprite).shaderId
        val largeId = static.sprite(TextureAtlasType.PARTICLES, largeSprite).shaderId
        val units = static.arrayIndices().toSet()
        val full = cold(true).textures.static.sprite(TextureAtlasType.PARTICLES, sheetSprite)
        assertNull(full.animation)
        assertEquals(full.transformV(1.0f), 1.0f)
        assertEquals(full.transformU(1.0f), 0.5f)
        assertEquals(ShaderTextureIds.array(full.shaderId), ShaderTextureIds.array(largeId))

        repeat(3) {
            reload(live, true)
            assertNull(particle.animation)
            assertEquals(static.animator.size, 0)
            assertEquals(particle.shaderId, full.shaderId)
            assertEquals(particle.transformUV(1.0f, 1.0f), full.transformUV(1.0f, 1.0f))
            particle.checkPixels(16, 32, green, blue)

            reload(live, false)
            assertEquals(static.animator.size, 1)
            assertSame(particle.animation!!.texture, particle)
            assertEquals(particle.shaderId, frameId)
            assertEquals(particle.transformU(1.0f), 1.0f)
            assertEquals(particle.transformV(1.0f), 1.0f)
            particle.checkPixels(16, 16, green)
            assertTrue(particle.animation!!.state.step())
            assertTrue(particle.animation!!.sync())
            particle.checkPixels(16, 16, blue)

            assertEquals(static.arrayIndices().toSet(), units)
            assertEquals(static.sprite(TextureAtlasType.PARTICLES, smallSprite).shaderId, smallId)
            assertEquals(static.sprite(TextureAtlasType.PARTICLES, largeSprite).shaderId, largeId)
        }
        static.unloadSession()
        assertEquals(static.animator.size, 0)
        assertEquals(static.arrayCount(), 0)
    }

    fun `a reload without room for a grown sprite keeps the old layers until recovery`() = with(ParticlePacks()) {
        val live = cold(false, large = false)
        val static = live.textures.static
        val units = live.system.textureUnits
        val initial = units.used
        val frame = static.sprite(TextureAtlasType.PARTICLES, sheetSprite)
        val id = frame.shaderId
        val native = DummyNativeShader(live)
        live.textures.use(object : Shader(native), TextureShader {
            override var textures = live.textures
        })
        val revision = static.revision

        units.limit = initial
        assertThrows(IllegalStateException::class.java) { reload(live, true) }
        assertEquals(static.revision, revision)
        assertEquals(units.used, initial)
        assertEquals(static.animator.size, 0)
        reload(live, false)
        assertEquals(frame.shaderId, id)
        assertSame(frame.animation!!.texture, frame)
        assertEquals(static.animator.size, 1)

        units.limit = initial + 1
        val unit = units.allocate().also(units::release)
        repeat(2) {
            reload(live, true)
            assertEquals(ShaderTextureIds.array(frame.shaderId), unit)
            assertEquals(native.samplers["uTextures[$unit]"], unit)
            reload(live, false)
            assertEquals(frame.shaderId, id)
            assertEquals(native.samplers["uTextures[$unit]"], 0)
            assertEquals(units.used, initial)
        }
    }
}
