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

package org.libreblock.gui.rendering.shader.pack

import org.libreblock.gui.rendering.shader.pack.text.PackText

private val FAMILIES = with(PackShaderFamilies) {
    listOf(
        PackText.FAMILY, ENTITIES, ITEMS, GLINT, SHADOW, BLOCKS, TERRAIN, BEAM, CRUMBLING, PARTICLES, LIGHTNING, PORTAL, LEASH, LINES, POSITION_COLOR, POINTS,
        WORLD_BORDER, SKY, SKY_OCCLUDER, CELESTIAL, STARS, TEXTURED, INTERFACE, CLOUDS, PANORAMA, OUTLINE, WATER_MASK,
        SPRITE, SPRITE_BLEND, BLIT, LIGHTMAPS, INTEGRATE_DEPTH, DEPTH_BOUNDS, DEPTH_BOUNDS_CULL, COMPOSITE, CLOUD_BLIT,
    )
}

/** Every pair, also those that the client draws with its own shaders in any case */
val PackShaderFamilies.ALL get() = FAMILIES
