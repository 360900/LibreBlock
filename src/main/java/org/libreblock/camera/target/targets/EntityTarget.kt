/*
 * LibreBlock
 * Copyright (C) 2020-2025 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.camera.target.targets

import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.string.StringUtil.toSnakeCase
import de.bixilon.kutil.unsafe.UnsafeUtil.setUnsafeAccessible
import org.libreblock.data.direction.Directions
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.SynchronizedEntityData
import org.libreblock.data.entities.entities.player.PlayerEntity
import org.libreblock.data.text.BaseComponent
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.formatting.TextFormattable
import java.util.*

class EntityTarget(
    position: Vec3d,
    distance: Double,
    direction: Directions,
    val entity: Entity,
) : GenericTarget(position, distance, direction), TextFormattable {

    override fun toString(): String {
        return toText().legacy
    }

    override fun toText(): ChatComponent {
        val text = BaseComponent()

        text += "Entity target "
        text += entity.physics.position
        text += ": "
        text += entity.type.identifier

        text += "\n"
        text += "Id: ${entity.id}"
        text += "\n"
        text += "UUID: ${entity.uuid}"

        val name = if (entity is PlayerEntity) entity.additional.tabDisplayName else entity.customName
        if (name != null) {
            text += "\n"
            text += BaseComponent("Name: ", name)
        }


        val data = entity.entityDataFormatted
        if (data.isNotEmpty()) {
            text += "\n"
        }

        for ((property, value) in data) {
            text += "\n"
            text += property
            text += ": "
            text += value
        }
        return text
    }

    val Entity.entityDataFormatted: TreeMap<String, Any>
        get() {
            // scan all methods of current class for SynchronizedEntityData annotation and write it into a list
            val values = TreeMap<String, Any>()
            var clazz: Class<*> = this.javaClass
            while (clazz != Any::class.java) {
                for (method in clazz.declaredMethods) {
                    if (!method.isAnnotationPresent(SynchronizedEntityData::class.java)) {
                        continue
                    }
                    if (method.parameterCount > 0) {
                        continue
                    }
                    method.setUnsafeAccessible()
                    val name = method.name.toSnakeCase().removePrefix("get_").removePrefix("is_").removePrefix("has_")
                    if (values.containsKey(name)) {
                        continue
                    }
                    values[name] = method(this) ?: continue
                }
                clazz = clazz.superclass
            }
            return values
        }


    override fun hashCode(): Int {
        return Objects.hash(position, entity, distance)
    }

    override fun equals(other: Any?): Boolean {
        if (other !is EntityTarget) return false
        return distance == other.distance && position == other.position && entity === other.entity
    }
}
