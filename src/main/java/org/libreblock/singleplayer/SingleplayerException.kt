/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.singleplayer

import org.libreblock.data.language.OwnText
import org.libreblock.data.language.OwnTextError
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenText

open class SingleplayerException(
    override val text: OwnText,
    val hint: OwnText? = null,
    val report: CrashReport? = null,
    cause: Throwable? = null,
) : RuntimeException(text.english, cause), OwnTextError

class SingleplayerEulaException : SingleplayerException(OwnText.plain("The singleplayer server download was not accepted"), OwnText("singleplayer.error.eula"))

class SingleplayerJavaException(val required: Int, val current: Int) : SingleplayerException(OwnText("singleplayer.error.java", required, current)) {
    /** One line for logs. */
    override val message = "The singleplayer server needs Java $required, LibreBlock runs on Java $current. Run LibreBlock with Java $required or newer."
}

/** A stop, Cancel or the client's exit ended the start before the world was ready. */
class SingleplayerCancelledException : SingleplayerException(OwnText.plain("The start of the world was cancelled"))

class SingleplayerCrashException(val crashReport: CrashReport) : SingleplayerException(crashReport.summary, crashReport.hint, crashReport)

class SingleplayerDiskSpaceException(cause: Throwable? = null, report: CrashReport? = null) : SingleplayerException(CrashKind.DISK_SPACE.text, CrashKind.DISK_SPACE.hint, report, cause)

class SingleplayerTerrainConsentException : SingleplayerException(
    OwnText("singleplayer.terrain.title"),
    OwnText.plain(ScreenText.current("selectWorld.openFromList").message),
)
