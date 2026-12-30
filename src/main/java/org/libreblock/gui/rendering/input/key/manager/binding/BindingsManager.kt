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

package org.libreblock.gui.rendering.input.key.manager.binding

import de.bixilon.kutil.collections.CollectionUtil.synchronizedMapOf
import de.bixilon.kutil.collections.map.SynchronizedMap
import de.bixilon.kutil.observer.ObserverOwner
import de.bixilon.kutil.observer.map.MapObserver.Companion.observeMap
import org.libreblock.config.key.InputKey
import org.libreblock.config.key.InputKey.Companion.toCode
import org.libreblock.config.key.KeyActions
import org.libreblock.config.key.KeyBinding
import org.libreblock.config.key.KeyCodes
import org.libreblock.config.options.GameOptionsManager
import org.libreblock.config.options.OptionKeys
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.gui.rendering.gui.input.ModifierKeys
import org.libreblock.gui.rendering.input.InputHandler
import org.libreblock.gui.rendering.input.key.manager.InputManager
import org.libreblock.gui.rendering.input.key.manager.binding.actions.KeyActionFilter.Companion.filter
import kotlin.time.TimeSource.Monotonic.ValueTimeMark

class BindingsManager(
    val input: InputManager,
) : ObserverOwner {
    override val heldObservers = ObserverOwner.holder()
    private val profile = input.context.environment.profiles.controls

    private val bindings: SynchronizedMap<ResourceLocation, KeyBindingState> = synchronizedMapOf()
    private val pressed: MutableSet<ResourceLocation> = mutableSetOf()
    private var releasedByScreen: MutableSet<ResourceLocation>? = null
    private val debugChords: MutableSet<ResourceLocation> = mutableSetOf()
    private var debugModifier: KeyCodes? = KeyCodes.KEY_F3
    /** Press bindings held back on their key's press because the key is the modifier of a longer combination, by binding; they act on its release. */
    private var deferred: MutableMap<ResourceLocation, KeyCodes>? = null
    /** Keys a combination used as its modifier since they were last pressed. */
    private var usedModifiers: MutableSet<KeyCodes>? = null
    /** Game action callbacks of key presses while the loading overlay was shown; they run once it ends. */
    private var overlayHeld: MutableList<Pair<KeyBindingState, Boolean>>? = null


    init {
        profile::bindings.observeMap(this) {
            for ((key, _) in it.removes) {
                val binding = bindings[key] ?: continue
                binding.binding = runtimeBinding(key, binding.default)
            }
            for ((key, value) in it.adds) { // a replaced entry is reported as removed and added
                val binding = bindings[key] ?: continue
                binding.binding = runtimeBinding(key, value)
            }
            if (it.removes.any { (key, _) -> key == DEBUG_MODIFIER } || it.adds.any { (key, _) -> key == DEBUG_MODIFIER }) updateDebugModifier()
        }
    }

    /** A runtime copy of a profile binding; a debug chord gets the current debug modifier and keeps its own Shift, Control, Alt or Super. */
    private fun runtimeBinding(name: ResourceLocation, binding: KeyBinding): KeyBinding {
        val runtime = KeyBinding(binding)
        if (name !in debugChords) return runtime
        val extra = binding.action[KeyActions.MODIFIER].orEmpty().filter { ModifierKeys.of(it) != null }
        runtime.action[KeyActions.MODIFIER] = linkedSetOf(debugModifier ?: KeyCodes.UNKNOWN).apply { addAll(extra) }
        return runtime
    }

    private fun keyOf(binding: KeyBinding?): KeyCodes? {
        val action = binding?.action?.entries?.firstOrNull { it.key != KeyActions.MODIFIER } ?: return null
        return action.value.firstOrNull()
    }

    fun debugModifierKey(): KeyCodes? = if (DEBUG_MODIFIER in profile.bindings) keyOf(profile.bindings[DEBUG_MODIFIER]) else KeyCodes.KEY_F3

    fun debugOverlayKey(): KeyCodes? = keyOf(profile.bindings[DEBUG_OVERLAY])

    fun isDebugModifierDown() = isDown(DEBUG_MODIFIER)

    fun isDebugModifierKey(code: KeyCodes) = debugModifierKey() == code

    private fun modifiersDown(name: ResourceLocation, keys: Set<KeyCodes>) =
        if (name in debugChords) isDebugModifierDown() && input.areModifiersDown(keys - setOfNotNull(debugModifier)) else input.areModifiersDown(keys)

    /** The debug chords an open screen holds back; they get the keys it does not take. */
    fun screenChords() = debugChords.filterTo(HashSet()) { bindings[it]?.binding?.ignoreConsumer == false }

    private fun updateDebugModifier() {
        debugModifier = debugModifierKey()
        for (name in debugChords) {
            val state = bindings[name] ?: continue
            state.binding = runtimeBinding(name, profile.bindings[name] ?: state.default)
        }
    }

    private fun trackDebugChord(name: ResourceLocation, default: KeyBinding) {
        if (name == DEBUG_MODIFIER || default.action[KeyActions.MODIFIER]?.contains(KeyCodes.KEY_F3) != true) return
        if (debugChords.add(name)) bindings[name]?.let { it.binding = runtimeBinding(name, profile.bindings[name] ?: default) }
    }

    fun isToggle(name: ResourceLocation) = when (name) {
        ATTACK -> profile.toggle.attack
        USE -> profile.toggle.use
        SNEAK -> profile.toggle.sneak
        SPRINT -> profile.toggle.sprint
        else -> false
    }

    private fun set(name: ResourceLocation, state: KeyBindingState, down: Boolean) {
        if ((name in pressed) == down) return
        if (down) pressed += name else pressed -= name
        for (callback in state.callback) {
            callback(down)
        }
    }

    /**
     * Releases the bindings when a screen opens; toggled toggle-capable bindings are marked to be restored when it closes
     */
    fun clear() {
        deferred?.clear()
        overlayHeld?.clear()
        val released = releasedByScreen ?: mutableSetOf<ResourceLocation>().also { releasedByScreen = it }
        for (name in TOGGLE_CAPABLE) {
            val state = bindings[name] ?: continue
            if (isToggle(name) && name in pressed) released += name
            set(name, state, false)
        }
        for ((name, pair) in bindings) {
            if (name in TOGGLE_CAPABLE) continue
            synchronized(pair) { pair.presses = 0 }
            val down = name in pressed
            if (!down || pair.pressed) {
                continue
            }

            // ToDo
            if (pair.binding.action[KeyActions.DOUBLE_PRESS] != null) {
                continue
            }
            if (pair.binding.action[KeyActions.STICKY] != null) {
                continue
            }


            for (callback in pair.callback) {
                callback(false)
            }
            pressed -= name
        }
    }

    private fun KeyBinding.keyboardKeys(): Set<KeyCodes>? {
        if (action.size != 1) return null
        val keys = action[KeyActions.CHANGE] ?: return null
        if (keys.isEmpty() || keys.any { InputKey.of(it).type != InputKey.Types.KEYBOARD || InputKey.of(it).isUnbound }) return null
        return keys
    }

    /**
     * Back to the game: restores marked toggles, then (not on macOS) re-reads held keyboard bindings that are not toggled
     */
    fun capture(resync: Boolean) {
        val released = releasedByScreen
        if (released != null) {
            for (name in TOGGLE_CAPABLE) {
                if (!released.remove(name) || name == USE || !isToggle(name)) continue
                val state = bindings[name] ?: continue
                if (state.binding.keyboardKeys() == null) continue
                set(name, state, true)
            }
        }
        if (!resync) return
        for ((name, state) in bindings.toMap()) {
            if (isToggle(name)) continue
            val keys = state.binding.keyboardKeys() ?: continue
            set(name, state, input.isKeyDown(*keys.toTypedArray()))
        }
    }

    private fun onKey(name: ResourceLocation, state: KeyBindingState, pressed: Boolean, code: KeyCodes, time: ValueTimeMark, repeat: Boolean) {
        val filterState = KeyBindingFilterState(pressed)

        val binding = state.binding

        if (binding.action.isEmpty()) return

        if (isToggle(name) && binding.action[KeyActions.CHANGE]?.contains(code) == true) {
            if (!pressed) return
            synchronized(state) { state.presses++ }
            set(name, state, name !in this.pressed)
            return
        }

        for ((action, keys) in binding.action) {
            if (action == KeyActions.MODIFIER && name in debugChords) continue
            val filter = action.filter()
            filter.check(filterState, keys, input, name, state, code, pressed, time)
        }
        if (!filterState.satisfied) return
        if (pressed && filterState.result) synchronized(state) { state.presses++ }

        val previous = name in this
        if (previous == filterState.result) {
            if (repeat && previous && (name == ATTACK || name == USE)) for (callback in state.callback) callback(true) // a key repeat counts as a press (ui/controls statement 8)
            return
        }

        // an F3 combination the running crash hold swallows is no debug action
        if (pressed && name in debugChords && !input.debugCrash.suppressing() && state.debugAction()) input.markDebugUsed()
        if (pressed && name != NARRATOR) binding.action[KeyActions.MODIFIER]?.let { markModifiersUsed(it) }
        notify(name, state, filterState.result)

        state.lastChange = time

        if (!filterState.store) return

        if (filterState.result) {
            this.pressed += name
        } else {
            this.pressed -= name
        }
    }

    private fun markModifiersUsed(keys: Set<KeyCodes>) {
        val used = usedModifiers ?: mutableSetOf<KeyCodes>().also { usedModifiers = it }
        for (key in keys) {
            used += key
            ModifierKeys.of(key)?.codes?.let { used += it }
        }
    }

    /** Whether [binding] only acts on pressing [code], besides its modifiers. */
    private fun isPressOnly(binding: KeyBinding, code: KeyCodes) = binding.action.keys.all { it == KeyActions.PRESS || it == KeyActions.MODIFIER } && binding.action[KeyActions.PRESS]?.contains(code) == true

    /** A press binding held back on press by a longer combination acts on the release of its key, unless a combination used that key as its modifier meanwhile. */
    private fun onDeferredRelease(name: ResourceLocation, state: KeyBindingState, code: KeyCodes, time: ValueTimeMark) {
        if (deferred?.get(name) != code) return
        deferred?.remove(name)
        if (usedModifiers?.contains(code) == true) return
        val modifiers = state.binding.action[KeyActions.MODIFIER]
        if (modifiers != null && !modifiersDown(name, modifiers)) return
        synchronized(state) { state.presses++ }
        notify(name, state, true)
        state.lastChange = time
    }

    /** Runs the callbacks of [state]; those of a game action wait while the loading overlay is shown. */
    private fun notify(name: ResourceLocation, state: KeyBindingState, down: Boolean) {
        if (input.context.overlayActive && !state.binding.ignoreConsumer && name !in debugChords && KeyActions.CHANGE !in state.binding.action) {
            (overlayHeld ?: mutableListOf<Pair<KeyBindingState, Boolean>>().also { overlayHeld = it }) += state to down
            return
        }
        for (callback in state.callback) {
            callback(down)
        }
    }

    /** Runs the callbacks held while the loading overlay was shown, once it ended. */
    fun runOverlayHeld() {
        val held = overlayHeld?.takeIf { it.isNotEmpty() } ?: return
        if (input.context.overlayActive) return
        val pending = held.toList()
        held.clear()
        for ((state, down) in pending) for (callback in state.callback) callback(down)
    }

    /** The key [name] matches for physical [code]: the narrator hotkey at its default uses the key the layout puts there, a rebound one stays physical (ui/controls). */
    private fun keyFor(name: ResourceLocation, state: KeyBindingState, code: KeyCodes, layoutKey: KeyCodes): KeyCodes {
        if (layoutKey == code || name !in LAYOUT_BINDINGS || state.binding.action != state.default.action) return code
        return layoutKey
    }

    /** Each repeated Escape closes a screen or pauses, like its press. */
    private fun repeats(name: ResourceLocation, state: KeyBindingState) = !state.binding.ignoreConsumer || state.binding.action[KeyActions.MODIFIER] != null || name == BACK

    /** Dispatches [code] to the bindings, restricted to [only] when given and leaving out [except]; [layoutKey] is the key the keyboard layout puts on [code]. */
    fun onKey(code: KeyCodes, pressed: Boolean, handler: InputHandler?, time: ValueTimeMark, repeat: Boolean = false, only: Set<ResourceLocation>? = null, except: Set<ResourceLocation> = emptySet(), layoutKey: KeyCodes = code) {
        val physical = code
        // Find all satisfied bindings that use this key and track their key counts
        // This part of the code is to make sure that combination keys take priority over single keys AND combination keys that include other combination keys.
        // It can have problems in a schenario if a third combination that has more keys but includes another combination exists. But who in their right name bother with that... 
        // This should technically include all possible use cases.
        val satisfiedBindings = mutableMapOf<ResourceLocation, Int>() // name -> total key count
        var maxKeyCount = 0
        
        // Track if the current key is part of a partially satisfied combination
        val partiallyMatchedBindings = mutableSetOf<ResourceLocation>()
        
        if (pressed && !repeat && only == null) {
            usedModifiers?.remove(code)
            deferred?.values?.removeAll { it == code }
        }
        if (pressed) {
            // Check which bindings are satisfied
            for ((name, state) in bindings) {
                if (only != null && name !in only || name in except) continue
                if (handler != null && !state.binding.ignoreConsumer) continue
                if (repeat && !repeats(name, state)) continue
                val code = keyFor(name, state, physical, layoutKey)
                
                val binding = state.binding
                val modifierKeys = binding.action[KeyActions.MODIFIER] ?: emptySet()
                
                // Check if the current key is a modifier key for this binding and if other modifier keys are pressed
                val modifier = modifierKeys.firstOrNull { it == code || ModifierKeys.of(it)?.codes?.contains(code) == true }
                if (modifier != null) {
                    val otherModifiers = modifierKeys - modifier
                    // This is for combination building, it ignores cases like if you press keys in different order than you set.
                    if (otherModifiers.isEmpty() || otherModifiers.any { input.isModifierDown(it) }) {
                        partiallyMatchedBindings += name
                    }
                }
                
                // Check if all modifier keys are currently pressed (if any); either side of a modifier key counts
                if (modifierKeys.isNotEmpty() && !modifiersDown(name, modifierKeys)) continue
                
                // Check if this binding uses the current key (in any action that's not MODIFIER)
                val usesCurrentKey = binding.action.entries.any { (action, keys) ->
                    action != KeyActions.MODIFIER && code in keys
                }
                
                if (usesCurrentKey) {
                    // Count total keys in this binding (modifiers + action keys)
                    val actionKeys = binding.action.entries
                        .filter { it.key != KeyActions.MODIFIER }
                        .flatMap { it.value }
                        .toSet()
                    val totalKeyCount = modifierKeys.size + actionKeys.size
                    
                    satisfiedBindings[name] = totalKeyCount
                    if (totalKeyCount > maxKeyCount && state.debugAction()) { // a chord that is no debug action leaves the key to its other bindings
                        maxKeyCount = totalKeyCount
                    }
                }
            }
        }
        
        val entries = bindings.entries
        // Shared F3 keys run every matching action in table order.
        val dispatch = if (satisfiedBindings.keys.count { it in DEBUG_COMBINATION_ORDER } > 1) {
            entries.sortedBy { (name, _) ->
                if (name in satisfiedBindings) DEBUG_COMBINATION_ORDER[name] ?: Int.MAX_VALUE else Int.MAX_VALUE
            }
        } else entries
        for ((name, state) in dispatch) {
            if (only != null && name !in only || name in except) continue
            if (pressed && name in debugChords && name !in satisfiedBindings) continue
            if (handler != null && !state.binding.ignoreConsumer) {
                continue
            }
            if (repeat && !repeats(name, state)) {
                continue
            }
            val code = keyFor(name, state, physical, layoutKey)
            
            // If there are satisfied bindings, only trigger those with the maximum key count
            if (pressed && satisfiedBindings.isNotEmpty()) {
                val keyCount = satisfiedBindings[name]
                
                if (keyCount != null) {
                    // This binding is satisfied, but skip if it's not the most specific; every matching F3 combination runs
                    if (keyCount < maxKeyCount && name !in debugChords) {
                        continue
                    }
                } else {
                    // This binding is not in satisfiedBindings, check if it uses the current key
                    val binding = state.binding
                    val usesCurrentKey = binding.action.entries.any { (action, keys) ->
                        action != KeyActions.MODIFIER && code in keys
                    }
                    
                    if (usesCurrentKey) {
                        continue
                    }
                }
            }
            
            // Skip satisfied bindings if the current key is being used in another combination; held bindings always follow their key (ui/controls statements 7 and 55, sprint on Control with the Control+B narrator hotkey).
            if (pressed && partiallyMatchedBindings.isNotEmpty() && name !in partiallyMatchedBindings && KeyActions.CHANGE !in state.binding.action) {
                val binding = state.binding
                val bindingModifiers = binding.action[KeyActions.MODIFIER] ?: emptySet()
                val usesCurrentKey = binding.action.values.any { code in it }
                
                if (usesCurrentKey) {
                    // Check if any partially matched binding has more keys than this one
                    val thisBindingKeyCount = bindingModifiers.size + binding.action.entries
                        .filter { it.key != KeyActions.MODIFIER }
                        .flatMap { it.value }
                        .toSet().size
                    
                    val anyLargerPartialMatch = partiallyMatchedBindings.any { partialName ->
                        val partialState = bindings[partialName] ?: return@any false
                        val partialBinding = partialState.binding
                        val partialModifiers = partialBinding.action[KeyActions.MODIFIER] ?: emptySet()
                        val partialActionKeys = partialBinding.action.entries
                            .filter { it.key != KeyActions.MODIFIER }
                            .flatMap { it.value }
                            .toSet()
                        val partialKeyCount = partialModifiers.size + partialActionKeys.size
                        partialKeyCount > thisBindingKeyCount
                    }
                    
                    if (anyLargerPartialMatch) {
                        if (name in satisfiedBindings && isPressOnly(binding, code)) (deferred ?: mutableMapOf<ResourceLocation, KeyCodes>().also { deferred = it })[name] = code
                        continue
                    }
                }
            }
            
            if (!pressed) onDeferredRelease(name, state, code, time)
            onKey(name, state, pressed, code, time, repeat)
        }
    }

    /** The binding of [name] in the profile: a copy of its [default] when it has none, with the key of the options file. */
    private fun profileBinding(name: ResourceLocation, default: KeyBinding): KeyBinding {
        val binding = profile.bindings.getOrPut(name) { KeyBinding(default) }
        if (GameOptionsManager.syncKey(name, binding, profile)) profile.storage?.invalidate()
        return binding
    }

    /** The profile took the values of another one: what is registered gets its bindings, which a new profile does not have yet. */
    internal fun useProfile() {
        for ((name, state) in bindings.toMap()) state.binding = runtimeBinding(name, profileBinding(name, state.default))
        updateDebugModifier()
    }

    /** [debugAction] tells whether a press with the debug modifier counts as a debug action. */
    fun register(name: ResourceLocation, default: KeyBinding, pressed: Boolean = false, debugAction: (() -> Boolean)? = null, callback: KeyBindingCallback) {
        val keyBinding = profileBinding(name, default)
        if (name == DEBUG_MODIFIER) updateDebugModifier() else trackDebugChord(name, default)
        val callbackPair = bindings.synchronizedGetOrPut(name) { KeyBindingState(runtimeBinding(name, keyBinding), default, pressed) }
        callbackPair.callback += callback
        debugAction?.let { callbackPair.debugAction = it }

        if (keyBinding.action.containsKey(KeyActions.STICKY) && pressed) {
            this.pressed += name
        }
    }

    fun registerCheck(vararg checks: Pair<ResourceLocation, KeyBinding>) {
        for ((name, binding) in checks) {
            val keyBinding = profileBinding(name, binding)
            if (name == DEBUG_MODIFIER) updateDebugModifier() else trackDebugChord(name, binding)
            bindings.synchronizedGetOrPut(name) { KeyBindingState(runtimeBinding(name, keyBinding), binding) }
        }
    }

    fun names(): Set<ResourceLocation> = bindings.keys.toSet()

    fun isRegistered(name: ResourceLocation) = name in bindings.keys

    fun removeAllExcept(keep: Set<ResourceLocation>) {
        for (name in bindings.keys.toList()) {
            if (name in keep) continue
            bindings.remove(name)
        }
    }

    fun count(): Int = bindings.size

    fun isDown(name: ResourceLocation): Boolean {
        return name in pressed
    }

    operator fun contains(name: ResourceLocation) = isDown(name)

    /** Takes one pending press of [name]; false when none is pending (ui/controls statement 7). */
    fun consumePress(name: ResourceLocation): Boolean {
        val state = bindings[name] ?: return false
        synchronized(state) {
            if (state.presses <= 0) return false
            state.presses--
            return true
        }
    }

    fun presses(name: ResourceLocation) = bindings[name]?.presses ?: 0

    fun unregister(name: ResourceLocation) {
        bindings.remove(name)
    }

    operator fun minusAssign(name: ResourceLocation) = unregister(name)

    /** The non-modifier key [name] is bound to. */
    fun key(name: ResourceLocation): KeyCodes? = keyOf(profile.bindings[name])

    /** The key of [name]: from its registered binding, else the key the options file sets for a binding the client lists without handling. */
    fun boundKey(name: ResourceLocation): KeyCodes? {
        if (name in bindings) return key(name)
        val options = GameOptionsManager.options
        val option = options.keys[OptionKeys.id(name) ?: return null] ?: return null
        return InputKey.parse(options.keyForBinding(option)).toCode()
    }

    /** Sets the toggle-capable bindings up without marking them for restore. */
    fun releaseToggles() {
        for (name in TOGGLE_CAPABLE) set(name, bindings[name] ?: continue, false)
    }

    companion object {
        val ATTACK = libreblock("attack")
        val USE = libreblock("use_item")
        val SNEAK = libreblock("move_sneak")
        val SPRINT = libreblock("move_sprint")
        private val TOGGLE_CAPABLE = arrayOf(ATTACK, USE, SNEAK, SPRINT)
        val BACK = libreblock("back")
        val DEBUG_OVERLAY = libreblock("toggle_debug_hud")
        val DEBUG_MODIFIER = libreblock("debug_modifier")
        val DEBUG_CRASH = libreblock("debug_crash")
        val DEBUG_CHART_PROFILER = libreblock("debug_chart_profiler")
        val DEBUG_CHART_FPS = libreblock("debug_chart_fps")
        val DEBUG_CHART_NETWORK = libreblock("debug_chart_network")
        val DEBUG_LIGHTMAP = libreblock("debug_lightmap")
        val DEBUG_ENVIRONMENT_ATTRIBUTES = libreblock("debug_environment_attributes")
        val DEBUG_OPTIONS = libreblock("debug_options")
        val SPECTATOR_OUTLINES = libreblock("spectator_outlines")
        val REPEAT_RECIPE_OR_TRADE = libreblock("repeat_recipe_or_trade")
        val NARRATOR = libreblock("narrator")

        // The options table lists the combinations in their action order; the crash hold is checked separately.
        private val DEBUG_COMBINATION_ORDER = OptionKeys.BINDINGS.entries
            .filter { (id, name) -> id.startsWith("key.debug.") && name != DEBUG_OVERLAY && name != DEBUG_MODIFIER && name != DEBUG_CRASH }
            .mapIndexed { index, (_, name) -> name to index }
            .toMap()

        /** Matched by the key the keyboard layout puts on the physical key while at their default */
        private val LAYOUT_BINDINGS = setOf(NARRATOR)
    }
}
