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
import org.libreblock.data.registries.identified.ResourceLocationUtil.identifier
import org.libreblock.gui.rendering.models.block.element.FaceBaker
import org.libreblock.gui.rendering.models.block.element.ModelElement
import org.libreblock.gui.rendering.models.block.element.face.FaceUV
import org.libreblock.gui.rendering.models.block.element.face.ModelFace
import org.libreblock.gui.rendering.models.loader.ModelElements
import org.libreblock.gui.rendering.models.loader.ModelFiles
import org.libreblock.gui.rendering.models.raw.display.DisplayPositions
import org.libreblock.gui.rendering.models.raw.display.ModelDisplay
import org.libreblock.gui.rendering.models.raw.light.GUILights
import org.libreblock.gui.rendering.system.base.texture.TextureManager
import org.libreblock.gui.rendering.system.base.texture.texture.Texture
import org.libreblock.gui.rendering.textures.TextureUtil.texture
import org.libreblock.gui.rendering.textures.atlas.MissingTexture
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

    /** The id of the file, null for the missing model. */
    var id: ResourceLocation? = null

    /** The texture names of the faces that bake: every face of an element that is not flat on two axes, and only the faces along the flat axis of a plane. */
    val bakedTextures: List<String> by lazy(LazyThreadSafetyMode.PUBLICATION) { elements.orEmpty().flatMapTo(LinkedHashSet()) { element -> element.faces.filterKeys { FaceBaker.shouldBake(element, it) }.values.map { it.texture } }.toList() }

    /** Whether a face that bakes has an empty texture name: what uses this model can not be built. */
    val nameless: Boolean by lazy(LazyThreadSafetyMode.PUBLICATION) { bakedTextures.any { it.isEmpty() } }

    /** Cheap: models are keys while block states bake, and the elements can be thousands */
    override fun hashCode() = 31 * textures.hashCode() + (elements?.size ?: -1)

    data class Slot(val reference: String?, val forcedTranslucent: Boolean)

    /** The texture file of the slot [name], null if it is undefined. One leading # is optional. */
    fun resolve(name: String) = resolve(textures, name.removePrefix("#"))

    fun isForcedTranslucent(name: String): Boolean {
        val slot = follow(textures, name.removePrefix("#")) ?: return false
        return slots[slot]?.forcedTranslucent == true
    }

    /** The texture of the slot [name], the missing texture if it is undefined or no atlas has it. */
    fun getTexture(name: String, textures: TextureManager): Texture {
        return getOrNullTexture(name, textures) ?: textures.debugTexture.also { this.loadedTextures[name] = it }
    }

    fun getOrNullTexture(name: String, textures: TextureManager): Texture? {
        this.loadedTextures[name]?.let { return it }
        val texture = textures.model(resolve(name) ?: return null)
        this.loadedTextures[name] = texture
        return texture
    }

    fun getTexture(name: String): Texture? {
        return this.loadedTextures[name]
    }

    companion object {

        const val PARTICLE = "particle"
        private const val MISSING_SLOT = "missing"
        val MISSING = BlockModel(
            elements = listOf(ModelElement(Vec3f.EMPTY, Vec3f(1.0f), Directions.VALUES.associateWithTo(EnumMap(Directions::class.java)) { ModelFace("#$MISSING_SLOT", FaceUV(0.0f, 0.0f, 1.0f, 1.0f), 0, cull = it) })),
            textures = mapOf(MISSING_SLOT to MissingTexture.ID.texture(), PARTICLE to MISSING_SLOT),
        )

        /** The slot that [slot] ends in, null for a loop or an undefined slot. */
        private fun follow(textures: Map<String, Any>?, slot: String): String? {
            var slot = slot
            for (i in 0..(textures?.size ?: return null)) {
                val value = textures[slot] ?: return null
                if (value !is String) return slot
                slot = value
            }
            return null
        }

        fun resolve(textures: Map<String, Any>?, slot: String): ResourceLocation? {
            return follow(textures, slot)?.let { textures?.get(it) as? ResourceLocation }
        }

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

        /** A slot name for a reference, else the texture file. */
        private fun textureValue(value: Any?): Any {
            if (value is String && value.startsWith('#')) return value.substring(1)
            val sprite = if (value is Map<*, *>) value["sprite"] else value
            if (sprite !is String || sprite.isEmpty()) throw IllegalArgumentException("Invalid texture: $value")
            if (value is Map<*, *> && "force_translucent" in value && value["force_translucent"] !is Boolean) throw IllegalArgumentException("Invalid force_translucent: $value")
            return identifier(sprite).texture()
        }

        fun textures(data: JsonObject, parent: Map<String, Any>?): Map<String, Any>? {
            if (data.isEmpty()) return parent

            val textures: MutableMap<String, Any> = parent?.toMutableMap() ?: mutableMapOf()
            for ((name, value) in data) {
                textures[name] = textureValue(value)
            }

            return textures
        }

        private fun parseSlots(data: JsonObject?, parent: Map<String, Slot>): Map<String, Slot> {
            if (data == null) return parent
            val slots = parent.toMutableMap()
            for ((name, value) in data) {
                slots[name] = Slot(textureValue(value) as? String, (value as? Map<*, *>)?.get("force_translucent") == true)
            }
            return slots
        }

        fun deserialize(parent: BlockModel?, data: JsonObject): BlockModel {
            val guiLight = data["gui_light"]?.let { GUILights[it] } ?: parent?.guiLight ?: GUILights.SIDE
            val display = data["display"]?.toJsonObject()?.let { display(it, parent?.display) } ?: parent?.display
            val elements = (data[ModelFiles.ELEMENTS] as? ModelElements)?.get() ?: data[ModelFiles.ELEMENTS]?.toJsonList()?.let { elements(it.unsafeCast()) } ?: parent?.elements
            val textures = data["textures"]?.toJsonObject()?.let { textures(it, parent?.textures) } ?: parent?.textures
            val ambientOcclusion = data["ambientocclusion"]?.toBoolean() ?: parent?.ambientOcclusion ?: true
            val slots = parseSlots(data["textures"]?.toJsonObject(), parent?.slots ?: emptyMap())

            return BlockModel(guiLight, display, elements, textures, ambientOcclusion, slots)
        }
    }
}
