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

package org.libreblock.config.profile.profiles.gui.hud

import de.bixilon.kutil.enums.EnumUtil
import de.bixilon.kutil.enums.ValuesEnum
import org.libreblock.config.profile.delegate.primitive.BooleanDelegate
import org.libreblock.config.profile.delegate.primitive.FloatDelegate
import org.libreblock.config.profile.delegate.primitive.IntDelegate
import org.libreblock.config.profile.delegate.types.EnumDelegate
import org.libreblock.config.profile.profiles.gui.GUIProfile
import org.libreblock.config.profile.profiles.gui.hud.crosshair.CrosshairC
import org.libreblock.config.profile.profiles.gui.hud.hotbar.HotbarC
import org.libreblock.config.profile.profiles.gui.hud.wawla.WawlaC

class HudC(profile: GUIProfile) {
    val crosshair = CrosshairC(profile)
    val hotbar = HotbarC(profile)
    val wawla = WawlaC(profile)

    /**
     * Where the attack strength is shown
     */
    var attackIndicator by EnumDelegate(profile, AttackIndicators.CROSSHAIR, AttackIndicators)

    /**
     * Multiplier for how long notifications (item names, sound captions) stay
     */
    var notificationDisplayTime by FloatDelegate(profile, 1.0f, arrayOf(0.5f..10.0f))

    /**
     * Shows sound captions
     */
    var subtitles by BooleanDelegate(profile, false)

    /**
     * Scale of the debug overlay; -1 uses the gui scale, 0 half of the largest scale that fits
     */
    var debugScale by IntDelegate(profile, 0, arrayOf(-1..Int.MAX_VALUE - 1))

    /**
     * Hides most debug overlay entries and debug shortcuts, as when the server reduces debug info
     */
    var reducedDebugInfo by BooleanDelegate(profile, false)

    /**
     * Shows item ids, component counts and durability in tooltips (F3+H)
     */
    var advancedItemTooltips by BooleanDelegate(profile, false)

    /**
     * Pauses the game when the window loses focus (F3+P)
     */
    var pauseOnLostFocus by BooleanDelegate(profile, true)

    /**
     * Order-independent transparency toggle (F3+X)
     */
    var oit by BooleanDelegate(profile, false)

    /**
     * Framerate limit (260 means unlimited)
     */
    var framerateLimit by IntDelegate(profile, 260, arrayOf(10..260))

    /**
     * Shows the saving indicator
     */
    var autosaveIndicator by BooleanDelegate(profile, true)

    enum class AttackIndicators {
        OFF,
        CROSSHAIR,
        HOTBAR,
        ;

        companion object : ValuesEnum<AttackIndicators> {
            override val VALUES = values()
            override val NAME_MAP = EnumUtil.getEnumValues(VALUES)
        }
    }
}
