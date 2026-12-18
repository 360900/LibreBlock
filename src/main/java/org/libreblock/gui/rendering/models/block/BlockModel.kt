/*
 * LibreBlock
 * Copyright (C) 2020-2023 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.models.block

import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kutil.cast.CastUtil.unsafeCast
import de.bixilon.kutil.json.JsonObject
import de.bixilon.kutil.json.JsonUtil.asJsonObject
import de.bixilon.kutil.json.JsonUtil.toJsonList
import de.bixilon.kutil.json.JsonUtil.toJsonObject
import de.bixilon.kutil.primitive.BooleanUtil.toBoolean
import org.libreblock.data.direction.Directions
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.gui.rendering.models.block.element.ModelElement
import org.libreblock.gui.rendering.models.block.element.face.FaceUV
import org.libreblock.gui.rendering.models.block.element.face.ModelFace
import org.libreblock.gui.rendering.models.raw.display.DisplayPositions
import org.libreblock.gui.rendering.models.raw.display.ModelDisplay
import org.libreblock.gui.rendering.models.raw.light.GUILights
import org.libreblock.gui.rendering.system.base.texture.TextureManager
import org.libreblock.gui.rendering.system.base.texture.texture.Texture
import org.libreblock.gui.rendering.textures.TextureUtil.texture
import org.libreblock.util.KUtil.toResourceLocation
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.util.*

data class BlockModel(
    val guiLight: GUILights = GUILights.SIDE,
    val display: Map<DisplayPositions, ModelDisplay>? = null,
    val elements: List<ModelElement>?,
    val textures: Map<String, Any>?, // either String or ResourceLocation
    val ambientOcclusion: Boolean = true,
    val slots: Map<String, Slot> = emptyMap(),
) {
    val loadedTextures: HashMap<String, Texture> = hashMapOf()

    data class Slot(val reference: String?, val forcedTranslucent: Boolean)

    fun resolve(name: String): Any? {
        if (!name.startsWith("#")) return name.toResourceLocation()
        var slot = name.substring(1)
        for (i in 0 until MAX_REFERENCES) {
            val value = this.textures?.get(slot) ?: return if (slot == MISSING_SLOT) MISSING_SLOT else null
            if (value !is String) return value
            slot = value
        }
        return null
    }

    fun isForcedTranslucent(name: String): Boolean {
        if (!name.startsWith("#")) return false
        var slot = name.substring(1)
        for (i in 0 until MAX_REFERENCES) {
            val value = slots[slot] ?: return false
            if (value.forcedTranslucent) return true
            slot = value.reference ?: return false
        }
        return false
    }

    fun createTexture(name: String, textures: TextureManager): Texture? {
        return when (val texture = resolve(name)) {
            is ResourceLocation -> textures.model(texture)
            MISSING_SLOT -> textures.debugTexture
            else -> null
        }
    }

    fun getOrNullTexture(name: String, textures: TextureManager): Texture? {
        this.loadedTextures[name]?.let { return it }
        if (name == "#missing") {
            this.loadedTextures[name] = textures.debugTexture
            return textures.debugTexture
        }

        val texture = createTexture(name, textures) ?: return null

        this.loadedTextures[name] = texture
        return texture
    }

    fun getTexture(name: String, textures: TextureManager): Texture {
        val texture = getOrNullTexture(name, textures)
        if (texture == null) {
            Log.log(LogMessageType.LOADING, LogLevels.WARN) { "Can not find mapped texture ${name}, please check for broken resource packs!" }
            this.loadedTextures[name] = textures.debugTexture
            return textures.debugTexture
        }

        return texture
    }

    fun getTexture(name: String): Texture? {
        return this.loadedTextures[name]
    }

    companion object {

        private const val MAX_REFERENCES = 32
        const val MISSING_SLOT = "missing"
        val MISSING = BlockModel(
            elements = listOf(ModelElement(Vec3f.EMPTY, Vec3f(1.0f), Directions.VALUES.associateWithTo(EnumMap(Directions::class.java)) { ModelFace("#$MISSING_SLOT", FaceUV(0.0f, 0.0f, 1.0f, 1.0f), 0, cull = it) })),
            textures = mapOf("particle" to MISSING_SLOT),
        )

        private val unknownPositions = Collections.synchronizedSet(HashSet<String>())

        fun display(data: JsonObject, parent: Map<DisplayPositions, ModelDisplay>?): Map<DisplayPositions, ModelDisplay>? {
            if (data.isEmpty()) return parent

            val display: MutableMap<DisplayPositions, ModelDisplay> = parent?.toMutableMap() ?: EnumMap(DisplayPositions::class.java)

            for ((key, value) in data) {
                val position = DisplayPositions.getOrNull(key)
                if (position == null) {
                    if (unknownPositions.add(key)) {
                        Log.log(LogMessageType.LOADING, LogLevels.WARN) { "Unknown display position $key, skipping" }
                    }
                    continue
                }
                display[position] = ModelDisplay.deserialize(value.asJsonObject())
            }
            if ("thirdperson_lefthand" !in data) display[DisplayPositions.THIRD_PERSON_RIGHT_HAND]?.takeIf { "thirdperson_righthand" in data }?.let { display[DisplayPositions.THIRD_PERSON_LEFT_HAND] = it }
            if ("firstperson_lefthand" !in data) display[DisplayPositions.FIRST_PERSON_RIGHT_HAND]?.takeIf { "firstperson_righthand" in data }?.let { display[DisplayPositions.FIRST_PERSON_LEFT_HAND] = it }

            return display
        }


        private fun elements(data: List<JsonObject>): List<ModelElement> {
            val elements: MutableList<ModelElement> = ArrayList(data.size)

            for (entry in data) {
                elements += ModelElement.deserialize(entry) ?: continue
            }

            return elements
        }

        fun textures(data: JsonObject, parent: Map<String, Any>?): Map<String, Any>? {
            if (data.isEmpty()) return parent

            val textures: MutableMap<String, Any> = parent?.toMutableMap() ?: mutableMapOf()

            for ((name, value) in data) {
                val raw = (value as? Map<*, *>)?.get("sprite") ?: value
                val string = raw.toString()
                if (!string.startsWith('#')) {
                    // not a variable
                    textures[name] = string.toResourceLocation().texture()
                } else {
                    textures[name] = string.substring(1)
                }
            }

            return textures.resolveTextures()
        }

        private fun parseSlots(data: JsonObject?, parent: Map<String, Slot>): Map<String, Slot> {
            if (data == null) return parent
            val slots = parent.toMutableMap()
            for ((name, value) in data) {
                val raw = (value as? Map<*, *>)?.get("sprite") ?: value
                val string = raw.toString()
                val reference = if (string.startsWith('#')) string.substring(1) else null
                val forced = (value as? Map<*, *>)?.get("force_translucent")?.toBoolean() == true
                slots[name] = Slot(reference, forced)
            }
            return slots
        }

        private fun Map<String, Any>.resolve(value: Any, output: MutableMap<String, Any>): Any {
            if (value !is String) return value // texture identifier
            val resolved = this[value] ?: return value
            output[value] = resolved // cache result, even if not needed
            return resolved
        }

        private fun Map<String, Any>.resolveTextures(): Map<String, Any> {
            if (size <= 1) return this // if it has just one element, we can not resolve anything

            val output: MutableMap<String, Any> = mutableMapOf()

            for ((entry, value) in this) {
                output[entry] = resolve(value, output)
            }

            return output
        }

        fun deserialize(parent: BlockModel?, data: JsonObject): BlockModel {
            val guiLight = data["gui_light"]?.let { GUILights[it] } ?: parent?.guiLight ?: GUILights.SIDE
            val display = data["display"]?.toJsonObject()?.let { display(it, parent?.display) } ?: parent?.display
            val elements = data["elements"]?.toJsonList()?.let { elements(it.unsafeCast()) } ?: parent?.elements
            val textures = data["textures"]?.toJsonObject()?.let { textures(it, parent?.textures) } ?: parent?.textures
            val ambientOcclusion = data["ambientocclusion"]?.toBoolean() ?: parent?.ambientOcclusion ?: true
            val slots = parseSlots(data["textures"]?.toJsonObject(), parent?.slots ?: emptyMap())

            return BlockModel(guiLight, display, elements, textures, ambientOcclusion, slots)
        }
    }
}
