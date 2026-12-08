/*
 * OpenBlock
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

package org.openblock.data.container

import org.openblock.data.registries.identified.Namespaces.openblock
import org.openblock.data.registries.item.items.DurableItem
import org.openblock.data.registries.item.items.Item
import org.openblock.data.registries.item.stack.StackableItem

object TestItem1 : Item(openblock("test1"))
object TestItem2 : Item(openblock("test2"))
object TestItem3 : Item(openblock("test3"))

object StackableTest1 : Item(openblock("stackable_test1")), StackableItem {
    override val maxStackSize get() = 64
}

object StackableTest2 : Item(openblock("stackable_test2")), StackableItem {
    override val maxStackSize get() = 64
}

object StackableTest3 : Item(openblock("stackable_test3")), StackableItem {
    override val maxStackSize get() = 16
}

object DurableTestItem1 : Item(openblock("durable_test1")), DurableItem {
    override val maxDurability get() = 100
}

object DurableTestItem2 : Item(openblock("durable_test2")), DurableItem {
    override val maxDurability get() = 100
}
