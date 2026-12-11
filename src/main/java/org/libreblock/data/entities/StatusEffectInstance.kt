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
package org.libreblock.data.entities

import org.libreblock.data.Tickable
import org.libreblock.data.registries.effects.StatusEffectType
import org.libreblock.protocol.network.session.play.tick.Ticks

/** An entry of a living entity's effect list (entity/effects). */
data class StatusEffectInstance(
    val type: StatusEffectType,
    val amplifier: Int,
    val duration: Ticks,
    val ambient: Boolean = false,
    val showIcon: Boolean = true,
    val particles: Boolean = true,
) : Tickable {
    /** Remaining ticks, -1 when infinite. */
    var remaining = duration.ticks
        private set
    var blend = 0.0f
        private set
    var blend0 = 0.0f
        private set

    val infinite: Boolean get() = remaining == -1
    private val active: Boolean get() = !endsWithin(type.blendOutAdvance)

    fun endsWithin(ticks: Int) = !infinite && remaining <= ticks

    /** Blend start of a new entry; [previous] is the entry it replaces. */
    fun start(blend: Boolean, previous: StatusEffectInstance?) {
        this.blend = previous?.blend ?: if (!blend && active) 1.0f else 0.0f
        this.blend0 = previous?.blend0 ?: this.blend
    }

    override fun tick() {
        if (remaining > 0) remaining--
        blend0 = blend
        val target = if (active) 1.0f else 0.0f
        if (blend == target) return
        val steps = if (active) type.blendIn else type.blendOut
        blend = if (steps == 0) target else blend + (target - blend).coerceIn(-(1.0f / steps), 1.0f / steps)
    }

    fun blend(partial: Float) = blend0 + partial * (blend - blend0)

    fun snapBlend() {
        blend0 = blend
    }
}
