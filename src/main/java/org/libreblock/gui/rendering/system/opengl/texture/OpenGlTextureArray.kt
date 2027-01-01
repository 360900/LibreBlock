/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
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
import de.bixilon.kutil.cast.CastUtil.cast
import de.bixilon.kutil.latch.AbstractLatch
import org.libreblock.gui.rendering.reload.ReloadFrames
import org.libreblock.gui.rendering.shader.types.TextureShader
import org.libreblock.gui.rendering.system.base.texture.TextureStates
import org.libreblock.gui.rendering.system.base.texture.array.ArrayGrowth
import org.libreblock.gui.rendering.system.base.texture.array.LayerBatch
import org.libreblock.gui.rendering.system.base.texture.array.ReadAhead
import org.libreblock.gui.rendering.system.base.texture.array.StaticTextureArray
import org.libreblock.gui.rendering.system.base.texture.array.TextureArrayLayout
import org.libreblock.gui.rendering.system.base.texture.array.TextureArrayLayout.LayeredArray
import org.libreblock.gui.rendering.system.base.texture.array.TextureArrayStates
import org.libreblock.gui.rendering.system.base.texture.data.TextureData
import org.libreblock.gui.rendering.system.base.texture.data.buffer.TextureBuffer
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTextureIds
import org.libreblock.gui.rendering.system.base.texture.texture.Texture
import org.libreblock.gui.rendering.system.base.texture.texture.TextureRenderData
import org.libreblock.gui.rendering.system.opengl.OpenGlRenderSystem
import org.libreblock.gui.rendering.system.opengl.OpenGlRenderSystem.Companion.gl
import org.libreblock.gui.rendering.system.opengl.texture.OpenGlTextureUtil.glFormat
import org.libreblock.gui.rendering.system.opengl.texture.OpenGlTextureUtil.glType
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import org.lwjgl.opengl.GL11.glGetInteger
import org.lwjgl.opengl.GL13.*
import org.lwjgl.opengl.GL30.GL_MAX_ARRAY_TEXTURE_LAYERS
import org.lwjgl.opengl.GL30.GL_TEXTURE_2D_ARRAY
import java.nio.ByteBuffer
import java.util.concurrent.ConcurrentLinkedQueue

class OpenGlTextureArray(
    val system: OpenGlRenderSystem,
    async: Boolean,
    mipmaps: Int,
) : StaticTextureArray(system.context, async, mipmaps) {
    override val maxLayers get() = glGetInteger(GL_MAX_ARRAY_TEXTURE_LAYERS).coerceIn(1, ShaderTextureIds.MAX_LAYERS)
    private val handles: MutableMap<LayeredArray, Int> = mutableMapOf()
    private val allocated: MutableMap<LayeredArray, Int> = mutableMapOf()
    /** The mipmap levels of the uploaded arrays */
    private val levels: MutableMap<LayeredArray, Int> = mutableMapOf()

    private val pendingByResolution = sortedMapOf<Int, MutableList<Texture>>()
    /** The layers that arrays had room for before a reload deleted them */
    private val previous: MutableMap<LayeredArray, Int> = mutableMapOf()
    private val growing: MutableMap<LayeredArray, Growth> = LinkedHashMap()
    /** The arrays the GPU has no room to grow ahead */
    private val refused: MutableSet<LayeredArray> = HashSet()
    /** Empty arrays another thread allocated for the next [reupload] */
    private val reserved = ConcurrentLinkedQueue<Reserved>()
    private var growthQueued = false
    private var placing = false
    private val unfilled: MutableList<Pair<LayeredArray, Texture>> = mutableListOf()


    override fun checkReady() {
        if (state != TextureArrayStates.UPLOADED) throw IllegalStateException("Texture array is not uploaded yet! Are you trying to load a shader in the init phase?")
    }

    override fun setTexture(shader: TextureShader, name: String, index: Int, textureUnit: Int) {
        shader.native.setTexture("$name[$index]", textureUnit)
    }

    override fun findResolution(size: Vec2i): Vec2i {
        if (size.x >= maxResolution || size.y >= maxResolution) return Vec2i(maxResolution)
        val resolution = TextureArrayLayout.resolution(size, maxResolution)
        if (resolution < 0) return Vec2i(0, 0)
        return Vec2i(resolution)
    }

    private fun glUpload(texture: Texture, images: List<TextureBuffer>) {
        val data = texture.renderData.cast<OpenGlTextureData>()

        for ((level, buffer) in images.withIndex()) {
            buffer.data.position(0)
            buffer.data.limit(buffer.data.capacity())
            gl { glTexSubImage3D(GL_TEXTURE_2D_ARRAY, level, 0, 0, data.index, buffer.size.x, buffer.size.y, 1, buffer.glFormat, buffer.glType, buffer.data) }
        }
    }

    private fun bind(array: LayeredArray) {
        val handle = handles[array] ?: error("Texture array ${array.unit} is not uploaded!")
        system.activeTexture(array.unit)
        gl { glBindTexture(GL_TEXTURE_2D_ARRAY, handle) }
        system.boundTexture = handle
    }

    private fun layerBytes(array: LayeredArray) = ArrayGrowth.bytes(array.size, levels(array))

    private fun limit(array: LayeredArray) = minOf(maxLayers, array.capacity)

    /** Makes room for every layer of [array]; a larger array that was started ahead is finished first. False if the GPU has no room for all: the array stays as large as it was, a new one can hold a part of them. */
    private fun resize(array: LayeredArray): Boolean {
        val previous = allocated[array] ?: 0
        if (previous >= array.layers) return true
        growing[array]?.let { growth ->
            if (growth.capacity >= array.layers && copy(array, growth, Int.MAX_VALUE)) {
                swap(array, growth)
                return true
            }
            drop(array)
        }
        for (capacity in capacities(array)) {
            val growth = allocate(array, capacity) ?: continue
            if (array !in handles || copy(array, growth, Int.MAX_VALUE)) {
                swap(array, growth)
                if (capacity >= array.layers) return true
                break
            }
            system.arrayStorage.delete(growth.handle)
        }
        refused += array
        return false
    }

    /** The layer counts to try for [array]: one without a texture yet takes whatever the GPU has room for, down to the layer of the missing texture */
    private fun capacities(array: LayeredArray): Set<Int> {
        val capacities = linkedSetOf(capacity(array), array.layers)
        if (array in handles) return capacities
        val least = missing()?.takeIf { it.array === array }?.let { it.layer + 1 } ?: 1
        previous[array]?.let { if (it in least until array.layers) capacities += it }
        var layers = capacities.last()
        while (layers > least) {
            layers = maxOf(layers / 2, least)
            capacities += layers
        }
        return capacities
    }

    /** The place of the missing texture, which is drawn for those without one */
    private fun missing() = context.textures.debugTextureOrNull?.let { layout[it] }

    /** The layers of [array] with the spare ones */
    private fun capacity(array: LayeredArray) = ArrayGrowth.capacity(array.layers, layerBytes(array), limit(array))

    /** A new texture of [capacity] layers for [array], bound to its unit; null if the GPU refused it */
    private fun allocate(array: LayeredArray, capacity: Int): Growth? {
        reserved.filter { !array.dedicated && it.resolution == array.resolution && it.levels == levels(array) && it.capacity >= array.layers }.minByOrNull { it.capacity }?.let {
            reserved -= it
            return Growth(it.handle, it.capacity).also { growth -> bind(array, growth) }
        }
        system.log { "Allocating $capacity layers of ${array.size} static textures (${array.layers} used)" }
        val handle = if (array.dedicated) system.arrayStorage.allocate(array.unit, levels(array), array.size, capacity)
        else system.arrayStorage.allocate(array.unit, levels(array), array.resolution, capacity)
        if (handle == null) return null
        return Growth(handle, capacity)
    }

    private fun bind(array: LayeredArray, growth: Growth) {
        system.activeTexture(array.unit)
        gl { glBindTexture(GL_TEXTURE_2D_ARRAY, growth.handle) }
        system.boundTexture = growth.handle
    }

    /** The layers of [array] that its texture holds */
    private fun held(array: LayeredArray) = minOf(array.layers, allocated[array] ?: 0)

    /** Copies up to [count] more layers into [growth], and leaves it bound; false if the GPU refused it */
    private fun copy(array: LayeredArray, growth: Growth, count: Int): Boolean {
        bind(array, growth)
        val layers = minOf(count, held(array) - growth.copied).coerceAtLeast(0)
        if (!system.arrayStorage.copy(handles.getValue(array), growth.handle, array.resolution, levels(array), growth.copied, layers)) return false
        growth.copied += layers
        return true
    }

    private fun swap(array: LayeredArray, growth: Growth) {
        growing -= array
        refused -= array
        handles.put(array, growth.handle)?.let { system.arrayStorage.delete(it) }
        allocated[array] = growth.capacity
        levels[array] = levels(array)
        system.layerRevisions.changed(array.unit)
        bind(array)
    }

    private fun drop(array: LayeredArray) {
        val growth = growing.remove(array) ?: return
        system.arrayStorage.delete(growth.handle)
    }

    /** Starts larger arrays before the spare layers are used up; one the GPU refused is not tried again until its array is full */
    private fun growAhead() {
        for (array in handles.keys.toList()) {
            if (array in growing || array in refused) continue
            val capacity = allocated[array] ?: continue
            if (!ArrayGrowth.low(capacity - array.used, capacity, layerBytes(array), limit(array))) continue
            val growth = allocate(array, capacity(array))
            if (growth == null) refused += array else growing[array] = growth
            bind(array) // drawn until the new one is complete
        }
        if (growing.isNotEmpty()) queueGrowth()
    }

    private fun queueGrowth() {
        if (growthQueued) return
        growthQueued = true
        context.queue += { growthQueued = false; grow() }
    }

    /** One frame's share of copies into the larger arrays */
    private fun grow() {
        val (array, growth) = growing.entries.firstOrNull() ?: return
        if (!copy(array, growth, maxOf(1, (COPY_BYTES / layerBytes(array)).toInt()))) {
            drop(array)
            refused += array
        }
        if (array in growing && growth.copied >= held(array)) swap(array, growth) else bind(array)
        if (growing.isNotEmpty()) queueGrowth()
    }

    /** Runs [upload] for the bound texture of [array], and for its larger one if [layer] was copied there already */
    private fun write(array: LayeredArray, layer: Int, upload: () -> Unit) {
        val growth = growing[array]
        if (growth != null && layer < growth.copied) {
            bind(array, growth)
            upload()
        }
        bind(array)
        upload()
        system.layerRevisions.changed(array.unit)
    }

    /** A larger texture for an array; the first [copied] layers are there */
    private class Growth(val handle: Int, val capacity: Int) {
        var copied = 0
    }

    private class Reserved(val resolution: Int, val levels: Int, val capacity: Int, val handle: Int)

    /** Only the large arrays that are new or grow much: until [reupload] deletes the previous ones there has to be room for both */
    override fun reserve(rebuild: Rebuild, frames: ReloadFrames) = reserve(frames, rebuild.levels) { missing(rebuild) }

    override fun reserve(frames: ReloadFrames) = reserve(frames, mipmaps, ::missingLoaded)

    private fun reserve(frames: ReloadFrames, levels: Int, missing: () -> List<Pair<Int, Int>>) {
        if (!frames.spread) return
        // a reload or join that ended early leaves its arrays
        for ((resolution, layers) in frames.now("texture memory") { deleteReserved(); missing() }) {
            frames.work("texture memory") {
                system.programs.create { system.arrayStorage.reserve(levels, resolution, layers)?.also { reserved += Reserved(resolution, levels, layers, it) } }
            }
        }
    }

    /** The resolutions and layers of the arrays to [reserve] for the textures the next [upload] places */
    private fun missingLoaded(): List<Pair<Int, Int>> {
        val missing = ArrayList<Pair<Int, Int>>()
        for ((resolution, count) in late().filter { it.ownLevels == 0 }.groupingBy { TextureArrayLayout.resolution(it.size, maxResolution) }.eachCount()) {
            if (resolution !in TextureArrayLayout.MIN_RESOLUTION..TextureArrayLayout.SHARED_RESOLUTION) continue
            val array = handles.keys.find { it.resolution == resolution && it.levels == 0 && it.hasSpace(maxLayers) }
            val limit = limit(array ?: LayeredArray(-1, resolution))
            val needed = minOf((array?.used ?: 0) + count, limit)
            if (needed <= (allocated[array] ?: 0) || needed <= (growing[array]?.capacity ?: 0)) continue
            val bytes = ArrayGrowth.bytes(resolution, mipmaps)
            val layers = ArrayGrowth.capacity(needed, bytes, limit)
            if (layers * bytes >= MIN_RESERVED) missing += resolution to layers
        }
        return missing
    }

    private fun deleteReserved() {
        while (true) system.arrayStorage.delete((reserved.poll() ?: return).handle)
    }

    override fun unloadSession() {
        super.unloadSession()
        deleteReserved()
    }

    /** The resolutions and layers of the arrays to [reserve] for [rebuild] */
    private fun missing(rebuild: Rebuild): List<Pair<Int, Int>> {
        val needed = rebuild.loaded.values.mapNotNull { it.size }.groupingBy { TextureArrayLayout.resolution(it, maxResolution) }.eachCount()
        val missing = ArrayList<Pair<Int, Int>>()
        for ((resolution, count) in needed) {
            if (resolution !in TextureArrayLayout.MIN_RESOLUTION..TextureArrayLayout.SHARED_RESOLUTION) continue
            val bytes = ArrayGrowth.bytes(resolution, rebuild.levels)
            val limit = minOf(maxLayers, LayeredArray(-1, resolution).capacity)
            val present = allocated.entries.filter { it.key.resolution == resolution }.sumOf { it.value }
            if (present > count / 2) continue
            for (left in count downTo 1 step limit) {
                val layers = ArrayGrowth.capacity(minOf(left, limit), bytes, limit)
                if (layers * bytes >= MIN_RESERVED) missing += resolution to layers
            }
        }
        return missing
    }

    override fun update(texture: Texture) {
        val data = texture.renderData.cast<OpenGlTextureData>()
        val array = layout[texture]?.array ?: error("Texture array ${data.array} is not uploaded!")
        val images = images(texture, array)
        write(array, data.index) { glUpload(texture, images) }
    }


    override fun upload(textures: Collection<Texture>) {
        if (state != TextureArrayStates.LOADED && state != TextureArrayStates.UPLOADED) throw IllegalStateException("Not loaded!")

        for (texture in textures) {
            val resolution = TextureArrayLayout.resolution(texture.size, maxResolution)
            pendingByResolution.getOrPut(resolution) { mutableListOf() } += texture
        }
    }

    override fun upload(latch: AbstractLatch?) {
        val first = state == TextureArrayStates.LOADED
        super.upload(latch)
        var total = 0
        val queued = pendingByResolution.toMap()
        pendingByResolution.clear()
        for ((resolution, textures) in queued) {
            val slots = layout.add(resolution, textures, maxLayers, allowMissing = true)

            uploadSlots(slots)
            val refused = textures.filterTo(HashSet()) { layout[it] == null && it.state == TextureStates.LOADED }
            if (refused.isNotEmpty()) useMissing(refused, "No array has room for ${refused.size} textures of resolution $resolution")
            total += slots.size
        }

        Log.log(LogMessageType.RENDERING, LogLevels.VERBOSE) { "Loaded ${named.size} textures containing ${animator.size} animated ones, uploaded $total into ${layout.size} arrays!" }

        if (first) {
            animator.init()
        }
        if (first || total > 0) refreshShaders()
        growAhead()
    }

    private fun uploadSlots(slots: List<TextureArrayLayout.Slot>) {
        val first = missing()?.array // refused textures are drawn from it
        for ((array, added) in slots.groupBy { it.array }.entries.sortedByDescending { it.key === first }) {
            val placed = if (added.all { it.layer < (allocated[array] ?: 0) } || resize(array)) added else {
                val (placed, homeless) = added.partition { it.layer < (allocated[array] ?: 0) }
                refuse(array, homeless)
                placed
            }
            if (placed.isEmpty()) continue
            bind(array)
            for (slot in placed) {
                val texture = slot.texture
                texture.renderData = OpenGlTextureData.of(slot)
                if (placing) unfilled += array to texture
            }
            if (!placing) for (upload in uploads(placed)) upload()
        }
    }

    /** The GPU has no room for the layers of [slots]: their textures are drawn as the missing texture until a reload tries them again */
    private fun refuse(array: LayeredArray, slots: List<TextureArrayLayout.Slot>) {
        val textures = slots.mapTo(HashSet()) { it.texture }
        free(textures)
        useMissing(textures, "No room for ${textures.size} textures of ${array.size} on the GPU")
        if (array in handles) bind(array)
    }

    private fun useMissing(textures: Set<Texture>, reason: String) {
        Log.log(LogMessageType.RENDERING, LogLevels.WARN) { "$reason; drawing the missing texture" }
        val missing = context.textures.debugTexture
        if (missing in textures || missing.renderData as TextureRenderData? == null) throw IllegalStateException("The GPU can not hold the texture array of the missing texture")
        postpone(textures)
        for (texture in textures) texture.renderData = missing.renderData
    }

    /** Whether [texture] still has the layer its upload was planned for: other frames can have come since, which unload textures and give their layers away */
    private fun placed(texture: Texture, array: LayeredArray, layer: Int) = layout[texture]?.let { it.array === array && it.layer == layer } == true

    /** [images] were put together earlier: the frame of an animated texture can have changed since */
    private fun fill(texture: Texture, array: LayeredArray, images: List<TextureBuffer>) {
        val current = if (texture.animation == null) images else images(texture, array)
        write(array, texture.renderData.cast<OpenGlTextureData>().index) { glUpload(texture, current) }
        filled(texture)
    }

    private fun filled(texture: Texture) {
        if (texture.animation == null) {
            texture.data = TextureData.NULL
        }
    }

    private fun fill(batch: LayerBatch, pixels: List<ByteBuffer>) {
        write(batch.array, batch.layer) {
            for ((level, data) in pixels.withIndex()) {
                val size = batch.array.resolution shr level
                gl { glTexSubImage3D(GL_TEXTURE_2D_ARRAY, level, 0, 0, batch.layer, size, size, batch.textures.size, GL_RGBA, GL_UNSIGNED_BYTE, data) }
            }
        }
        for (texture in batch.textures) {
            // its frame can have changed since the pixels were put together
            if (texture.animation != null) update(texture)
            filled(texture)
        }
    }

    override fun place(latch: AbstractLatch?) {
        placing = true
        try {
            upload(latch)
        } finally {
            placing = false
            deleteReserved()
        }
    }

    override fun uploads(first: Set<Texture>): List<() -> Unit> {
        val slots = unfilled.mapNotNull { (_, texture) -> layout[texture] }
        unfilled.clear()
        val (now, later) = slots.partition { it.texture in first }
        for (upload in uploads(now)) upload()
        return uploads(later)
    }

    /** The pixels are put together on other threads ahead of the upload, [AHEAD_BYTES] of them at once; a single texture needs no copy and uploads its images */
    private fun uploads(slots: List<TextureArrayLayout.Slot>): List<() -> Unit> {
        val batches = LayerBatch.of(slots) { it.texture.data.collect().take(levels(it.array) + 1) }
        val ahead = ReadAhead(batches.map { it.bytes(levels(it.array)) }, AHEAD_BYTES) { prepare(batches[it]) }
        return batches.map { batch ->
            ReloadFrames.Upload(batch.bytes(levels(batch.array)), ahead) {
                val upload = ahead.take()
                upload()
            }
        }
    }

    /** Puts the pixels of [batch] together and returns their upload */
    private fun prepare(batch: LayerBatch): () -> Unit {
        val single = batch.textures.singleOrNull()
        if (single != null) {
            val images = images(single, batch.array)
            return { if (placed(single, batch.array, batch.layer)) fill(single, batch.array, images) }
        }
        val pixels = batch.pixels { images(it, batch.array) }
        return {
            val placed = batch.textures.filterIndexed { index, texture -> placed(texture, batch.array, batch.layer + index) }
            if (pixels != null && placed.size == batch.textures.size) fill(batch, pixels) else for (texture in placed) fill(texture, batch.array, images(texture, batch.array))
        }
    }

    /**
     * Arrays of the right size keep their texture, which the GPU might refuse to give again; those without textures lose it.
     * The others are deleted first, so that old and new do not need room at once, but not the one of the missing texture, which is always needed: it only grows.
     */
    override fun reupload(slots: List<TextureArrayLayout.Slot>) {
        for (array in growing.keys.toList()) drop(array)
        refused.clear()
        val used = slots.mapTo(HashSet()) { it.array }
        val missing = missing()?.array
        for ((array, handle) in handles.toList()) {
            val layers = allocated.getValue(array)
            val same = levels.getValue(array) == levels(array)
            if (array in used && same && (array === missing || layers in array.layers..capacity(array))) continue
            system.arrayStorage.delete(handle)
            handles -= array
            allocated -= array
            levels -= array
            if (same) previous[array] = layers
        }
        placing = true
        try {
            uploadSlots(slots)
        } finally {
            placing = false
            previous.clear()
            deleteReserved()
        }
    }

    override fun unload(textures: Collection<Texture>) {
        val unloaded = textures.toSet()
        unfilled.removeAll { it.second in unloaded }
        free(textures)
        pendingByResolution.values.forEach { it.removeAll(unloaded) }
    }

    /** Frees the layers of [textures], and the arrays that are empty then */
    private fun free(textures: Collection<Texture>) {
        for (array in layout.remove(textures)) {
            drop(array)
            refused -= array
            allocated -= array
            levels -= array
            handles.remove(array)?.let(system.arrayStorage::delete)
        }
    }

    private companion object {
        const val AHEAD_BYTES = 48L shl 20
        /** The bytes copied into a larger array in one frame */
        const val COPY_BYTES = 8L shl 20
        /** Smaller arrays are allocated in a few milliseconds */
        const val MIN_RESERVED = 64L shl 20
    }
}
