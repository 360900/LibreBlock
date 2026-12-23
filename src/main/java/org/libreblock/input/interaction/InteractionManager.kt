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
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.entities.entities.player.Hands
import org.libreblock.data.entities.entities.swing.SwingTypes
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.input.interaction.breaking.BreakHandler
import org.libreblock.input.interaction.spectator.SpectatorMenuHandler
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
    val spectatorMenu = SpectatorMenuHandler(this)

    enum class Keys { ATTACK, USE, PICK, DROP, DROP_STACK, SWAP, SPECTATOR_HOTBAR }

    private val queue = ConcurrentLinkedQueue<Keys>()
    private val hotbarPresses = IntArray(9)
    private var spectatorPresses = 0
    @Volatile var attackDown = false
    @Volatile var useDown = false

    /** Set by the renderer: whether a screen or an overlay is open, the mouse is grabbed and Control is down. */
    var screen: () -> Boolean = { false }
    var overlay: () -> Boolean = { false }
    var mouseGrabbed: () -> Boolean = { true }
    var control: () -> Boolean = { false }
    /** Takes one pending press of the binding behind [Keys] (ui/controls statements 7 and 50 to 51). */
    var takePress: (Keys) -> Boolean = { false }
    /** Creative hotbar save or load for a hotbar key; true when it acted. */
    var saveOrLoad: (Int) -> Boolean = { false }
    var earlyScreenKeys: () -> Unit = {}
    var lateScreenKeys: () -> Unit = {}

    var missTime = 0

    fun init() {
        spectate.init()
        use.init()
        observePlayer()
        session.onPlayerChanged { observePlayer() }
    }

    private fun observePlayer() {
        session.player::localGamemode.observe(this) { session.player.abilities = it.rewrite(session.player.abilities).let { rewritten -> session.player.abilities.copy(infiniteMaterials = rewritten.infiniteMaterials, mayBuild = rewritten.mayBuild) } }
    }

    fun press(key: Keys) {
        queue += key
    }

    /** A hotbar key press, handled one per key per tick in key order (ui/controls statement 47). */
    fun pressHotbar(slot: Int) = synchronized(hotbarPresses) { hotbarPresses[slot]++ }

    fun tick(paused: Boolean = false) = synchronized(this) {
        use.tickDelay()
        val loaded = session.world.loaded
        if (loaded && !paused) hotbar.sync()
        if (loaded) camera.target.update()
        val screen = screen()
        if (screen) missTime = 10000
        if (!loaded || paused || screen || overlay()) return@synchronized
        handleKeys()
        if (missTime > 0) missTime--
    }

    private fun handleKeys() {
        earlyScreenKeys()
        for (slot in hotbarPresses.indices) if (takeHotbar(slot)) hotbar.key(slot)
        lateScreenKeys()
        val keys = ArrayList<Keys>()
        while (true) keys += queue.poll() ?: break
        for (key in BOUND) while (takePress(key)) keys += if (key == Keys.DROP && control()) Keys.DROP_STACK else key
        spectatorPresses += keys.count { it == Keys.SPECTATOR_HOTBAR }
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
            repeat(spectatorPresses) { spectatorMenu.spectatorKey() }
            spectatorPresses = 0
            if (useDown && use.delay == 0 && session.player.using == null) use.start()
        }
        attack.continueAttack(!screen() && !instant && attackDown && mouseGrabbed())
    }

    private fun takeHotbar(slot: Int) = synchronized(hotbarPresses) { (hotbarPresses[slot] > 0).also { if (it) hotbarPresses[slot]-- } }

    /** A screen opened while none was: stops breaking unless the empty screen was requested and drops pending presses except attack and use (ui/controls statements 9 and 68). */
    fun screenOpened(abort: Boolean = true) = synchronized(this) {
        if (abort) breaking.stop()
        queue.removeIf { it != Keys.ATTACK && it != Keys.USE }
        synchronized(hotbarPresses) { hotbarPresses.fill(0) }
        spectatorPresses = 0
    }

    fun swing(hand: Hands, animation: ResourceLocation, stack: ItemStack?) {
        val (type, duration) = InteractionComponents.animation(stack, animation)
        session.player.startSwing(hand, SwingTypes[type], duration)
    }

    fun punch() {
        session.connection.send(PunchC2SP())
    }

    private companion object {
        val BOUND = arrayOf(Keys.SWAP, Keys.DROP, Keys.ATTACK, Keys.USE, Keys.PICK, Keys.SPECTATOR_HOTBAR)
    }
}
