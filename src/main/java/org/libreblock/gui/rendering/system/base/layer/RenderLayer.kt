/*
 * LibreBlock
 * Copyright (C) 2020-2023 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.system.base.layer

import org.libreblock.gui.rendering.system.base.settings.RenderSettings

interface RenderLayer {
    val settings: RenderSettings
    val priority: Int

    /** How the layer's elements take part in improved transparency (rendering/terrain rules 85 and 86) */
    val transparency: LayerTransparency get() = LayerTransparency.OPAQUE

    /** Phase in the frame; [priority] orders within a phase */
    val oitPhase: OitPhase get() = if (transparency.inPass(true)) OitPhase.FEATURES else OitPhase.SOLID

    enum class OitPhase { SOLID, TERRAIN, FEATURES, BORDER, WEATHER, CLOUDS, SEE_THROUGH, ON_TOP }
}
