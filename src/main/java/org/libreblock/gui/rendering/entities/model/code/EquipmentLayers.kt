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

package org.libreblock.gui.rendering.entities.model.code

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.data.container.equipment.EquipmentSlots
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.gui.rendering.chunk.entities.model.BlockEntityModel
import org.libreblock.gui.rendering.entities.model.code.EntityMesh.retain
import org.libreblock.gui.rendering.entities.renderer.living.humanoid.HumanoidMeshes
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Behaviors 155 to 157: equipment layer resolution, trims, palette recolouring, armor glint UV and humanoid armor meshes. */
object EquipmentLayers {
    const val OPAQUE = 0xFF000000.toInt()
    const val WHITE = -1
    const val HUMANOID = "humanoid"
    const val HUMANOID_LEGGINGS = "humanoid_leggings"
    const val HUMANOID_BABY = "humanoid_baby"
    val ARMOR_SLOTS = listOf(EquipmentSlots.CHEST, EquipmentSlots.LEGS, EquipmentSlots.FEET, EquipmentSlots.HEAD)

    data class Layer(val texture: ResourceLocation, val dyeable: Boolean = false, val undyed: Int? = null, val usePlayerTexture: Boolean = false)

    data class TrimOverride(val material: ResourceLocation? = null, val pattern: ResourceLocation? = null, val texture: ResourceLocation? = null, val palette: ResourceLocation? = null) {
        fun matches(materialId: ResourceLocation, patternId: ResourceLocation): Boolean {
            if (material == null && pattern == null) return false
            if (material != null && material != materialId) return false
            if (pattern != null && pattern != patternId) return false
            return true
        }
    }

    data class Asset(val layers: Map<String, List<Layer>>, val trimOverrides: List<TrimOverride> = emptyList())

    data class Trim(val pattern: ResourceLocation, val patternAsset: ResourceLocation, val material: ResourceLocation, val palette: ResourceLocation, val decal: Boolean = false)

    enum class PassKind { LAYER, TRIM, TRIM_DECAL, TRIM_GLINT }

    data class Submission(val order: Int, val kind: PassKind, val texture: ResourceLocation?, val palette: ResourceLocation?, val color: Int, val glint: Boolean, val outline: Int, val layer: Layer? = null)

    data class Plan(val submissions: List<Submission>, val nextOrder: Int)

    fun parseAsset(json: Map<*, *>): Asset {
        val rawLayers = json["layers"] as? Map<*, *> ?: emptyMap<Any?, Any?>()
        val layers = rawLayers.entries.associate { (type, list) ->
            type.toString() to (list as? List<*>).orEmpty().mapNotNull { entry ->
                val map = entry as? Map<*, *> ?: return@mapNotNull null
                val texture = map["texture"]?.toString()?.let { ResourceLocation.of(it) } ?: return@mapNotNull null
                val dye = map["dyeable"] as? Map<*, *>
                Layer(texture, dye != null || "dyeable" in map, (dye?.get("color_when_undyed") as? Number)?.toInt(), map["use_player_texture"] == true)
            }
        }
        val overrides = (json["trim_overrides"] as? List<*>).orEmpty().mapNotNull { entry ->
            val map = entry as? Map<*, *> ?: return@mapNotNull null
            val whenMap = map["when"] as? Map<*, *> ?: return@mapNotNull null
            TrimOverride(
                material = whenMap["material"]?.toString()?.let { ResourceLocation.of(it) },
                pattern = whenMap["pattern"]?.toString()?.let { ResourceLocation.of(it) },
                texture = map["texture"]?.toString()?.let { ResourceLocation.of(it) },
                palette = map["palette"]?.toString()?.let { ResourceLocation.of(it) },
            )
        }
        return Asset(layers, overrides)
    }

    /** Behavior 155 step 5: `<ns>:textures/entity/equipment/<layerType>/<path>.png`. */
    fun layerTexture(layerType: String, texture: ResourceLocation) = ResourceLocation(texture.namespace, "textures/entity/equipment/$layerType/${texture.path}.png")

    /** Behavior 155 step 6: `<ns>:textures/trims/entity/<layerType>/<path>.png`. */
    fun trimTexture(layerType: String, patternAsset: ResourceLocation) = ResourceLocation(patternAsset.namespace, "textures/trims/entity/$layerType/${patternAsset.path}.png")

    /** Behavior 155 steps 1 to 8: computes all draw submissions and the next free order. */
    fun resolve(
        asset: Asset?,
        layerType: String,
        dyedColor: Int? = null,
        foil: Boolean = false,
        trim: Trim? = null,
        playerOverride: ResourceLocation? = null,
        outline: Int = 0,
        startOrder: Int = 1,
    ): Plan {
        val list = asset?.layers?.get(layerType)
        if (list.isNullOrEmpty()) return Plan(emptyList(), startOrder)
        val dye = dyedColor?.let { it or OPAQUE } ?: 0
        val trimmed = trim != null && layerType != HUMANOID_BABY
        var pendingGlint = foil && !trimmed
        var order = startOrder
        val out = ArrayList<Submission>(list.size + 2)
        for (layer in list) {
            val color = when {
                !layer.dyeable -> WHITE
                dye != 0 -> dye
                layer.undyed != null -> layer.undyed or OPAQUE
                else -> 0
            }
            if (color == 0) continue
            val texture = if (layer.usePlayerTexture && playerOverride != null) playerOverride else layerTexture(layerType, layer.texture)
            out += Submission(order++, PassKind.LAYER, texture, null, color, pendingGlint, outline, layer)
            pendingGlint = false
        }
        if (trimmed) {
            var patternAsset = trim!!.patternAsset
            var palette: ResourceLocation? = trim.palette
            val override = asset.trimOverrides.firstOrNull { it.matches(trim.material, trim.pattern) }
            if (override != null) {
                if (override.texture != null) patternAsset = override.texture
                palette = override.palette
            }
            val kind = if (trim.decal) PassKind.TRIM_DECAL else PassKind.TRIM
            out += Submission(order++, kind, trimTexture(layerType, patternAsset), palette, WHITE, false, outline)
            if (foil) out += Submission(order++, PassKind.TRIM_GLINT, null, null, WHITE, true, 0)
        }
        return Plan(out, order)
    }

    /** Behavior 155 step 6: palette-recolours ARGB [pixels] using [basePalette] -> [targetPalette]. */
    fun recolor(pixels: IntArray, basePalette: IntArray, targetPalette: IntArray): IntArray {
        if (basePalette.size != targetPalette.size) return pixels.copyOf()
        val map = HashMap<Int, Int>(basePalette.size)
        for (i in basePalette.indices) {
            if ((basePalette[i] ushr 24) != 0) map[basePalette[i] or OPAQUE] = targetPalette[i]
        }
        return IntArray(pixels.size) { i ->
            val px = pixels[i]
            val a = px ushr 24
            if (a == 0) return@IntArray px
            val target = map[px or OPAQUE] ?: return@IntArray px
            val outA = (a * (target ushr 24)) / 255
            (outA shl 24) or (target and 0xFFFFFF)
        }
    }

    /** Behavior 155: armor glint UV transform (scale 0.16, rotate π/18, translate by (−(n mod 110000)/110000, (n mod 30000)/30000)). */
    fun glintUv(u: Float, v: Float, n: Long): Vec2f {
        val su = u * 0.16f
        val sv = v * 0.16f
        val angle = (PI / 18.0).toFloat()
        val c = cos(angle)
        val s = sin(angle)
        val ru = su * c - sv * s
        val rv = su * s + sv * c
        val du = -((n % 110000L).toFloat() / 110000.0f)
        val dv = (n % 30000L).toFloat() / 30000.0f
        return Vec2f(ru + du, rv + dv)
    }

    /** Behavior 156: layer type for a humanoid armor slot. */
    fun armorLayerType(slot: EquipmentSlots, baby: Boolean, armorStand: Boolean = false) = when {
        baby && !armorStand -> HUMANOID_BABY
        slot == EquipmentSlots.LEGS -> HUMANOID_LEGGINGS
        else -> HUMANOID
    }

    /** Behavior 156: retains only the cubes for [slot] on an adult humanoid armor mesh. */
    fun retainAdultSlot(mesh: BlockEntityModel, slot: EquipmentSlots): BlockEntityModel = when (slot) {
        EquipmentSlots.HEAD -> mesh.retain(descendants = true) { it == "head" }
        EquipmentSlots.CHEST -> mesh.retain(descendants = false) { it == "body" || it == "right_arm" || it == "left_arm" }
        EquipmentSlots.LEGS -> mesh.retain(descendants = false) { it == "body" || it == "right_leg" || it == "left_leg" }
        EquipmentSlots.FEET -> mesh.retain(descendants = false) { it == "right_leg" || it == "left_leg" }
        else -> mesh.retain(descendants = false) { false }
    }

    /** Behavior 156: adult humanoid armor mesh (64×32); leg boxes take [g] − 0.1. */
    fun adultArmor(slot: EquipmentSlots, scale: Float = 1.0f, player: Boolean = false, piglin: Boolean = false): BlockEntityModel {
        val g = when {
            slot == EquipmentSlots.LEGS -> 0.5f
            piglin -> 1.02f
            else -> 1.0f
        }
        val full = EntityMesh.mesh(64, 32, g, scale) {
            part("head") {
                box(0, 0, -4, -8, -4, 8, 8, 8, g)
                part("hat") { box(32, 0, -4, -8, -4, 8, 8, 8, g + 0.5f) }
                if (piglin) {
                    part("left_ear")
                    part("right_ear")
                }
            }
            part("body") {
                box(16, 16, -4, 0, -2, 8, 12, 4, g)
                if (player || piglin) part("jacket")
            }
            part("right_arm", -5, 2, 0) {
                box(40, 16, -3, -2, -2, 4, 12, 4, g)
                if (player || piglin) part("right_sleeve")
            }
            part("left_arm", 5, 2, 0) {
                box(40, 16, -1, -2, -2, 4, 12, 4, g, mirror = true)
                if (player || piglin) part("left_sleeve")
            }
            part("right_leg", -1.9f, 12, 0) {
                box(0, 16, -2, 0, -2, 4, 12, 4, g - 0.1f)
                if (player || piglin) part("right_pants")
            }
            part("left_leg", 1.9f, 12, 0) {
                box(0, 16, -2, 0, -2, 4, 12, 4, g - 0.1f, mirror = true)
                if (player || piglin) part("left_pants")
            }
        }
        return retainAdultSlot(full, slot)
    }

    /** Behavior 57: armor stand armor meshes (adult or small). */
    fun armorStandArmor(slot: EquipmentSlots, small: Boolean = false): BlockEntityModel {
        val g = if (slot == EquipmentSlots.LEGS) 0.5f else 1.0f
        val full = EntityMesh.mesh(64, 32, g) {
            part("head", 0, 1, 0) {
                box(0, 0, -4, -8, -4, 8, 8, 8, g)
                part("hat") { box(32, 0, -4, -8, -4, 8, 8, 8, g + 0.5f) }
            }
            part("body") { box(16, 16, -4, 0, -2, 8, 12, 4, g) }
            part("right_arm", -5, 2, 0) { box(40, 16, -3, -2, -2, 4, 12, 4, g) }
            part("left_arm", 5, 2, 0) { box(40, 16, -1, -2, -2, 4, 12, 4, g, mirror = true) }
            part("right_leg", -1.9f, 11, 0) { box(0, 16, -2, 0, -2, 4, 12, 4, g - 0.1f) }
            part("left_leg", 1.9f, 11, 0) { box(0, 16, -2, 0, -2, 4, 12, 4, g - 0.1f, mirror = true) }
        }
        val slotted = retainAdultSlot(full, slot)
        return if (small) HumanoidMeshes.small(slotted, headCubes = false) else slotted
    }

    /** Behavior 58: adult zombie villager armor meshes. */
    fun zombieVillagerArmor(slot: EquipmentSlots): BlockEntityModel {
        val g = if (slot == EquipmentSlots.LEGS) 0.5f else 1.0f
        val full = EntityMesh.mesh(64, 32, g) {
            part("head") {
                box(0, 0, -4, -10, -4, 8, 8, 8, g)
                part("hat") {
                    box(32, 0, -4, -8, -4, 8, 8, 8, g + 0.5f)
                    part("hat_rim")
                }
            }
            part("body") { box(16, 16, -4, 0, -2, 8, 12, 4, g + 0.1f) }
            part("right_arm", -5, 2, 0) { box(40, 16, -3, -2, -2, 4, 12, 4, g) }
            part("left_arm", 5, 2, 0) { box(40, 16, -1, -2, -2, 4, 12, 4, g, mirror = true) }
            part("right_leg", -2, 12, 0) { box(0, 16, -2, 0, -2, 4, 12, 4, g + 0.1f) }
            part("left_leg", 2, 12, 0) { box(0, 16, -2, 0, -2, 4, 12, 4, g + 0.1f, mirror = true) }
        }
        return retainAdultSlot(full, slot)
    }

    /** Behavior 156: baby humanoid armor meshes (64×64). */
    fun babyArmor(slot: EquipmentSlots, piglin: Boolean = false): BlockEntityModel {
        val g = when {
            piglin -> Vec3f(0.7f, 0.7f, 0.7f)
            slot == EquipmentSlots.LEGS -> Vec3f(-0.1f, 0.3f, 0.3f)
            else -> Vec3f(-0.1f, 0.5f, 0.3f)
        }
        val gMinus = Vec3f(g.x - 0.1f, g.y - 0.1f, g.z - 0.1f)
        val armX = if (piglin) 0.5f else 0.0f
        val armY = if (piglin) -0.5f else 0.0f
        val full = EntityMesh.mesh(64, 64) {
            part("head", 0, 15, 0) {
                box(0, 0, -4.5f, -7, -4.5f, 9, 8, 8, g)
                part("hat")
                if (piglin) {
                    part("left_ear")
                    part("right_ear")
                }
            }
            part("body", 0, 18, 0) { box(0, 17, -3, -3, -1.5f, 6, 5, 3, g) }
            part("waist", 0, 19, 0) { box(0, 36, -3, -1.2f, -1.49f, 5.9f, 2, 2.9f, gMinus) }
            part("right_arm", -3.5f - armX, 15.5f + armY, 0) { box(30, 25, -1, 0, -1.53f, 2, 5, 3, g) }
            part("left_arm", 3.5f + armX, 15.5f + armY, 0) { box(30, 17, -1, 0, -1.53f, 2, 5, 3, g) }
            part("inner_body", 0, 18, 0) { box(0, 17, -3, -3, -1.5f, 6, 5, 3, g) }
            part("left_leg", 1.5f, 20, 0.5f) {
                box(18, 24, -2, -0.2f, -2, 3, 4, 3, gMinus)
                part("left_foot") { box(0, 25, -2, 2.9f, -2, 3, 1, 3, g) }
            }
            part("right_leg", -1.5f, 20, 0.5f) {
                box(18, 17, -1, -0.2f, -2, 3, 4, 3, gMinus)
                part("right_foot") { box(0, 29, -1, 2.9f, -2, 3, 1, 3, g, mirror = true) }
            }
        }
        return when (slot) {
            EquipmentSlots.HEAD -> full.retain(descendants = true) { it == "head" }
            EquipmentSlots.CHEST -> full.retain(descendants = false) { it == "body" || it == "right_arm" || it == "left_arm" }
            EquipmentSlots.LEGS -> full.retain(descendants = false) { it == "right_leg" || it == "left_leg" || it == "waist" }
            EquipmentSlots.FEET -> full.retain(descendants = false) { it == "right_foot" || it == "left_foot" }
            else -> full.retain(descendants = false) { false }
        }
    }
}
