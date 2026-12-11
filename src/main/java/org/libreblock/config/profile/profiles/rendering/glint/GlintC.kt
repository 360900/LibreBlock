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

package org.libreblock.config.profile.profiles.rendering.glint

import org.libreblock.config.profile.delegate.primitive.FloatDelegate
import org.libreblock.config.profile.profiles.rendering.RenderingProfile

class GlintC(profile: RenderingProfile) {

    /**
     * Scroll speed of the enchantment glint, 0 freezes it
     */
    var speed by FloatDelegate(profile, 0.5f, arrayOf(0.0f..1.0f))

    /**
     * Brightness of the enchantment glint
     */
    var strength by FloatDelegate(profile, 0.75f, arrayOf(0.0f..1.0f))
}
