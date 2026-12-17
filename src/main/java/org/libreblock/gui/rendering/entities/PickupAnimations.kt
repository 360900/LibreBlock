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

package org.libreblock.gui.rendering.entities

import org.libreblock.data.entities.entities.item.ItemEntity
import org.libreblock.gui.rendering.entities.draw.EntityDrawer
import org.libreblock.gui.rendering.entities.renderer.item.ItemEntityRenderer
import org.libreblock.gui.rendering.entities.visibility.EntityVisibilityLevels
import org.libreblock.gui.rendering.particle.ParticleRenderer
import org.libreblock.gui.rendering.particle.types.ItemPickupParticle
import kotlin.time.TimeSource.Monotonic.ValueTimeMark

/**
 * rendering/particles rules 144 and 145: each item-pickup animation draws its item entity with its own renderer at the animation's position,
 * without frustum or distance culling or outline, with the name tag captured at the start; it outlives the item entity, which the server removes right after the pickup.
 */
class PickupAnimations(private val renderer: EntitiesRenderer) {
    private val items = HashMap<ItemPickupParticle, ItemEntityRenderer>()

    fun collect(time: ValueTimeMark, drawer: EntityDrawer) {
        val particles = renderer.context.renderer[ParticleRenderer]
        val active = particles?.engine?.pickups?.filterIsInstance<ItemPickupParticle>() ?: emptyList()
        for (copy in sync(active, particles?.partial ?: 0.0f)) {
            copy.updateVisibility(EntityVisibilityLevels.VISIBLE)
            copy.enqueueUnload()
            copy.update(time)
            copy.enqueueUnload()
            copy.collect(drawer)
        }
    }

    /** Keeps one renderer per running animation of an item entity, placed at the animation's position at [partial]; ended ones are unloaded. */
    fun sync(particles: List<ItemPickupParticle>, partial: Float): Collection<ItemEntityRenderer> {
        val active = particles.filter { !it.removed && it.item is ItemEntity }
        val iterator = items.iterator()
        for ((particle, copy) in iterator) {
            if (particle in active) continue
            iterator.remove()
            renderer.queue += { copy.unload() }
        }
        for (particle in active) items.getOrPut(particle) { create(particle) }.positionOverride = particle.interpolatedPosition(partial)
        return items.values
    }

    fun unload() {
        items.values.forEach { it.unload() }
        items.clear()
    }

    private fun create(particle: ItemPickupParticle): ItemEntityRenderer {
        val entity = particle.item as ItemEntity
        if (particle.invisible) entity.isInvisible = true
        return ItemEntityRenderer(renderer, entity).apply {
            flame.frozen = particle.burning
            lightOverride = particle.light
            name.capture(particle.name, particle.discrete, particle.score)
            hitbox.enabled = false
        }
    }
}
