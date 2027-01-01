/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.narrator

import org.libreblock.config.profile.profiles.gui.chat.NarratorModes
import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.data.registries.identified.Namespaces.libreblock
import javax.swing.JOptionPane

/** The native narrator warning at startup of spec other/gaps-6 statement 21. */
object NarratorWarning {
    private const val TITLE = "LibreBlock"
    private const val ISSUES = "https://github.com/360900/LibreBlock/issues"
    private val MESSAGE = libreblock("narrator.startup.unavailable")

    fun needed(mode: NarratorModes, active: Boolean) = mode != NarratorModes.OFF && !active

    /** Whether startup continues: true without the warning, else only for `Yes`; a box that can not be shown stops it, and [failed] hears why. */
    fun confirm(mode: NarratorModes, active: Boolean, failed: (Throwable) -> Unit = {}, show: () -> Int = ::show): Boolean {
        if (!needed(mode, active)) return true
        return runCatching(show).onFailure(failed).getOrDefault(-1) == 0
    }

    internal fun message() = IntegratedLanguage.LANGUAGE.translate(MESSAGE, data = arrayOf(ISSUES))?.message
        ?: IntegratedLanguage.englishOwn.formatPlain(MESSAGE, ISSUES)

    internal fun answers() = arrayOf(IntegratedLanguage.gameText("gui.yes"), IntegratedLanguage.gameText("gui.no"))

    private fun show(): Int {
        val buttons = answers()
        return JOptionPane.showOptionDialog(null, message(), TITLE, JOptionPane.YES_NO_OPTION, JOptionPane.ERROR_MESSAGE, null, buttons, buttons[0])
    }
}
