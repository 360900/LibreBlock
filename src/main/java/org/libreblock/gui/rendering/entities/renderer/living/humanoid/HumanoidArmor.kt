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

package org.libreblock.gui.rendering.entities.renderer.living.humanoid

import org.libreblock.gui.rendering.entities.renderer.living.mount.MountEquipment.submit
import de.bixilon.kmath.mat.mat4.f.MMat4f
import org.libreblock.data.builtin.ItemDefaultsTable
import org.libreblock.data.container.equipment.EquipmentSlots
import org.libreblock.data.container.stack.ItemDefaults
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.registries.Registries
import org.libreblock.gui.rendering.chunk.entities.model.BlockEntityModel
import org.libreblock.gui.rendering.entities.model.code.EquipmentLayers
import org.libreblock.gui.rendering.entities.model.code.LivingModelRenderer
import org.libreblock.gui.rendering.entities.model.code.ModelPose
import org.libreblock.gui.rendering.entities.renderer.living.mount.MountEquipment
import org.libreblock.gui.rendering.models.loader.ModelLoader

/**
 * Behavior 156 with the layers, trim and glint of behavior 155: the humanoid armor layer. Equipment layer models are
 * registered at load time for [assets]; the equippable of an item is its `minecraft:equippable` patch, else its item default (data/item-defaults).
 */
object HumanoidArmor {
    private val EQUIPPABLE = minecraft("equippable")

    /** Equipment slot protocol ids (protocol/item-components). */
    private val SLOT_IDS = arrayOf(EquipmentSlots.MAIN_HAND, EquipmentSlots.FEET, EquipmentSlots.LEGS, EquipmentSlots.CHEST, EquipmentSlots.HEAD, EquipmentSlots.OFF_HAND, EquipmentSlots.BODY, EquipmentSlots.SADDLE)

    /** Humanoid equipment assets named by the spec. */
    val ASSETS = listOf(minecraft("leather"), minecraft("copper"))

    class Equippable(val slot: EquipmentSlots, val asset: ResourceLocation?)

    fun equippable(raw: Any?): Equippable? {
        val map = raw as? Map<*, *> ?: return null
        val slot = when (val value = map["slot"]) {
            is Number -> SLOT_IDS.getOrNull(value.toInt())
            is String -> EquipmentSlots.NAME_MAP[value]
            else -> null
        } ?: return null
        return Equippable(slot, map["asset_id"]?.toString()?.let { ResourceLocation.of(it) })
    }

    fun equippable(stack: ItemStack?): Equippable? {
        stack ?: return null
        val components = stack.components
        return equippable(components[EQUIPPABLE] ?: if (EQUIPPABLE in components.removed) null else ItemDefaults.of(stack.item, null)[EQUIPPABLE])
    }

    /** The asset drawn in [slot]: the item must be equippable in that very slot and have an asset id. */
    fun asset(stack: ItemStack?, slot: EquipmentSlots) = equippable(stack)?.takeIf { it.slot == slot }?.asset

    fun assets() = (ASSETS + ItemDefaults.specific().mapNotNull { equippable(it[EQUIPPABLE])?.asset } + ItemDefaultsTable.items.mapNotNull { equippable(it.components[EQUIPPABLE.toString()])?.asset }).distinct()

    fun register(loader: ModelLoader, vararg meshes: Meshes) {
        MountEquipment.register(loader, meshes.flatMap { it.uses }, assets())
        Wings.register(loader)
    }

    /**
     * Poses [armor] like [body]: the same angles, pivots moved by the same amount from each mesh's rest pivot, scales by the same factor.
     * Parts missing from [body] stay at rest; visibility is copied only with [visibility].
     */
    fun follow(armor: ModelPose, body: ModelPose, visibility: Boolean = false) {
        for (name in armor.names) {
            val target = armor[name]
            val source = body.getOrNull(name)
            if (source == null) {
                target.reset(); continue
            }
            val from = source.rest
            val to = target.rest
            target.offset(to.pivot.x + source.x - from.pivot.x, to.pivot.y + source.y - from.pivot.y, to.pivot.z + source.z - from.pivot.z)
            target.rotation(source.pitch, source.yaw, source.roll)
            target.sx = to.scale.x * ratio(source.sx, from.scale.x)
            target.sy = to.scale.y * ratio(source.sy, from.scale.y)
            target.sz = to.scale.z * ratio(source.sz, from.scale.z)
            target.visible = !visibility || source.visible
        }
    }

    private fun ratio(value: Float, rest: Float) = if (rest == 0.0f) 1.0f else value / rest

    /** The armor meshes of one renderer per slot, adult and baby (a small armor stand counts as a baby but keeps the adult layer types). */
    class Meshes(val key: String, adult: (EquipmentSlots) -> BlockEntityModel, baby: ((EquipmentSlots) -> BlockEntityModel)? = null, babyKey: String = key, val armorStand: Boolean = false) {
        private val adult = EquipmentLayers.ARMOR_SLOTS.associateWith { MountEquipment.Use(EquipmentLayers.armorLayerType(it, false), name(key, "adult", it), adult(it)) }
        private val baby = baby?.let { mesh -> EquipmentLayers.ARMOR_SLOTS.associateWith { MountEquipment.Use(EquipmentLayers.armorLayerType(it, true, armorStand), name(babyKey, "baby", it), mesh(it)) } }
        val uses get() = adult.values + baby?.values.orEmpty()

        /** The layer type, model key and mesh of [slot]; null for a baby without baby meshes. */
        fun use(slot: EquipmentSlots, baby: Boolean) = if (baby) this.baby?.get(slot) else adult[slot]

        private fun name(key: String, age: String, slot: EquipmentSlots) = "armor_${key}_${age}_${slot.name.lowercase()}"
    }

    /** The armor layer of one renderer: draws the chest, legs, feet and head slots in that order, posed like the body. */
    class Layer(private val meshes: Meshes, private val visibility: Boolean = false) {
        private val poses = HashMap<String, ModelPose>()
        private val worn = arrayOfNulls<Worn>(EquipmentLayers.ARMOR_SLOTS.size)

        /** The draws of a [stack], resolved again only when it, the age or the loaded assets change. */
        private class Worn(val stack: ItemStack, val baby: Boolean, val revision: Int, val use: MountEquipment.Use?, val draws: List<MountEquipment.Draw>)

        private fun worn(index: Int, stack: ItemStack, slot: EquipmentSlots, baby: Boolean, registries: Registries): Worn {
            val revision = MountEquipment.revision
            worn[index]?.let { if (it.stack === stack && it.baby == baby && it.revision == revision) return it }
            val asset = asset(stack, slot)
            val use = if (asset == null) null else meshes.use(slot, baby)
            val draws = if (use == null) emptyList() else MountEquipment.draws(stack, use, registries, asset)
            return Worn(stack, baby, revision, use, draws).also { worn[index] = it }
        }

        fun submit(renderer: LivingModelRenderer<*>, base: MMat4f, body: ModelPose, baby: Boolean) {
            for ((index, slot) in EquipmentLayers.ARMOR_SLOTS.withIndex()) {
                val worn = worn(index, renderer.entity.equipment[slot] ?: continue, slot, baby, renderer.entity.session.registries)
                val use = worn.use ?: continue
                val draws = worn.draws
                if (draws.isEmpty()) continue
                val pose = poses.getOrPut(use.model) { ModelPose(use.mesh) }
                follow(pose, body, visibility)
                for (draw in draws) renderer.submit(draw, use.mesh, pose, base, translucent = false)
            }
        }
    }

    val HUMANOID = Meshes("humanoid", { EquipmentLayers.adultArmor(it) }, { EquipmentLayers.babyArmor(it) })
    val HUSK = Meshes("husk", { EquipmentLayers.adultArmor(it, 1.0625f) }, { EquipmentLayers.babyArmor(it) }, babyKey = "humanoid")
    val WITHER_SKELETON = Meshes("wither_skeleton", { EquipmentLayers.adultArmor(it, 1.2f) })
    val GIANT = Meshes("giant", { EquipmentLayers.adultArmor(it, 6.0f) })
    val PIGLIN = Meshes("piglin", { EquipmentLayers.adultArmor(it, piglin = true) }, { EquipmentLayers.babyArmor(it, piglin = true) })

    /** The piglin brute uses its adult armor meshes for the baby slots too. */
    val PIGLIN_BRUTE = Meshes("piglin", { EquipmentLayers.adultArmor(it, piglin = true) }, { EquipmentLayers.adultArmor(it, piglin = true) }, babyKey = "piglin_brute")
    val ZOMBIE_VILLAGER = Meshes("zombie_villager", { EquipmentLayers.zombieVillagerArmor(it) }, { EquipmentLayers.babyArmor(it) }, babyKey = "humanoid")
    val ARMOR_STAND = Meshes("armor_stand", { EquipmentLayers.armorStandArmor(it) }, { EquipmentLayers.armorStandArmor(it, small = true) }, armorStand = true)
    val PLAYER = Meshes("player", { EquipmentLayers.adultArmor(it, player = true) })
}
