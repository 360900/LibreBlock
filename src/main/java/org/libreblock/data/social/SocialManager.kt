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

package org.libreblock.data.social

import de.bixilon.kutil.collections.CollectionUtil.synchronizedSetOf
import java.util.*

/** Client-wide muted players and the account block list (ui/social-accessibility 1.9). */
class SocialManager {
    val muted: MutableSet<UUID> = synchronizedSetOf()

    /** The account block list; only read in online mode. LibreBlock does not fetch it, so nobody is blocked. */
    var accountBlocked: (UUID) -> Boolean = { false }

    fun isMuted(uuid: UUID) = uuid in muted

    /** Toggles [uuid] in the muted set and returns whether it is muted now. */
    fun toggleMute(uuid: UUID): Boolean {
        if (muted.remove(uuid)) return false
        muted += uuid
        return true
    }

    companion object {
        val CLIENT = SocialManager()
    }
}
