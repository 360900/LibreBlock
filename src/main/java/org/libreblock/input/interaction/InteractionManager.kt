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

package org.libreblock.input.interaction

import de.bixilon.kutil.observer.DataObserver.Companion.observe
import org.libreblock.camera.SessionCamera
import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.entities.entities.player.Hands
import org.libreblock.data.entities.entities.swing.SwingTypes
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.input.interaction.breaking.BreakHandler
import org.libreblock.input.interaction.use.UseHandler
import org.libreblock.protocol.packets.c2s.play.entity.player.PunchC2SP
import java.util.concurrent.ConcurrentLinkedQueue

/** The client's interaction tick (combat/interaction, Tick order). Keys are queued by the input and processed each tick. */
class InteractionManager(val camera: SessionCamera) {
    val session = camera.session
    val hotbar = HotbarHandler(this)
    val pick = ItemPickHandler(this)
    val attack = AttackHandler(this)
    val breaking = BreakHandler(this)
    val use = UseHandler(this)
    val spectate = SpectateHandler(this)

    enum class Keys { ATTACK, USE, PICK, DROP, DROP_STACK, SWAP }

    private val queue = ConcurrentLinkedQueue<Keys>()
    @Volatile var attackDown = false
    @Volatile var useDown = false

    /** Set by the renderer: whether a screen or an overlay is open, the mouse is grabbed and Control is down. */
    var screen: () -> Boolean = { false }
    var overlay: () -> Boolean = { false }
    var mouseGrabbed: () -> Boolean = { true }
    var control: () -> Boolean = { false }

    var missTime = 0

    fun init() {
        spectate.init()
        use.init()
        session.player.additional::gamemode.observe(this) { session.player.abilities = session.player.abilities.copy(infiniteMaterials = it == Gamemodes.CREATIVE, mayBuild = it.abilities.mayBuild) }
    }

    fun press(key: Keys) {
        queue += key
    }

    fun tick() = synchronized(this) {
        use.tickDelay()
        hotbar.sync()
        camera.target.update()
        val screen = screen()
        if (screen) missTime = 10000
        if (screen || overlay()) return@synchronized
        handleKeys()
        if (missTime > 0) missTime--
    }

    private fun handleKeys() {
        val keys = ArrayList<Keys>()
        while (true) keys += queue.poll() ?: break
        for (key in keys) when (key) {
            Keys.SWAP -> hotbar.swap()
            Keys.DROP -> hotbar.drop(false)
            Keys.DROP_STACK -> hotbar.drop(true)
            else -> Unit
        }
        val using = session.player.using != null
        if (using) use.checkRelease()
        var instant = false
        if (!using) {
            for (key in keys) if (key == Keys.ATTACK) instant = attack.start() or instant
            for (key in keys) if (key == Keys.USE) use.start()
            for (key in keys) if (key == Keys.PICK) pick.pick(control())
            if (useDown && use.delay == 0 && session.player.using == null) use.start()
        }
        attack.continueAttack(!screen() && !instant && attackDown && mouseGrabbed())
    }

    /** A screen opened while none was: stops breaking (block/client-prediction 17) and drops pending presses except attack and use (ui/controls statements 9 and 68). */
    fun screenOpened() = synchronized(this) {
        breaking.stop()
        queue.removeIf { it != Keys.ATTACK && it != Keys.USE }
    }

    fun swing(hand: Hands, animation: ResourceLocation, stack: ItemStack?) {
        val (type, duration) = InteractionComponents.animation(stack, animation)
        session.player.startSwing(hand, SwingTypes[type], duration)
        if (type != 0) session.player.swingHand(hand)
    }

    fun punch() {
        session.connection.send(PunchC2SP())
    }
}
