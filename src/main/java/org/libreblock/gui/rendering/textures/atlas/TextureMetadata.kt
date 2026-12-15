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
import org.libreblock.data.registries.identified.ResourceLocation

enum class MipmapStrategy(val id: String) {
    AUTO("auto"),
    MEAN("mean"),
    CUTOUT("cutout"),
    STRICT_CUTOUT("strict_cutout"),
    DARK_CUTOUT("dark_cutout"),
    ;

    companion object {
        private val BY_ID = entries.associateBy { it.id }
        fun fromId(id: String): MipmapStrategy = BY_ID[id] ?: throw IllegalArgumentException("Invalid mipmap_strategy: $id")
    }
}

data class TextureSectionMeta(
    val blur: Boolean = false,
    val clamp: Boolean = false,
    val mipmapStrategy: MipmapStrategy = MipmapStrategy.AUTO,
    val alphaCutoffBias: Float = 0.0f,
) {
    companion object {
        val DEFAULT = TextureSectionMeta()
    }
}

data class AnimationFrameEntry(val index: Int, val time: Int)

data class AnimationSectionMeta(
    val width: Int? = null,
    val height: Int? = null,
    val frameTime: Int = 1,
    val interpolate: Boolean = false,
    val frames: List<RawFrame>? = null,
) {
    data class RawFrame(val index: Int, val time: Int?)
}

sealed interface GuiScaling {
    data object Stretch : GuiScaling
    data class Tile(val width: Int, val height: Int) : GuiScaling
    data class NineSlice(
        val width: Int,
        val height: Int,
        val left: Int,
        val top: Int,
        val right: Int,
        val bottom: Int,
        val stretchInner: Boolean = false,
    ) : GuiScaling {
        init {
            require(width > 0 && height > 0) { "Nine-slice size must be positive" }
            require(left >= 0 && top >= 0 && right >= 0 && bottom >= 0) { "Nine-slice border must be non-negative" }
            require(left.toLong() + right.toLong() < width.toLong() && top.toLong() + bottom.toLong() < height.toLong()) { "Nine-slice borders exceed size" }
        }
    }
}

data class GuiSectionMeta(val scaling: GuiScaling = GuiScaling.Stretch) {
    companion object {
        val DEFAULT = GuiSectionMeta()
    }
}

data class PaletteSectionMeta(val basePalette: ResourceLocation)

enum class VillagerHat(val id: String) {
    NONE("none"),
    PARTIAL("partial"),
    FULL("full"),
    ;

    companion object {
        private val BY_ID = entries.associateBy { it.id }
        fun fromId(id: String): VillagerHat = BY_ID[id] ?: throw IllegalArgumentException("Invalid villager hat: $id")
    }
}

data class VillagerSectionMeta(val hat: VillagerHat = VillagerHat.NONE)

data class SpriteMetadata(
    val texture: TextureSectionMeta = TextureSectionMeta.DEFAULT,
    val animation: AnimationSectionMeta? = null,
    val gui: GuiSectionMeta = GuiSectionMeta.DEFAULT,
    val palette: PaletteSectionMeta? = null,
    val villager: VillagerSectionMeta? = null,
) {
    companion object {
        val DEFAULT = SpriteMetadata()
    }
}

object TextureMetadataParser {

    fun parseForSprite(bytes: ByteArray?, readsGuiMeta: Boolean): SpriteMetadata {
        if (bytes == null) return SpriteMetadata.DEFAULT
        val root = TextureAssetAccess.parseStrictObject(bytes)
        val texture = parseTextureSection(root)
        val animation = parseAnimationSection(root)
        val gui = if (readsGuiMeta) parseGuiSection(root) else GuiSectionMeta.DEFAULT
        return SpriteMetadata(texture = texture, animation = animation, gui = gui)
    }

    fun parseTextureOnly(bytes: ByteArray?): TextureSectionMeta {
        if (bytes == null) return TextureSectionMeta.DEFAULT
        val root = TextureAssetAccess.parseStrictObject(bytes)
        return parseTextureSection(root)
    }

    fun parsePaletteSection(bytes: ByteArray?): PaletteSectionMeta? {
        if (bytes == null) return null
        val root = TextureAssetAccess.parseStrictObject(bytes)
        val section = root.get("palette") ?: return null
        val obj = section as? ObjectNode ?: throw IllegalArgumentException("palette section must be object")
        val base = obj.get("base_palette") ?: throw IllegalArgumentException("Missing base_palette")
        if (!base.isTextual) throw IllegalArgumentException("base_palette must be string")
        return PaletteSectionMeta(TextureAssetAccess.parseIdentifier(base.asText()))
    }

    fun parseVillagerSection(bytes: ByteArray?): VillagerSectionMeta {
        if (bytes == null) return VillagerSectionMeta()
        val root = TextureAssetAccess.parseStrictObject(bytes)
        val section = root.get("villager") ?: return VillagerSectionMeta()
        val obj = section as? ObjectNode ?: throw IllegalArgumentException("villager section must be object")
        val hatNode = obj.get("hat") ?: return VillagerSectionMeta()
        if (!hatNode.isTextual) throw IllegalArgumentException("villager hat must be string")
        return VillagerSectionMeta(VillagerHat.fromId(hatNode.asText()))
    }

    private fun parseTextureSection(root: ObjectNode): TextureSectionMeta {
        val node = root.get("texture") ?: return TextureSectionMeta.DEFAULT
        val obj = node as? ObjectNode ?: throw IllegalArgumentException("texture section must be object")
        val blur = optBool(obj, "blur") ?: false
        val clamp = optBool(obj, "clamp") ?: false
        val strategy = optString(obj, "mipmap_strategy")?.let(MipmapStrategy::fromId) ?: MipmapStrategy.AUTO
        val bias = optFloat(obj, "alpha_cutoff_bias") ?: 0.0f
        return TextureSectionMeta(blur, clamp, strategy, bias)
    }

    private fun parseAnimationSection(root: ObjectNode): AnimationSectionMeta? {
        val node = root.get("animation") ?: return null
        val obj = node as? ObjectNode ?: throw IllegalArgumentException("animation section must be object")
        val width = optPositiveInt(obj, "width")
        val height = optPositiveInt(obj, "height")
        val frameTime = optPositiveInt(obj, "frametime") ?: 1
        val interpolate = optBool(obj, "interpolate") ?: false
        val framesNode = obj.get("frames")
        val frames = if (framesNode != null) {
            val arr = framesNode as? ArrayNode ?: throw IllegalArgumentException("frames must be list")
            val list = ArrayList<AnimationSectionMeta.RawFrame>(arr.size())
            for (elem in arr) {
                when {
                    elem.isIntegralNumber -> {
                        val idx = elem.intValue()
                        if (idx < 0) throw IllegalArgumentException("Negative frame index: $idx")
                        list += AnimationSectionMeta.RawFrame(idx, null)
                    }
                    elem is ObjectNode -> {
                        val idxNode = elem.get("index") ?: throw IllegalArgumentException("Frame missing index")
                        if (!idxNode.isIntegralNumber || idxNode.intValue() < 0) {
                            throw IllegalArgumentException("Invalid frame index: $idxNode")
                        }
                        val time = optPositiveInt(elem, "time")
                        list += AnimationSectionMeta.RawFrame(idxNode.intValue(), time)
                    }
                    else -> throw IllegalArgumentException("Invalid frame entry: $elem")
                }
            }
            list
        } else {
            null
        }
        return AnimationSectionMeta(width, height, frameTime, interpolate, frames)
    }

    private fun parseGuiSection(root: ObjectNode): GuiSectionMeta {
        val node = root.get("gui") ?: return GuiSectionMeta.DEFAULT
        val obj = node as? ObjectNode ?: throw IllegalArgumentException("gui section must be object")
        val scalingNode = obj.get("scaling") ?: return GuiSectionMeta.DEFAULT
        val scalingObj = scalingNode as? ObjectNode ?: throw IllegalArgumentException("scaling must be object")
        val type = reqString(scalingObj, "type")
        val scaling = when (type) {
            "stretch" -> GuiScaling.Stretch
            "tile" -> GuiScaling.Tile(reqPositiveInt(scalingObj, "width"), reqPositiveInt(scalingObj, "height"))
            "nine_slice" -> {
                val width = reqPositiveInt(scalingObj, "width")
                val height = reqPositiveInt(scalingObj, "height")
                val borderNode = scalingObj.get("border") ?: throw IllegalArgumentException("Missing nine_slice border")
                val (l, t, r, b) = when {
                    borderNode.isIntegralNumber -> {
                        if (!borderNode.canConvertToInt()) throw IllegalArgumentException("Single border must be a positive int: $borderNode")
                        val v = borderNode.intValue()
                        if (v <= 0) throw IllegalArgumentException("Single border must be positive: $v")
                        intArrayOf(v, v, v, v)
                    }
                    borderNode is ObjectNode -> {
                        if (borderNode.size() != 4 || borderNode.fieldNames().asSequence().toSet() != setOf("left", "top", "right", "bottom")) {
                            throw IllegalArgumentException("Invalid nine_slice border sides: $borderNode")
                        }
                        intArrayOf(
                            reqNonNegInt(borderNode, "left"),
                            reqNonNegInt(borderNode, "top"),
                            reqNonNegInt(borderNode, "right"),
                            reqNonNegInt(borderNode, "bottom"),
                        )
                    }
                    else -> throw IllegalArgumentException("Invalid nine_slice border: $borderNode")
                }
                val stretchInner = optBool(scalingObj, "stretch_inner") ?: false
                GuiScaling.NineSlice(width, height, l, t, r, b, stretchInner)
            }
            else -> throw IllegalArgumentException("Unknown gui scaling type: $type")
        }
        return GuiSectionMeta(scaling)
    }

    private fun optBool(obj: ObjectNode, key: String): Boolean? {
        val n: JsonNode = obj.get(key) ?: return null
        if (!n.isBoolean) throw IllegalArgumentException("Key '$key' must be boolean")
        return n.booleanValue()
    }

    private fun optString(obj: ObjectNode, key: String): String? {
        val n: JsonNode = obj.get(key) ?: return null
        if (!n.isTextual) throw IllegalArgumentException("Key '$key' must be string")
        return n.asText()
    }

    private fun reqString(obj: ObjectNode, key: String): String =
        optString(obj, key) ?: throw IllegalArgumentException("Missing key '$key'")

    private fun optFloat(obj: ObjectNode, key: String): Float? {
        val n: JsonNode = obj.get(key) ?: return null
        if (!n.isNumber) throw IllegalArgumentException("Key '$key' must be number")
        return n.floatValue()
    }

    private fun optPositiveInt(obj: ObjectNode, key: String): Int? {
        val n: JsonNode = obj.get(key) ?: return null
        if (!n.isIntegralNumber || !n.canConvertToInt() || n.intValue() <= 0) throw IllegalArgumentException("Key '$key' must be positive int: $n")
        return n.intValue()
    }

    private fun reqPositiveInt(obj: ObjectNode, key: String): Int =
        optPositiveInt(obj, key) ?: throw IllegalArgumentException("Missing key '$key'")

    private fun reqNonNegInt(obj: ObjectNode, key: String): Int {
        val n: JsonNode = obj.get(key) ?: throw IllegalArgumentException("Missing key '$key'")
        if (!n.isIntegralNumber || !n.canConvertToInt() || n.intValue() < 0) throw IllegalArgumentException("Key '$key' must be non-negative int")
        return n.intValue()
    }
}
