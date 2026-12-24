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

package org.libreblock.gui.rendering.entities.feature.text.name

import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.cast.CastUtil.unsafeCast
import de.bixilon.kutil.observer.DataObserver
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import de.bixilon.kutil.unsafe.UnsafeUtil.setUnsafeAccessible
import org.libreblock.camera.target.targets.EntityTarget
import org.libreblock.data.direction.Directions
import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.entities.Poses
import org.libreblock.data.entities.entities.display.TextDisplayEntity
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.animal.Pig
import org.libreblock.data.entities.entities.decoration.armorstand.ArmorStand
import org.libreblock.data.entities.entities.monster.Zombie
import org.libreblock.data.entities.entities.player.PlayerEntity
import org.libreblock.data.entities.entities.player.RemotePlayerEntity
import org.libreblock.data.entities.entities.vehicle.boat.Boat
import org.libreblock.data.language.lang.LanguageFile
import org.libreblock.data.registries.effects.attributes.MinecraftAttributes
import org.libreblock.data.registries.entities.EntityFactory
import org.libreblock.data.registries.identified.Namespaces
import org.libreblock.data.scoreboard.NameTagVisibilities
import org.libreblock.data.scoreboard.team.Team
import org.libreblock.data.scoreboard.team.TeamVisibility
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil.create
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil.setInvisible
import org.libreblock.gui.rendering.entities.feature.text.BillbaordTextTestUtil.assertEmpty
import org.libreblock.gui.rendering.entities.feature.text.BillbaordTextTestUtil.assertText
import org.libreblock.gui.rendering.entities.renderer.EntityDisplay
import org.libreblock.gui.rendering.entities.visibility.EntityLayer
import org.libreblock.gui.rendering.entities.visibility.EntityVisibilityLevels
import org.libreblock.test.testEntryGamemode
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNotEquals
import org.testng.Assert.assertSame
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.util.UUID

@Test(groups = ["entities", "rendering"])
class EntityNameFeatureTest {
    private val updateName = EntityNameFeature::class.java.getDeclaredMethod("updateName").apply { setUnsafeAccessible() }
    private val inRenderDistance = EntityNameFeature::class.java.getDeclaredMethod("isInRenderDistance").apply { setUnsafeAccessible() }

    private fun create(entity: EntityFactory<*>): EntityNameFeature {
        val renderer = create().create(entity)
        renderer::name.forceSet(null) // remove

        return EntityNameFeature(renderer)
    }

    private fun EntityNameFeature.customName(name: Any?) {
        renderer.entity.data[Entity.CUSTOM_NAME_DATA] = ChatComponent.of(name)
    }

    private fun EntityNameFeature.isNameVisible(visible: Boolean) {
        renderer.entity.data[Entity.CUSTOM_NAME_VISIBLE_DATA] = visible
    }

    private fun EntityNameFeature.isInvisible(invisible: Boolean) {
        renderer.entity.setInvisible(invisible)
    }

    private fun EntityNameFeature.setTeam(player: PlayerEntity, team: Team?) {
        val scoreboard = renderer.renderer.session.scoreboard
        scoreboard.getTeam(player.additional.name)?.let { scoreboard.leave(it, player.additional.name) }
        if (team == null) return
        scoreboard.teams[team.name] = team
        scoreboard.join(team, player.additional.name)
    }

    private fun EntityNameFeature.cameraTeam(same: Boolean) {
        val team = if (same) renderer.entity.unsafeCast<PlayerEntity>().team ?: throw IllegalArgumentException("Not in a team") else Team("other")
        setTeam(renderer.renderer.session.player, team)
    }

    private fun EntityNameFeature.team(invisibles: Boolean = true, name: NameTagVisibilities = NameTagVisibilities.ALWAYS) {
        val team = Team("own", visibility = TeamVisibility(invisibleTeam = invisibles, name = name))
        setTeam(renderer.entity.unsafeCast<PlayerEntity>(), team)
    }

    private fun EntityNameFeature.setTargeted(target: Boolean = true, distance: Double = 1.0) {
        val target = if (target) EntityTarget(Vec3d(0, 0, 0), distance, Directions.DOWN, renderer.entity) else null
        renderer.renderer.session.camera.target::target.forceSet(DataObserver(target))
    }

    private fun EntityNameFeature.updateName() {
        updateName.invoke(this)
    }


    fun `animal without name`() {
        val name = create(Pig)
        name.updateName()
        name.assertEmpty()
    }

    fun `animal with custom name set`() {
        val name = create(Pig)
        name.customName("Pepper")
        name.updateName()
        name.assertEmpty()
    }

    fun `correct animal name`() {
        val name = create(Pig)
        val text = TextComponent("Pepper:")
        name.isNameVisible(true)
        name.customName(text)
        name.updateName()
        assertSame(name.text, text)
    }

    fun `animal with custom name visible`() {
        val name = create(Pig)
        name.customName("Pepper")
        name.isNameVisible(true)
        name.updateName()
        name.assertText()
    }

    fun `targeted animal without custom name visible`() {
        val name = create(Pig)
        name.customName("Pepper")
        name.setTargeted()
        name.updateName()
        name.assertText()
    }

    fun `targeted animal with name visible`() {
        val name = create(Pig)
        name.customName("Pepper")
        name.isNameVisible(true)
        name.setTargeted()
        name.updateName()
        name.assertText()
    }

    fun `targeted but out of reach animal without custom name visible`() {
        val name = create(Pig)
        name.customName("Pepper")
        name.setTargeted(distance = 10.0)
        name.updateName()
        name.assertEmpty()
    }

    fun `remote player entity`() {
        val name = create(RemotePlayerEntity)
        name.updateName()
        name.assertText()
    }

    fun `remote player not using custom name`() {
        val name = create(RemotePlayerEntity)
        val text = TextComponent("Me")
        name.customName(text)
        name.updateName()
        assertNotEquals(name.text, text)
    }

    fun `remote player not using tab name`() {
        val name = create(RemotePlayerEntity)
        val additional = name.renderer.entity.unsafeCast<RemotePlayerEntity>().additional
        val text = TextComponent("Me")
        additional.displayName = text
        name.updateName()
        assertEquals(name.text?.message, additional.name)
    }

    fun `armor stand without name`() {
        val name = create(ArmorStand)
        name.updateName()
        name.assertEmpty()
    }

    fun `armor stand with custom name set`() {
        val name = create(ArmorStand)
        name.customName("Jonny")
        name.updateName()
        name.assertEmpty()
    }

    fun `targeted armor stand with custom name set`() {
        val name = create(ArmorStand)
        name.customName("Jonny")
        name.setTargeted(true)
        name.updateName()
        name.assertEmpty()
    }


    fun `armor stand with custom visible name set`() {
        val name = create(ArmorStand)
        name.customName("Jonny")
        name.isNameVisible(true)
        name.updateName()
        name.assertText()
    }

    fun `invisible armor stand with visible custom name set`() {
        val name = create(ArmorStand)
        name.customName("Jonny")
        name.isNameVisible(true)
        name.isInvisible(true)
        name.updateName()
        name.assertText()
    }

    fun `boat without name`() {
        val name = create(Boat)
        name.updateName()
        name.assertEmpty()
    }

    fun `boat with custom name`() {
        val name = create(Boat)
        name.customName("Titanic")
        name.updateName()
        name.assertEmpty()
    }

    fun `boat targeted and custom name set`() {
        val name = create(Boat)
        name.customName("Titanic")
        name.setTargeted(true) // TODO: a boat is somehow not targetable?
        name.updateName()
        //    name.assertEmpty()
    }

    fun `boat targeted and just custom name visible`() {
        val name = create(Boat)
        name.isNameVisible(true)
        name.setTargeted(true)
        name.updateName()
        // rendering/text 56-57 and entity-team-names 2: a missing type translation falls back to the key itself.
        assertEquals(name.text?.message, "libreblock:key")
    }

    fun `boat with custom visible name`() {
        val name = create(Boat)
        name.customName("Titanic")
        name.isNameVisible(true)
        name.updateName()
        name.assertText()
    }

    fun `zombie with custom name`() {
        val name = create(Zombie)
        name.customName("Notch")
        name.updateName()
        name.assertEmpty()
    }

    fun `zombie with visible name`() {
        val name = create(Zombie)
        name.isNameVisible(true)
        name.renderer.renderer.session.language = LanguageFile("abc", Namespaces.LIBREBLOCK, mutableMapOf("key" to "Zombie"))
        name.updateName()
        name.assertText()
    }

    fun `zombie with visible custom name`() {
        val name = create(Zombie)
        name.customName("Notch")
        name.isNameVisible(true)
        name.updateName()
        name.assertText()
    }

    fun `zombie with invisibility and custom name`() {
        val name = create(Zombie)
        name.customName("Notch")
        name.isNameVisible(true)
        name.isInvisible(true)
        name.updateName()
        name.assertEmpty()
    }

    fun `player with invisibility`() {
        val name = create(RemotePlayerEntity)
        name.isInvisible(true)
        name.updateName()
        name.assertEmpty()
    }

    fun `profile disabled`() {
        val name = create(Pig)
        name.renderer.renderer.profile.features.name.enabled = false
        name.customName("Pepper")
        name.isNameVisible(true)
        name.updateName()
        name.assertEmpty()
    }

    fun `camera not in team and always visible`() {
        val name = create(RemotePlayerEntity)
        name.team(name = NameTagVisibilities.ALWAYS)
        name.updateName()
        name.assertText()
    }

    fun `camera not in team and hide for other team`() {
        val name = create(RemotePlayerEntity)
        name.team(name = NameTagVisibilities.HIDE_FOR_ENEMIES)
        name.updateName()
        name.assertText()
    }

    fun `camera not in team and hide for own team`() {
        val name = create(RemotePlayerEntity)
        name.team(name = NameTagVisibilities.HIDE_FOR_MATES)
        name.updateName()
        name.assertText()
    }

    fun `camera not in team and never`() {
        val name = create(RemotePlayerEntity)
        name.team(name = NameTagVisibilities.NEVER)
        name.updateName()
        name.assertEmpty()
    }

    fun `camera different team and always visible`() {
        val name = create(RemotePlayerEntity)
        name.team(name = NameTagVisibilities.ALWAYS)
        name.cameraTeam(false)
        name.updateName()
        name.assertText()
    }

    fun `camera different team and hide for other team`() {
        val name = create(RemotePlayerEntity)
        name.team(name = NameTagVisibilities.HIDE_FOR_ENEMIES)
        name.cameraTeam(false)
        name.updateName()
        name.assertEmpty()
    }

    fun `camera different team and hide for own team`() {
        val name = create(RemotePlayerEntity)
        name.team(name = NameTagVisibilities.HIDE_FOR_MATES)
        name.cameraTeam(false)
        name.updateName()
        name.assertText()
    }

    fun `camera different team and never visible`() {
        val name = create(RemotePlayerEntity)
        name.team(name = NameTagVisibilities.NEVER)
        name.cameraTeam(false)
        name.updateName()
        name.assertEmpty()
    }

    fun `same team and always visible`() {
        val name = create(RemotePlayerEntity)
        name.team(name = NameTagVisibilities.ALWAYS)
        name.cameraTeam(true)
        name.updateName()
        name.assertText()
    }

    fun `same team and hide for other teams`() {
        val name = create(RemotePlayerEntity)
        name.team(name = NameTagVisibilities.HIDE_FOR_ENEMIES)
        name.cameraTeam(true)
        name.updateName()
        name.assertText()
    }

    fun `same team and hide for own team`() {
        val name = create(RemotePlayerEntity)
        name.team(name = NameTagVisibilities.HIDE_FOR_MATES)
        name.cameraTeam(true)
        name.updateName()
        name.assertEmpty()
    }

    fun `same team and hide for never visible`() {
        val name = create(RemotePlayerEntity)
        name.team(name = NameTagVisibilities.NEVER)
        name.cameraTeam(true)
        name.updateName()
        name.assertEmpty()
    }

    fun `same team and invisible`() {
        val name = create(RemotePlayerEntity)
        name.team(invisibles = true)
        name.cameraTeam(true)
        name.isInvisible(true)
        name.updateName()
        name.assertText()
    }

    fun `same team, hide for other teams and invisible`() {
        val name = create(RemotePlayerEntity)
        name.team(invisibles = true, name = NameTagVisibilities.HIDE_FOR_ENEMIES)
        name.cameraTeam(true)
        name.isInvisible(true)
        name.updateName()
        name.assertText()
    }

    fun `different team, hide for own team and invisible`() {
        val name = create(RemotePlayerEntity)
        name.team(name = NameTagVisibilities.HIDE_FOR_MATES)
        name.cameraTeam(false)
        name.isInvisible(true)
        name.updateName()
        name.assertEmpty()
    }

    fun `zombie on a team with never shows no name`() {
        val name = create(Zombie)
        name.customName("Bob")
        name.isNameVisible(true)
        val team = Team("own", visibility = TeamVisibility(name = NameTagVisibilities.NEVER))
        name.renderer.entity._uuid = UUID(2L, 2L)
        name.renderer.renderer.session.scoreboard.teams[team.name] = team
        name.renderer.renderer.session.scoreboard.join(team, name.renderer.entity.uuid.toString())
        name.updateName()
        name.assertEmpty()
    }

    fun `same team and invisible but invisible to mates`() {
        val name = create(RemotePlayerEntity)
        name.team(invisibles = false)
        name.cameraTeam(true)
        name.isInvisible(true)
        name.updateName()
        name.assertEmpty()
    }

    private fun EntityNameFeature.isInRenderDistance() = inRenderDistance.invoke(this) as Boolean

    private fun EntityNameFeature.distance(blocks: Double) {
        renderer.distance2 = blocks * blocks
    }

    private fun EntityNameFeature.sneaking() {
        renderer.entity.data[Entity.FLAGS_DATA] = 0x02
    }

    fun `player name below the default name tag distance`() {
        val name = create(RemotePlayerEntity)
        name.distance(63.9)
        name.updateName()
        name.assertText()
        assertTrue(name.isInRenderDistance())
    }

    fun `player name at the default name tag distance`() {
        val name = create(RemotePlayerEntity)
        name.distance(64.0)
        name.updateName()
        name.assertEmpty()
        assertFalse(name.isInRenderDistance())
    }

    fun `player name beyond the default name tag distance`() {
        val name = create(RemotePlayerEntity)
        name.distance(64.1)
        name.updateName()
        name.assertEmpty()
        assertFalse(name.isInRenderDistance())
    }

    fun `player name follows the name tag distance attribute`() {
        val name = create(RemotePlayerEntity)
        name.renderer.entity.unsafeCast<RemotePlayerEntity>().attributes.getOrCreate(MinecraftAttributes.NAME_TAG_DISTANCE, 100.0)
        name.distance(99.0)
        name.updateName()
        name.assertText()
        name.distance(101.0)
        name.updateName()
        name.assertEmpty()
    }

    fun `discrete player name below 32 blocks`() {
        val name = create(RemotePlayerEntity)
        name.sneaking()
        name.distance(31.9)
        name.updateName()
        name.assertText()
    }

    fun `discrete player name at 32 blocks`() {
        val name = create(RemotePlayerEntity)
        name.sneaking()
        name.distance(32.0)
        name.updateName()
        name.assertEmpty()
    }

    fun `non-living name tag distance is 64 blocks`() {
        val name = create(Boat)
        name.customName("Titanic")
        name.isNameVisible(true)
        name.distance(63.0)
        name.updateName()
        name.assertText()
        name.distance(65.0)
        name.updateName()
        name.assertEmpty()
    }

    private fun EntityNameFeature.assertSeeThrough() {
        assertFalse(discrete)
        // rendering/shaders-core 8.5: opaque world text draws after solid geometry and before the sky blit.
        assertSame(solid.layer, EntityLayer.OpaqueText)
        assertSame(faded.layer, EntityLayer.SeeThrough)
    }

    private fun EntityNameFeature.assertDiscrete() {
        assertTrue(discrete)
        assertSame(faded.layer, EntityLayer.Translucent)
    }

    fun `remote player with the sneak flag draws the depth-tested look`() {
        val name = create(RemotePlayerEntity)
        name.sneaking()
        name.distance(20.0)
        name.updateName()
        name.assertText()
        name.assertDiscrete()
    }

    fun `remote player in the crouch pose without the sneak flag draws the see-through look`() {
        val name = create(RemotePlayerEntity)
        name.renderer.entity.data[Entity.POSE_DATA] = Poses.SNEAKING
        name.updateName()
        name.assertText()
        name.assertSeeThrough()
    }

    fun `remote player with the sneak flag at 40 blocks shows no name`() {
        val name = create(RemotePlayerEntity)
        name.sneaking()
        name.distance(40.0)
        name.updateName()
        name.assertEmpty()
    }

    fun `zombie with a visible custom name draws the see-through look`() {
        val name = create(Zombie)
        name.customName("Bob")
        name.isNameVisible(true)
        name.updateName()
        name.assertText()
        name.assertSeeThrough()
    }

    fun `invisible armor stand with a visible custom name draws the see-through look`() {
        val name = create(ArmorStand)
        name.customName("Stand")
        name.isNameVisible(true)
        name.isInvisible(true)
        name.updateName()
        name.assertText()
        name.assertSeeThrough()
    }

    fun `spectator sees an invisible remote player in the see-through look`() {
        val name = create(RemotePlayerEntity)
        name.isInvisible(true)
        val session = name.renderer.renderer.session
        session.player.testEntryGamemode(Gamemodes.SPECTATOR)
        session.camera.entity = session.player
        name.updateName()
        name.assertText()
        name.assertSeeThrough()
    }

    fun `armor stand with the sneak flag has no 32-block gate`() {
        val name = create(ArmorStand)
        name.customName("Stand")
        name.isNameVisible(true)
        name.sneaking()
        name.distance(40.0)
        name.updateName()
        name.assertText()
        name.assertDiscrete()
    }

    fun `text display with the sneak flag has no 32-block gate`() {
        val name = create(TextDisplayEntity)
        name.customName("Sign")
        name.isNameVisible(true)
        name.sneaking()
        name.distance(40.0)
        name.updateName()
        name.assertText()
        name.assertDiscrete()
    }

    fun `text display without the sneak flag draws the see-through look`() {
        val name = create(TextDisplayEntity)
        name.customName("Sign")
        name.isNameVisible(true)
        name.updateName()
        name.assertText()
        name.assertSeeThrough()
    }

    fun `display entity without a render state shows no name`() {
        val renderer = create().create(TextDisplayEntity)
        renderer.entity.data[Entity.CUSTOM_NAME_DATA] = ChatComponent.of("Sign")
        renderer.entity.data[Entity.CUSTOM_NAME_VISIBLE_DATA] = true
        renderer.updateVisibility(EntityVisibilityLevels.VISIBLE)
        assertFalse(renderer.showsName)
        assertFalse(renderer.name.isVisible())
    }

    fun `captured name keeps its text and discrete flag`() {
        val name = create(Boat)
        name.capture(TextComponent("Flying"), true)
        name.customName("Other")
        name.isNameVisible(true)
        name.renderer.entity.data[Entity.FLAGS_DATA] = 0x00
        assertEquals(name.text?.message, "Flying")
        name.assertDiscrete()
    }

    fun `spawner display gates from its own position`() {
        val name = create(Zombie)
        name.customName("Bob")
        name.isNameVisible(true)
        name.distance(1.0)
        name.renderer.display = EntityDisplay().apply { position = Vec3d(1.0E6, 0.0, 0.0) }
        name.updateName()
        name.assertEmpty()
        name.renderer.display = null
        name.updateName()
        name.assertText()
    }

    // TODO: item frame
    // TODO: profile
}
