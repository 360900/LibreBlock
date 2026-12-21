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

package org.libreblock.data.container.types

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.animal.horse.AbstractHorse
import org.libreblock.data.entities.entities.animal.horse.CamelHusk
import org.libreblock.data.entities.entities.animal.horse.Donkey
import org.libreblock.data.entities.entities.animal.horse.Horse
import org.libreblock.data.entities.entities.animal.horse.Llama
import org.libreblock.data.entities.entities.animal.horse.Mule
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.scoreboard.team.Team
import org.libreblock.data.scoreboard.team.TeamFormatting
import org.libreblock.data.text.BaseComponent
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.events.click.CopyToClipboardClickEvent
import org.libreblock.data.text.events.click.OpenURLClickEvent
import org.libreblock.data.text.events.hover.EntityHoverEvent
import org.libreblock.data.text.formatting.FormattingCodes
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNull
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.net.URI
import java.util.UUID

/** The mount screen title test vectors of spec other/gaps-10, Part 5. */
@Test(groups = ["container"])
class MountTitleTest {

    private fun PlaySession.type(name: String) = registries.entityType[minecraft(name)]!!

    private fun PlaySession.translated(name: String) = language.forceTranslate(minecraft("entity.minecraft.$name")).message

    private fun <T : AbstractHorse> T.named(name: ChatComponent?): T = apply { data[Entity.CUSTOM_NAME_DATA] = name }

    private fun ChatComponent.texts(): List<TextComponent> = when (this) {
        is BaseComponent -> parts.flatMap { it.texts() }
        is TextComponent -> listOf(this)
        else -> emptyList()
    }

    fun `the type name without a custom name`() {
        val s = createSession()
        val horse = Horse(s, s.type("horse"), EntityData(s), Vec3d.EMPTY, EntityRotation.EMPTY)
        assertEquals(HorseMenu(s, 2, 0, horse).title!!.message, s.translated("horse"))
        val husk = CamelHusk(s, EntityType(minecraft("camel_husk"), null, 1.7f, 2.375f, factory = CamelHusk), EntityData(s), Vec3d.EMPTY, EntityRotation.EMPTY)
        assertEquals(MountMenu.title(s, husk).message, s.translated("camel_husk"))
    }

    fun `the custom name without its click event`() {
        val s = createSession()
        val donkey = Donkey(s, s.type("donkey"), EntityData(s), Vec3d.EMPTY, EntityRotation.EMPTY).named(TextComponent("Bob"))
        assertEquals(MountMenu.title(s, donkey).message, "Bob")

        val click = OpenURLClickEvent(URI("https://example.org").toURL())
        val name = TextComponent("Lu", clickEvent = click).apply { bold() }
        val llama = Llama(s, s.type("llama"), EntityData(s), Vec3d.EMPTY, EntityRotation.EMPTY).named(name)
        val title = MountMenu.title(s, llama).texts().single()
        assertEquals(title.message, "Lu")
        assertTrue(FormattingCodes.BOLD in title.formatting)
        assertNull(title.clickEvent)
        assertEquals(name.clickEvent, click)
    }

    fun `the click events of translatable arguments stay`() {
        val s = createSession()
        fun click(value: String) = """{"action":"copy_to_clipboard","value":"$value"}"""
        val json = """{"translate":"libreblock.test.mount","fallback":"%s by %s %s","clickEvent":${click("name")},"with":[{"text":"Lu","clickEvent":${click("argument")}},{"text":"Bo","bold":true},{"translate":"libreblock.test.inner","fallback":"(%s)","clickEvent":${click("outer")},"with":[{"text":"in","italic":true}]}],"extra":[{"text":"!","clickEvent":${click("sibling")}}]}"""
        val name = ChatComponent.of(json, s.languageView, restricted = true)
        val llama = Llama(s, s.type("llama"), EntityData(s), Vec3d.EMPTY, EntityRotation.EMPTY).named(name)
        val parts = MountMenu.title(s, llama).texts()
        assertEquals(parts.joinToString("") { it.message }, "Lu by Bo (in)!")
        assertEquals(parts.map { (it.clickEvent as? CopyToClipboardClickEvent)?.text }, listOf("argument", null, null, null, "outer", "outer", "outer", null))
        assertEquals(name.texts().map { (it.clickEvent as? CopyToClipboardClickEvent)?.text }, listOf("argument", "name", "name", "name", "outer", "outer", "outer", "sibling"))
    }

    fun `the team prefix suffix and colour`() {
        val s = createSession()
        val mule = Mule(s, s.type("mule"), EntityData(s), Vec3d.EMPTY, EntityRotation.EMPTY)
        val uuid = UUID(1, 2)
        s.world.entities.add(7, uuid, mule)
        val team = Team("a", TeamFormatting(TextComponent("a"), TextComponent("[A] "), TextComponent(" *", color = ChatColors.BLUE), ChatColors.RED.rgb()))
        s.scoreboard.teams["a"] = team
        s.scoreboard.join(team, uuid.toString())
        val parts = MountMenu.title(s, mule).texts()
        assertEquals(parts.joinToString("") { it.message }, "[A] ${s.translated("mule")} *")
        assertEquals(parts.map { it.color }, listOf(ChatColors.RED, ChatColors.RED, ChatColors.BLUE))
    }

    fun `the show_entity hover and the UUID insertion`() {
        val s = createSession()
        val horse = Horse(s, s.type("horse"), EntityData(s), Vec3d.EMPTY, EntityRotation.EMPTY)
        val uuid = UUID(3, 4)
        s.world.entities.add(8, uuid, horse)
        val team = Team("b", TeamFormatting(TextComponent("b"), TextComponent("[B] "), null, ChatColors.RED.rgb()))
        s.scoreboard.teams["b"] = team
        s.scoreboard.join(team, uuid.toString())
        val parts = MountMenu.title(s, horse).texts()
        assertEquals(parts.joinToString("") { it.message }, "[B] ${s.translated("horse")}")
        for (part in parts) {
            val hover = part.hoverEvent as EntityHoverEvent
            assertEquals(hover.uuid, uuid)
            assertEquals(hover.type, minecraft("horse"))
            assertEquals(hover.name?.message, s.translated("horse"))
            assertNull(hover.name!!.texts().single().color)
            assertEquals(part.insertion, uuid.toString())
        }
    }

    fun `the title is taken once`() {
        val s = createSession()
        val horse = Horse(s, s.type("horse"), EntityData(s), Vec3d.EMPTY, EntityRotation.EMPTY)
        val menu = HorseMenu(s, 2, 0, horse)
        horse.named(TextComponent("Later"))
        assertEquals(menu.title!!.message, s.translated("horse"))
    }
}
