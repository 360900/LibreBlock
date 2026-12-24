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

package org.libreblock.gui.rendering.entities.feature.text.name

import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.observer.DataObserver
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.camera.target.targets.EntityTarget
import org.libreblock.data.container.creative.CreativeTestUtil
import org.libreblock.data.direction.Directions
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.player.RemotePlayerEntity
import org.libreblock.data.entities.entities.player.additional.PlayerAdditional
import org.libreblock.data.language.lang.LanguageFile
import org.libreblock.data.registries.effects.attributes.MinecraftAttributes
import org.libreblock.data.registries.identified.Namespaces
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.scoreboard.NameTagVisibilities
import org.libreblock.data.scoreboard.ScoreboardObjective
import org.libreblock.data.scoreboard.ScoreboardPositions
import org.libreblock.data.scoreboard.ScoreboardScore
import org.libreblock.data.scoreboard.team.Team
import org.libreblock.data.scoreboard.team.TeamFormatting
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.gui.rendering.camera.view.person.ThirdPersonView
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil
import org.libreblock.gui.rendering.entities.renderer.DummyEntityRenderer
import org.libreblock.gui.rendering.entities.renderer.EntityRenderer
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNull
import org.testng.annotations.Test
import java.util.*

@Test(groups = ["entities", "rendering"])
class PlayerLabelTest {
    private class Scene {
        val render = EntityRendererTestUtil.create()
        val session = render.session
        val board = session.scoreboard
        val kills = ScoreboardObjective("kills", TextComponent("Kills"))
        private var id = 17

        init {
            session.registries.parent = CreativeTestUtil.vanilla
            render.profile.features.name.local = false
            render.profile.features.score.local = false
            session.language = LanguageFile("en_us", Namespaces.MINECRAFT, mutableMapOf("entity.minecraft.mannequin" to "Type", "entity.minecraft.mannequin.label" to "Label"))
        }

        fun player(name: String, listName: ChatComponent? = null): EntityRenderer<*> {
            val uuid = UUID(3L, id.toLong())
            val type = session.registries.entityType[RemotePlayerEntity.identifier]!!
            session.tabList.uuid[uuid] = PlayerAdditional(name, displayName = listName)
            val player = RemotePlayerEntity.build(session, type, EntityData(session), Vec3d.EMPTY, EntityRotation.EMPTY, uuid)!!
            player.init()
            session.world.entities.add(id++, uuid, player)
            return DummyEntityRenderer(render, player)
        }

        fun mannequin(name: ChatComponent? = null, visible: Boolean = false): EntityRenderer<*> {
            val uuid = UUID(0x1234ABCDL, id.toLong())
            val entity = session.registries.entityType[minecraft("mannequin")]!!.build(session, Vec3d.EMPTY, EntityRotation.EMPTY, null, uuid)!!
            entity.init()
            session.world.entities.add(id++, uuid, entity)
            entity.data[Entity.CUSTOM_NAME_DATA] = name
            entity.data[Entity.CUSTOM_NAME_VISIBLE_DATA] = visible
            return DummyEntityRenderer(render, entity)
        }

        fun team(member: String, visibility: NameTagVisibilities = NameTagVisibilities.ALWAYS) = Team(
            "reds",
            TeamFormatting(TextComponent("Reds"), TextComponent("[R] "), TextComponent("!"), ChatColors.RED.rgb()),
        ).apply {
            this.visibility.name = visibility
            board.teams[name] = this
            board.join(this, member)
        }

        fun score(name: String, value: Int = 7) {
            board.positions[ScoreboardPositions.BELOW_NAME] = kills
            kills.scores[name] = ScoreboardScore(null, value, TextComponent("Stored"))
        }

        fun target(renderer: EntityRenderer<*>) = session.camera.target::target.forceSet(DataObserver(EntityTarget(Vec3d.EMPTY, 2.0, Directions.DOWN, renderer.entity)))

        fun thirdPerson() = render.context.camera.view::view.forceSet(DataObserver(ThirdPersonView(render.context.camera, true)))
    }

    private fun EntityRenderer<*>.lines(name: String?, below: String?) {
        this.name.extract()
        assertEquals(this.name.text?.message, name)
        assertEquals(score.text?.message, below)
    }

    fun `profile name instead of list and custom name`() = with(Scene()) {
        val ann = player("Ann", TextComponent("Queen"))
        ann.entity.data[Entity.CUSTOM_NAME_DATA] = TextComponent("Bob")
        ann.lines("Ann", null)
        assertNull(ann.name.text!!.getTextAt(1).color)
    }

    fun `team decorates the profile name`() = with(Scene()) {
        val ann = player("Ann", TextComponent("Queen"))
        ann.entity.data[Entity.CUSTOM_NAME_DATA] = TextComponent("Bob")
        team("Ann")
        ann.lines("[R] Ann!", null)
        for (i in 1..8) assertEquals(ann.name.text!!.getTextAt(i).color, ChatColors.RED)
    }

    fun `team lookup is case sensitive`() = with(Scene()) {
        val ann = player("Ann")
        team("ann")
        ann.lines("Ann", null)
    }

    fun `a changed list entry leaves the name of the entity`() = with(Scene()) {
        val ann = player("Ann")
        session.tabList.uuid[ann.entity.uuid!!] = PlayerAdditional("Zoe", displayName = TextComponent("Queen"))
        ann.lines("Ann", null)
    }

    fun `distances of both lines`() = with(Scene()) {
        val ann = player("Ann")
        score("Ann")
        ann.distance2 = 64.0 * 64.0
        ann.lines(null, null)
        ann.distance2 = 63.99 * 63.99
        ann.lines("Ann", null)
        ann.distance2 = 9.99 * 9.99
        ann.lines("Ann", "7 Kills")
        kills.scores.clear()
        score("Someone")
        ann.lines("Ann", null)
    }

    fun `score line alone beyond the name distance`() = with(Scene()) {
        val ann = player("Ann")
        score("Ann")
        (ann.entity as RemotePlayerEntity).attributes.getOrCreate(MinecraftAttributes.NAME_TAG_DISTANCE).base = 2.0
        ann.distance2 = 25.0
        ann.lines(null, "7 Kills")
    }

    fun `team does not decorate the score line`() = with(Scene()) {
        val ann = player("Ann", TextComponent("Queen"))
        team("Ann")
        score("Ann")
        ann.lines("[R] Ann!", "7 Kills")
        for (i in 1..7) assertNull(ann.score.text!!.getTextAt(i).color)
    }

    fun `local player in third person`() = with(Scene()) {
        val player = session.player
        val renderer = DummyEntityRenderer(render, player)
        val name = player.additional.name
        session.camera.entity = player
        score(name)
        thirdPerson()
        renderer.lines(null, null)
        team(name)
        renderer.lines(null, null)
    }

    fun `another player as the camera`() = with(Scene()) {
        val ann = player("Ann")
        score("Ann")
        session.camera.entity = ann.entity
        thirdPerson()
        ann.lines(null, null)
        val team = team("Ann")
        ann.lines("[R] Ann!", "7 Kills")
        team.visibility.name = NameTagVisibilities.NEVER
        ann.lines(null, null)
    }

    fun `rider shows its name and the vehicle does not`() = with(Scene()) {
        val lower = player("Ann")
        val upper = player("Bob")
        lower.entity.attachment.passengers.add(upper.entity)
        upper.entity.attachment.vehicle = lower.entity
        lower.lines(null, null)
        upper.lines("Bob", null)
    }

    fun `mannequin under the crosshair`() = with(Scene()) {
        val plain = mannequin()
        target(plain)
        plain.lines(null, null)
        val guard = mannequin(TextComponent("Guard"))
        guard.lines(null, null)
        target(guard)
        guard.lines("Guard", "Label")
    }

    fun `mannequin with the visible flag`() = with(Scene()) {
        val plain = mannequin(visible = true)
        score(plain.entity.uuid.toString())
        plain.lines("Type", "Label")
    }

    fun `mannequin joins a team by its lowercase uuid`() = with(Scene()) {
        val guard = mannequin(TextComponent("Guard"), visible = true)
        team("00000000-1234-abcd-0000-000000000011".uppercase())
        guard.lines("Guard", "Label")
        team("00000000-1234-abcd-0000-000000000011")
        guard.lines("[R] Guard!", "Label")
    }

    fun `mannequin with an empty custom name`() = with(Scene()) {
        val guard = mannequin(TextComponent(""), visible = true)
        guard.lines("", "Label")
        team(guard.entity.uuid.toString())
        guard.lines("[R] !", "Label")
    }
}
