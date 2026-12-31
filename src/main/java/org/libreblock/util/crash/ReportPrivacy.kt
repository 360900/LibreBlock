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

package org.libreblock.util.crash

import org.libreblock.util.logging.ArgumentSecrets
import org.libreblock.util.logging.LogSecrets

/** What no report shows, whoever makes it: secrets and the home folder. */
object ReportPrivacy {

    /** Reads what [hide] needs while there is memory. */
    fun prepare() {
        ArgumentSecrets.registerJava()
        HomePath.prepare()
    }

    /** Never fails. */
    fun hide(text: String): String {
        try {
            ArgumentSecrets.registerJava()
        } catch (_: Throwable) { // those found before still count
        }
        return HomePath.hide(LogSecrets.hide(text))
    }
}
