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

package org.libreblock.data.container.stack

import org.libreblock.data.container.creative.CreativeTestUtil
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.item.items.Item
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.protocol.protocol.buffers.play.ItemStackTemplate
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNotNull
import org.testng.Assert.assertNull
import org.testng.annotations.Test

@Test(groups = ["item"])
class StackValidationTest {
    private fun session() = createSession().apply { registries.parent = CreativeTestUtil.vanilla }
    private fun PlaySession.item(name: String): Item = registries.item[minecraft(name)]!!
    private fun components(vararg added: Pair<String, Any?>, removed: Set<String> = emptySet()) = ItemComponents(added.associate { (name, value) -> minecraft(name) to value }, removed.mapTo(LinkedHashSet()) { minecraft(it) })
    private fun PlaySession.template(name: String, count: Int, vararg added: Pair<String, Any?>) = ItemStackTemplate(registries.item.getId(item(name)), count, components(*added))
    private fun PlaySession.build(name: String, count: Int, vararg added: Pair<String, Any?>, removed: Set<String> = emptySet()) = StackValidation.build(item(name), count, components(*added, removed = removed), this)

    fun `count against the maximum stack size`() {
        val session = session()
        assertEquals(session.build("stone", 16, "max_stack_size" to 16)!!.count, 16)
        assertNull(session.build("stone", 17, "max_stack_size" to 16))
        assertNull(session.build("stone", 65))
        assertNotNull(session.build("stone", 1, removed = setOf("max_stack_size")))
        assertNull(session.build("stone", 2, removed = setOf("max_stack_size")))
    }

    fun `broken items need unbreakable`() {
        val session = session()
        val broken = arrayOf<Pair<String, Any?>>("max_stack_size" to 1, "max_damage" to 100, "damage" to 100)
        assertNull(session.build("stone", 1, *broken))
        assertNull(session.build("stone", 1, "max_stack_size" to 1, "max_damage" to 100, "damage" to 101))
        assertNotNull(session.build("stone", 1, "max_stack_size" to 1, "max_damage" to 100, "damage" to 99))
        assertNotNull(session.build("stone", 1, *broken, "unbreakable" to true))
        assertNotNull(session.build("stone", 1, "max_stack_size" to 1, "max_damage" to 100))
    }

    fun `damageable items do not stack`() {
        val session = session()
        assertNull(session.build("stone", 1, "max_damage" to 100))
        assertNotNull(session.build("stone", 1, "max_damage" to 100, removed = setOf("max_stack_size")))
    }

    fun `contents are checked one level deep`() {
        val session = session()
        for (type in listOf("container", "bundle_contents", "charged_projectiles")) {
            assertNotNull(session.build("stone", 1, type to listOf(session.template("stone", 64))), type)
            assertNull(session.build("stone", 1, type to listOf(session.template("stone", 1), session.template("ender_pearl", 17))), type)
            assertNotNull(session.build("stone", 1, type to listOf(session.template("stone", 1, "container" to listOf(session.template("ender_pearl", 17))))), type)
        }
        assertNotNull(session.build("stone", 1, "container" to listOf(null, session.template("stone", 1))))
    }

    fun `only an overflowing bundle weight is an error`() {
        val session = session()
        assertNotNull(session.build("bundle", 1, "bundle_contents" to List(3) { session.template("stone", 64) }))
        assertNull(session.build("bundle", 1, "bundle_contents" to listOf(97, 89, 83, 79, 73, 71).map { session.template("stone", 1, "max_stack_size" to it) }))
    }

    fun `advancement icon templates`() {
        val session = session()
        assertEquals(StackValidation.build(session.template("stone", 3), session)!!.count, 3)
        assertNull(StackValidation.build(session.template("stone", 65), session))
        assertNull(StackValidation.build(ItemStackTemplate(Int.MAX_VALUE, 1, ItemComponents.EMPTY), session))
    }
}
