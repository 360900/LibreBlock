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

package org.libreblock.gui.rendering.gui.hud.elements.hotbar

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kmath.vec.vec3.i.Vec3i
import de.bixilon.kutil.observer.DataObserver
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.container.equipment.EquipmentSlots
import org.libreblock.data.container.stack.ItemComponents
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.entities.entities.player.local.ExperienceCondition
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.player.RemotePlayerEntity
import org.libreblock.data.entities.entities.player.additional.PlayerAdditional
import org.libreblock.data.entities.entities.player.local.HealthCondition
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.language.translate.Translator
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.KeybindContents
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.data.world.waypoint.WaypointManager
import org.libreblock.gui.rendering.camera.Camera
import org.libreblock.gui.rendering.camera.view.person.FirstPersonView
import org.libreblock.gui.rendering.font.manager.FontManager
import org.libreblock.gui.rendering.font.renderer.code.CodePointRenderer
import org.libreblock.gui.rendering.font.renderer.element.TextRenderProperties
import org.libreblock.gui.rendering.font.types.FontType
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.hud.HudSprites
import org.libreblock.gui.rendering.gui.hud.spec.HudSpec
import org.libreblock.gui.rendering.gui.mesh.DummyGuiVertexConsumer
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.CharVertexConsumer
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.gui.test.GuiRenderTestUtil
import org.libreblock.gui.rendering.gui.test.RecordingGuiConsumer
import org.libreblock.gui.rendering.gui.test.RedrawProbe
import org.libreblock.gui.rendering.models.loader.ModelLoader
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTexture
import org.libreblock.gui.rendering.system.dummy.texture.DummyTexture
import org.libreblock.gui.rendering.tint.TintManager
import org.libreblock.gui.rendering.util.mesh.uv.array.PackedUVArray
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.protocol.network.session.play.tick.TickTimer
import org.libreblock.protocol.packets.s2c.play.world.WaypointS2CP
import org.libreblock.test.testEntryGamemode
import org.libreblock.test.testGamemode
import org.libreblock.util.MonotonicClock
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.util.UUID

/** Locator bar camera fallback and snapped waypoint target interpolation. */
@Test(groups = ["gui", "hud"])
class HotbarLocatorTest {

    private data class Quad(val x: Float, val y: Float, val width: Float, val height: Float)

    private class Recorder : DummyGuiVertexConsumer() {
        val quads = ArrayList<Quad>()
        val chars = StringBuilder()

        override fun addQuad(startX: Float, startY: Float, endX: Float, endY: Float, texture: ShaderTexture, uvStartX: Float, uvStartY: Float, uvEndX: Float, uvEndY: Float, tint: RGBAColor, options: GUIVertexOptions?) {
            quads += Quad(startX, startY, endX - startX, endY - startY)
        }

        override fun addChar(start: Vec2f, end: Vec2f, texture: ShaderTexture, uvStart: Vec2f, uvEnd: Vec2f, topShift: Float, bottomShift: Float, tint: RGBAColor, options: GUIVertexOptions?) {
            chars.append(uvStart.x.toInt().toChar())
        }
    }

    private class SizingRecorder(private val recorder: Recorder) : GuiVertexConsumer by recorder {
        override fun ensureSize(primitives: Int) = Unit

        override fun addQuad(positions: FloatArray, uv: PackedUVArray, texture: ShaderTexture, tint: RGBAColor, options: GUIVertexOptions?, glintUV: FloatArray?) = Unit
    }

    private fun encodedFont(): FontManager {
        val texture = DummyTexture()
        return FontManager(object : FontType {
            private val glyphs = HashMap<Int, CodePointRenderer>()

            override fun get(codePoint: Int): CodePointRenderer = glyphs.getOrPut(codePoint) {
                object : CodePointRenderer {
                    override val advance = 5.0f
                    override val quadWidth = 5.0f
                    override val quadHeight = 8.0f
                    override val topOffset = 0.0f

                    override fun render(position: Vec2f, properties: TextRenderProperties, color: RGBAColor, shadow: RGBAColor?, bold: Boolean, italic: Boolean, scale: Float, consumer: CharVertexConsumer, options: GUIVertexOptions?) {
                        consumer.addChar(position, Vec2f(position.x + quadWidth, position.y + quadHeight), texture, Vec2f(codePoint.toFloat(), 0.0f), Vec2f(codePoint + 1.0f, 1.0f), 0.0f, 0.0f, color, options)
                    }
                }
            }
        })
    }

    private fun writtenBook(session: PlaySession, title: String): ItemStack {
        val components = ItemComponents(added = mapOf(minecraft("written_book_content") to mapOf(
            "title" to mapOf("raw" to title),
            "author" to "Tester",
            "generation" to 0,
            "pages" to emptyList<Any>(),
        )))
        return ItemStack(session.registries.item[minecraft("written_book")]!!, 1, components = components)
    }

    private fun renderer(session: PlaySession): Pair<GUIRenderer, HotbarElement> {
        val renderer = GuiRenderTestUtil.create(Vec2f(960.0f, 512.0f))
        renderer.context.session = session
        renderer.context::models.forceSet(ModelLoader(renderer.context))
        // items of the shared registries can carry a model another test loaded, which draws with the tints
        renderer.context::tints.forceSet(TintManager(renderer.context))
        renderer.context.camera = Camera(renderer.context)
        HudSprites.register(renderer.atlas)
        renderer.atlas.load()
        return Pair(renderer, HotbarElement(renderer))
    }

    private fun spawn(session: PlaySession, name: String, uuid: UUID, previous: Vec3d, current: Vec3d): Entity {
        val entity = session.registries.entityType[minecraft(name)]!!.build(session, current, EntityRotation.EMPTY, null, uuid)!!
        entity.init()
        entity.physics.setOld(previous, EntityRotation.EMPTY)
        entity.renderInfo.tick()
        session.world.entities.add(null, uuid, entity)
        return entity
    }

    private fun render(hotbar: HotbarElement): List<Quad> {
        hotbar.tick()
        val recorder = Recorder()
        hotbar.forceRender(Vec2f.EMPTY, recorder, null)
        return recorder.quads
    }

    private fun assertLocator(quads: List<Quad>, data: WaypointS2CP.Data.Position, zombie: Entity, eye: Vec3d, partial: Float) {
        val target = HudSpec.positionTarget(data.position, zombie.physics.position, zombie.renderInfo.previousPosition, partial, zombie.eyeHeight)
        assertEquals(target.x, 10.0 + 2.0 * partial.toDouble(), 1.0e-6)
        assertEquals(target.y, 64.0 + zombie.eyeHeight, 1.0e-6)
        assertEquals(target.z, 11.0, 1.0e-6)

        val angle = HudSpec.yawAngle(HudSpec.waypointAngle(eye.x - target.x, eye.z - target.z), 0.0f)
        val dotX = HudSpec.locatorDotX(960, angle)
        val top = HudSpec.contextualBarY(512)
        val dot = quads.single { it.width == 9.0f && it.height == 9.0f }
        assertEquals(dot.x, dotX.toFloat())
        assertEquals(dot.y, (top - 2).toFloat())
        val arrow = quads.single { it.width == 7.0f && it.height == 5.0f }
        assertEquals(arrow.x, (dotX + 1).toFloat())
        assertEquals(arrow.y, (top - 6).toFloat())
    }

    private fun withTimer(timer: TickTimer, residual: Float, block: () -> Unit) {
        val paused = timer.paused
        val frozen = timer.frozen
        MonotonicClock.freeze()
        try {
            timer.paused = false
            timer.frozen = false
            val millis = TickTimer.millis()
            timer.advance(millis - 1L, TickTimer.BASE)
            timer.advance(millis, 1.0f / (1.0f + residual - timer.residual))
            timer.advance(millis, TickTimer.BASE)
            assertEquals(timer.residual, residual, 1.0E-5f)
            block()
        } finally {
            MonotonicClock.unfreeze()
            timer.frozen = frozen
            timer.paused = paused
        }
    }

    fun `selected item name resets when the hover name of the same item changes`() {
        val session = createSession()
        session.world.loaded = true
        val inventory = session.player.items.inventory
        inventory.setItem(36, writtenBook(session, "First Book"))
        inventory.setItem(37, writtenBook(session, "Second Book"))
        session.player.items.hotbar = 0
        val (renderer, hotbar) = renderer(session)
        renderer.context.font = encodedFont()
        val notificationTime = renderer.environment.profiles.gui.hud.notificationDisplayTime
        repeat(HudSpec.selectedNameTimer(notificationTime) + 1) { hotbar.tick() }
        session.player.items.hotbar = 1
        hotbar.tick()
        val recorder = Recorder()
        hotbar.forceRender(Vec2f.EMPTY, SizingRecorder(recorder), null)
        assertEquals(recorder.chars.toString(), "Second Book")
    }

    fun `selected item name follows a rebound key`() {
        val session = createSession()
        session.world.loaded = true
        val components = ItemComponents(added = mapOf(minecraft("custom_name") to mapOf("keybind" to "key.jump")))
        session.player.items.inventory.setItem(36, ItemStack(session.registries.item[minecraft("stone")]!!, 1, components = components))
        session.player.items.hotbar = 0
        val (renderer, hotbar) = renderer(session)
        renderer.context.font = encodedFont()
        renderer.context::profile.forceSet(session.profiles.rendering)
        renderer.context.textures.static.load(null)
        renderer.context.textures.static.upload(null)
        val resolver = KeybindContents.resolver
        try {
            var bound = "A"
            KeybindContents.resolver = { bound }
            hotbar.tick()
            val probe = RedrawProbe(hotbar).apply { settle() }
            probe.redraws("the selected item name with its key") { bound = "Space" }
            val recorder = Recorder()
            hotbar.forceRender(Vec2f.EMPTY, SizingRecorder(recorder), null)
            assertEquals(recorder.chars.toString(), "Space")
        } finally {
            KeybindContents.resolver = resolver
        }
    }

    fun `selected item name follows the language`() {
        val session = createSession()
        session.world.loaded = true
        fun language(name: String) = object : Translator {
            override fun template(key: ResourceLocation?) = name
            override fun translate(key: ResourceLocation?, parent: TextComponent?, restricted: Boolean, vararg data: Any?) = TextComponent(name)
        }
        session.language = language("Stone")
        session.player.items.inventory.setItem(36, ItemStack(session.registries.item[minecraft("stone")]!!, 1))
        session.player.items.hotbar = 0
        val (renderer, hotbar) = renderer(session)
        renderer.context.font = encodedFont()
        renderer.context::profile.forceSet(session.profiles.rendering)
        renderer.context.textures.static.load(null)
        renderer.context.textures.static.upload(null)
        hotbar.tick()
        val probe = RedrawProbe(hotbar).apply { settle() }
        probe.redraws("the selected item name in another language") { session.language = language("Stein") }
        val recorder = Recorder()
        hotbar.forceRender(Vec2f.EMPTY, SizingRecorder(recorder), null)
        assertEquals(recorder.chars.toString(), "Stein")
    }

    fun `selected item name stays centred on one line beyond the screen width`() {
        val session = createSession()
        session.world.loaded = true
        val inventory = session.player.items.inventory
        inventory.setItem(36, writtenBook(session, "f".repeat(200)))
        session.player.items.hotbar = 0
        val (renderer, hotbar) = renderer(session)
        renderer.context.font = encodedFont()
        hotbar.tick()
        val recorder = RecordingGuiConsumer()
        hotbar.forceRender(Vec2f.EMPTY, recorder, null)
        val y = HudSpec.selectedNameY(512, session.player.localGamemode.survival)
        assertEquals(recorder.chars.map { it.start }, List(200) { Vec2f(-20 + 5 * it, y) })
    }

    fun `the hot bar is drawn again only when something on it changed`() {
        val session = createSession()
        session.world.loaded = true
        session.player.testGamemode(Gamemodes.SURVIVAL)
        session.player.items.hotbar = 0
        val (_, hotbar) = renderer(session)
        fun drawn(): Boolean {
            hotbar.cacheUpToDate = true
            hotbar.drawAsync()
            return !hotbar.cacheUpToDate
        }
        assertTrue(drawn())
        assertFalse(drawn())
        session.player.items.hotbar = 3
        assertTrue(drawn())
        assertFalse(drawn())
        session.player.items.inventory.setItem(37, writtenBook(session, "Book"))
        assertTrue(drawn())
        assertFalse(drawn())
        session.player.healthCondition = HealthCondition(hp = 20.0f, hunger = 9, saturation = 5.0f)
        assertTrue(drawn())
        assertFalse(drawn())
        session.player.experienceCondition = ExperienceCondition(level = 7, bar = 0.5f)
        assertTrue(drawn())
        assertFalse(drawn())
    }

    fun `locator bar without camera entity draws only its background`() {
        val session = createSession()
        session.player.testGamemode(Gamemodes.CREATIVE)
        session.waypoints.track(WaypointManager.Waypoint("home", ResourceLocation("minecraft", "default"), null, WaypointS2CP.Data.Position(Vec3i(10, 64, 10))))
        val (_, hotbar) = renderer(session)
        session.camera::entity.forceSet(DataObserver<Entity?>(null))

        val quads = render(hotbar)
        val x = HudSpec.contextualBarX(960)
        val y = HudSpec.contextualBarY(512)
        assertEquals(quads.count { it.x == x.toFloat() && it.y == y.toFloat() && it.width == 182.0f && it.height == 5.0f }, 1)
        assertTrue(quads.none { it.width == 9.0f && it.height == 9.0f })
        assertTrue(quads.none { it.width == 7.0f && it.height == 5.0f })
    }

    fun `snapped waypoint target uses the frame game-time partial tick`() {
        val session = createSession()
        session.player.testGamemode(Gamemodes.CREATIVE)
        val (renderer, hotbar) = renderer(session)
        val uuid = UUID(1, 2)
        val zombie = spawn(session, "zombie", uuid, Vec3d(10.0, 64.0, 11.0), Vec3d(12.0, 64.0, 11.0))
        val data = WaypointS2CP.Data.Position(Vec3i(10, 64, 10))
        session.waypoints.track(WaypointManager.Waypoint(uuid, ResourceLocation("minecraft", "default"), null, data))

        val camera = renderer.context.camera
        val eye = Vec3d(10.5, 63.0, 8.0)
        val view = camera.view.view as FirstPersonView
        view.eyePosition = eye
        view.rotation = EntityRotation(0.0f, 0.0f)
        camera.ticker.tick(0.0f, 1.0f)
        camera.ticker.tick(0.0f, 1.0f)
        camera.matrix.updateFov()

        withTimer(TickTimer.GAME, 0.5f) {
            assertEquals(session.world.environment.partial, 0.5f, 1.0E-5f)
            assertLocator(render(hotbar), data, zombie, eye, 0.5f)

            session.world.ticks.state(20.0f, true)
            session.world.ticks.tick()
            assertLocator(render(hotbar), data, zombie, eye, 0.5f)

            TickTimer.GAME.frozen = true
            assertLocator(render(hotbar), data, zombie, eye, 1.0f)
        }
    }

    fun `snapped player target interpolates while the level is frozen`() {
        val session = createSession()
        session.player.testGamemode(Gamemodes.CREATIVE)
        val (renderer, hotbar) = renderer(session)
        val uuid = UUID(1, 3)
        val player = RemotePlayerEntity(session, session.registries.entityType[minecraft("player")]!!, EntityData(session), Vec3d(12.0, 64.0, 11.0), EntityRotation.EMPTY, PlayerAdditional("tracked"))
        player.init()
        player.physics.setOld(Vec3d(10.0, 64.0, 11.0), EntityRotation.EMPTY)
        player.renderInfo.tick()
        session.world.entities.add(null, uuid, player)
        val data = WaypointS2CP.Data.Position(Vec3i(10, 64, 10))
        session.waypoints.track(WaypointManager.Waypoint(uuid, ResourceLocation("minecraft", "default"), null, data))

        val camera = renderer.context.camera
        val eye = Vec3d(10.5, 63.0, 8.0)
        val view = camera.view.view as FirstPersonView
        view.eyePosition = eye
        view.rotation = EntityRotation(0.0f, 0.0f)
        camera.ticker.tick(0.0f, 1.0f)
        camera.ticker.tick(0.0f, 1.0f)
        camera.matrix.updateFov()

        withTimer(TickTimer.GAME, 0.5f) {
            session.world.ticks.state(20.0f, true)
            session.world.ticks.tick()
            TickTimer.GAME.frozen = true
            assertLocator(render(hotbar), data, player, eye, 0.5f)
        }
    }

    private fun renderLocalMode(entry: Gamemodes, local: Gamemodes): Recorder {
        val session = createSession()
        session.player.testEntryGamemode(entry)
        session.player.localGamemode = local
        session.player.experienceCondition = ExperienceCondition(level = 5, total = 100, bar = 0.5f)
        session.player.experienceDisplayStart = session.player.age
        session.waypoints.track(WaypointManager.Waypoint("home", ResourceLocation("minecraft", "default"), null, WaypointS2CP.Data.Position(Vec3i(10, 64, 10))))
        val (renderer, hotbar) = renderer(session)
        renderer.context.font = encodedFont()
        hotbar.tick()
        val recorder = Recorder()
        hotbar.forceRender(Vec2f.EMPTY, SizingRecorder(recorder), null)
        return recorder
    }

    fun `hud game mode switches follow the local game mode, not the player list entry`() {
        val y = HudSpec.contextualBarY(512).toFloat()
        val hearts = 512.0f - 39.0f

        val creative = renderLocalMode(Gamemodes.SURVIVAL, Gamemodes.CREATIVE)
        assertTrue(creative.quads.none { it.y == y && it.width == 91.0f })
        assertTrue(creative.quads.none { it.y == hearts && it.width == 9.0f && it.height == 9.0f })
        assertFalse(creative.chars.contains("gui.experience.level"))

        val survival = renderLocalMode(Gamemodes.CREATIVE, Gamemodes.ADVENTURE)
        assertEquals(survival.quads.count { it.y == y && it.width == 91.0f && it.height == 5.0f }, 1)
        assertTrue(survival.quads.any { it.y == hearts && it.width == 9.0f && it.height == 9.0f })
        assertTrue(survival.chars.contains("gui.experience.level"))
    }

    fun `a camera that is not a player draws no hotbar, health or food`() {
        val session = createSession()
        session.player.localGamemode = Gamemodes.SURVIVAL
        val (_, hotbar) = renderer(session)
        val hotbarY = HudSpec.hotbarY(512).toFloat()
        val hearts = 512.0f - 39.0f
        val player = render(hotbar)
        assertEquals(player.count { it.y == hotbarY && it.width == 182.0f && it.height == 22.0f }, 1)
        assertTrue(player.any { it.y == hearts && it.width == 9.0f && it.height == 9.0f })

        session.camera::entity.forceSet(DataObserver<Entity?>(spawn(session, "zombie", UUID(1, 4), Vec3d(1.0, 64.0, 1.0), Vec3d(1.0, 64.0, 1.0))))
        val zombie = render(hotbar)
        assertTrue(zombie.none { it.y == hotbarY && it.width == 182.0f && it.height == 22.0f })
        assertTrue(zombie.none { it.y == hearts && it.width == 9.0f && it.height == 9.0f })
    }

    fun `a camera that is not a player draws no mount health from the local player's vehicle`() {
        val session = createSession()
        session.player.localGamemode = Gamemodes.CREATIVE
        val (_, hotbar) = renderer(session)
        val hearts = 512.0f - 39.0f
        session.player.attachment.vehicle = spawn(session, "horse", UUID(1, 5), Vec3d(1.0, 64.0, 1.0), Vec3d(1.0, 64.0, 1.0))
        assertTrue(render(hotbar).any { it.y == hearts && it.width == 9.0f && it.height == 9.0f })

        session.camera::entity.forceSet(DataObserver<Entity?>(spawn(session, "zombie", UUID(1, 6), Vec3d(3.0, 64.0, 3.0), Vec3d(3.0, 64.0, 3.0))))
        assertTrue(render(hotbar).none { it.y == hearts && it.width == 9.0f && it.height == 9.0f })
    }

    private fun remotePlayer(session: PlaySession): RemotePlayerEntity {
        val player = RemotePlayerEntity(session, session.registries.entityType[minecraft("player")]!!, EntityData(session), Vec3d(3.0, 64.0, 3.0), EntityRotation.EMPTY, PlayerAdditional("camera"))
        player.init()
        session.world.entities.add(null, UUID(1, 7), player)
        player.heal(6.0f)
        return player
    }

    fun `a camera on another player shows its hotbar, hearts and food with the local experience`() {
        val session = createSession()
        session.player.localGamemode = Gamemodes.SURVIVAL
        session.player.healthCondition = HealthCondition(hp = 20.0f, hunger = 6)
        session.player.items.hotbar = 4
        session.player.experienceCondition = ExperienceCondition(level = 5, total = 100, bar = 0.5f)
        session.player.experienceDisplayStart = session.player.age
        val (renderer, hotbar) = renderer(session)
        renderer.context.font = encodedFont()
        val other = remotePlayer(session)
        other.equipment[EquipmentSlots.OFF_HAND] = writtenBook(session, "Other")
        session.camera::entity.forceSet(DataObserver<Entity?>(other))
        hotbar.tick()
        val recorder = Recorder()
        hotbar.forceRender(Vec2f.EMPTY, SizingRecorder(recorder), null)
        val quads = recorder.quads
        assertTrue(quads.any { it.x == HudSpec.selectionX(960, 0).toFloat() && it.width == 24.0f && it.height == 23.0f })
        assertTrue(quads.any { it.width == 29.0f && it.height == 24.0f }, "off hand plate")
        // ten containers and the hearts of 7 health, ten empty and ten full food icons
        val y = 512.0f - 39.0f
        assertEquals(quads.count { it.y == y && it.x < 480.0f && it.width == 9.0f && it.height == 9.0f }, 14)
        assertEquals(quads.count { it.x >= 480.0f && it.width == 9.0f && it.height == 9.0f }, 20)
        assertTrue(recorder.chars.contains("gui.experience.level"))
    }

    fun `a creative player sees only the hotbar of the camera player`() {
        val session = createSession()
        session.player.localGamemode = Gamemodes.CREATIVE
        val (_, hotbar) = renderer(session)
        session.camera::entity.forceSet(DataObserver<Entity?>(remotePlayer(session)))
        val quads = render(hotbar)
        assertEquals(quads.count { it.y == HudSpec.hotbarY(512).toFloat() && it.width == 182.0f && it.height == 22.0f }, 1)
        assertTrue(quads.none { it.width == 9.0f && it.height == 9.0f })
    }
}
