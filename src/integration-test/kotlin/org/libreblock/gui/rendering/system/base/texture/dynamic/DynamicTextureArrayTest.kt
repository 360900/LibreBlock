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

package org.libreblock.gui.rendering.system.base.texture.dynamic

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec2.i.Vec2i
import de.bixilon.kutil.concurrent.queue.Queue
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.LibreBlockSIT
import org.libreblock.assets.multi.PriorityAssetsManager
import org.libreblock.assets.pack.DirectoryPackResources
import org.libreblock.assets.pack.Pack
import org.libreblock.assets.pack.PackPosition
import org.libreblock.assets.pack.PackSource
import org.libreblock.assets.pack.PackSources
import org.libreblock.assets.pack.PackStackAssetsManager
import org.libreblock.assets.properties.manager.AssetsManagerProperties
import org.libreblock.assets.properties.manager.pack.PackProperties
import org.libreblock.assets.session.SessionAssetsManager
import org.libreblock.config.profile.ProfileTestUtil.createProfiles
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.RenderEnvironment
import org.libreblock.gui.rendering.gui.gui.screen.container.ContainerTooltips
import org.libreblock.gui.rendering.gui.test.GuiRenderTestUtil
import org.libreblock.gui.rendering.shader.types.TextureShader
import org.libreblock.gui.rendering.system.base.texture.TextureSampler
import org.libreblock.gui.rendering.system.base.texture.data.buffer.RGBA8Buffer
import org.libreblock.gui.rendering.system.base.texture.loader.TextureLoader
import org.libreblock.gui.rendering.system.base.texture.loader.TextureLoaderResult
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTextureIds
import org.libreblock.gui.rendering.system.dummy.DummyRenderSystem
import org.libreblock.gui.rendering.system.dummy.texture.DummyDynamicTexture
import org.libreblock.gui.rendering.system.dummy.texture.DummyDynamicTextureArray
import org.libreblock.gui.rendering.textures.atlas.TextureSectionMeta
import org.libreblock.test.ITUtil.allocate
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNotSame
import org.testng.Assert.assertTrue
import org.testng.Assert.expectThrows
import org.testng.annotations.Test
import java.awt.image.BufferedImage
import java.io.FileNotFoundException
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import javax.imageio.ImageIO

@Test(groups = ["textures"])
class DynamicTextureArrayTest {

    /** Uploads like the OpenGL array: on the render thread, queued from any other, into storage a bulk [upload] allocates. */
    private class RecordingArray(context: RenderContext, initialSize: Int = 1) : DynamicTextureArray(context, initialSize, 0, 1) {
        val writes = mutableListOf<Pair<Int, Any>>()
        val bulk = mutableListOf<List<Pair<Int, Any>>>()

        /** Layers written outside the uploaded storage; asserted in the test thread, as the queue swallows failures */
        val outside = mutableListOf<Int>()
        val storage get() = allocatedLayers

        /** Runs between the bulk write and publishing the storage */
        var beforePublish = {}

        /** Runs in each single layer write, after the ownership check */
        var onWrite = {}

        override fun upload(index: Int, texture: DynamicTexture) {
            if (Thread.currentThread() !== context.thread) {
                context.queue += { upload(index, texture) }
                return
            }
            uploadOwned(index, texture) {
                if (index !in 0 until storage) outside += index
                writes += index to texture.identifier
                onWrite()
            }
        }

        override fun createTexture(identifier: Any, index: Int) = DummyDynamicTexture(identifier)
        override fun upload() {
            check(storage < 0) { "not unloaded" }
            val textures = this.textures
            val written = textures.withIndex().mapNotNull { (index, reference) -> reference?.get()?.takeIf { it.data != null }?.let { index to it } }
            bulk += written.map { (index, texture) -> index to texture.identifier }
            beforePublish()
            uploaded(textures.size, written)
        }

        override fun unload() = unloaded()
        override fun unsafeUse(shader: TextureShader, name: String) = Unit
    }

    /** A [RecordingArray] with its first storage uploaded */
    private fun uploaded(context: RenderContext) = RecordingArray(context).apply { upload(null) }

    private fun context() = RenderContext::class.java.allocate().apply {
        this::queue.forceSet(Queue())
        this::thread.forceSet(Thread.currentThread())
        this::system.forceSet(DummyRenderSystem(this))
    }

    private fun buffer(size: Int = 1, rgb: Int = 0) = RGBA8Buffer(Vec2i(size, size)).apply {
        for (y in 0 until size) for (x in 0 until size) setRGBA(x, y, rgb shr 16, (rgb shr 8) and 0xFF, rgb and 0xFF, 0xFF)
    }

    private fun loader(read: () -> TextureLoaderResult) = object : TextureLoader {
        override fun load(context: RenderContext) = read()
    }

    /** Counts how often a log message was built from it */
    private class Missing : FileNotFoundException() {
        var logged = 0
        override fun toString() = "missing".also { logged++ }
    }

    private fun <T> offThread(block: () -> T): T {
        var result: T? = null
        Thread { result = block() }.apply { start(); join() }
        return result!!
    }

    fun `a queued upload never writes a slot cleared and reused meanwhile`() {
        val context = context()
        val array = uploaded(context)
        val stale = offThread { array.pushOrUpdate("A", buffer()) }
        array.clear()
        val current = array.pushOrUpdate("B", buffer())
        context.queue.work()

        assertEquals(array.writes, listOf(0 to "B"))
        assertEquals(stale.state, DynamicTextureState.ERROR)
        assertEquals(current.state, DynamicTextureState.LOADED)
    }

    fun `clearing invalidates loaded textures`() {
        val context = context()
        val array = uploaded(context)
        val texture = array.pushOrUpdate("A", buffer())
        assertEquals(texture.state, DynamicTextureState.LOADED)
        array.clear()
        assertEquals(texture.state, DynamicTextureState.ERROR)
        assertEquals(array.pushOrUpdate("B", buffer()).state, DynamicTextureState.LOADED)
    }

    fun `a texture cleared while its layer is written stays failed`() {
        val array = uploaded(context())
        array.onWrite = { array.onWrite = {}; array.clear() }
        val texture = array.pushOrUpdate("A", buffer())
        assertEquals(array.writes, listOf(0 to "A"))
        assertEquals(texture.state, DynamicTextureState.ERROR)
    }

    fun `a queued update of a loaded texture is dropped once its slot is cleared`() {
        val context = context()
        val array = uploaded(context)
        val texture = array.pushOrUpdate("A", buffer())
        offThread { array.pushOrUpdate("A", buffer()) }
        array.clear()
        array.pushOrUpdate("B", buffer())
        context.queue.work()

        assertEquals(array.writes, listOf(0 to "A", 0 to "B"))
        assertEquals(texture.state, DynamicTextureState.ERROR)
    }

    fun `an upload queued before the first bulk upload waits for its storage`() {
        val context = context()
        val array = RecordingArray(context)
        val texture = offThread { array.pushOrUpdate("A", buffer()) }
        context.queue.work()
        assertEquals(array.writes, emptyList<Pair<Int, Any>>())
        assertEquals(array.outside, emptyList<Int>())
        assertEquals(texture.state, DynamicTextureState.LOADING)

        var storage: Int? = null
        texture.addListener { storage = array.storage; true }
        array.upload(null)
        assertEquals(array.bulk, listOf(listOf(0 to "A")))
        assertEquals(texture.state, DynamicTextureState.LOADED)
        assertEquals(storage, 1)
    }

    fun `a push that grows the array loads only once the grown storage is uploaded`() {
        val context = context()
        val array = uploaded(context)
        val first = array.pushOrUpdate("A", buffer())
        var storage: Int? = null
        val grown = offThread { array.pushOrUpdate("B", buffer()) }.apply { addListener { storage = array.storage; true } }
        context.queue.work()

        assertEquals(array.capacity, 2)
        assertEquals(array.outside, emptyList<Int>())
        assertEquals(array.bulk, listOf(emptyList(), listOf(0 to "A", 1 to "B")))
        assertEquals(grown.state, DynamicTextureState.LOADED)
        assertEquals(storage, 2)
        assertEquals(first.state, DynamicTextureState.LOADED)
    }

    fun `a synchronous push that grows the array does not write the old storage`() {
        val context = context()
        val array = uploaded(context)
        array.pushOrUpdate("A", buffer())
        val grown = array.pushOrUpdate("B", buffer())
        assertEquals(grown.state, DynamicTextureState.LOADING)
        context.queue.work()

        assertEquals(array.writes, listOf(0 to "A"))
        assertEquals(array.outside, emptyList<Int>())
        assertEquals(array.bulk.last(), listOf(0 to "A", 1 to "B"))
        assertEquals(grown.state, DynamicTextureState.LOADED)
    }

    fun `a texture whose data arrives after the bulk write loads only once its layer is written`() {
        val context = context()
        val array = uploaded(context)
        val gate = CountDownLatch(1)
        val texture = array.push("A") { gate.await(); buffer() }
        try {
            array.beforePublish = { offThread { array.pushOrUpdate("A", buffer()) } }
            array.reload()
            assertEquals(array.bulk.last(), emptyList<Pair<Int, Any>>())
            assertEquals(texture.state, DynamicTextureState.LOADING)

            context.queue.work()
            assertEquals(array.writes, listOf(0 to "A"))
            assertEquals(texture.state, DynamicTextureState.LOADED)
        } finally {
            gate.countDown()
        }
    }

    @Test(groups = ["textures"], timeOut = 10_000)
    fun `listeners do not run under the array lock`() {
        val context = context()
        val array = uploaded(context)
        val texture = offThread { array.pushOrUpdate("A", buffer()) }
        var pushed: DynamicTexture? = null
        texture.addListener { pushed = offThread { array.pushOrUpdate("B", buffer()) }; true }
        context.queue.work()
        assertEquals(texture.state, DynamicTextureState.LOADED)
        assertEquals(pushed!!.identifier, "B")
    }

    fun `a reload uploads a standalone texture once`() {
        val array = uploaded(context())
        val texture = array.pushStandalone("x", loader { TextureLoaderResult(buffer(16, RED)) }, async = false)
        array.reload()
        assertEquals(array.writes, listOf(0 to "x"))
        assertEquals(array.bulk, listOf(emptyList(), listOf(0 to "x")))
        assertEquals(texture.state, DynamicTextureState.LOADED)
    }

    fun `a standalone texture has one level in a mipmapped array`() {
        val array = DummyDynamicTextureArray(context(), mipmaps = 4)
        val texture = array.pushStandalone("x", loader { TextureLoaderResult(buffer(16, RED)) }, async = false)
        assertEquals(texture.data!!.collect().size, 1)
        assertEquals(array.layers[0]!!.size, 1)
        assertEquals(texture.state, DynamicTextureState.LOADED)
    }

    fun `a single level texture is uploaded without mipmaps and samples level zero`() {
        val array = DummyDynamicTextureArray(context(), mipmaps = 4)
        val texture = array.pushSingle("x", async = false) { buffer(16, RED) }
        assertEquals(texture.data!!.collect().size, 1)
        assertEquals(array.layers[0]!!.size, 1)
        assertEquals(texture.sampler, TextureSampler.STANDALONE)
        assertEquals(texture.shaderId, ShaderTextureIds.of(array.index, 0, ShaderTextureIds.SINGLE_LEVEL))
        array.reload()
        assertEquals(array.layers[0]!!.size, 1)
        assertEquals(texture.state, DynamicTextureState.LOADED)
    }

    fun `standalone layers are filled and flagged as their sampler says`() {
        val array = DummyDynamicTextureArray(context(), initialSize = 2, resolution = 4)
        val row = RGBA8Buffer(Vec2i(2, 1)).apply { setRGBA(0, 0, 255, 0, 0, 255); setRGBA(1, 0, 0, 0, 255, 255) }
        val repeat = array.pushStandalone("repeat", loader { TextureLoaderResult(row) }, async = false)
        val clamp = array.pushStandalone("clamp", loader { TextureLoaderResult(row, TextureSectionMeta(blur = true, clamp = true)) }, async = false)

        assertEquals((0 until 4).map { array.layers[0]!![0].getRGBA(it, 3).rgb }, listOf(RED, BLUE, RED, BLUE))
        assertEquals((0 until 4).map { array.layers[1]!![0].getRGBA(it, 3).rgb }, listOf(RED, BLUE, BLUE, BLUE))
        assertEquals(repeat.shaderId, ShaderTextureIds.of(array.index, 0))
        assertEquals(clamp.shaderId, ShaderTextureIds.of(array.index, 1) or ShaderTextureIds.LINEAR or ShaderTextureIds.CLAMP)
        clamp.state = DynamicTextureState.LOADING
        expectThrows(IllegalStateException::class.java) { clamp.shaderId }
    }

    fun `a missing standalone file is logged and drawn as the missing image on first use and on reload`() {
        LibreBlockSIT.setup()
        val array = DummyDynamicTextureArray(context(), resolution = 16)
        val missing = Missing()
        val texture = array.pushStandalone("x", loader { throw missing }, async = false)
        assertEquals(missing.logged, 1)
        array.reload()
        assertEquals(missing.logged, 2)

        assertEquals(texture.state, DynamicTextureState.LOADED)
        assertEquals(texture.data!!.buffer.getRGBA(8, 0).rgb, 0xF800F8)
        assertEquals(texture.sampler, TextureSampler.STANDALONE)
        assertEquals(texture.shaderId, ShaderTextureIds.of(array.index, 0))
    }

    fun `growing the array does not read standalone files again`() {
        val context = context()
        val array = DummyDynamicTextureArray(context, initialSize = 1)
        var reads = 0
        val first = array.pushStandalone("first", loader { if (++reads > 1) throw IllegalArgumentException("invalid metadata"); TextureLoaderResult(buffer(16, RED)) }, async = false)
        array.pushStandalone("second", loader { TextureLoaderResult(buffer(16, BLUE)) }, async = false)
        assertEquals(array.capacity, 2)
        context.queue.work()
        assertEquals(reads, 1)
        assertEquals(first.data!!.buffer.getRGBA(0, 0).rgb, RED)
    }

    fun `a reload during the first load fails only once that load finished`() {
        val array = DummyDynamicTextureArray(context())
        val entered = CountDownLatch(1)
        val gate = CountDownLatch(1)
        val invalid = AtomicBoolean()
        val texture = array.pushStandalone("x", loader {
            if (invalid.get()) throw IllegalArgumentException("invalid metadata")
            entered.countDown()
            assertTrue(gate.await(10, TimeUnit.SECONDS))
            TextureLoaderResult(buffer(16, RED))
        })
        assertTrue(entered.await(10, TimeUnit.SECONDS))
        invalid.set(true)
        gate.countDown()
        expectThrows(IllegalArgumentException::class.java) { array.reload() }
        assertEquals(texture.await().state, DynamicTextureState.LOADED)
        assertEquals(array.layers[0]!![0].getRGBA(0, 0).rgb, RED)
    }

    fun `a first load finishing after a reload does not overwrite it`() {
        val array = DummyDynamicTextureArray(context())
        val entered = CountDownLatch(1)
        val gate = CountDownLatch(1)
        val reloaded = CountDownLatch(1)
        val written = CountDownLatch(1)
        val rgb = AtomicInteger(RED)
        array.aroundLayerUpload = { assertTrue(reloaded.await(10, TimeUnit.SECONDS)); it(); written.countDown() }
        val texture = array.pushStandalone("x", loader {
            val read = rgb.get()
            entered.countDown()
            assertTrue(gate.await(10, TimeUnit.SECONDS))
            TextureLoaderResult(buffer(16, read))
        })
        assertTrue(entered.await(10, TimeUnit.SECONDS))
        rgb.set(BLUE)
        val reload = Thread { array.reload() }.apply { start() }
        gate.countDown()
        reload.join()
        reloaded.countDown()
        assertTrue(written.await(10, TimeUnit.SECONDS))
        assertEquals(texture.data!!.buffer.getRGBA(0, 0).rgb, BLUE)
        assertEquals(array.layers[0]!![0].getRGBA(0, 0).rgb, BLUE)
    }

    private fun session(root: Path, name: String, rgb: Int): SessionAssetsManager {
        val pack = root.resolve(name)
        val file = pack.resolve("assets/minecraft/textures/mob_effect/speed.png")
        Files.createDirectories(file.parent)
        ImageIO.write(BufferedImage(1, 1, BufferedImage.TYPE_INT_RGB).apply { setRGB(0, 0, rgb) }, "png", file.toFile())
        val packs = PackStackAssetsManager(PriorityAssetsManager(), emptyList())
        packs.reload(listOf(Pack(name, name, PackSource.FOLDER, false, PackPosition.TOP, false, null, PackSources.VANILLA_METADATA) { DirectoryPackResources(pack) }))
        return SessionAssetsManager(AssetsManagerProperties(PackProperties(0))).apply { this += packs; this.packs = packs }
    }

    private fun DynamicTexture.await(): DynamicTexture {
        val loaded = CountDownLatch(1)
        addListener { loaded.countDown(); true }
        if (state == DynamicTextureState.LOADING) assertTrue(loaded.await(10, TimeUnit.SECONDS))
        return this
    }

    fun `an effect icon of another session is not reused`() {
        LibreBlockSIT.setup()
        val root = Files.createTempDirectory("libreblock-effects")
        try {
            val gui = GuiRenderTestUtil.create(Vec2f(960, 540))
            gui.context::queue.forceSet(Queue())
            val effect = ResourceLocation("minecraft", "speed")
            gui.context.environment = RenderEnvironment(createProfiles(), session(root, "a", RED), null)
            val first = ContainerTooltips.loadEffectIcon(gui, HashMap(), effect).await()
            gui.context.environment = RenderEnvironment(createProfiles(), session(root, "b", BLUE), null)
            val second = ContainerTooltips.loadEffectIcon(gui, HashMap(), effect)
            gui.context.queue.work() // the second icon grew the array
            second.await()

            assertNotSame(second, first)
            assertEquals(first.data!!.buffer.getRGBA(0, 0).rgb, RED)
            assertEquals(second.data!!.buffer.getRGBA(0, 0).rgb, BLUE)
        } finally {
            root.toFile().deleteRecursively()
        }
    }

    private companion object {
        const val RED = 0xFF0000
        const val BLUE = 0x0000FF
    }
}
