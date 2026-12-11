/*
 * LibreBlock
 * Copyright (C) 2020-2025 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */
package org.libreblock.protocol.packets.s2c.play.recipes

import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.s2c.PlayS2CPacket
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType

class RecipeBookSettingsS2CP(buffer: PlayInByteBuffer) : PlayS2CPacket {
    val craftingOpen = buffer.readBoolean()
    val craftingFiltering = buffer.readBoolean()
    val smeltingOpen = buffer.readBoolean()
    val smeltingFiltering = buffer.readBoolean()
    val blastFurnaceOpen = buffer.readBoolean()
    val blastFurnaceFiltering = buffer.readBoolean()
    val smokerOpen = buffer.readBoolean()
    val smokerFiltering = buffer.readBoolean()

    override fun handle(session: PlaySession) {
        session.player.recipeBook.settings(booleanArrayOf(craftingOpen, craftingFiltering, smeltingOpen, smeltingFiltering, blastFurnaceOpen, blastFurnaceFiltering, smokerOpen, smokerFiltering))
    }

    override fun log(reducedLog: Boolean) {
        Log.log(LogMessageType.NETWORK_IN, LogLevels.VERBOSE) { "Recipe book settings (crafting=$craftingOpen/$craftingFiltering, smelting=$smeltingOpen/$smeltingFiltering, blastFurnace=$blastFurnaceOpen/$blastFurnaceFiltering, smoker=$smokerOpen/$smokerFiltering)" }
    }
}
