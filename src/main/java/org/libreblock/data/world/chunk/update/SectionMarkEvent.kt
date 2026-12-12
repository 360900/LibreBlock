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

package org.libreblock.data.world.chunk.update

import org.libreblock.data.world.positions.SectionPosition
import org.libreblock.modding.event.events.session.play.PlaySessionEvent
import org.libreblock.protocol.network.session.play.PlaySession

/** Re-render marks for sections, whether or not their chunk or section exists (world/client-chunks 6.2); marks outside the dirty tracker are ignored there. */
class SectionMarkEvent(
    session: PlaySession,
    val sections: Collection<SectionPosition>,
) : PlaySessionEvent(session)
