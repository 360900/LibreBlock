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

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.node.ArrayNode
import com.fasterxml.jackson.databind.node.ObjectNode
import de.bixilon.kmath.vec.vec2.i.Vec2i
import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap
import org.libreblock.assets.AssetsManager
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.gui.rendering.system.base.texture.data.buffer.RGBA8Buffer
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.util.regex.Pattern
import kotlin.math.floor

sealed interface SpriteSource {
    data class Directory(val source: String, val prefix: String) : SpriteSource
    data class Single(val resource: ResourceLocation, val sprite: ResourceLocation?) : SpriteSource
    data class Filter(val namespace: Pattern?, val path: Pattern?) : SpriteSource
    data class Unstitch(
        val resource: ResourceLocation,
        val regions: List<Region>,
        val divisorX: Double = 1.0,
        val divisorY: Double = 1.0,
    ) : SpriteSource {
        data class Region(val sprite: ResourceLocation, val x: Double, val y: Double, val width: Double, val height: Double)
    }
    data class PalettedPermutations(
        val textures: List<ResourceLocation>,
        val paletteKey: ResourceLocation,
        val permutations: Map<String, ResourceLocation>,
        val separator: String = "_",
        /** Old to today's name of [textures] that no pack may have under their old name. */
        val renamed: Map<ResourceLocation, ResourceLocation> = emptyMap(),
    ) : SpriteSource {
        companion object {
            /** Only LibreBlock writes it, into the atlases of packs of older servers. */
            const val RENAMED = "libreblock:renamed"
        }
    }
}

sealed interface PendingSprite {
    val id: ResourceLocation

    data class File(override val id: ResourceLocation, val file: ResourceLocation) : PendingSprite
    data class UnstitchRegion(
        override val id: ResourceLocation,
        val file: ResourceLocation,
        val region: SpriteSource.Unstitch.Region,
        val divisorX: Double,
        val divisorY: Double,
    ) : PendingSprite
    data class Paletted(
        override val id: ResourceLocation,
        val baseFile: ResourceLocation,
        val keyPaletteFile: ResourceLocation,
        val targetPaletteFile: ResourceLocation,
    ) : PendingSprite
}

object AtlasDefinitionParser {
    private val TYPE_DIRECTORY = minecraft("directory")
    private val TYPE_SINGLE = minecraft("single")
    private val TYPE_FILTER = minecraft("filter")
    private val TYPE_UNSTITCH = minecraft("unstitch")
    private val TYPE_PALETTED = minecraft("paletted_permutations")

    fun parse(bytes: ByteArray): List<SpriteSource>? {
        return try {
            val root = TextureAssetAccess.parseStrictObject(bytes)
            val sourcesNode = root.get("sources") as? ArrayNode ?: throw IllegalArgumentException("Missing sources array")
            val result = ArrayList<SpriteSource>(sourcesNode.size())
            for (elem in sourcesNode) {
                val obj = elem as? ObjectNode ?: throw IllegalArgumentException("Source entry must be an object")
                result += parseSource(obj)
            }
            result
        } catch (error: OutOfMemoryError) {
            throw error
        } catch (error: Throwable) {
            Log.log(LogMessageType.LOADING, LogLevels.WARN) { "Skipping invalid atlas definition: $error" }
            null
        }
    }

    private fun parseSource(obj: ObjectNode): SpriteSource {
        val type = TextureAssetAccess.parseIdentifier(reqString(obj, "type"))
        return when (type) {
            TYPE_DIRECTORY -> SpriteSource.Directory(
                source = reqString(obj, "source"),
                prefix = reqString(obj, "prefix"),
            )
            TYPE_SINGLE -> SpriteSource.Single(
                resource = TextureAssetAccess.parseIdentifier(reqString(obj, "resource")),
                sprite = optString(obj, "sprite")?.let(TextureAssetAccess::parseIdentifier),
            )
            TYPE_FILTER -> {
                val pattern = obj.get("pattern") as? ObjectNode ?: throw IllegalArgumentException("Missing pattern object")
                SpriteSource.Filter(
                    namespace = optString(pattern, "namespace")?.let(Pattern::compile),
                    path = optString(pattern, "path")?.let(Pattern::compile),
                )
            }
            TYPE_UNSTITCH -> {
                val resource = TextureAssetAccess.parseIdentifier(reqString(obj, "resource"))
                val regionsNode = obj.get("regions") as? ArrayNode ?: throw IllegalArgumentException("Missing regions array")
                if (regionsNode.isEmpty) throw IllegalArgumentException("regions must be non-empty")
                val regions = ArrayList<SpriteSource.Unstitch.Region>(regionsNode.size())
                for (r in regionsNode) {
                    val ro = r as? ObjectNode ?: throw IllegalArgumentException("Region must be object")
                    regions += SpriteSource.Unstitch.Region(
                        sprite = TextureAssetAccess.parseIdentifier(reqString(ro, "sprite")),
                        x = reqDouble(ro, "x"),
                        y = reqDouble(ro, "y"),
                        width = reqDouble(ro, "width"),
                        height = reqDouble(ro, "height"),
                    )
                }
                SpriteSource.Unstitch(
                    resource = resource,
                    regions = regions,
                    divisorX = optDouble(obj, "divisor_x") ?: 1.0,
                    divisorY = optDouble(obj, "divisor_y") ?: 1.0,
                )
            }
            TYPE_PALETTED -> {
                val texNode = obj.get("textures") as? ArrayNode ?: throw IllegalArgumentException("Missing textures array")
                val textures = ArrayList<ResourceLocation>(texNode.size())
                for (t in texNode) {
                    if (!t.isTextual) throw IllegalArgumentException("Texture entry must be string")
                    textures += TextureAssetAccess.parseIdentifier(t.asText())
                }
                val paletteKey = TextureAssetAccess.parseIdentifier(reqString(obj, "palette_key"))
                val permsNode = obj.get("permutations") as? ObjectNode ?: throw IllegalArgumentException("Missing permutations object")
                val perms = linkedMapOf<String, ResourceLocation>()
                for ((k, v) in permsNode.properties()) {
                    if (!v.isTextual) throw IllegalArgumentException("Permutation value must be string")
                    perms[k] = TextureAssetAccess.parseIdentifier(v.asText())
                }
                SpriteSource.PalettedPermutations(
                    textures = textures,
                    paletteKey = paletteKey,
                    permutations = perms,
                    separator = optString(obj, "separator") ?: "_",
                    renamed = (obj.get(SpriteSource.PalettedPermutations.RENAMED) as? ObjectNode)?.properties()?.associate { (old, today) -> TextureAssetAccess.parseIdentifier(old) to TextureAssetAccess.parseIdentifier(today.asText()) } ?: emptyMap(),
                )
            }
            else -> throw IllegalArgumentException("Unknown sprite source type: $type")
        }
    }

    private fun reqString(obj: ObjectNode, key: String): String {
        val node = obj.get(key) ?: throw IllegalArgumentException("Missing key '$key'")
        if (!node.isTextual) throw IllegalArgumentException("Key '$key' must be string")
        return node.asText()
    }

    private fun optString(obj: ObjectNode, key: String): String? {
        val node = obj.get(key) ?: return null
        if (!node.isTextual) throw IllegalArgumentException("Key '$key' must be string")
        return node.asText()
    }

    private fun reqDouble(obj: ObjectNode, key: String): Double {
        val node: JsonNode = obj.get(key) ?: throw IllegalArgumentException("Missing key '$key'")
        if (!node.isNumber) throw IllegalArgumentException("Key '$key' must be number")
        return node.doubleValue()
    }

    private fun optDouble(obj: ObjectNode, key: String): Double? {
        val node: JsonNode = obj.get(key) ?: return null
        if (!node.isNumber) throw IllegalArgumentException("Key '$key' must be number")
        return node.doubleValue()
    }

    /** Collects concatenated sources for [atlas] from packs bottom-to-top (rule 3), after [base]. */
    fun collectSources(assets: AssetsManager, atlas: TextureAtlasType, base: List<SpriteSource> = emptyList()): List<SpriteSource> {
        val result = if (TextureAssetAccess.blocksBelow(assets, atlas.definitionPath)) mutableListOf() else base.toMutableList()
        for (bytes in TextureAssetAccess.getStackedBytes(assets, atlas.definitionPath)) {
            parse(bytes)?.let { result += it }
        }
        return result
    }
}

object SpriteSourceRunner {
    fun run(sources: List<SpriteSource>, assets: AssetsManager): Map<ResourceLocation, PendingSprite> {
        val pending = linkedMapOf<ResourceLocation, PendingSprite>()
        for (source in sources) {
            when (source) {
                is SpriteSource.Directory -> runDirectory(source, assets, pending)
                is SpriteSource.Single -> runSingle(source, assets, pending)
                is SpriteSource.Filter -> runFilter(source, pending)
                is SpriteSource.Unstitch -> runUnstitch(source, assets, pending)
                is SpriteSource.PalettedPermutations -> runPaletted(source, assets, pending)
            }
        }
        return pending
    }

    private fun textureFile(id: ResourceLocation): ResourceLocation =
        ResourceLocation(id.namespace, "textures/${id.path}.png")

    private fun paletteFile(id: ResourceLocation): ResourceLocation =
        ResourceLocation(id.namespace, "textures/palettes/${id.path}.png")

    private fun runDirectory(src: SpriteSource.Directory, assets: AssetsManager, out: MutableMap<ResourceLocation, PendingSprite>) {
        if (src.source.endsWith("/")) throw IllegalArgumentException("Directory source must not end with '/': ${src.source}")
        val dirPrefix = "textures/${src.source}/"
        for (file in TextureAssetAccess.listTop(assets, dirPrefix, ".png")) {
            val rel = file.path.removePrefix(dirPrefix).removeSuffix(".png")
            val spritePath = src.prefix + rel
            if (!TextureAssetAccess.isValidPath(spritePath)) {
                throw IllegalArgumentException("Invalid sprite path '$spritePath' from directory prefix '${src.prefix}'")
            }
            val spriteId = ResourceLocation(file.namespace, spritePath)
            out[spriteId] = PendingSprite.File(spriteId, file)
        }
    }

    private fun runSingle(src: SpriteSource.Single, assets: AssetsManager, out: MutableMap<ResourceLocation, PendingSprite>) {
        val file = textureFile(src.resource)
        if (!TextureAssetAccess.existsTop(assets, file)) {
            Log.log(LogMessageType.LOADING, LogLevels.WARN) { "Missing single sprite texture: $file" }
            return
        }
        val id = src.sprite ?: src.resource
        out[id] = PendingSprite.File(id, file)
    }

    private fun runFilter(src: SpriteSource.Filter, out: MutableMap<ResourceLocation, PendingSprite>) {
        val it = out.entries.iterator()
        while (it.hasNext()) {
            val id = it.next().key
            val nsMatch = src.namespace == null || src.namespace.matcher(id.namespace).find()
            val pathMatch = src.path == null || src.path.matcher(id.path).find()
            if (nsMatch && pathMatch) it.remove()
        }
    }

    private fun runUnstitch(src: SpriteSource.Unstitch, assets: AssetsManager, out: MutableMap<ResourceLocation, PendingSprite>) {
        val file = textureFile(src.resource)
        if (!TextureAssetAccess.existsTop(assets, file)) {
            Log.log(LogMessageType.LOADING, LogLevels.WARN) { "Missing unstitch source texture: $file" }
            return
        }
        for (region in src.regions) {
            out[region.sprite] = PendingSprite.UnstitchRegion(region.sprite, file, region, src.divisorX, src.divisorY)
        }
    }

    private fun runPaletted(src: SpriteSource.PalettedPermutations, assets: AssetsManager, out: MutableMap<ResourceLocation, PendingSprite>) {
        val keyFile = paletteFile(src.paletteKey)
        for (tex in src.textures) {
            val baseFile = listOfNotNull(tex, src.renamed[tex]).map(::textureFile).let { files -> files.find { TextureAssetAccess.existsTop(assets, it) } ?: files.last() }
            if (!TextureAssetAccess.existsTop(assets, baseFile)) {
                Log.log(LogMessageType.LOADING, LogLevels.WARN) { "Missing paletted base texture: $baseFile" }
                continue
            }
            for ((key, permPalette) in src.permutations) {
                val spritePath = "${tex.path}${src.separator}$key"
                if (!TextureAssetAccess.isValidPath(spritePath)) {
                    throw IllegalArgumentException("Invalid paletted sprite path: $spritePath")
                }
                val id = ResourceLocation(tex.namespace, spritePath)
                out[id] = PendingSprite.Paletted(id, baseFile, keyFile, paletteFile(permPalette))
            }
        }
    }

    data class PixelRect(val x: Int, val y: Int, val width: Int, val height: Int)

    fun unstitchRect(imageW: Int, imageH: Int, region: SpriteSource.Unstitch.Region, divisorX: Double, divisorY: Double): PixelRect? {
        val xs = imageW.toDouble() / divisorX
        val ys = imageH.toDouble() / divisorY
        if (!xs.isFinite() || !ys.isFinite()) return null
        val rx = floor(region.x * xs).toInt()
        val ry = floor(region.y * ys).toInt()
        val rw = floor(region.width * xs).toInt()
        val rh = floor(region.height * ys).toInt()
        if (rw <= 0 || rh <= 0 || rx < 0 || ry < 0 || rx + rw > imageW || ry + rh > imageH) return null
        return PixelRect(rx, ry, rw, rh)
    }

    fun copyUnstitched(source: RGBA8Buffer, region: SpriteSource.Unstitch.Region, divisorX: Double, divisorY: Double): RGBA8Buffer? {
        val rect = unstitchRect(source.size.x, source.size.y, region, divisorX, divisorY) ?: return null
        val out = RGBA8Buffer(Vec2i(rect.width, rect.height))
        out.put(source, Vec2i(rect.x, rect.y), Vec2i.EMPTY, Vec2i(rect.width, rect.height))
        return out
    }

    /** Applies palette mapping (rule 11 / rendering/entity-models rule 155). Returns null on palette size mismatch. */
    fun applyPalette(base: RGBA8Buffer, keyPalette: RGBA8Buffer, targetPalette: RGBA8Buffer): RGBA8Buffer? {
        val keyCount = keyPalette.size.x * keyPalette.size.y
        val targetCount = targetPalette.size.x * targetPalette.size.y
        if (keyCount != targetCount) return null
        val keyPixels = toArgbRowMajor(keyPalette)
        val targetPixels = toArgbRowMajor(targetPalette)
        return applyPalette(base, keyPixels, targetPixels)
    }

    fun applyPalette(base: RGBA8Buffer, keyArgb: IntArray, targetArgb: IntArray): RGBA8Buffer? {
        if (keyArgb.size != targetArgb.size) return null
        val map = Int2IntOpenHashMap(keyArgb.size)
        for (i in keyArgb.indices) {
            val k = keyArgb[i]
            if ((k ushr 24) == 0) continue
            map.put(k and 0x00FFFFFF, targetArgb[i])
        }
        val out = RGBA8Buffer(base.size)
        for (y in 0 until base.size.y) {
            for (x in 0 until base.size.x) {
                val r = base.getR(x, y)
                val g = base.getG(x, y)
                val b = base.getB(x, y)
                val a = base.getA(x, y)
                if (a == 0) {
                    out.setRGBA(x, y, r, g, b, 0)
                    continue
                }
                val rgb = (r shl 16) or (g shl 8) or b
                if (!map.containsKey(rgb)) {
                    out.setRGBA(x, y, r, g, b, a)
                } else {
                    val mapped = map.get(rgb)
                    val mr = (mapped ushr 16) and 0xFF
                    val mg = (mapped ushr 8) and 0xFF
                    val mb = mapped and 0xFF
                    val ma = (mapped ushr 24) and 0xFF
                    out.setRGBA(x, y, mr, mg, mb, (a * ma) / 255)
                }
            }
        }
        return out
    }

    private fun toArgbRowMajor(buffer: RGBA8Buffer): IntArray {
        val w = buffer.size.x
        val h = buffer.size.y
        val out = IntArray(w * h)
        var i = 0
        for (y in 0 until h) {
            for (x in 0 until w) {
                out[i++] = (buffer.getA(x, y) shl 24) or (buffer.getR(x, y) shl 16) or (buffer.getG(x, y) shl 8) or buffer.getB(x, y)
            }
        }
        return out
    }
}
