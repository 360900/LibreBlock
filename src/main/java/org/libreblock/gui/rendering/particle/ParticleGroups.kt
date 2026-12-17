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

package org.libreblock.gui.rendering.particle

/** Particle render groups of spec `rendering/particles`, Data and identifiers; drawn in this order. */
enum class ParticleGroups {
    BILLBOARD,
    ITEM_PICKUP,
    ELDER_GUARDIAN,
    NO_RENDER,
    ;
}

enum class ParticleLayers {
    OPAQUE,
    TRANSLUCENT,
    BY_SPRITE,
    ;
}

/** The six atlas and transparency buffers of billboard particles. */
enum class ParticleMeshLayer {
    TERRAIN_OPAQUE,
    TERRAIN_TRANSLUCENT,
    ITEMS_OPAQUE,
    ITEMS_TRANSLUCENT,
    PARTICLES_OPAQUE,
    PARTICLES_TRANSLUCENT,
    ;
}
