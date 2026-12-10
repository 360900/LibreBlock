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

package org.libreblock.data.entities.data

import de.bixilon.kutil.cast.CastUtil.unsafeCast
import de.bixilon.kutil.unsafe.UnsafeUtil.setUnsafeAccessible
import java.lang.reflect.Modifier
import org.libreblock.assets.IntegratedAssets
import org.libreblock.assets.util.InputStreamUtil.readJson
import org.libreblock.data.registries.entities.DefaultEntityFactories
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.registries.Registries
import org.libreblock.util.KUtil.toResourceLocation

/** Entity data indices from our table: a class's fields follow those of all its ancestors. */
object EntityDataLayout {
    private val FILE = libreblock("entities/data.json")

    /** Entity data serializer names used by the table, by the 26.4 serializer ids. */
    private val SERIALIZERS = mapOf(
        "Byte" to 0, "VarInt" to 1, "VarLong" to 2, "Float" to 3, "String" to 4,
        "Text Component" to 5, "Optional Text Component" to 6, "Slot" to 7, "Boolean" to 8,
        "Rotations" to 9, "Position" to 10, "Optional Position" to 11, "Direction" to 12,
        "Optional Living Entity Reference" to 13, "Block State" to 14, "Optional Block State" to 15,
        "Particle" to 16, "Particles" to 17, "Villager Data" to 18, "Optional VarInt" to 19,
        "Pose" to 20, "Cat Variant" to 21, "Cat Sound Variant" to 22, "Cow Variant" to 23,
        "Cow Sound Variant" to 24, "Wolf Variant" to 25, "Wolf Sound Variant" to 26,
        "Frog Variant" to 27, "Pig Variant" to 28, "Pig Sound Variant" to 29,
        "Chicken Variant" to 30, "Chicken Sound Variant" to 31, "Zombie Nautilus Variant" to 32,
        "Painting Variant" to 34, "Sniffer State" to 35, "Armadillo State" to 36,
        "Copper Golem State" to 37, "Weathering Copper State" to 38, "Vector3" to 39,
        "Quaternion" to 40, "Resolvable Profile" to 41, "Humanoid Arm" to 42, "Dye Color" to 43,
    )

    private val entitySerializers: MutableMap<ResourceLocation, List<Int>> = mutableMapOf()

    fun load(registries: Registries) {
        val data = IntegratedAssets.DEFAULT[FILE].readJson<Map<String, Any>>()
        val classes: Map<String, Map<String, Any>> = data["classes"].unsafeCast()
        val fields = fields()

        val classSerializers = mutableMapOf<String, List<Int>>()
        fun serializers(name: String): List<Int> {
            classSerializers[name]?.let { return it }
            val entry = classes[name] ?: throw IllegalStateException("Unknown entity data class $name")
            val parent = entry["parent"] as String?
            val list = ArrayList<Int>()
            if (parent != null) list += serializers(parent)
            for (slot in (entry["data"] as List<*>).unsafeCast<List<List<String?>>>()) {
                list += SERIALIZERS[slot[0]] ?: throw IllegalStateException("Unknown entity data serializer ${slot[0]}")
            }
            classSerializers[name] = list
            return list
        }

        fun offset(name: String): Int {
            val parent = classes[name]!!["parent"] as String? ?: return 0
            return offset(parent) + (classes[parent]!!["data"] as List<*>).size
        }
        for ((name, entry) in classes) {
            val start = offset(name)
            for ((index, slot) in (entry["data"] as List<*>).unsafeCast<List<List<String?>>>().withIndex()) {
                for (reference in slot.drop(1)) {
                    registries.entityDataIndexMap[fields[reference ?: continue] ?: throw IllegalStateException("Unknown entity data field $reference")] = start + index
                }
            }
        }

        val entities: Map<String, String> = data["entities"].unsafeCast()
        for ((entity, name) in entities) {
            entitySerializers[entity.toResourceLocation()] = serializers(name)
        }
    }

    /** The serializer id of every field of [entity], by absolute index. Null for an entity the table does not know. */
    fun serializers(entity: ResourceLocation): List<Int>? = entitySerializers[entity]

    /** Every [EntityDataField] an entity class declares, as `Class.NAME`. */
    private fun fields(): Map<String, EntityDataField> {
        val classes = (DefaultEntityFactories.map { it::class.java.enclosingClass } + DefaultEntityFactories.ABSTRACT_ENTITY_DATA_CLASSES.values.map { it.java })
            .flatMap { generateSequence(it) { clazz -> clazz.superclass } }.toSet()
        val fields = HashMap<String, EntityDataField>()
        for (clazz in classes) {
            for (field in clazz.declaredFields) {
                if (!Modifier.isStatic(field.modifiers) || field.type != EntityDataField::class.java) continue
                field.setUnsafeAccessible()
                val value = field.get(null) as EntityDataField
                for (name in value.names) fields["${clazz.simpleName}.$name"] = value
            }
        }
        return fields
    }
}
