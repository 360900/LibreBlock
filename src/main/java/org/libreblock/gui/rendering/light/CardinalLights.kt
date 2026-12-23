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

package org.libreblock.gui.rendering.light

import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.data.registries.dimension.DimensionProperties
import org.libreblock.data.registries.dimension.effects.minecraft.NetherEffects
import org.libreblock.gui.rendering.models.item.ItemLighting

/** Cardinal light directions of the lighting uniform (rendering/shaders-core, rule 21). */
enum class CardinalLights(val light0: Vec3f, val light1: Vec3f) {
    LEVEL(Vec3f(0.2f, 1.0f, -0.7f).normalize(), Vec3f(-0.2f, 1.0f, 0.7f).normalize()),
    NETHER(Vec3f(0.2f, 1.0f, -0.7f).normalize(), Vec3f(-0.2f, -1.0f, 0.7f).normalize()),

    /** The 3D item entry without the GUI's y flip. */
    ITEMS(ItemLighting.BLOCK[0].let { Vec3f(it.x, -it.y, it.z) }, ItemLighting.BLOCK[1].let { Vec3f(it.x, -it.y, it.z) }),
    ;

    fun diffuse(normal: Vec3f) = minOf(1.0f, (maxOf(0.0f, light0 dot normal) + maxOf(0.0f, light1 dot normal)) * POWER + AMBIENT)

    companion object {
        const val POWER = 0.6f
        const val AMBIENT = 0.4f

        fun of(dimension: DimensionProperties) = if (dimension.effects == NetherEffects) NETHER else LEVEL
    }
}
