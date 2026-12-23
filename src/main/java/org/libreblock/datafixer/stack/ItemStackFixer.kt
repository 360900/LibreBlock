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

package org.libreblock.datafixer.stack

/** Upgrades item stacks in component form (data version 3818 and later) to the current data version, one step after the other over the whole stack. */
class ItemStackFixer(private val version: Int) {

    /** An upgraded copy of [stack]. */
    fun fix(stack: Map<*, *>): Map<String, Any> {
        val copy = mutable(stack).compound!!
        for (step in STEPS) if (step > version) stack(step, copy)
        @Suppress("UNCHECKED_CAST")
        return storable(copy) as Map<String, Any>
    }

    companion object {
        private val STEPS = intArrayOf(
            3820, 3825, 3828, 3833, 3945, 4054, 4055, 4059, 4061, 4064, 4067, 4068, 4081, 4173, 4175, 4176, 4181, 4187, 4290, 4291, 4292, 4293, 4294, 4296, 4299,
            4300, 4301, 4303, 4305, 4306, 4307, 4314, 4424, 4535, 4541, 4649, 4763, 4885, 4888, 4996, 5002, 5006, 5007, 5008, 5012, 5014, 5016, 5125,
        )
        private val TEXTS = listOf("minecraft:custom_name", "minecraft:item_name")
        private const val LORE = "minecraft:lore"

        /** Holds texts, whose items are reached through their hover events. */
        private val TEXT_KEYS = TEXTS + listOf(LORE, "CustomName", "text", "front_text", "back_text")

        private fun stack(step: Int, stack: MutableNbt) {
            stack["components"].compound?.let { nested(step, it) }
            ComponentFixer.fix(step, stack)
        }

        /** A stack in [owner]; a bare item id stands for one item. */
        private fun slot(step: Int, owner: MutableNbt, key: String) {
            owner[key] = slot(step, owner[key] ?: return)
        }

        private fun slot(step: Int, value: Any): Any {
            if (value is String) {
                val stack: MutableNbt = linkedMapOf("id" to value)
                stack(step, stack)
                return if (stack.size == 1) stack["id"]!! else stack
            }
            value.compound?.let { stack(step, it) }
            return value
        }

        private fun nested(step: Int, components: MutableNbt) {
            for (key in listOf("minecraft:bundle_contents", "minecraft:charged_projectiles")) components[key].list?.replaceAll { slot(step, it) }
            components["minecraft:container"].list?.forEach { entry -> entry.compound?.let { slot(step, it, "item") } }
            if (step <= 4059) components["minecraft:food"].compound?.let { slot(step, it, "using_converts_to") }
            slot(step, components, "minecraft:use_remainder")
            slot(step, components, "minecraft:sulfur_cube_content")
            if (step > 4996) components["minecraft:pot_decorations"].compound?.let { sides -> for (side in sides.keys.toList()) slot(step, sides, side) }
            components["minecraft:block_entity_data"].compound?.let { block(step, it) }
            components["minecraft:entity_data"].compound?.let { entity(step, it) }
            components["minecraft:bees"].list?.forEach { bee -> bee.compound?.get("entity_data").compound?.let { entity(step, it) } }
            names(step, components)
            components["minecraft:written_book_content"].compound?.get("pages").list?.replaceAll { page ->
                val sides = page.compound?.takeIf { "raw" in it || "filtered" in it } ?: return@replaceAll text(step, page)
                text(step, sides, "raw")
                text(step, sides, "filtered")
                sides
            }
        }

        private fun names(step: Int, components: MutableNbt) {
            for (key in TEXTS) text(step, components, key)
            texts(step, components, LORE)
        }

        private fun texts(step: Int, owner: MutableNbt, key: String) {
            owner[key].list?.replaceAll { text(step, it) }
        }

        private fun text(step: Int, owner: MutableNbt, key: String) {
            owner[key] = text(step, owner[key] ?: return)
        }

        private fun text(step: Int, value: Any): Any {
            if (step == TextFixer.STRUCTURED) return if (value is String) TextFixer.parse(value) else value
            if (step > TextFixer.STRUCTURED) structured(step, value)
            return value
        }

        private fun structured(step: Int, value: Any?) {
            value.list?.forEach { structured(step, it) }
            val text = value.compound ?: return
            structured(step, text["extra"])
            structured(step, text["separator"])
            if (step <= TextFixer.EVENTS) {
                val event = text["hoverEvent"].compound
                when (event?.get("action")) {
                    "show_text" -> structured(step, event["contents"] ?: event["value"])
                    "show_item" -> event["contents"].compound?.let { stack(step, it) }
                }
            } else {
                val event = text["hover_event"].compound
                when (event?.get("action")) {
                    "show_text" -> structured(step, event["value"])
                    "show_item" -> stack(step, event)
                    "show_entity" -> structured(step, event["name"])
                }
            }
            TextFixer.fix(step, text)
        }

        private fun block(step: Int, data: MutableNbt) {
            stacks(step, data)
            text(step, data, "CustomName")
            for (side in listOf("front_text", "back_text")) data[side].compound?.let {
                texts(step, it, "messages")
                texts(step, it, "filtered_messages")
            }
            data["components"].compound?.let { names(step, it) }
            BlockDataFixer.fix(step, data)
        }

        private fun entity(step: Int, data: MutableNbt) {
            stacks(step, data)
            data["TileEntityData"].compound?.let { block(step, it) }
            text(step, data, "CustomName")
            if (identifier(data["id"]) == "minecraft:text_display") text(step, data, "text")
            EntityDataFixer.fix(step, data)
        }

        /** The stacks anywhere in block entity or entity data: compounds with an item id and a count or components. */
        private fun stacks(step: Int, data: Any?) {
            data.list?.forEach { inner(step, it) }
            data.compound?.let { for ((key, entry) in it) if (key != "TileEntityData" && key !in TEXT_KEYS) inner(step, entry) }
        }

        private fun inner(step: Int, value: Any) {
            val compound = value.compound
            if (compound != null && compound["id"] is String && (compound["count"] is Number || compound["components"] is Map<*, *>)) stack(step, compound) else stacks(step, value)
        }
    }
}
