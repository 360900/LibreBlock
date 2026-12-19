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


package org.libreblock.data.entities.entities.player.local

/** Portal intensity and spin of spec rendering/camera, rules 34 to 36; nausea is the effect's blend factor (entity/effects 16). */
class ScreenDistortion {
    var portal0 = 0.0f
        private set
    var portal = 0.0f
        private set
    var nausea = 0.0f
        private set
    var spin = 0.0f
        private set
    var insidePortal = false

    /** Whether the last portal tick was inside a nether portal. */
    var inPortal = false
        private set

    val speed get() = speed(portal, nausea)

    /** Returns true when the portal trigger sound starts. */
    fun tickPortal(inside: Boolean = insidePortal): Boolean {
        insidePortal = false
        inPortal = inside
        portal0 = portal
        var trigger = false
        if (inside) {
            trigger = portal == 0.0f
            portal += PORTAL_IN
        } else if (portal > 0.0f) {
            portal -= PORTAL_OUT
        }
        portal = portal.coerceIn(0.0f, 1.0f)
        return trigger
    }

    /** [nausea] is the nausea blend factor of the current tick. */
    fun tickSpin(nausea: Float = this.nausea) {
        this.nausea = nausea
        spin += speed
    }

    fun reset() {
        portal0 = 0.0f; portal = 0.0f; nausea = 0.0f; spin = 0.0f; insidePortal = false; inPortal = false
    }

    fun copyIntensity(other: ScreenDistortion) {
        portal0 = other.portal0; portal = other.portal
    }

    fun portal(partial: Float) = portal0 + partial * (portal - portal0)
    fun angle(partial: Float) = spin + partial * speed

    companion object {

        fun speed(portal: Float, nausea: Float): Float {
            val sum = portal + nausea
            return if (sum > 0.0f) (20.0f * portal + 7.0f * nausea) / sum else 0.0f
        }
        const val PORTAL_IN = 0.0125f
        const val PORTAL_OUT = 0.05f
    }
}
