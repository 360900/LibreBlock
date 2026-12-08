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

package org.libreblock.data.registries.item.items.tool

import de.bixilon.kutil.cast.CastUtil.unsafeCast
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.registries.identified.Identified
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.item.items.tool.properties.requirement.HandBreakable
import org.libreblock.protocol.network.session.play.SessionTestUtil
import org.libreblock.test.IT
import org.testng.SkipException

abstract class ToolTest {

    protected fun mine(item: Identified, block: ResourceLocation): Pair<Boolean, Float?> {
        val session = SessionTestUtil.createSession()
        val item: ToolItem = IT.REGISTRIES.item[item]?.unsafeCast() ?: throw SkipException("tool not available")
        val block = IT.REGISTRIES.block[block]?.states?.default ?: throw SkipException("block not available")

        val suitable = item.isSuitableFor(session, block, ItemStack(item)) || (block.block is HandBreakable)
        val speed = item.getMiningSpeed(session, block, ItemStack(item))

        return Pair(suitable, speed)
    }
}
