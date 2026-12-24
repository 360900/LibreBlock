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

package org.libreblock.data.tutorial

import org.libreblock.config.options.GameOptionsManager
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import kotlin.math.abs

/** The tutorial of spec other/gaps-6 Part 5: one step instance for the whole run, ticked in every unpaused client tick with a level. */
class Tutorial(private val saved: () -> String, private val save: (String) -> Unit) {
    enum class Steps(val id: String) {
        MOVEMENT("movement"), FIND_TREE("find_tree"), PUNCH_TREE("punch_tree"), OPEN_INVENTORY("open_inventory"), CRAFT_PLANKS("craft_planks"), NONE("none");

        companion object {
            fun of(id: String) = entries.find { it.id == id } ?: NONE
        }
    }

    enum class Toasts { MOVE, LOOK, FIND_TREE, PUNCH_TREE, OPEN_INVENTORY, CRAFT_PLANKS }

    /** A shown tutorial toast. */
    interface Toast {
        var progress: Float
        fun hide()
    }

    /** Stands for a toast that went with its session. */
    private object Released : Toast {
        override var progress = 0.0f
        override fun hide() = Unit
    }

    /** What the steps read of the game and how they show toasts; the block and item arguments are the game's objects. */
    interface Host {
        val survival: Boolean
        val hasPlayer: Boolean
        fun inventoryHas(itemTag: ResourceLocation): Boolean
        fun mined(blockTag: ResourceLocation): Boolean
        fun crafted(itemTag: ResourceLocation): Boolean
        fun blockIn(block: Any, tag: ResourceLocation): Boolean
        fun itemIn(item: Any, tag: ResourceLocation): Boolean
        fun show(toast: Toasts): Toast
    }

    var host: Host? = null
    var step: Step? = null
        private set

    /** The session ended: the step goes on and still takes its toasts for shown, but holds nothing of the session. */
    @Synchronized
    fun detach() {
        host = null
        step?.release()
    }

    @Synchronized
    fun tick() {
        val host = host ?: return
        val step = step ?: return set(Steps.of(saved()), false)
        step.tick(host)
    }

    @Synchronized
    fun input(moved: Boolean) {
        (step as? Movement)?.input(moved)
    }

    @Synchronized
    fun mouse(dx: Double, dy: Double) {
        (step as? Movement)?.mouse(dx, dy)
    }

    @Synchronized
    fun look(block: Any?) {
        step?.look(host ?: return, block ?: return)
    }

    @Synchronized
    fun item(item: Any?) {
        step?.item(host ?: return, item ?: return)
    }

    @Synchronized
    fun breaking(block: Any?, progress: Float) {
        step?.breaking(host ?: return, block ?: return, progress)
    }

    @Synchronized
    fun openInventory() {
        step?.openInventory(host ?: return)
    }

    /** Changes the step: saves it, hides the old step's toasts and creates the new instance. */
    @Synchronized
    fun set(id: Steps, persist: Boolean = true) {
        step?.let { it.stopped = true; it.hideAll() }
        if (persist) save(id.id)
        step = when (id) {
            Steps.MOVEMENT -> Movement()
            Steps.FIND_TREE -> FindTree()
            Steps.PUNCH_TREE -> PunchTree()
            Steps.OPEN_INVENTORY -> OpenInventory()
            Steps.CRAFT_PLANKS -> CraftPlanks()
            Steps.NONE -> none
        }
    }

    abstract inner class Step {
        var waiting = 0
            protected set
        var stopped = false
        protected val toasts = HashMap<Toasts, Toast>()

        fun shown(kind: Toasts) = kind in toasts
        fun toast(kind: Toasts) = toasts[kind]

        protected fun add(host: Host, kind: Toasts) {
            if (stopped || kind in toasts) return
            toasts[kind] = host.show(kind)
        }

        protected fun hide(kind: Toasts) = toasts.remove(kind)?.hide()

        fun hideAll() {
            for (toast in toasts.values) toast.hide()
            toasts.clear()
        }

        fun release() = toasts.replaceAll { _, _ -> Released }

        abstract fun tick(host: Host)
        open fun look(host: Host, block: Any) = Unit
        open fun item(host: Host, item: Any) = Unit
        open fun breaking(host: Host, block: Any, progress: Float) = Unit
        open fun openInventory(host: Host) = Unit

        /** waiting + 1 and the survival test; false when the step ended. */
        protected fun count(host: Host): Boolean {
            waiting++
            if (host.survival) return true
            set(Steps.NONE)
            return false
        }
    }

    inner class Movement : Step() {
        var moved = 0
            private set
        var looked = 0
            private set
        var moveDone = -1
            private set
        var lookDone = -1
            private set
        private var moveMark = false
        private var lookMark = false

        fun input(moved: Boolean) {
            if (moved) moveMark = true
        }

        fun mouse(dx: Double, dy: Double) {
            if (abs(dx) > TURN || abs(dy) > TURN) lookMark = true
        }

        override fun tick(host: Host) {
            waiting++
            if (moveMark) moved++
            if (lookMark) looked++
            moveMark = false
            lookMark = false
            if (moveDone < 0 && moved > MOVES) {
                hide(Toasts.MOVE)
                moveDone = waiting
            }
            if (lookDone < 0 && looked > MOVES) {
                hide(Toasts.LOOK)
                lookDone = waiting
            }
            if (moveDone >= 0 && lookDone >= 0) set(if (host.survival) Steps.FIND_TREE else Steps.NONE)
            toast(Toasts.MOVE)?.progress = moved / MOVES.toFloat()
            toast(Toasts.LOOK)?.progress = looked / MOVES.toFloat()
            if (waiting < WAIT) return
            if (moveDone < 0 && !shown(Toasts.MOVE)) add(host, Toasts.MOVE)
            else if (moveDone >= 0 && waiting - moveDone >= GAP && lookDone < 0 && !shown(Toasts.LOOK)) add(host, Toasts.LOOK)
        }
    }

    private fun foundTree(host: Host) = host.inventoryHas(COMPLETES_FIND_TREE) || host.mined(COMPLETES_FIND_TREE)

    inner class FindTree : Step() {
        override fun tick(host: Host) {
            if (!count(host)) return
            if (waiting == 1 && host.hasPlayer && foundTree(host)) set(Steps.CRAFT_PLANKS)
            if (waiting >= FIND_TREE_DELAY && !shown(Toasts.FIND_TREE)) add(host, Toasts.FIND_TREE)
        }

        override fun look(host: Host, block: Any) {
            if (host.blockIn(block, COMPLETES_FIND_TREE)) set(Steps.PUNCH_TREE)
        }

        override fun item(host: Host, item: Any) {
            if (host.itemIn(item, COMPLETES_FIND_TREE)) set(Steps.CRAFT_PLANKS)
        }
    }

    inner class PunchTree : Step() {
        var resets = 0
            private set

        override fun tick(host: Host) {
            if (!count(host)) return
            if (waiting == 1 && host.hasPlayer && (host.inventoryHas(LOGS) || host.mined(COMPLETES_FIND_TREE))) set(Steps.CRAFT_PLANKS)
            if ((waiting >= PUNCH_TREE_DELAY || resets > RESETS) && !shown(Toasts.PUNCH_TREE)) add(host, Toasts.PUNCH_TREE)
        }

        override fun breaking(host: Host, block: Any, progress: Float) {
            val log = host.blockIn(block, LOGS)
            val toast = toast(Toasts.PUNCH_TREE)
            if (log && progress > 0.0f) {
                toast?.progress = progress
                if (progress >= 1.0f) set(Steps.OPEN_INVENTORY)
                return
            }
            if (toast != null) toast.progress = 0.0f else if (log) resets++
        }

        override fun item(host: Host, item: Any) {
            if (host.itemIn(item, LOGS)) set(Steps.CRAFT_PLANKS)
        }
    }

    inner class OpenInventory : Step() {
        override fun tick(host: Host) {
            if (!count(host)) return
            if (waiting >= OPEN_INVENTORY_DELAY && !shown(Toasts.OPEN_INVENTORY)) add(host, Toasts.OPEN_INVENTORY)
        }

        override fun openInventory(host: Host) = set(Steps.CRAFT_PLANKS)
    }

    inner class CraftPlanks : Step() {
        override fun tick(host: Host) {
            if (!count(host)) return
            if (waiting == 1 && host.hasPlayer && (host.inventoryHas(PLANKS) || host.crafted(PLANKS))) set(Steps.NONE)
            if (waiting >= CRAFT_PLANKS_DELAY && !shown(Toasts.CRAFT_PLANKS)) add(host, Toasts.CRAFT_PLANKS)
        }

        override fun item(host: Host, item: Any) {
            if (host.itemIn(item, PLANKS)) set(Steps.NONE)
        }
    }

    private val none = object : Step() {
        override fun tick(host: Host) = Unit
    }

    companion object {
        /** The instance of the run: it survives disconnects and later connections. */
        val instance by lazy { Tutorial({ GameOptionsManager.options.tutorialStep.value }) { GameOptionsManager.options.tutorialStep.set(it); GameOptionsManager.save() } }

        const val MOVES = 40
        const val WAIT = 100
        const val GAP = 20
        const val TURN = 0.01
        const val FIND_TREE_DELAY = 6000
        const val PUNCH_TREE_DELAY = 600
        const val OPEN_INVENTORY_DELAY = 600
        const val CRAFT_PLANKS_DELAY = 1200
        const val RESETS = 3
        val COMPLETES_FIND_TREE = minecraft("completes_find_tree_tutorial")
        val LOGS = minecraft("logs")
        val PLANKS = minecraft("planks")
    }
}
