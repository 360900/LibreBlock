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

import de.bixilon.kmath.vec.vec2.i.Vec2i
import de.bixilon.kutil.concurrent.queue.Queue
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.LibreBlockSIT
import org.libreblock.gui.rendering.RenderContext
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
import org.testng.Assert.assertSame
import org.testng.Assert.assertTrue
import org.testng.Assert.expectThrows
import org.testng.annotations.Test
import java.io.FileNotFoundException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

@Test(groups = ["textures"])
class DynamicTextureArrayTest {

    /** Uploads like the OpenGL array: on the render thread, queued from any other, into storage a bulk [upload] allocates. */
    private class RecordingArray(context: RenderContext, initialSize: Int = 1) : DynamicTextureArray(context, initialSize, 0, 16) {
        val writes = mutableListOf<Pair<Int, Any>>()
        val bulk = mutableListOf<List<Pair<Int, Any>>>()

        /** Layers written outside the uploaded storage; asserted in the test thread, as the queue swallows failures */
        val outside = mutableListOf<Int>()
        val storage get() = allocatedLayers
        val allocation get() = allocated

        /** Runs between the bulk write and publishing the storage */
        var beforePublish = {}

        /** How many of the next bulk uploads run out of memory */
        var failures = 0

        /** How many of the next storages the GPU refuses */
        var refusals = 0

        /** The texels of a layer times its count that the GPU has room for */
        var room = Long.MAX_VALUE

        private fun refuses(layers: Int, resolution: Int) = refusals-- > 0 || layers.toLong() * resolution * resolution > room

        /** The layer size of each bulk upload that succeeded */
        val sizes = mutableListOf<Int>()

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
        override fun upload(layers: Int, resolution: Int) {
            check(storage < 0) { "not unloaded" }
            if (failures-- > 0) throw OutOfMemoryError("bulk")
            requests += layers to resolution
            if (refuses(layers, resolution)) return
            sizes += resolution
            val textures = this.textures
            val written = textures.withIndex().mapNotNull { (index, reference) -> reference?.get()?.takeIf { index < layers && it.data != null }?.let { index to it } }
            bulk += written.map { (index, texture) -> index to texture.identifier }
            beforePublish()
            uploaded(layers, written, resolution)
        }

        /** The layers and layer size of every storage asked for, given or not */
        val requests = mutableListOf<Pair<Int, Int>>()

        /** Whether the storage can grow in place, else every layer is written again, and how it did */
        var extends = false
        val extended = mutableListOf<Pair<Int, Int>>()

        override fun extend(layers: Int, resolution: Int): List<Pair<Int, DynamicTexture>>? {
            if (!extends && refusals <= 0) {
                unload()
                upload(layers, resolution)
                return emptyList()
            }
            if (failures-- > 0) throw OutOfMemoryError("extend")
            requests += layers to resolution
            if (refuses(layers, resolution)) return null
            extended += layers to resolution
            return emptyList()
        }

        override fun unload() {
            check(storage >= 0) { "not loaded" }
            unloaded()
        }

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

    fun `a grown array keeps its layers and writes only the new ones`() {
        val context = context()
        val array = uploaded(context).apply { extends = true }
        array.pushOrUpdate("A", buffer())
        val b = array.pushOrUpdate("B", buffer())
        val c = offThread { array.pushOrUpdate("C", buffer()) }
        context.queue.work()
        context.queue.work()

        assertEquals(array.bulk.size, 1) // the first one
        assertEquals(array.writes, listOf(0 to "A", 1 to "B", 2 to "C"))
        assertEquals(array.outside, emptyList<Int>())
        for (texture in listOf(b, c)) assertEquals(texture.state, DynamicTextureState.LOADED)
    }

    fun `a larger image scales the kept layers and writes only its own`() {
        val context = context()
        val array = RecordingArray(context, 4).apply { extends = true; upload(null) }
        array.pushOrUpdate("A", buffer())
        val large = array.pushOrUpdate("large", buffer(64))
        array.pushOrUpdate("A", buffer()) // changed before the storage is large enough
        context.queue.work()

        assertEquals(array.extended, listOf(4 to 64))
        assertEquals(array.bulk.size, 1)
        assertEquals(array.writes, listOf(0 to "A", 1 to "large", 0 to "A"))
        assertEquals(large.state, DynamicTextureState.LOADED)
        assertEquals(array.pushOrUpdate("A", buffer()).state, DynamicTextureState.LOADED)
    }

    fun `a storage that could not grow is replaced by the next upload`() {
        val context = context()
        val array = uploaded(context).apply { extends = true }
        array.pushOrUpdate("A", buffer())
        array.failures = 1
        val b = array.pushOrUpdate("B", buffer())
        context.queue.work()
        assertEquals(b.state, DynamicTextureState.LOADING)

        array.pushOrUpdate("A", buffer())
        assertEquals(array.bulk.last(), listOf(0 to "A", 1 to "B"))
        assertEquals(b.state, DynamicTextureState.LOADED)
    }

    fun `a refused growth keeps the storage and is not tried at every upload`() {
        val context = context()
        val array = uploaded(context).apply { extends = true }
        val a = array.pushOrUpdate("A", buffer())
        array.refusals = Int.MAX_VALUE
        val b = array.pushOrUpdate("B", buffer())
        context.queue.work()
        assertEquals(array.storage, 1)
        assertEquals(a.state, DynamicTextureState.LOADED)
        assertEquals(b.state, DynamicTextureState.LOADING)
        val requests = array.requests.size

        array.writes.clear()
        repeat(3) { array.pushOrUpdate("A", buffer()); array.pushOrUpdate("B", buffer()); context.queue.work() }
        assertEquals(array.writes, List(3) { 0 to "A" })
        assertEquals(array.requests.size, requests)
        assertEquals(array.outside, emptyList<Int>())

        array.refusals = 0
        array.reload()
        assertEquals(array.bulk.last(), listOf(0 to "A", 1 to "B"))
        assertEquals(b.state, DynamicTextureState.LOADED)
    }

    fun `a refused larger image is drawn with less detail`() {
        val context = context()
        val array = RecordingArray(context, 2).apply { extends = true; upload(null) }
        val small = array.pushOrUpdate("small", buffer())
        array.refusals = 1
        val large = array.pushOrUpdate("large", buffer(1024))
        val update = array.pushOrUpdate("small", buffer()) // before the refusal
        context.queue.work()
        assertEquals(array.resolution, 16)
        assertEquals(array.storage, 2)
        assertEquals(array.writes, listOf(0 to "small", 1 to "large", 0 to "small"))
        for (texture in listOf(small, update, large)) assertEquals(texture.state, DynamicTextureState.LOADED)

        // the others still get more layers, and the large size is not tried again
        val more = List(3) { array.pushOrUpdate(it, buffer()) }
        repeat(3) { context.queue.work() }
        for (texture in more) assertEquals(texture.state, DynamicTextureState.LOADED)
        assertEquals(array.resolution, 16)
        assertEquals(array.requests.count { it.second == 1024 }, 1)
        assertEquals(array.bulk.size, 1)
        assertEquals(array.pushOrUpdate("small", buffer()).state, DynamicTextureState.LOADED)
        assertEquals(large.identifier, "large") // held until here
    }

    fun `an image next to a refused larger one loads in full`() {
        val context = context()
        val array = RecordingArray(context, 4).apply { extends = true; room = 4L * 512 * 512; upload(null) }
        val large = array.pushOrUpdate("large", buffer(1024))
        context.queue.work()
        assertEquals(array.resolution, 16)
        array.writes.clear()

        val medium = array.pushOrUpdate("medium", buffer(128))
        context.queue.work()
        assertEquals(array.resolution, 128)
        assertEquals(array.extended, listOf(4 to 128))
        assertEquals(array.writes.toSet(), setOf(0 to "large", 1 to "medium")) // the large one gets the detail there is room for now
        for (texture in listOf(large, medium)) assertEquals(texture.state, DynamicTextureState.LOADED)
        assertEquals(array.requests.count { it.second == 1024 }, 1)
    }

    fun `more layers go before detail`() {
        val context = context()
        val array = RecordingArray(context, 2).apply { extends = true; room = 2L * 128 * 128; upload(null) }
        val textures = List(3) { array.pushOrUpdate(it, buffer(128)).also { context.queue.work() } }
        assertEquals(array.storage, 4)
        assertEquals(array.resolution, 16)
        for (texture in textures) assertEquals(texture.state, DynamicTextureState.LOADED)
    }

    fun `a bulk upload refused at the size of the large image ends at the smallest`() {
        val context = context()
        val array = RecordingArray(context, 2).apply { extends = true; upload(null) }
        val textures = listOf(array.pushOrUpdate("small", buffer()), array.pushOrUpdate("large", buffer(1024)))
        context.queue.work()
        assertEquals(array.resolution, 1024)

        array.room = 2L * 512 * 512
        array.requests.clear()
        array.upload(null)
        assertEquals(array.requests, listOf(2 to 1024, 2 to 16))
        assertEquals(array.storage, 2)
        assertEquals(array.bulk.last(), listOf(0 to "small", 1 to "large"))
        for (texture in textures) assertEquals(texture.state, DynamicTextureState.LOADED)

        repeat(3) { array.pushOrUpdate("large", buffer(1024)); context.queue.work() }
        assertEquals(array.requests.size, 2)
        assertEquals(textures.last().state, DynamicTextureState.LOADED)

        array.room = Long.MAX_VALUE
        array.reload()
        assertEquals(array.resolution, 1024)
    }

    fun `without any room only the smallest size is tried again`() {
        val context = context()
        val array = RecordingArray(context, 2).apply { extends = true; upload(null) }
        val texture = array.pushOrUpdate("A", buffer(1024))
        context.queue.work()
        array.pushOrUpdate("A", buffer()) // the large image is gone
        array.room = 0
        array.reload()
        assertEquals(array.storage, -1)
        array.requests.clear()
        repeat(2) { array.pushOrUpdate("A", buffer()) }
        assertEquals(array.requests, listOf(2 to 16, 2 to 16))

        array.room = Long.MAX_VALUE
        array.pushOrUpdate("A", buffer())
        assertEquals(array.allocation, 2 to 16)
        assertEquals(texture.state, DynamicTextureState.LOADED)
    }

    fun `a bulk upload takes one size although a larger image arrives meanwhile`() {
        val context = context()
        val array = RecordingArray(context, 2).apply { extends = true; upload(null) }
        val small = array.pushOrUpdate("small", buffer())
        var large: DynamicTexture? = null
        array.beforePublish = { array.beforePublish = {}; large = offThread { array.pushOrUpdate("large", buffer(64)) } }
        array.upload(null)
        assertEquals(array.allocation, 2 to 16)
        repeat(2) { context.queue.work() }
        assertEquals(array.allocation, 2 to 64)
        for (texture in listOf(small, large!!)) assertEquals(texture.state, DynamicTextureState.LOADED)
    }

    fun `a loaded texture whose larger image is refused loses detail`() {
        val context = context()
        val array = uploaded(context).apply { extends = true }
        val texture = array.pushOrUpdate("A", buffer())
        array.refusals = 1
        array.pushOrUpdate("A", buffer(1024))
        context.queue.work()
        assertEquals(array.resolution, 16)
        assertEquals(array.writes, listOf(0 to "A", 0 to "A"))
        assertEquals(texture.state, DynamicTextureState.LOADED)
    }

    fun `a reload that is refused more takes the size it had`() {
        val array = uploaded(context())
        var size = 16
        val texture = array.pushStandalone("x", loader { TextureLoaderResult(buffer(size, RED)) }, async = false)
        size = 1024
        array.refusals = 1
        array.reload()
        assertEquals(array.requests.takeLast(2), listOf(1 to 1024, 1 to 16))
        assertEquals(array.storage, 1)
        assertEquals(array.resolution, 16)
        assertEquals(array.bulk.last(), listOf(0 to "x"))
        assertEquals(texture.state, DynamicTextureState.LOADED)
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
            array.upload(null)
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

    fun `a prepared reload reads nothing on the render thread`() {
        val array = uploaded(context())
        var reads = 0
        val texture = array.pushStandalone("x", loader { reads++; TextureLoaderResult(buffer(16, if (reads == 1) RED else BLUE)) }, async = false)
        val before = texture.data
        val prepared = array.prepareReload()
        assertEquals(reads, 2)
        assertSame(texture.data, before)
        array.reload(prepared)
        assertEquals(reads, 2)
        assertNotSame(texture.data, before)
    }

    fun `a reload uploads a standalone texture once`() {
        val array = uploaded(context())
        val texture = array.pushStandalone("x", loader { TextureLoaderResult(buffer(16, RED)) }, async = false)
        array.reload()
        assertEquals(array.writes, listOf(0 to "x", 0 to "x")) // the first load and the reload
        assertEquals(array.bulk, listOf(emptyList<Pair<Int, Any>>()))
        assertEquals(texture.state, DynamicTextureState.LOADED)
    }

    fun `a standalone texture has one level in a mipmapped array`() {
        val array = DummyDynamicTextureArray(context(), mipmaps = 4)
        val texture = array.pushStandalone("x", loader { TextureLoaderResult(buffer(16, RED)) }, async = false)
        assertEquals(texture.data!!.collect().size, 1)
        assertEquals(array.layers[0]!!.size, 1)
        assertEquals(texture.shaderId, ShaderTextureIds.of(array.index, 0, ShaderTextureIds.SINGLE_LEVEL)) // the other levels are never written
        array.reload()
        assertEquals(texture.shaderId, ShaderTextureIds.of(array.index, 0, ShaderTextureIds.SINGLE_LEVEL))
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
        assertEquals(repeat.shaderId, ShaderTextureIds.of(array.index, 0, ShaderTextureIds.SINGLE_LEVEL))
        assertEquals(clamp.shaderId, ShaderTextureIds.of(array.index, 1, ShaderTextureIds.SINGLE_LEVEL) or ShaderTextureIds.LINEAR or ShaderTextureIds.CLAMP)
        clamp.state = DynamicTextureState.LOADING
        expectThrows(IllegalStateException::class.java) { clamp.shaderId }
    }

    fun `an image larger than its layer makes all layers grow`() {
        val context = context()
        val array = DummyDynamicTextureArray(context, initialSize = 3, resolution = 4)
        val small = array.pushStandalone("small", loader { TextureLoaderResult(buffer(4, BLUE).apply { setRGBA(3, 3, 255, 0, 0, 255) }) }, async = false)
        val tile = array.pushStandalone("tile", loader { TextureLoaderResult(buffer(2, BLUE).apply { setRGBA(0, 0, 255, 0, 0, 255) }) }, async = false)
        val large = array.pushStandalone("large", loader { TextureLoaderResult(buffer(16, BLUE).apply { setRGBA(15, 15, 255, 0, 0, 255) }) }, async = false)
        assertEquals(large.state, DynamicTextureState.LOADING) // the storage is still too small
        context.queue.work()

        assertEquals(array.resolution, 16)
        for (texture in listOf(small, tile, large)) assertEquals(texture.state, DynamicTextureState.LOADED)
        for (layer in 0 until 3) assertEquals(array.layers[layer]!![0].size, Vec2i(16, 16))
        assertEquals(array.layers[0]!![0].getRGBA(12, 12).rgb, RED)
        assertEquals(array.layers[0]!![0].getRGBA(11, 12).rgb, BLUE)
        assertEquals(listOf(0, 3, 4, 8, 12).map { array.layers[1]!![0].getRGBA(it, 0).rgb }, listOf(RED, RED, BLUE, RED, BLUE))
        assertEquals(array.layers[2]!![0].getRGBA(15, 15).rgb, RED)
        assertEquals(array.layers[2]!![0].getRGBA(14, 15).rgb, BLUE)
        assertEquals(array.covered(large.data!!.buffer), Vec2i(4, 4))
    }

    fun `the layers shrink again on a reload once the large image is gone`() {
        val context = context()
        val array = DummyDynamicTextureArray(context, initialSize = 3, resolution = 4)
        var size = 16
        val small = array.pushStandalone("small", loader { TextureLoaderResult(buffer(4, BLUE).apply { setRGBA(3, 3, 255, 0, 0, 255) }) }, async = false)
        val pack = array.pushStandalone("pack", loader { TextureLoaderResult(buffer(size, RED)) }, async = false)
        context.queue.work()
        array.reload()
        assertEquals(array.resolution, 16) // still in use

        size = 8
        array.reload()
        assertEquals(array.resolution, 8)
        size = 2
        array.reload()
        assertEquals(array.resolution, 4)
        for (layer in 0 until 2) assertEquals(array.layers[layer]!![0].size, Vec2i(4, 4))
        assertEquals(array.layers[0]!![0].getRGBA(3, 3).rgb, RED)
        assertEquals(array.layers[0]!![0].getRGBA(2, 3).rgb, BLUE)
        for (texture in listOf(small, pack)) assertEquals(texture.state, DynamicTextureState.LOADED)

        size = 16
        array.reload()
        assertEquals(array.resolution, 16)
        assertEquals(array.layers[1]!![0].size, Vec2i(16, 16))
        context.queue.work()
        assertEquals(array.resolution, 16)
    }

    fun `the layers shrink again when the array grows once the large image is gone`() {
        val context = context()
        val array = uploaded(context)
        array.pushOrUpdate("A", buffer(64))
        context.queue.work()
        array.pushOrUpdate("A", buffer(16)) // the player changed the skin
        assertEquals(array.resolution, 64)
        val grown = array.pushOrUpdate("B", buffer(16))
        context.queue.work()
        assertEquals(array.sizes, listOf(16, 64, 16))
        assertEquals(array.resolution, 16)
        assertEquals(grown.state, DynamicTextureState.LOADED)
        assertEquals(array.pushOrUpdate("A", buffer(16)).state, DynamicTextureState.LOADED)
        assertEquals(array.writes.last(), 0 to "A")
    }

    fun `a failed bulk upload is tried again on the next upload`() {
        val array = uploaded(context())
        val first = array.pushOrUpdate("A", buffer())
        array.failures = 2
        expectThrows(OutOfMemoryError::class.java) { array.upload(null) }
        assertEquals(array.storage, -1)
        expectThrows(OutOfMemoryError::class.java) { array.pushOrUpdate("A", buffer()) }

        array.pushOrUpdate("A", buffer())
        assertEquals(array.storage, 1)
        assertEquals(array.bulk, listOf(emptyList(), listOf(0 to "A")))
        assertEquals(first.state, DynamicTextureState.LOADED)
        array.pushOrUpdate("A", buffer())
        assertEquals(array.bulk.size, 2) // only once
        assertEquals(array.writes, listOf(0 to "A", 0 to "A"))
    }

    fun `a reload after a failed bulk upload uploads every texture`() {
        val array = uploaded(context())
        val texture = array.pushOrUpdate("A", buffer())
        array.failures = 1
        expectThrows(OutOfMemoryError::class.java) { array.upload(null) }
        array.reload()
        assertEquals(array.bulk.last(), listOf(0 to "A"))
        assertEquals(array.storage, 1)
        assertEquals(texture.state, DynamicTextureState.LOADED)
    }

    fun `a failed upload of a grown array is tried again when it grows again`() {
        val context = context()
        val array = uploaded(context)
        array.pushOrUpdate("A", buffer())
        array.failures = 1
        expectThrows(OutOfMemoryError::class.java) { array.upload(null) }
        val grown = offThread { array.pushOrUpdate("B", buffer()) }
        context.queue.work()
        assertEquals(array.storage, 2)
        assertEquals(array.bulk.last(), listOf(0 to "A", 1 to "B"))
        assertEquals(grown.state, DynamicTextureState.LOADED)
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
        assertEquals(texture.shaderId, ShaderTextureIds.of(array.index, 0, ShaderTextureIds.SINGLE_LEVEL))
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
        var reload: Thread? = null
        array.aroundLayerUpload = { if (Thread.currentThread() === reload) it() else { assertTrue(reloaded.await(10, TimeUnit.SECONDS)); it(); written.countDown() } }
        val texture = array.pushStandalone("x", loader {
            val read = rgb.get()
            entered.countDown()
            assertTrue(gate.await(10, TimeUnit.SECONDS))
            TextureLoaderResult(buffer(16, read))
        })
        assertTrue(entered.await(10, TimeUnit.SECONDS))
        rgb.set(BLUE)
        reload = Thread { array.reload() }
        reload.start()
        gate.countDown()
        reload.join()
        reloaded.countDown()
        assertTrue(written.await(10, TimeUnit.SECONDS))
        assertEquals(texture.data!!.buffer.getRGBA(0, 0).rgb, BLUE)
        assertEquals(array.layers[0]!![0].getRGBA(0, 0).rgb, BLUE)
    }

    private fun DynamicTexture.await(): DynamicTexture {
        val loaded = CountDownLatch(1)
        addListener { loaded.countDown(); true }
        if (state == DynamicTextureState.LOADING) assertTrue(loaded.await(10, TimeUnit.SECONDS))
        return this
    }

    private companion object {
        const val RED = 0xFF0000
        const val BLUE = 0x0000FF
    }
}
