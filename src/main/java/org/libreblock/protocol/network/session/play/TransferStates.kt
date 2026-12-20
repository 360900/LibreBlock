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

package org.libreblock.protocol.network.session.play

/** Where a server transfer of a session stands. A session only moves forward: none, pending, then handed off or cancelled. */
enum class TransferStates {
    NONE,

    /** A transfer packet was accepted on arrival and waits for its turn; its cookie and transfer packets still run after the server hangs up. */
    PENDING,

    /** The transfer ran: the old connection is closed and nothing more of it is dispatched. */
    HANDED_OFF,

    /** Something else ended the session first: the transfer never runs and the cookies are gone. */
    CANCELLED,
    ;

    val transferring get() = this == PENDING || this == HANDED_OFF
}
