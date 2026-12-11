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

package org.libreblock.config.profile.profiles.gui

import org.libreblock.config.profile.ProfileLock
import org.libreblock.config.profile.ProfileType
import org.libreblock.config.profile.delegate.primitive.BooleanDelegate
import org.libreblock.config.profile.delegate.primitive.FloatDelegate
import org.libreblock.config.profile.delegate.primitive.IntDelegate
import org.libreblock.config.profile.profiles.Profile
import org.libreblock.config.profile.profiles.gui.accessibility.AccessibilityC
import org.libreblock.config.profile.profiles.gui.chat.ChatC
import org.libreblock.config.profile.profiles.gui.confirmation.ConfirmationC
import org.libreblock.config.profile.profiles.gui.hud.HudC
import org.libreblock.config.profile.profiles.gui.sign.SignC
import org.libreblock.config.profile.storage.ProfileStorage
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.kordamp.ikonli.Ikon
import org.kordamp.ikonli.fontawesome5.FontAwesomeSolid
import java.util.Locale

/**
 * Profile for gui (rendering)
 */
class GUIProfile(
    override var storage: ProfileStorage? = null,
) : Profile {
    override val lock = ProfileLock()

    /**
     * The maximum gui scale, 0 picks the largest scale that fits
     */
    var scale by FloatDelegate(this, 0.0f, arrayOf(0.0f..Int.MAX_VALUE.toFloat()))
    var allowCursorChanges by BooleanDelegate(this, true)

    /**
     * Radius of the menu background blur, 0 disables it
     */
    var menuBackgroundBlur by IntDelegate(this, 5, arrayOf(0..10))

    /**
     * Uses the uniform font providers and rounds odd gui scales up
     */
    var forceUnicodeFont by BooleanDelegate(this, false)

    /**
     * Uses the japanese glyph variants of the font providers
     */
    var japaneseGlyphVariants by BooleanDelegate(this, Locale.getDefault().language.equals("ja", ignoreCase = true))

    val chat = ChatC(this)
    val hud = HudC(this)
    val confirmation = ConfirmationC(this)
    val sign = SignC(this)
    val accessibility = AccessibilityC(this)


    override fun toString(): String {
        return storage?.toString() ?: super.toString()
    }

    companion object : ProfileType<GUIProfile> {
        override val identifier = libreblock("gui")
        override val clazz = GUIProfile::class.java
        override val icon: Ikon get() = FontAwesomeSolid.TACHOMETER_ALT

        override fun create(storage: ProfileStorage?) = GUIProfile(storage)
    }
}
