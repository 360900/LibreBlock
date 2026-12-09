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
import org.libreblock.data.registries.registries.Registries

/** Entity data indices from our table: a class's fields follow those of all its ancestors. */
object EntityDataLayout {
    private val FILE = libreblock("entities/data.json")

    fun load(registries: Registries) {
        val classes: Map<String, Map<String, Any>> = IntegratedAssets.DEFAULT[FILE].readJson<Map<String, Any>>()["classes"].unsafeCast()
        val fields = fields()
        fun offset(name: String): Int {
            val parent = classes[name]!!["parent"] as String? ?: return 0
            return offset(parent) + (classes[parent]!!["data"] as List<*>).size
        }
        for ((name, data) in classes) {
            val start = offset(name)
            for ((index, slot) in data["data"].unsafeCast<List<List<String?>>>().withIndex()) {
                for (reference in slot.drop(1)) {
                    registries.entityDataIndexMap[fields[reference ?: continue] ?: throw IllegalStateException("Unknown entity data field $reference")] = start + index
                }
            }
        }
    }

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
