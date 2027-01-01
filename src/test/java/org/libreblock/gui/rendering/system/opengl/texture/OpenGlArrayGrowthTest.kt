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

package org.libreblock.gui.rendering.system.opengl.texture

import de.bixilon.kmath.vec.vec2.i.Vec2i
import de.bixilon.kutil.concurrent.queue.Queue
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import de.bixilon.kutil.unsafe.UnsafeUtil
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.libreblock.config.profile.profiles.rendering.RenderingProfile
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.Rendering
import org.libreblock.gui.rendering.reload.ReloadFrames
import org.libreblock.gui.rendering.system.base.texture.TextureManager
import org.libreblock.gui.rendering.system.base.texture.TextureSampler
import org.libreblock.gui.rendering.system.base.texture.array.font.FontTextureArray
import org.libreblock.gui.rendering.system.base.texture.data.MipmapTextureData
import org.libreblock.gui.rendering.system.base.texture.data.buffer.RGBA8Buffer
import org.libreblock.gui.rendering.system.base.texture.dynamic.DynamicTexture
import org.libreblock.gui.rendering.system.base.texture.dynamic.DynamicTextureArray
import org.libreblock.gui.rendering.system.base.texture.dynamic.DynamicTextureState
import org.libreblock.gui.rendering.system.base.texture.loader.MemoryLoader
import org.libreblock.gui.rendering.system.base.texture.loader.TextureLoader
import org.libreblock.gui.rendering.system.base.texture.loader.TextureLoaderResult
import org.libreblock.gui.rendering.system.base.texture.texture.Texture
import org.libreblock.gui.rendering.system.opengl.OpenGlRenderSystem
import org.libreblock.gui.rendering.system.opengl.shader.cache.OpenGlProgramCache
import org.libreblock.gui.rendering.system.opengl.shader.cache.ProgramCompiler
import org.libreblock.gui.rendering.system.opengl.texture.dynamic.OpenGlDynamicTextureArray
import org.libreblock.gui.rendering.system.window.SharedContext
import org.lwjgl.glfw.GLFW.*
import org.lwjgl.opengl.GL
import org.lwjgl.opengl.GL11.*
import org.lwjgl.opengl.GL12.GL_TEXTURE_DEPTH
import org.lwjgl.opengl.GL12.glTexSubImage3D
import org.lwjgl.opengl.GL13.GL_TEXTURE0
import org.lwjgl.opengl.GL13.glActiveTexture
import org.lwjgl.opengl.GL30.*
import org.lwjgl.system.MemoryUtil
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** Texture arrays that grow, on a real OpenGL context: [direct] ones with immutable storage and the copy function, others with what OpenGL 3.3 has */
class OpenGlArrayGrowthTest {

    private class Pixels(var rgb: Int, var size: Int = 16) : TextureLoader {
        override fun load(context: RenderContext) = TextureLoaderResult(pixels(rgb, size))
        override fun toString() = "pixels $rgb"
    }

    /** Refuses allocations the way a full GPU does: with an error of OpenGL, here for more layers than there can be */
    private class Storage(system: OpenGlRenderSystem, direct: Boolean) : OpenGlArrayStorage(system, direct, OpenGlLayerCopy(direct)) {
        var refuse = false
        var refuseCopy = false
        /** The most layers there is room for */
        var limit = Int.MAX_VALUE
        /** The largest layers there is room for */
        var largest = Int.MAX_VALUE
        val requests = mutableListOf<Int>()
        val reserved = mutableListOf<Int>()
        var ahead = 0

        override fun reserve(mipmaps: Int, resolution: Int, layers: Int): Int? {
            reserved += layers
            return super.reserve(mipmaps, resolution, if (refuse) Int.MAX_VALUE else layers)?.also { ahead = it }
        }

        override fun allocate(unit: Int, mipmaps: Int, resolution: Int, layers: Int): Int? {
            requests += layers
            return super.allocate(unit, mipmaps, resolution, if (refuse || layers > limit || resolution > largest) Int.MAX_VALUE else layers)
        }

        override fun copy(source: Int, target: Int, resolution: Int, mipmaps: Int, start: Int, count: Int) =
            super.copy(source, target, if (refuseCopy) resolution * 4 else resolution, mipmaps, start, count)
    }

    private class Manager(override val static: OpenGlTextureArray) : TextureManager() {
        override val dynamic: DynamicTextureArray get() = error("unused")
        override val maps: DynamicTextureArray get() = error("unused")
        override val font: FontTextureArray get() = error("unused")
    }

    private class Scene(direct: Boolean, mipmaps: Int = 2) {
        val context = UnsafeUtil.UNSAFE.allocateInstance(RenderContext::class.java) as RenderContext
        val system = OpenGlRenderSystem(context, log = false).also { context::system.forceSet(it) }
        val storage = Storage(system, direct)
        val static = OpenGlTextureArray(system, false, mipmaps)
        val textures = mutableListOf<Texture>()

        init {
            context::thread.forceSet(Thread.currentThread())
            context::queue.forceSet(Queue(runner = Runnable::run))
            context.profile = RenderingProfile()
            system.arrayStorage = storage
            val manager = Manager(static)
            context::textures.forceSet(manager)
            manager::debugTexture.forceSet(manager.missing())
        }

        fun add(count: Int, size: Int = 16) {
            repeat(count) { textures += Texture(Pixels(color(textures.size), size), 2).also(static::push) }
            static.load(null)
            static.upload(null)
        }

        fun frame() = context.queue.work(context.queue.size)

        /** Every texture shows its own colour on every level, as one bound to its unit would */
        fun assertDrawn(textures: List<Texture> = this.textures) {
            for (texture in textures) assertTrue(texture.uploaded, "$texture")
            for ((array, drawn) in textures.groupBy { (it.renderData as OpenGlTextureData).array }) for (level in 0..static.mipmaps) colors(array, level) { color ->
                for (texture in drawn) assertEquals((texture.loader as Pixels).rgb, color((texture.renderData as OpenGlTextureData).index), "$texture level $level")
            }
            assertEquals(GL_NO_ERROR, glGetError())
        }
    }

    private fun scene(direct: Boolean, mipmaps: Int = 2, action: Scene.() -> Unit) = OffscreenGl.use {
        val capabilities = GL.getCapabilities()
        assumeTrue(!direct || (capabilities.glTexStorage3D != NULL && capabilities.glCopyImageSubData != NULL), "OpenGL 4.3 needed")
        val scene = Rendering.runInContext(UnsafeUtil.UNSAFE.allocateInstance(RenderContext::class.java) as RenderContext) { Scene(direct, mipmaps) }
        Rendering.runInContext(scene.context) { scene.action() }
    }

    @ParameterizedTest
    @ValueSource(booleans = [true, false])
    fun `a very wide standalone uploads one rectangular layer without square padding`(direct: Boolean) = scene(direct) {
        assumeTrue(system.maxTextureSize >= 16384)
        val size = Vec2i(16384, 16)
        val image = RGBA8Buffer(size).apply { setRGBA(size.x - 1, size.y - 1, 1, 2, 3, 255) }
        val texture = Texture(MemoryLoader { image }, mipmaps = 0, initialSampler = TextureSampler.STANDALONE)
        static.push(texture)
        static.load(null)
        static.upload(null)

        val data = texture.renderData as OpenGlTextureData
        glActiveTexture(GL_TEXTURE0 + data.array)
        assertEquals(size.x, glGetTexLevelParameteri(GL_TEXTURE_2D_ARRAY, 0, GL_TEXTURE_WIDTH))
        assertEquals(size.y, glGetTexLevelParameteri(GL_TEXTURE_2D_ARRAY, 0, GL_TEXTURE_HEIGHT))
        assertEquals(1, glGetTexLevelParameteri(GL_TEXTURE_2D_ARRAY, 0, GL_TEXTURE_DEPTH))
        val uploaded = RGBA8Buffer(size)
        glGetTexImage(GL_TEXTURE_2D_ARRAY, 0, GL_RGBA, GL_UNSIGNED_BYTE, uploaded.data)
        assertEquals(0xFF010203.toInt(), uploaded.getRGBA(size.x - 1, size.y - 1).argb)
        assertEquals(GL_NO_ERROR, glGetError())
    }

    @Test
    fun `an upload without new textures changes nothing for the shaders`() = scene(false) {
        add(3)
        val revision = static.revision
        add(0)
        assertEquals(revision, static.revision)
        add(1)
        assertNotEquals(revision, static.revision)
        assertDrawn()
    }

    @ParameterizedTest
    @ValueSource(booleans = [true, false])
    fun `a reload that moves the textures tells what was drawn with them`(direct: Boolean) = scene(direct) {
        add(3)
        val before = textures.map { it.shaderId }
        val revision = static.revision
        for (texture in textures) (texture.loader as Pixels).size = 64
        static.rebuild(2)
        assertNotEquals(before, textures.map { it.shaderId })
        assertNotEquals(revision, static.revision)
        assertDrawn()
    }

    @ParameterizedTest
    @ValueSource(booleans = [true, false])
    fun `a static array grows ahead in frames and keeps every texture`(direct: Boolean) = scene(direct) {
        add(100, 64)
        val requests = storage.requests.size
        val before = handle()
        while (storage.requests.size == requests) add(1, 64)
        assertEquals(before, handle())
        assertDrawn() // the old array is drawn while the new one fills
        textures.first().let { // changed after its layer was copied, or before: both show the change
            (it.loader as Pixels).rgb = 0x123456
            it.prepare(context)
            static.update(it)
        }
        add(1, 64)
        assertDrawn()
        while (handle() == before) frame()
        assertDrawn()
        add(40, 64)
        assertDrawn()
    }

    @ParameterizedTest
    @ValueSource(booleans = [true, false])
    fun `a full static array grows at once`(direct: Boolean) = scene(direct) {
        add(3)
        for (count in listOf(30, 200, 700)) {
            add(count)
            assertDrawn()
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = [true, false])
    fun `growth ahead that the GPU refuses keeps the array and is not tried at every upload`(direct: Boolean) = scene(direct) {
        add(100, 64)
        val before = handle()
        storage.refuse = true
        val requests = storage.requests.size
        while (storage.requests.size == requests) add(1, 64)
        repeat(3) { add(1, 64) }
        frame()
        assertEquals(requests + 1, storage.requests.size)
        assertEquals(before, handle())
        assertDrawn()

        storage.refuse = false
        add(40, 64)
        assertNotEquals(before, handle())
        assertDrawn()
    }

    @ParameterizedTest
    @ValueSource(booleans = [true, false])
    fun `a refused copy keeps the array`(direct: Boolean) = scene(direct) {
        add(100, 64)
        val before = handle()
        storage.refuseCopy = true
        val requests = storage.requests.size
        while (storage.requests.size == requests) add(1, 64)
        repeat(20) { frame() }
        assertEquals(before, handle())
        assertDrawn()
        storage.refuseCopy = false
        add(40, 64)
        assertDrawn()
    }

    @ParameterizedTest
    @ValueSource(booleans = [true, false])
    fun `textures without room are drawn as the missing texture until a reload`(direct: Boolean) = scene(direct) {
        add(20, 64)
        storage.refuse = true
        add(100, 64)
        val (kept, refused) = textures.partition { it.uploaded }
        assertTrue(kept.containsAll(textures.take(20)))
        assertTrue(refused.isNotEmpty())
        assertDrawn(kept)
        for (texture in refused) assertEquals(context.textures.debugTexture.shaderId, texture.shaderId)

        add(5, 32) // no array of that size yet
        assertFalse(textures.last().uploaded)

        storage.refuse = false
        static.rebuild(2)
        assertDrawn()
    }

    @ParameterizedTest
    @ValueSource(booleans = [true, false])
    fun `a reload that is still refused keeps the textures that had room`(direct: Boolean) = scene(direct) {
        add(20, 64)
        storage.refuse = true
        add(100, 64)
        repeat(2) {
            static.rebuild(2)
            val (kept, refused) = textures.partition { it.uploaded }
            assertTrue(kept.size >= 20)
            assertTrue(refused.isNotEmpty())
            assertDrawn(kept)
            assertMissing(refused)
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = [true, false])
    fun `a reload with other levels on a full GPU keeps what fits and the missing texture`(direct: Boolean) = scene(direct) {
        add(300) // next to the missing texture
        add(100, 64)
        storage.limit = 40
        static.rebuild(1)
        assertEquals(1, static.mipmaps)
        val (kept, refused) = textures.partition { it.uploaded }
        assertTrue(kept.isNotEmpty())
        assertTrue(refused.isNotEmpty())
        assertDrawn(kept)
        assertMissing(refused)

        storage.limit = Int.MAX_VALUE
        static.rebuild(2)
        assertDrawn()
    }

    @ParameterizedTest
    @ValueSource(booleans = [true, false])
    fun `a reload loads its textures without changing the drawn ones, then changes all at once`(direct: Boolean) = scene(direct) {
        add(300)
        val colors = textures.map { (it.loader as Pixels).rgb }
        for (texture in textures) (texture.loader as Pixels).rgb = 0x123456
        val rebuild = assertNotNull(static.prepareRebuild(1))
        for ((array, drawn) in (textures zip colors).groupBy { (texture, _) -> (texture.renderData as OpenGlTextureData).array }) for (level in 0..2) colors(array, level) { shown ->
            for ((texture, color) in drawn) assertEquals(color, shown((texture.renderData as OpenGlTextureData).index))
        }
        assertEquals(2, static.mipmaps)

        val uploads = static.apply(rebuild, setOf(textures[7]))
        assertEquals(1, static.mipmaps)
        assertDrawn(listOf(textures[7])) // the overlay is drawn before the others follow
        assertTrue(uploads.isNotEmpty())
        for (upload in uploads) upload()
        assertDrawn()
    }

    @ParameterizedTest
    @ValueSource(booleans = [true, false])
    fun `uploads left from a reload spare the layers that others got since`(direct: Boolean) = scene(direct) {
        add(300)
        val uploads = static.apply(static.prepareRebuild(1)!!)
        val left = textures.subList(20, 200).toSet()
        static.remove(left)
        textures.removeAll(left)
        add(100)
        for (upload in uploads) upload()
        assertDrawn()
    }

    @ParameterizedTest
    @ValueSource(booleans = [true, false])
    fun `a texture that came while a reload loaded is reloaded too`(direct: Boolean) = scene(direct) {
        add(20)
        val rebuild = static.prepareRebuild(1)!!
        add(20)
        add(3, 64)
        for (upload in static.apply(rebuild)) upload()
        assertDrawn()
    }

    @ParameterizedTest
    @ValueSource(booleans = [true, false])
    fun `a reload gets the memory of a large array before the frame that places its textures`(direct: Boolean) = scene(direct) { shared {
        add(70, 64)
        for (texture in textures) (texture.loader as Pixels).size = 512
        val frames = ReloadFrames { it() }
        val rebuild = static.prepareRebuild(2, frames = frames)!!
        static.reserve(rebuild, frames)
        frames.flush()
        assertEquals(1, storage.reserved.size)
        storage.requests.clear()
        for (upload in static.apply(rebuild)) upload()
        assertEquals(emptyList(), storage.requests)
        assertDrawn()
    } }

    @ParameterizedTest
    @ValueSource(booleans = [true, false])
    fun `a large array that can not be allocated ahead is allocated when it is placed`(direct: Boolean) = scene(direct) { shared {
        add(70, 64)
        for (texture in textures) (texture.loader as Pixels).size = 512
        val frames = ReloadFrames { it() }
        val rebuild = static.prepareRebuild(2, frames = frames)!!
        storage.refuse = true
        static.reserve(rebuild, frames)
        frames.flush()
        storage.refuse = false
        for (upload in static.apply(rebuild)) upload()
        assertDrawn()
    } }

    /** A joining session: [Scene.add] loads its textures, [StaticTextureArray.place] gives them their layers */
    @ParameterizedTest
    @ValueSource(booleans = [true, false])
    fun `a join gets the memory of a large array before the frame that places its textures`(direct: Boolean) = scene(direct) { shared {
        add(20)
        fun join(count: Int) {
            repeat(count) { textures += Texture(Pixels(color(textures.size), 512), 2).also(static::push) }
            static.load(null)
            storage.reserved.clear()
            static.reserve(ReloadFrames { it() })
            storage.requests.clear()
            static.place(null)
            for (upload in static.uploads()) upload()
        }
        for (count in listOf(70, 200)) { // a new array, then one that grows
            join(count)
            assertEquals(1, storage.reserved.size)
            assertEquals(emptyList(), storage.requests)
            assertDrawn()
        }
        join(1)
        assertEquals(emptyList(), storage.reserved)
        assertDrawn()
    } }

    @ParameterizedTest
    @ValueSource(booleans = [true, false])
    fun `a join that ends while its memory is allocated gives it back`(direct: Boolean) = scene(direct) { shared {
        add(20)
        repeat(70) { static.push(Texture(Pixels(color(it), 512), 2)) }
        static.load(null)
        runCatching { static.reserve(ReloadFrames { if (storage.reserved.isNotEmpty()) throw IllegalStateException("cancelled") else it() }) }
        assertEquals(1, storage.reserved.size)
        assertTrue(glIsTexture(storage.ahead))
        static.unloadSession()
        assertFalse(glIsTexture(storage.ahead))
    } }

    /** Runs [action] while the program cache has a thread with a second context */
    private fun Scene.shared(action: () -> Unit) {
        val window = glfwCreateWindow(16, 16, "LibreBlock", NULL, glfwGetCurrentContext())
        assumeTrue(window != NULL, "No shared context")
        val context = object : SharedContext {
            override fun bind() = glfwMakeContextCurrent(window)
            override fun unbind() = glfwMakeContextCurrent(NULL)
            override fun destroy() = glfwDestroyWindow(window)
        }
        val compiler = ProgramCompiler(listOf(context), { GL.createCapabilities() }, { null }, {})
        OpenGlProgramCache::class.java.getDeclaredField("compiler").apply { isAccessible = true }.set(system.programs, compiler)
        try {
            action()
        } finally {
            compiler.close()
        }
    }

    /** The missing texture has its layer, and [textures] are drawn as it */
    @ParameterizedTest
    @ValueSource(booleans = [true, false])
    fun `a reload whose uploads follow later keeps what fits on a full GPU`(direct: Boolean) = scene(direct) {
        add(300)
        add(100, 64)
        storage.limit = 40
        val rebuild = static.prepareRebuild(1)!!
        val uploads = static.apply(rebuild, setOf(textures[0]))
        for (upload in uploads) upload()
        val (kept, refused) = textures.partition { it.uploaded }
        assertDrawn(kept)
        assertTrue(refused.isNotEmpty())
        assertMissing(refused)

        storage.limit = Int.MAX_VALUE
        for (upload in static.apply(static.prepareRebuild(1)!!)) upload()
        assertDrawn()
    }

    private fun Scene.assertMissing(textures: List<Texture>) {
        val missing = context.textures.debugTexture
        assertTrue(missing.uploaded)
        for (texture in textures) assertEquals(missing.shaderId, texture.shaderId)
    }

    @ParameterizedTest
    @ValueSource(booleans = [true, false])
    fun `a dynamic array keeps its layers when it grows`(direct: Boolean) = dynamic(direct) { array ->
        val images = (0 until 11).map { array.pushOrUpdate(it, pixels(color(it), 16)) }
        frame()
        for ((index, image) in images.withIndex()) {
            assertEquals(DynamicTextureState.LOADED, image.state)
            for (level in 0..2) assertEquals(color(index), layer(array.index, index, level))
        }
        val large = array.pushOrUpdate("large", pixels(0x445566, 64))
        frame()
        assertEquals(DynamicTextureState.LOADED, large.state)
        assertEquals(64, array.resolution)
        for (index in images.indices) for (level in 0..2) assertEquals(color(index), layer(array.index, index, level))
        assertEquals(0x445566, layer(array.index, 11, 0))
        assertEquals(GL_NO_ERROR, glGetError())
    }

    @ParameterizedTest
    @ValueSource(booleans = [true, false])
    fun `a dynamic array without room for a larger one keeps its layers`(direct: Boolean) = dynamic(direct) { array ->
        fun assertLayers(images: List<DynamicTexture>) {
            for ((index, image) in images.withIndex()) {
                assertEquals(DynamicTextureState.LOADED, image.state)
                for (level in 0..2) assertEquals(color(index), layer(array.index, index, level))
            }
        }
        val images = (0 until 4).map { array.pushOrUpdate(it, pixels(color(it), 16)) }
        storage.refuse = true
        val large = array.pushOrUpdate("large", pixels(0x445566, 64))
        frame()
        assertLayers(images)
        assertEquals(16, array.resolution)
        assertEquals(DynamicTextureState.LOADING, large.state)

        val requests = storage.requests.size
        repeat(3) {
            array.pushOrUpdate(0, pixels(color(0), 16))
            array.pushOrUpdate("large", pixels(0x445566, 64))
            frame()
        }
        assertEquals(requests, storage.requests.size)
        assertLayers(images)

        storage.refuse = false
        array.reload()
        assertLayers(images)
        assertEquals(DynamicTextureState.LOADED, large.state)
        assertEquals(0x445566, layer(array.index, 4, 0))
        assertEquals(GL_NO_ERROR, glGetError())
    }

    @ParameterizedTest
    @ValueSource(booleans = [true, false])
    fun `a dynamic array whose layers can not be copied is written again`(direct: Boolean) = dynamic(direct) { array ->
        storage.refuseCopy = true
        val images = (0 until 11).map { array.pushOrUpdate(it, pixels(color(it), 16)) }
        frame()
        for ((index, image) in images.withIndex()) {
            assertEquals(DynamicTextureState.LOADED, image.state)
            assertEquals(color(index), layer(array.index, index, 0))
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = [true, false])
    fun `a reload of a dynamic array keeps its storage and only reads files again`(direct: Boolean) = dynamic(direct) { array ->
        val images = (0 until 3).map { array.pushOrUpdate(it, pixels(color(it), 16)) }
        val file = Pixels(0x112233)
        val standalone = array.pushStandalone("file", file, async = false)
        frame()
        assertEquals(0x112233, layer(array.index, 3, 0))
        storage.requests.clear()
        file.rgb = 0x445566
        array.reload()
        frame()
        assertEquals(emptyList(), storage.requests)
        for ((index, image) in images.withIndex()) {
            assertEquals(DynamicTextureState.LOADED, image.state)
            for (level in 0..2) assertEquals(color(index), layer(array.index, index, level))
        }
        assertEquals(DynamicTextureState.LOADED, standalone.state)
        assertEquals(0x445566, layer(array.index, 3, 0))
        assertEquals(GL_NO_ERROR, glGetError())
    }

    @ParameterizedTest
    @ValueSource(booleans = [true, false])
    fun `a dynamic array uploaded again without room for its large layers ends at the smallest`(direct: Boolean) = dynamic(direct) { array ->
        val images = (0 until 4).map { array.pushOrUpdate(it, pixels(color(it), if (it == 0) 1024 else 16)) }
        frame()
        assertEquals(1024, array.resolution)
        storage.largest = 512
        array.upload(null)
        assertEquals(16, array.resolution)
        repeat(2) {
            assertImages(array, images)
            array.pushOrUpdate(0, pixels(color(0), 1024))
            frame()
        }
        storage.largest = Int.MAX_VALUE
        array.reload()
        assertEquals(1024, array.resolution)
        assertImages(array, images)
    }

    @ParameterizedTest
    @ValueSource(booleans = [true, false])
    fun `a reload whose larger layers are refused keeps the pictures and no other storage`(direct: Boolean) = dynamic(direct) { array ->
        var size = 16
        val file = object : TextureLoader {
            override fun load(context: RenderContext) = TextureLoaderResult(pixels(color(0), size))
        }
        val images = listOf(array.pushStandalone("file", file, async = false)) + (1 until 4).map { array.pushOrUpdate(it, pixels(color(it), 16)) }
        frame()
        fun assertDrawn() {
            for ((index, image) in images.withIndex()) {
                assertEquals(DynamicTextureState.LOADED, image.state)
                assertEquals(color(index), layer(array.index, index, 0))
            }
            assertEquals(GL_NO_ERROR, glGetError())
        }
        val textures = textureCount()

        size = 64
        storage.largest = 16
        repeat(3) {
            storage.requests.clear()
            array.reload()
            assertEquals(2, storage.requests.size)
            assertEquals(16, array.resolution)
            assertDrawn()
            assertEquals(textures, textureCount())
        }

        storage.refuse = true
        array.reload()
        assertEquals(textures - 1, textureCount())

        storage.refuse = false
        storage.largest = Int.MAX_VALUE
        array.reload()
        assertEquals(64, array.resolution)
        assertDrawn()
        assertEquals(textures, textureCount())
    }

    @ParameterizedTest
    @ValueSource(booleans = [true, false])
    fun `an image next to a refused larger one loads in full`(direct: Boolean) = dynamic(direct) { array ->
        storage.largest = 512
        val images = listOf(1024, 128, 16).mapIndexed { index, size -> array.pushOrUpdate(index, pixels(color(index), size)).also { frame() } }
        assertEquals(128, array.resolution)
        assertImages(array, images)
    }

    @ParameterizedTest
    @ValueSource(booleans = [true, false])
    fun `a layer is written in the size of the storage although a larger image arrives meanwhile`(direct: Boolean) = dynamic(direct) { array ->
        var large: DynamicTexture? = null
        var armed = false
        val image = pixels(color(0), 16)
        var small: DynamicTexture? = null
        Thread { small = array.pushOrUpdate("small", image) }.apply { start(); join() }
        small!!.data = object : MipmapTextureData(image, 2) { // not the data whose levels were made off the render thread
            override fun collect() = super.collect().also {
                if (!armed) return@also
                armed = false
                Thread { large = array.pushOrUpdate("large", pixels(color(1), 64)) }.apply { start(); join() }
            }
        }
        armed = true
        frame()
        assertFalse(armed)
        assertEquals(GL_NO_ERROR, glGetError()) // before the storage grows
        for (level in 0..2) assertEquals(color(0), layer(array.index, 0, level))
        repeat(2) { frame() }
        assertEquals(64, array.resolution)
        assertImages(array, listOf(small, large!!))
    }

    /** Every one of [images] is loaded and shows the colour of its layer on every level */
    private fun assertImages(array: OpenGlDynamicTextureArray, images: List<DynamicTexture>) {
        for ((index, image) in images.withIndex()) {
            assertEquals(DynamicTextureState.LOADED, image.state)
            for (level in 0..2) assertEquals(color(index), layer(array.index, index, level), "layer $index level $level")
        }
        assertEquals(GL_NO_ERROR, glGetError())
    }

    private fun dynamic(direct: Boolean, action: Scene.(OpenGlDynamicTextureArray) -> Unit) = scene(direct) {
        val array = OpenGlDynamicTextureArray(system, initialSize = 4, resolution = 16, mipmaps = 2)
        array.upload(null)
        action(array)
    }

    @ParameterizedTest
    @ValueSource(booleans = [true, false])
    fun `layers are copied in parts and scaled whatever the scissor is`(direct: Boolean) = scene(direct) {
        val source = assertNotNull(storage.allocate(0, 1, 16, 3))
        for (layer in 0 until 3) for (level in 0..1) fill(level, layer, 16 shr level, color(layer))
        val copy = assertNotNull(storage.allocate(0, 1, 16, 5))
        assertTrue(storage.copy(source, copy, 16, 1, 0, 1))
        assertTrue(storage.copy(source, copy, 16, 1, 1, 2))
        for (layer in 0 until 3) for (level in 0..1) assertEquals(color(layer), layer(0, layer, level))

        glEnable(GL_SCISSOR_TEST)
        glScissor(0, 0, 1, 1)
        val large = assertNotNull(storage.allocate(0, 1, 32, 3))
        assertTrue(storage.scale(source, large, 16, 32, 1, 3))
        for (layer in 0 until 3) for (level in 0..1) assertEquals(color(layer), layer(0, layer, level))
        assertTrue(glIsEnabled(GL_SCISSOR_TEST))
        assertEquals(0, glGetInteger(GL_READ_FRAMEBUFFER_BINDING))
        assertEquals(0, glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING))

        assertFalse(storage.scale(source, large, 16, 32, 5, 3)) // no such levels
        assertTrue(glIsEnabled(GL_SCISSOR_TEST))
        glDisable(GL_SCISSOR_TEST)
    }

    @Test
    fun `an error of an earlier call does not refuse an array`() = scene(false) {
        glEnable(-1)
        assertNotNull(storage.allocate(0, 0, 16, 1))
    }

    private companion object {
        const val NULL = 0L

        /** The textures that are not deleted */
        fun textureCount() = (1..4096).count { glIsTexture(it) }

        fun color(index: Int) = (index + 1) * 0x01357B and 0xFFFFFF

        fun pixels(rgb: Int, size: Int) = RGBA8Buffer(Vec2i(size, size)).apply {
            for (y in 0 until size) for (x in 0 until size) setRGBA(x, y, rgb shr 16, rgb shr 8 and 0xFF, rgb and 0xFF, 0xFF)
        }

        fun fill(level: Int, layer: Int, size: Int, rgb: Int) = glTexSubImage(level, layer, pixels(rgb, size))

        private fun glTexSubImage(level: Int, layer: Int, image: RGBA8Buffer) {
            image.data.clear()
            glTexSubImage3D(GL_TEXTURE_2D_ARRAY, level, 0, 0, layer, image.size.x, image.size.y, 1, GL_RGBA, GL_UNSIGNED_BYTE, image.data)
        }

        /** The one colour of [layer] in the array bound to [unit] */
        fun layer(unit: Int, layer: Int, level: Int) = colors(unit, level) { it(layer) }

        /** Reads one level of the array bound to [unit] once; the function given to [action] tells the one colour of a layer */
        fun <T> colors(unit: Int, level: Int, action: ((Int) -> Int) -> T): T {
            glActiveTexture(GL_TEXTURE0 + unit)
            val size = glGetTexLevelParameteri(GL_TEXTURE_2D_ARRAY, level, GL_TEXTURE_WIDTH)
            val layers = glGetTexLevelParameteri(GL_TEXTURE_2D_ARRAY, level, GL_TEXTURE_DEPTH)
            val pixels = MemoryUtil.memAlloc(maxOf(1, size * size * layers * 4))
            try {
                glGetTexImage(GL_TEXTURE_2D_ARRAY, level, GL_RGBA, GL_UNSIGNED_BYTE, pixels)
                return action { layer ->
                    assertTrue(layer < layers, "layer $layer of $layers on unit $unit")
                    val start = layer * size * size
                    fun color(index: Int) = (pixels[index * 4].toInt() and 0xFF shl 16) or (pixels[index * 4 + 1].toInt() and 0xFF shl 8) or (pixels[index * 4 + 2].toInt() and 0xFF)
                    val color = color(start)
                    for (index in start until start + size * size) if (color(index) != color) throw AssertionError("layer $layer on unit $unit has more than one colour")
                    color
                }
            } finally {
                MemoryUtil.memFree(pixels)
            }
        }

        /** The array that the first texture is drawn from */
        fun Scene.handle(): Int {
            glActiveTexture(GL_TEXTURE0 + (textures.first().renderData as OpenGlTextureData).array)
            return glGetInteger(GL_TEXTURE_BINDING_2D_ARRAY)
        }
    }
}
