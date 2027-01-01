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

package org.libreblock.gui.rendering.textures.atlas

import com.fasterxml.jackson.databind.DeserializationFeature
import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.json.JsonMapper
import com.fasterxml.jackson.databind.node.ObjectNode
import de.bixilon.kmath.vec.vec2.i.Vec2i
import org.libreblock.assets.AssetsManager
import org.libreblock.assets.pack.PackStackAssetsManager.PackLayer
import org.libreblock.data.registries.identified.Namespaces
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.gui.rendering.system.base.texture.data.buffer.RGBA8Buffer
import org.libreblock.gui.rendering.system.base.texture.skin.SkinImage
import org.libreblock.gui.rendering.textures.TextureUtil.readTexture
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.io.ByteArrayInputStream
import java.io.FileNotFoundException
import java.io.IOException
import java.nio.ByteBuffer

object TextureAssetAccess {
    /** Where the header of a png file has its width and height */
    private const val PNG_SIZE = 16
    private const val PNG_SIZE_END = PNG_SIZE + 8
    private const val MAX_PNG_SIDE = 16384

    val STRICT_JSON: JsonMapper = JsonMapper.builder()
        .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
        .build()

    val ID_COMPARATOR: Comparator<ResourceLocation> = Comparator { a, b ->
        val p = a.path.compareTo(b.path)
        if (p != 0) p else a.namespace.compareTo(b.namespace)
    }

    fun isValidNamespace(namespace: String): Boolean {
        if (namespace.isEmpty()) return false
        for (ch in namespace) {
            if (ch !in 'a'..'z' && ch !in '0'..'9' && ch != '_' && ch != '-' && ch != '.') return false
        }
        return true
    }

    fun isValidPath(path: String): Boolean {
        for (ch in path) {
            if (ch !in 'a'..'z' && ch !in '0'..'9' && ch != '_' && ch != '-' && ch != '.' && ch != '/') return false
        }
        return true
    }

    fun parseIdentifier(raw: String): ResourceLocation {
        val colon = raw.indexOf(':')
        val ns: String
        val path: String
        if (colon < 0) {
            ns = Namespaces.MINECRAFT
            path = raw
        } else {
            ns = raw.substring(0, colon)
            path = raw.substring(colon + 1)
        }
        if (!isValidNamespace(ns)) throw IllegalArgumentException("Invalid namespace: $raw")
        if (!isValidPath(path)) throw IllegalArgumentException("Invalid path: $raw")
        return ResourceLocation(ns, path)
    }

    fun parseStrictObject(bytes: ByteArray): ObjectNode {
        val node: JsonNode = STRICT_JSON.readTree(bytes) ?: throw IOException("Empty JSON")
        if (node !is ObjectNode) throw IOException("Expected JSON object")
        return node
    }

    /** [decodePngRgba] once [memory] has room for the image */
    fun decodePngRgba(bytes: ByteArray, memory: TextureMemory): RGBA8Buffer {
        if (bytes.size >= PNG_SIZE_END) memory.require(int(bytes, PNG_SIZE), int(bytes, PNG_SIZE + 4))
        return decodePngRgba(bytes)
    }

    private fun int(bytes: ByteArray, offset: Int) = ByteBuffer.wrap(bytes).getInt(offset).coerceIn(0, MAX_PNG_SIDE)

    fun decodePngRgba(bytes: ByteArray): RGBA8Buffer {
        if (SkinImage.validPng(bytes)) {
            val size = pngSize(bytes)
            if (size.x.toLong() * size.y > Int.MAX_VALUE / 4) throw IOException("PNG is too large for an RGBA buffer: $size")
        }
        val buf = ByteArrayInputStream(bytes).readTexture(RGBA8Buffer)
        return buf as? RGBA8Buffer ?: throw IOException("Expected RGBA8Buffer")
    }

    fun pngSize(bytes: ByteArray): Vec2i {
        require(SkinImage.validPng(bytes)) { "Invalid PNG header" }
        val header = ByteBuffer.wrap(bytes)
        val width = header.getInt(PNG_SIZE)
        val height = header.getInt(PNG_SIZE + 4)
        require(width > 0 && height > 0) { "Image has no pixels: ${width}x$height" }
        return Vec2i(width, height)
    }

    /** The image of the standalone texture [file], the missing image when the file or its metadata can not be read. */
    fun standalone(assets: AssetsManager, file: ResourceLocation): RGBA8Buffer = try {
        val resource = getTopWithMeta(assets, file) ?: throw FileNotFoundException(file.toString())
        TextureMetadataParser.parseTextureOnly(resource.meta)
        decodePngRgba(resource.data)
    } catch (error: Exception) {
        Log.log(LogMessageType.RENDERING, LogLevels.WARN) { "Can not load texture $file: $error" }
        MissingTexture.createImage()
    }

    /** Copies of [path] ordered bottom-to-top, respecting pack filters (rule 3). */
    fun getStackedBytes(assets: AssetsManager, path: ResourceLocation): List<ByteArray> = assets.useLayers { layers ->
        val topDown = mutableListOf<ByteArray>()
        for (layer in layers) {
            layer.getOrNull(path)?.use { topDown += it.readBytes() }
            if (layer.blocksLower(path)) break
        }
        topDown.reverse()
        topDown
    }

    fun blocksBelow(assets: AssetsManager, path: ResourceLocation): Boolean =
        assets.useLayers { layers -> layers.any { it.blocksLower(path) } }

    data class ResourceWithMeta(
        val data: ByteArray,
        val meta: ByteArray?,
    )

    /** Topmost copy of [path] with `.mcmeta` from its pack or higher only (rule 13). */
    fun getTopWithMeta(assets: AssetsManager, path: ResourceLocation): ResourceWithMeta? = assets.useLayers { layers ->
        var foundIndex = -1
        var fileBytes: ByteArray? = null
        for ((index, layer) in layers.withIndex()) {
            val stream = layer.getOrNull(path)
            if (stream != null) {
                fileBytes = stream.use { it.readBytes() }
                foundIndex = index
                break
            }
            if (layer.blocksLower(path)) return@useLayers null
        }
        val data = fileBytes ?: return@useLayers null
        val metaPath = ResourceLocation(path.namespace, "${path.path}.mcmeta")
        var metaBytes: ByteArray? = null
        for (index in 0..foundIndex) {
            val layer = layers[index]
            val stream = layer.getOrNull(metaPath)
            if (stream != null) {
                metaBytes = stream.use { it.readBytes() }
                break
            }
            if (layer.blocksLower(metaPath)) break
        }
        ResourceWithMeta(data, metaBytes)
    }

    fun getTopBytes(assets: AssetsManager, path: ResourceLocation): ByteArray? = assets.useLayers { layers ->
        var aliases: MutableList<AssetsManager>? = null
        for (layer in layers) {
            // Only use the old palette location if no visible layer has the actual palette file.
            if (layer is PackLayer && layer.isPaletteAlias(path)) {
                val found = aliases ?: mutableListOf<AssetsManager>().also { aliases = it }
                found += layer
            } else {
                layer.getOrNull(path)?.use { return@useLayers it.readBytes() }
            }
            if (layer.blocksLower(path)) break
        }
        aliases?.firstNotNullOfOrNull { it.getOrNull(path)?.use { stream -> stream.readBytes() } }
    }

    fun existsTop(assets: AssetsManager, path: ResourceLocation): Boolean = assets.useLayers { layers ->
        for (layer in layers) {
            if (path in layer) return@useLayers true
            if (layer.blocksLower(path)) return@useLayers false
        }
        false
    }

    /** Lists topmost matching assets across packs, respecting filters, sorted by identifier ascending (rule 7). */
    fun listTop(assets: AssetsManager, prefix: String, suffix: String): List<ResourceLocation> =
        assets.useLayers { AssetsManager.listTop(it, prefix, suffix) }.sortedWith(ID_COMPARATOR)
}
