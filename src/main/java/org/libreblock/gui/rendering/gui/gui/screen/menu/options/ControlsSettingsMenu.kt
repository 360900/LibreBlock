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


package org.libreblock.gui.rendering.gui.gui.screen.menu.options

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.config.key.KeyActions
import org.libreblock.config.key.KeyBinding
import org.libreblock.config.key.KeyCodes
import org.libreblock.config.options.GameOptionsManager
import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.data.language.LanguageUtil.i18n
import org.libreblock.data.language.translate.Translator
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.gui.rendering.font.renderer.element.TextRenderProperties
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.Element
import org.libreblock.gui.rendering.gui.elements.HorizontalAlignments
import org.libreblock.gui.rendering.gui.elements.input.button.ButtonElement
import org.libreblock.gui.rendering.gui.elements.input.slider.SliderElement
import org.libreblock.gui.rendering.gui.elements.input.textbox.TextBoxElement
import org.libreblock.gui.rendering.gui.elements.layout.ScrollListElement
import org.libreblock.gui.rendering.gui.elements.text.TextElement
import org.libreblock.gui.rendering.gui.gui.EscapeHandler
import org.libreblock.gui.rendering.gui.gui.GUIBuilder
import org.libreblock.gui.rendering.gui.gui.LayoutedGUIElement
import org.libreblock.gui.rendering.gui.input.mouse.MouseActions
import org.libreblock.gui.rendering.gui.input.mouse.MouseButtons
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.input.key.KeyDisplayNames
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import org.libreblock.input.controls.KeyConflicts
import org.libreblock.input.controls.MouseTurn
import org.libreblock.input.controls.ScrollInput
import org.libreblock.util.MonotonicClock
import kotlin.math.roundToInt
import kotlin.reflect.KMutableProperty0

class ControlsSettingsMenu(guiRenderer: GUIRenderer) : OptionsScreenMenu(guiRenderer, PREFERRED_WIDTH), EscapeHandler {
    private val controlsProfile = guiRenderer.context.environment.profiles.controls
    private val listItems: MutableList<ListItem> = mutableListOf()
    private val keyBindingEntries: MutableList<KeyBindingEntry> = mutableListOf()
    private val list = ScrollListElement(guiRenderer, ENTRY_HEIGHT + ENTRY_Y_MARGIN)

    private var searchText: String = ""
    private val searchBar = TextBoxElement(guiRenderer, "", translate("libreblock:key.search"), maxLength = 50, onChangeCallback = { onSearchChanged() })

    private var editingEntry: KeyBindingEntry? = null
    private val pressedKeys = linkedSetOf<KeyCodes>()
    private var peakPressedKeys = listOf<KeyCodes>()

    init {
        buildKeyBindingEntries()
        list.items = listItems
        updateDuplicateStatus()
        this += TextElement(guiRenderer, "libreblock:key.title".i18n(), background = null, properties = TextRenderProperties(HorizontalAlignments.CENTER, scale = 2.0f))
        val mouse = controlsProfile.mouse
        add(
            SliderElement(guiRenderer, vanilla("options.sensitivity"), 0.0f, 1.0f, mouse.sensitivity.toFloat(), format = { sensitivityLabel(it.toDouble()) }) { mouse.sensitivity = it.toDouble() },
            SliderElement(guiRenderer, vanilla("options.mouseWheelSensitivity"), -200.0f, 100.0f, ScrollInput.wheelSlider(mouse.scrollSensitivity).toFloat(), format = { "${vanilla("options.mouseWheelSensitivity")}: ${ScrollInput.wheelLabel(ScrollInput.wheelSensitivity(it.roundToInt()))}" }) { mouse.scrollSensitivity = ScrollInput.wheelSensitivity(it.roundToInt()) },
        )
        val toggle = controlsProfile.toggle
        add(option("key.sneak", toggle::sneak, ::toggleLabel), option("key.sprint", toggle::sprint, ::toggleLabel))
        add(option("key.attack", toggle::attack, ::toggleLabel), option("key.use", toggle::use, ::toggleLabel))
        add(option("options.invertMouseX", mouse::invertX, ::onOff), option("options.invertMouseY", mouse::invertY, ::onOff))
        this += option("options.discrete_mouse_scroll", mouse::discreteScroll, ::onOff)
        this += searchBar
        this += list
        add(ButtonElement(guiRenderer, "libreblock:key.reset_all".i18n()) { resetAllBindings() }, ButtonElement(guiRenderer, "menu.options.done".i18n()) { guiRenderer.gui.pop() })
    }

    private fun vanilla(key: String) = vanillaLanguage(guiRenderer).forceTranslate(minecraft(key)).message

    private fun sensitivityLabel(value: Double): String {
        val percent = MouseTurn.sensitivityPercent(value)
        val label = vanilla("options.sensitivity")
        if (percent == null) return "$label: ${vanilla(if (value == 0.0) "options.sensitivity.min" else "options.sensitivity.max")}"
        return "$label: $percent%"
    }

    private fun toggleLabel(value: Boolean) = vanilla(if (value) "options.key.toggle" else "options.key.hold")
    private fun onOff(value: Boolean) = vanilla(if (value) "options.on" else "options.off")

    private fun option(caption: String, property: KMutableProperty0<Boolean>, label: (Boolean) -> String): ButtonElement {
        lateinit var button: ButtonElement
        button = ButtonElement(guiRenderer, "${vanilla(caption)}: ${label(property.get())}") {
            property.set(!property.get())
            button.textElement.text = "${vanilla(caption)}: ${label(property.get())}"
        }
        return button
    }

    private fun onSearchChanged() {
        searchText = searchBar.value
        updateFilteredItems()
    }
    
    private fun updateFilteredItems() {
        if (searchText.isBlank()) {
            list.items = listItems
            return
        }
        
        val query = searchText.lowercase()
        // Check if query is in quotes for key binding search
        val isKeySearch = query.startsWith("\"") && query.endsWith("\"") && query.length > 2
        val keyQuery = if (isKeySearch) query.substring(1, query.length - 1) else null
        
        val matchingEntries = keyBindingEntries.filter { entry ->
            val displayName = KeyBindingEntry.getDisplayName(entry.bindingName).lowercase()
            val bindingPath = entry.bindingName.path.lowercase()
            
            if (keyQuery != null) {
                // Search only key bindings when in quotes
                val keyDisplayText = KeyBindingEntry.getKeyDisplayText(entry.getCurrentBinding(), guiRenderer).lowercase()
                keyDisplayText.contains(keyQuery)
            } else {
                // Normal search by name and path only
                displayName.contains(query) || bindingPath.contains(query)
            }
        }.toSet()
        
        // Build filtered list including category headers that have matching entries
        val result = mutableListOf<ListItem>()
        var currentHeader: CategoryHeader? = null
        var headerHasMatches = false
        
        for (item in listItems) {
            when (item) {
                is CategoryHeader -> {
                    currentHeader = item
                    headerHasMatches = false
                }
                is KeyBindingEntry -> {
                    if (item in matchingEntries) {
                        if (currentHeader != null && !headerHasMatches) {
                            result += currentHeader
                            headerHasMatches = true
                        }
                        result += item
                    }
                }
            }
        }
        
        list.items = result
    }

    private fun buildKeyBindingEntries() {
        listItems.clear()
        keyBindingEntries.clear()
        
        // Build entries from the categorized list of default keybindings
        for ((category, bindings) in CATEGORIZED_KEYBINDINGS) {
            val header = CategoryHeader(guiRenderer, category)
            listItems += header
            for ((name, defaultBinding) in bindings) {
                val currentBinding = controlsProfile.bindings[name] ?: defaultBinding
                val entry = KeyBindingEntry(guiRenderer, name, currentBinding, defaultBinding, this)
                listItems += entry
                keyBindingEntries += entry
            }
        }
    }

    private fun resetAllBindings() {
        for (entry in keyBindingEntries) {
            val existingBinding = controlsProfile.bindings[entry.bindingName]
            if (existingBinding != null) {
                existingBinding.action.clear()
                for ((action, codes) in entry.defaultBinding.action) {
                    existingBinding.action[action] = codes.toCollection(linkedSetOf())
                }
                entry.updateBinding(existingBinding)
            } else {
                entry.updateBinding(entry.defaultBinding)
            }
            GameOptionsManager.keyChanged(entry.bindingName, entry.getCurrentBinding())
        }
        controlsProfile.storage?.invalidate()
        guiRenderer.context.input.bindings.clear()
        updateDuplicateStatus()
        cacheUpToDate = false
    }

    fun updateDuplicateStatus() {
        val conflicts = KeyConflicts.find(keyBindingEntries.map {
            val signature = KeyBindingEntry.getBindingSignature(it.getCurrentBinding())
            KeyConflicts.Entry(it, signature, signature.isNotEmpty(), signature == KeyBindingEntry.getBindingSignature(it.defaultBinding))
        })
        for (entry in keyBindingEntries) {
            entry.setDuplicateStatus(entry in conflicts)
        }
    }

    fun startEditing(entry: KeyBindingEntry) {
        editingEntry?.isEditing = false
        
        editingEntry = entry
        entry.isEditing = true
        pressedKeys.clear()
        peakPressedKeys = emptyList()
        cacheUpToDate = false
    }

    fun stopEditing(keys: List<KeyCodes>) {
        val entry = editingEntry ?: return
        entry.isEditing = false
        
        if (keys.isNotEmpty() && KeyCodes.KEY_ESCAPE !in keys) {
            val defaultAction = entry.defaultBinding.action.keys.firstOrNull() ?: KeyActions.CHANGE
            
            // Use LinkedHashSet to save and display controls same order as entered by player after the restart.
            val newAction: Map<KeyActions, Set<KeyCodes>> = if (keys.size == 1) {
                linkedMapOf(defaultAction to linkedSetOf(keys.first()))
            } else {
                linkedMapOf(
                    KeyActions.MODIFIER to keys.dropLast(1).toCollection(linkedSetOf()),
                    defaultAction to linkedSetOf(keys.last())
                )
            }
            
            val existingBinding = controlsProfile.bindings[entry.bindingName]
            if (existingBinding != null) {
                existingBinding.action.clear()
                for ((action, codes) in newAction) {
                    existingBinding.action[action] = codes.toCollection(linkedSetOf())
                }
                entry.updateBinding(existingBinding)
            } else {
                val newBinding = KeyBinding(newAction)
                controlsProfile.bindings[entry.bindingName] = newBinding
                entry.updateBinding(newBinding)
            }
            
            GameOptionsManager.keyChanged(entry.bindingName, entry.getCurrentBinding())
            controlsProfile.storage?.invalidate()
            guiRenderer.context.input.lastKeybindSelectionMs = MonotonicClock.millis
            guiRenderer.context.input.bindings.clear()
            updateDuplicateStatus()
        }
        
        editingEntry = null
        pressedKeys.clear()
        peakPressedKeys = emptyList()
        cacheUpToDate = false
    }


    override fun onMouseAction(position: Vec2f, button: MouseButtons, action: MouseActions, count: Int): Boolean {
        if (editingEntry == null || action != MouseActions.PRESS) return super.onMouseAction(position, button, action, count)
        stopEditing(listOf(MOUSE_KEYS[button] ?: return true))
        return true
    }

    /** Escape unbinds while a binding is selected (ui/controls statement 76), else closes the screen. */
    override fun onEscape() {
        if (editingEntry != null) return stopEditing(emptyList())
        guiRenderer.gui.pop()
    }

    override fun onKey(key: KeyCodes, type: KeyChangeTypes): Boolean {
        if (editingEntry == null) return super.onKey(key, type)
        if (key == KeyCodes.KEY_ESCAPE) return true
        when (type) {
            KeyChangeTypes.PRESS -> {
                pressedKeys += key
                if (pressedKeys.size > peakPressedKeys.size) peakPressedKeys = pressedKeys.toList()
                editingEntry?.updatePressedKeys(pressedKeys)
            }
            KeyChangeTypes.RELEASE -> if (pressedKeys.isNotEmpty()) {
                pressedKeys -= key
                if (pressedKeys.isEmpty()) stopEditing(peakPressedKeys) else editingEntry?.updatePressedKeys(pressedKeys)
            }
            else -> Unit
        }
        return true
    }

    sealed class ListItem(guiRenderer: GUIRenderer) : Element(guiRenderer)
    
    class CategoryHeader(
        guiRenderer: GUIRenderer,
        val categoryKey: String,
    ) : ListItem(guiRenderer) {
        private val textElement = TextElement(guiRenderer, getCategoryDisplayName(categoryKey), background = null, parent = this)

        init {
            size = Vec2f(0.0f, ENTRY_HEIGHT)
        }

        override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
            textElement.render(offset + (size - textElement.size) / 2, consumer, options)
        }

        override fun forceSilentApply() {
            textElement.silentApply()
        }
        
        override fun onChildChange(child: Element) {
            cacheUpToDate = false
        }
        
        companion object {
            fun getCategoryDisplayName(categoryKey: String): String {
                val translationKey = "libreblock:key.category.$categoryKey"
                val translated = IntegratedLanguage.LANGUAGE.forceTranslate(translationKey.i18n().translationKey).message
                return if (translated != translationKey) {
                    translated
                } else {
                    categoryKey.replace('_', ' ').replaceFirstChar { it.uppercase() }
                }
            }
        }
    }

    class KeyBindingEntry(
        guiRenderer: GUIRenderer,
        val bindingName: ResourceLocation,
        private var binding: KeyBinding,
        val defaultBinding: KeyBinding,
        private val menu: ControlsSettingsMenu,
    ) : ListItem(guiRenderer) {
        
        private val nameElement = TextElement(guiRenderer, getDisplayName(bindingName), background = null, parent = this)
        private val keyButton = ButtonElement(guiRenderer, getKeyDisplayText(binding, guiRenderer)) { 
            menu.startEditing(this) 
        }.apply { parent = this@KeyBindingEntry }
        
        var isEditing: Boolean = false
            set(value) {
                field = value
                updateKeyButtonText()
            }
        
        private var currentPressedKeys: Set<KeyCodes> = emptySet()
        private var isDuplicate: Boolean = false
        
        init {
            updateKeyButtonText()
            size = Vec2f(0.0f, ENTRY_HEIGHT)
        }
        
        fun getCurrentBinding(): KeyBinding = binding
        
        fun setDuplicateStatus(duplicate: Boolean) {
            if (isDuplicate != duplicate) {
                isDuplicate = duplicate
                updateKeyButtonText()
            }
        }
        
        fun updateBinding(newBinding: KeyBinding) {
            binding = newBinding
            updateKeyButtonText()
        }
        
        fun updatePressedKeys(keys: Set<KeyCodes>) {
            currentPressedKeys = keys
            if (isEditing) {
                keyButton.textElement.text = if (keys.isEmpty()) {
                    "> ??? <"
                } else {
                    "> ${keys.joinToString(" + ") { KeyDisplayNames.of(guiRenderer.context, it) }} <"
                }
            }
        }
        
        private fun updateKeyButtonText() {
            val displayText = if (isEditing) {
                if (currentPressedKeys.isEmpty()) {
                    "> ??? <"
                } else {
                    "> ${currentPressedKeys.joinToString(" + ") { KeyDisplayNames.of(guiRenderer.context, it) }} <"
                }
            } else {
                currentPressedKeys = emptySet()
                getKeyDisplayText(binding, guiRenderer)
            }
            
            // Apply red color if this binding has duplicate keys
            keyButton.textElement.text = if (isDuplicate && !isEditing) {
                TextComponent(displayText).color(ChatColors.RED)
            } else {
                displayText
            }
        }
        
        override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
            val entrySize = size
            val halfWidth = entrySize.x / 2
            
            // Render name on the left, button on the right
            nameElement.render(offset + Vec2f(4f, (entrySize.y - nameElement.size.y) / 2), consumer, options)
            keyButton.size = Vec2f(halfWidth - 8f, entrySize.y - 2f)
            keyButton.render(offset + Vec2f(halfWidth + 4f, 1f), consumer, options)
        }
        
        override fun forceSilentApply() {
            nameElement.silentApply()
            keyButton.silentApply()
            cacheUpToDate = false
        }

        override fun onChildChange(child: Element) {
            cacheUpToDate = false
        }
        
        override fun onMouseAction(position: Vec2f, button: MouseButtons, action: MouseActions, count: Int): Boolean {
            val halfWidth = size.x / 2
            if (position.x >= halfWidth) {
                val delta = Vec2f(position.x - halfWidth - 4f, position.y - 1f)
                return keyButton.onMouseAction(delta, button, action, count)
            }
            return true
        }
        
        override fun onMouseEnter(position: Vec2f, absolute: Vec2f): Boolean {
            val halfWidth = size.x / 2
            if (position.x >= halfWidth) {
                keyButton.onMouseEnter(Vec2f(position.x - halfWidth - 4f, position.y - 1f), absolute)
            }
            return true
        }
        
        override fun onMouseMove(position: Vec2f, absolute: Vec2f): Boolean {
            val halfWidth = size.x / 2
            if (position.x >= halfWidth) {
                keyButton.onMouseEnter(Vec2f(position.x - halfWidth - 4f, position.y - 1f), absolute)
            } else {
                keyButton.onMouseLeave()
            }
            return true
        }
        
        override fun onMouseLeave(): Boolean {
            keyButton.onMouseLeave()
            return true
        }
        
        override fun tick() {
            nameElement.tick()
            keyButton.tick()
        }
        
        companion object {
            fun getDisplayName(name: ResourceLocation): String {
                // Try to get translated name using the key.* pattern, fallback to formatted path if no translation found.
                val translationKey = "libreblock:key.${name.path}"
                val translated = IntegratedLanguage.LANGUAGE.forceTranslate(translationKey.i18n().translationKey).message
                return if (translated != translationKey) {
                    translated
                } else {
                    name.path.replace('_', ' ').replaceFirstChar { it.uppercase() }
                }
            }
            
            fun getKeyDisplayText(binding: KeyBinding, guiRenderer: GUIRenderer): String {
                val keys = mutableListOf<String>()
                
                for ((action, codes) in binding.action) {
                    for (code in codes) {
                        keys += KeyDisplayNames.of(guiRenderer.context, code)
                    }
                }
                
                return if (keys.isEmpty()) {
                    "NONE"
                } else {
                    keys.joinToString(" + ")
                }
            }
            
            fun getBindingSignature(binding: KeyBinding): String {
                val allKeys = mutableSetOf<KeyCodes>()
                for ((_, codes) in binding.action) {
                    allKeys.addAll(codes)
                }
                return allKeys.sortedBy { it.ordinal }.joinToString("+") { it.name }
            }
        }
    }

    companion object : GUIBuilder<LayoutedGUIElement<ControlsSettingsMenu>> {
        private const val PREFERRED_WIDTH = 310.0f

        private fun vanillaLanguage(guiRenderer: GUIRenderer): Translator = guiRenderer.context.session?.language ?: IntegratedLanguage.LANGUAGE
        private const val ENTRY_Y_MARGIN = 3.0f
        private const val ENTRY_HEIGHT = 22.0f
        private val MOUSE_KEYS = mapOf(
            MouseButtons.LEFT to KeyCodes.MOUSE_BUTTON_LEFT,
            MouseButtons.RIGHT to KeyCodes.MOUSE_BUTTON_RIGHT,
            MouseButtons.MIDDLE to KeyCodes.MOUSE_BUTTON_MIDDLE,
            MouseButtons.BUTTON_1 to KeyCodes.MOUSE_BUTTON_1,
            MouseButtons.BUTTON_2 to KeyCodes.MOUSE_BUTTON_2,
            MouseButtons.BUTTON_3 to KeyCodes.MOUSE_BUTTON_3,
            MouseButtons.BUTTON_4 to KeyCodes.MOUSE_BUTTON_4,
            MouseButtons.BUTTON_5 to KeyCodes.MOUSE_BUTTON_5,
            MouseButtons.BUTTON_6 to KeyCodes.MOUSE_BUTTON_6,
            MouseButtons.BUTTON_7 to KeyCodes.MOUSE_BUTTON_7,
            MouseButtons.BUTTON_8 to KeyCodes.MOUSE_BUTTON_8,
            MouseButtons.LAST to KeyCodes.MOUSE_BUTTON_LAST,
        )
        
        val CATEGORIZED_KEYBINDINGS: Map<String, Map<ResourceLocation, KeyBinding>> = linkedMapOf(
            // Movement category
            "movement" to linkedMapOf(
                libreblock("move_forward") to KeyBinding(KeyActions.CHANGE to setOf(KeyCodes.KEY_W)),
                libreblock("move_backwards") to KeyBinding(KeyActions.CHANGE to setOf(KeyCodes.KEY_S)),
                libreblock("move_left") to KeyBinding(KeyActions.CHANGE to setOf(KeyCodes.KEY_A)),
                libreblock("move_right") to KeyBinding(KeyActions.CHANGE to setOf(KeyCodes.KEY_D)),
                libreblock("move_jump") to KeyBinding(KeyActions.CHANGE to setOf(KeyCodes.KEY_SPACE)),
                libreblock("move_sneak") to KeyBinding(KeyActions.CHANGE to setOf(KeyCodes.KEY_LEFT_SHIFT)),
                libreblock("move_sprint") to KeyBinding(KeyActions.CHANGE to setOf(KeyCodes.KEY_LEFT_CONTROL)),
            ),
            
            // Gameplay category
            "gameplay" to linkedMapOf(
                libreblock("attack") to KeyBinding(KeyActions.CHANGE to setOf(KeyCodes.MOUSE_BUTTON_LEFT)),
                libreblock("use_item") to KeyBinding(KeyActions.CHANGE to setOf(KeyCodes.MOUSE_BUTTON_RIGHT)),
                libreblock("pick_item") to KeyBinding(KeyActions.PRESS to setOf(KeyCodes.MOUSE_BUTTON_MIDDLE)),
                libreblock("drop_item") to KeyBinding(KeyActions.PRESS to setOf(KeyCodes.KEY_Q)),
                libreblock("swap_items") to KeyBinding(KeyActions.PRESS to setOf(KeyCodes.KEY_F)),
                libreblock("local_inventory") to KeyBinding(KeyActions.PRESS to setOf(KeyCodes.KEY_E)),
                libreblock("advancements") to KeyBinding(KeyActions.PRESS to setOf(KeyCodes.KEY_L)),
                libreblock("stop_spectating") to KeyBinding(KeyActions.PRESS to setOf(KeyCodes.KEY_LEFT_SHIFT)),
                libreblock("spectator_hotbar") to KeyBinding(KeyActions.PRESS to setOf(KeyCodes.MOUSE_BUTTON_MIDDLE)),
            ),
            
            // Hotbar category
            "hotbar" to linkedMapOf(
                libreblock("hotbar_slot_1") to KeyBinding(KeyActions.PRESS to setOf(KeyCodes.KEY_1)),
                libreblock("hotbar_slot_2") to KeyBinding(KeyActions.PRESS to setOf(KeyCodes.KEY_2)),
                libreblock("hotbar_slot_3") to KeyBinding(KeyActions.PRESS to setOf(KeyCodes.KEY_3)),
                libreblock("hotbar_slot_4") to KeyBinding(KeyActions.PRESS to setOf(KeyCodes.KEY_4)),
                libreblock("hotbar_slot_5") to KeyBinding(KeyActions.PRESS to setOf(KeyCodes.KEY_5)),
                libreblock("hotbar_slot_6") to KeyBinding(KeyActions.PRESS to setOf(KeyCodes.KEY_6)),
                libreblock("hotbar_slot_7") to KeyBinding(KeyActions.PRESS to setOf(KeyCodes.KEY_7)),
                libreblock("hotbar_slot_8") to KeyBinding(KeyActions.PRESS to setOf(KeyCodes.KEY_8)),
                libreblock("hotbar_slot_9") to KeyBinding(KeyActions.PRESS to setOf(KeyCodes.KEY_9)),
            ),
            
            // Camera category
            "camera" to linkedMapOf(
                libreblock("zoom") to KeyBinding(KeyActions.CHANGE to setOf(KeyCodes.KEY_C)),
                libreblock("camera_third_person") to KeyBinding(KeyActions.PRESS to setOf(KeyCodes.KEY_F5)),
                libreblock("smooth_camera") to KeyBinding(),
                libreblock("toggle_spectator_shader_effects") to KeyBinding(KeyActions.RELEASE to setOf(KeyCodes.KEY_F4)),
            ),
            
            // Miscellaneous category
            "miscellaneous" to linkedMapOf(
                libreblock("take_screenshot") to KeyBinding(KeyActions.PRESS to setOf(KeyCodes.KEY_F2)),
                libreblock("toggle_fullscreen") to KeyBinding(KeyActions.PRESS to setOf(KeyCodes.KEY_F11)),
                libreblock("open_chat") to KeyBinding(KeyActions.PRESS to setOf(KeyCodes.KEY_T)),
                libreblock("open_command") to KeyBinding(KeyActions.PRESS to setOf(KeyCodes.KEY_SLASH)),
                libreblock("enable_hud") to KeyBinding(KeyActions.PRESS to setOf(KeyCodes.KEY_F1)),
                libreblock("quick_actions") to KeyBinding(KeyActions.PRESS to setOf(KeyCodes.KEY_G)),
            ),
            
            // Debug category
            "debug" to linkedMapOf(
                libreblock("debug_polygon") to KeyBinding(KeyActions.MODIFIER to setOf(KeyCodes.KEY_F4), KeyActions.PRESS to setOf(KeyCodes.KEY_P)),
                libreblock("cursor_mode") to KeyBinding(KeyActions.MODIFIER to setOf(KeyCodes.KEY_F4), KeyActions.PRESS to setOf(KeyCodes.KEY_M)),
                libreblock("pause_incoming") to KeyBinding(KeyActions.MODIFIER to setOf(KeyCodes.KEY_F4), KeyActions.PRESS to setOf(KeyCodes.KEY_I)),
                libreblock("pause_outgoing") to KeyBinding(KeyActions.MODIFIER to setOf(KeyCodes.KEY_F4), KeyActions.PRESS to setOf(KeyCodes.KEY_O)),
                libreblock("camera_debug_view") to KeyBinding(KeyActions.MODIFIER to setOf(KeyCodes.KEY_F4), KeyActions.PRESS to setOf(KeyCodes.KEY_V)),
                libreblock("toggle_hitboxes") to KeyBinding(KeyActions.MODIFIER to setOf(KeyCodes.KEY_F3), KeyActions.PRESS to setOf(KeyCodes.KEY_B)),
                libreblock("chunk_border") to KeyBinding(KeyActions.MODIFIER to setOf(KeyCodes.KEY_F3), KeyActions.PRESS to setOf(KeyCodes.KEY_G)),
                libreblock("clear_chunk_cache") to KeyBinding(KeyActions.MODIFIER to setOf(KeyCodes.KEY_F3), KeyActions.PRESS to setOf(KeyCodes.KEY_A)),
                libreblock("debug_clear_chat") to KeyBinding(KeyActions.MODIFIER to setOf(KeyCodes.KEY_F3), KeyActions.PRESS to setOf(KeyCodes.KEY_D)),
                libreblock("debug_copy_location") to KeyBinding(KeyActions.MODIFIER to setOf(KeyCodes.KEY_F3), KeyActions.PRESS to setOf(KeyCodes.KEY_C)),
                libreblock("debug_spectate") to KeyBinding(KeyActions.MODIFIER to setOf(KeyCodes.KEY_F3), KeyActions.PRESS to setOf(KeyCodes.KEY_N)),
                libreblock("debug_focus_pause") to KeyBinding(KeyActions.MODIFIER to setOf(KeyCodes.KEY_F3), KeyActions.PRESS to setOf(KeyCodes.KEY_P)),
                libreblock("fullbright") to KeyBinding(KeyActions.MODIFIER to setOf(KeyCodes.KEY_F4), KeyActions.PRESS to setOf(KeyCodes.KEY_C)),
                libreblock("switch_fun_effects") to KeyBinding(KeyActions.MODIFIER to setOf(KeyCodes.KEY_F4), KeyActions.PRESS to setOf(KeyCodes.KEY_J)),
            ),
        )

        override fun build(guiRenderer: GUIRenderer): LayoutedGUIElement<ControlsSettingsMenu> {
            return LayoutedGUIElement(ControlsSettingsMenu(guiRenderer))
        }
    }
}
