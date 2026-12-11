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

package org.libreblock.config.profile.profiles.block.outline

import org.libreblock.config.profile.delegate.primitive.BooleanDelegate
import org.libreblock.config.profile.delegate.types.ColorDelegate
import org.libreblock.config.profile.profiles.block.BlockProfile
import org.libreblock.data.text.formatting.color.ChatColors

class OutlineC(profile: BlockProfile) {

    /**
     * Highlights the current selected block
     */
    var enabled by BooleanDelegate(profile, true)


    /**
     * Disables the z-buffer of the block outline
     * Makes the whole outline visible and ignores the walls
     */
    var showThroughWalls by BooleanDelegate(profile, false)

    /**
     * The color of the block that is currently selected
     * Only used in debug mode
     */
    var outlineColor by ColorDelegate(profile, ChatColors.RED)

    /**
     * Uses [outlineColor] instead of the vanilla translucent black outline
     */
    var debugColors by BooleanDelegate(profile, false)


    /**
     * Draws an opaque black and cyan outline instead of the translucent black one
     */
    var highContrast by BooleanDelegate(profile, false)

    /**
     * Shows the collision box of the selected block
     */
    var collisions by BooleanDelegate(profile, false)

    /**
     * The color of the block collision box that is currently selected
     */
    var collisionColor by ColorDelegate(profile, ChatColors.BLUE)
}
