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

package org.libreblock.data.registries.effects.attributes

import org.libreblock.data.registries.identified.ResourceLocation
import de.bixilon.kutil.collections.CollectionUtil.lockMapOf
import de.bixilon.kutil.collections.map.LockMap
import de.bixilon.kutil.concurrent.lock.LockUtil.acquired
import de.bixilon.kutil.math.simple.DoubleMath.clamp
import org.libreblock.data.registries.effects.attributes.container.AttributeContainer
import org.libreblock.data.registries.effects.attributes.container.AttributeContainerUpdate
import org.libreblock.data.registries.effects.attributes.container.AttributeModifier
import org.libreblock.data.registries.effects.attributes.integrated.IntegratedAttribute

class EntityAttributes(
    private val fallback: Map<AttributeType, Double> = emptyMap(),
) {
    private val attributes: LockMap<AttributeType, AttributeContainer> = lockMapOf()

    /** Set once [attributes] has an entry, as none is ever removed; most entities never have any and need no lock to know. */
    @Volatile
    private var any = false

    fun getOrCreate(type: AttributeType, base: Double? = null): AttributeContainer {
        return attributes.synchronizedGetOrPut(type) { AttributeContainer(base ?: fallback[type] ?: type.fallback) }.also { any = true }
    }

    fun update(attributes: Map<AttributeType, AttributeContainerUpdate>) {
        for ((type, update) in attributes) {
            getOrCreate(type, update.base).update(update)
        }
    }

    /** Whether the entity has [type]: one of its type's attributes or one already set. */
    operator fun contains(type: AttributeType) = type in fallback || type in attributes

    /** Keeps every base value and drops every modifier. */
    fun clearModifiers() = attributes.lock.acquired { for (container in attributes.unsafe.values) container.clear() }

    fun copyTo(target: EntityAttributes, modifiers: Boolean) {
        val source = attributes.lock.acquired { attributes.unsafe.entries.map { it.key to it.value } }
        for ((type, container) in source) target.getOrCreate(type).also { next ->
            next.base = container.base
            if (modifiers) for (modifier in container) next.add(modifier)
        }
    }

    fun add(type: AttributeType, modifier: AttributeModifier) {
        getOrCreate(type).add(modifier)
    }

    operator fun plusAssign(modifier: IntegratedAttribute) = add(modifier.attribute, modifier.modifier)

    fun remove(type: AttributeType, modifier: ResourceLocation) {
        attributes[type]?.remove(modifier)
    }

    fun remove(type: AttributeType, modifier: AttributeModifier) = remove(type, modifier.id)
    operator fun minusAssign(modifier: IntegratedAttribute) = remove(modifier.attribute, modifier.modifier.id)


    private fun process(attributes: AttributeContainer?): Map<AttributeOperations, Set<AttributeModifier>> {
        // ToDo: Deduplicate ids?
        val result: MutableMap<AttributeOperations, MutableSet<AttributeModifier>> = mutableMapOf()
        if (attributes != null) {
            for (modifier in attributes) {
                result.getOrPut(modifier.operation) { mutableSetOf() } += modifier
            }
        }
        return result
    }

    /** Without a [fallback] (NaN), the one of the entity type or of [type] is looked up when it is needed. */
    operator fun get(type: AttributeType, fallback: Double = Double.NaN): Double {
        val attributes = (if (any) this.attributes[type] else null)
            ?: return if (fallback.isNaN()) this.fallback[type] ?: type.fallback else fallback
        val modifiers = attributes.process()
        val base = attributes.base

        var added = base
        for (modifier in modifiers[AttributeOperations.ADD] ?: emptySet()) {
            added += modifier.amount
        }
        var value = added
        for (modifier in modifiers[AttributeOperations.MULTIPLY_BASE] ?: emptySet()) {
            value += added * modifier.amount
        }
        for (modifier in modifiers[AttributeOperations.MULTIPLY_TOTAL] ?: emptySet()) {
            value *= 1.0 + modifier.amount
        }

        return if (value.isNaN()) type.min else value.clamp(type.min, type.max)
    }
}
