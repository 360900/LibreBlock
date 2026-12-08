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

package org.libreblock.data.container

import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.registries.item.items.DurableItem
import org.libreblock.data.registries.item.items.Item
import org.libreblock.data.registries.item.stack.StackableItem

object TestItem1 : Item(libreblock("test1"))
object TestItem2 : Item(libreblock("test2"))
object TestItem3 : Item(libreblock("test3"))

object StackableTest1 : Item(libreblock("stackable_test1")), StackableItem {
    override val maxStackSize get() = 64
}

object StackableTest2 : Item(libreblock("stackable_test2")), StackableItem {
    override val maxStackSize get() = 64
}

object StackableTest3 : Item(libreblock("stackable_test3")), StackableItem {
    override val maxStackSize get() = 16
}

object DurableTestItem1 : Item(libreblock("durable_test1")), DurableItem {
    override val maxDurability get() = 100
}

object DurableTestItem2 : Item(libreblock("durable_test2")), DurableItem {
    override val maxDurability get() = 100
}
