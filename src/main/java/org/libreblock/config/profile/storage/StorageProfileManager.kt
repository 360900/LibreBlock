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

package org.libreblock.config.profile.storage

import com.fasterxml.jackson.databind.DeserializationFeature
import com.fasterxml.jackson.databind.InjectableValues
import com.fasterxml.jackson.databind.JsonMappingException
import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.node.ArrayNode
import com.fasterxml.jackson.databind.node.ObjectNode
import de.bixilon.kutil.cast.CastUtil.nullCast
import de.bixilon.kutil.cast.CastUtil.unsafeCast
import de.bixilon.kutil.cast.CastUtil.unsafeNull
import de.bixilon.kutil.collections.CollectionUtil.mutableBiMapOf
import de.bixilon.kutil.collections.map.bi.AbstractMutableBiMap
import de.bixilon.kutil.concurrent.lock.LockUtil.acquired
import de.bixilon.kutil.concurrent.lock.RWLock
import de.bixilon.kutil.exception.Broken
import de.bixilon.kutil.exception.ExceptionUtil.ignoreAll
import de.bixilon.kutil.file.FileUtil.div
import de.bixilon.kutil.file.FileUtil.mkdirParent
import de.bixilon.kutil.file.PathUtil.div
import de.bixilon.kutil.file.watcher.FileWatcherService
import de.bixilon.kutil.observer.DataObserver.Companion.observe
import de.bixilon.kutil.observer.DataObserver.Companion.observed
import de.bixilon.kutil.observer.map.bi.BiMapObserver.Companion.observedBiMap
import org.libreblock.config.KeptFiles
import org.libreblock.config.ParseErrors
import org.libreblock.config.SaveQueue
import org.libreblock.config.SettingsNotices
import org.libreblock.config.profile.ProfileOptions
import org.libreblock.config.profile.ProfileType
import org.libreblock.config.profile.ProfileUtil.isValidName
import org.libreblock.config.profile.SelectedProfiles
import org.libreblock.config.profile.profiles.Profile
import org.libreblock.data.registries.identified.Identified
import org.libreblock.protocol.ProtocolUtil.encodeNetwork
import org.libreblock.util.json.Jackson
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.io.File
import java.io.IOException
import java.nio.file.DirectoryIteratorException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardWatchEventKinds.ENTRY_CREATE
import java.nio.file.StandardWatchEventKinds.ENTRY_MODIFY


abstract class StorageProfileManager<P : Profile> : Iterable<P>, Identified {
    private val jacksonType by lazy { Jackson.MAPPER.typeFactory.constructType(type.clazz) }
    private val reader by lazy { MAPPER.readerFor(jacksonType) }
    override val identifier get() = type.identifier
    private lateinit var root: File

    /** The folder that could not be listed at the start: a profile in it may be healthy, so nothing is created or saved there until the next start. */
    @Volatile
    private var unlisted: Path? = null


    abstract val latestVersion: Int
    abstract val type: ProfileType<P>

    /** The profiles hold secrets: their files are closed to other users. */
    open val private get() = false


    private val lock = RWLock.rwlock()
    val profiles: AbstractMutableBiMap<String, P> by observedBiMap(mutableBiMapOf())
    var selected: P by observed(unsafeNull())


    open fun migrate(version: Int, data: ObjectNode) = Unit
    open fun migrate(data: ObjectNode): Int {
        val version = version(data[VERSION] ?: throw IllegalArgumentException("Data has no version set!"))
        when {
            version < 0 -> throw IllegalArgumentException("Invalid version $version!")
            version == latestVersion -> return -1
            version > latestVersion -> throw NewerProfileException(version, latestVersion)
            version < latestVersion -> {
                for (version in version until latestVersion) {
                    migrate(version, data)
                }
                return version
            }
        }
        Broken()
    }

    /** Converts what older versions with the [latestVersion] stored in another way; whether [data] is of such a version. */
    open fun upgrade(data: ObjectNode) = false

    /** A number too large for an int stays too large: it is a newer version and no negative one. */
    private fun version(node: JsonNode?) = if (node == null) -1 else if (node.isIntegralNumber && !node.canConvertToInt()) (if (node.bigIntegerValue().signum() > 0) Int.MAX_VALUE else Int.MIN_VALUE) else node.intValue()

    private fun createDefault() {
        val default = create(DEFAULT_NAME)
        selected = default
    }

    private fun load(name: String, path: File): P {
        Log.log(LogMessageType.PROFILES, LogLevels.VERBOSE) { "Loading profile from $path" }
        val bytes = try {
            Files.readAllBytes(KeptFiles.readable(path.toPath(), private))
        } catch (error: IOException) {
            return defaults(name, path, error, null).also { it.storage?.nullCast<FileStorage>()?.unchecked = error } // may be healthy
        }
        return try {
            load(FileStorage(name, this, path).apply { loaded = bytes }, Jackson.MAPPER.readTree(bytes).unsafeCast<ObjectNode>())
        } catch (error: Exception) {
            defaults(name, path, error, keep(path, error))
        }
    }

    private fun loadSelected(root: File): String? {
        val file = root / SELECTED
        if (!file.isFile && SaveQueue.instance.waiting(file.toPath()) == null) return null
        return try {
            SaveQueue.instance.read(file.toPath()).also { chosen = it }.toString(Charsets.UTF_8)
        } catch (error: IOException) {
            Log.log(LogMessageType.PROFILES, LogLevels.WARN) { "Can not read $file, using $DEFAULT_NAME: $error" }
            DEFAULT_NAME
        }
    }

    fun saveSelected(name: String? = this.selected.storage?.nullCast<FileStorage>()?.name) {
        if (unlisted != null) return
        val file = root / SELECTED
        fun saved(error: Throwable?) { // only the choice is lost
            if (error != null) Log.log(LogMessageType.PROFILES, LogLevels.WARN) { "Can not save the name of the selected profile: $error" }
        }
        try {
            file.mkdirParent()
            val own = name?.encodeNetwork() ?: ByteArray(0)
            SaveQueue.instance.save(file.toPath(), own, chosen, ::choose, done = ::saved)
            chosen = own
        } catch (error: IOException) {
            saved(error)
        }
    }

    /** The name of the selected profile as this client read or saved it last. */
    @Volatile
    private var chosen: ByteArray? = null

    /** What another client selected stays, unless this one selected something since. Without a name so far, this one only writes the default. */
    private fun choose(base: ByteArray?, own: ByteArray, other: ByteArray?) = if (other != null && own.contentEquals(base ?: DEFAULT_NAME.encodeNetwork())) other else own

    open fun load() {
        val path = ProfileOptions.path / identifier.namespace / identifier.path
        root = path.toFile()
        if (!Files.exists(path)) {
            Files.createDirectories(path)
            unlisted = null
            createDefault()
            return observe()
        }
        // Fails on an unreadable or non-directory path rather than replacing what may be there.
        val unfinished = KeptFiles.unfinished(path, private)
        if (private) Files.newDirectoryStream(path) { Files.isRegularFile(it) }.use { it.forEach(KeptFiles::restrict) }
        val files = (Files.newDirectoryStream(path).use { it.toList() } + unfinished).distinct().map(Path::toFile)
        unlisted = null

        val loadedName = loadSelected(root)
        var selected = loadedName
        if (selected == null) {
            selected = DEFAULT_NAME
            saveSelected(selected)
        }
        val named = loadedName?.takeIf { it.isNotEmpty() }
        if (!selected.isValidName()) selected = DEFAULT_NAME

        for (file in files) {
            if (!file.name.endsWith(FILE_SUFFIX) || file.toPath() in unmoved) continue
            val name = file.name.removeSuffix(FILE_SUFFIX)
            if (!name.isValidName()) {
                Log.log(LogMessageType.PROFILES, LogLevels.WARN) { "Not loading $file: Invalid name!" }
                continue
            }
            lock.lock()
            try {
                if (private) prune(file, null)
                profiles[name] = load(name, file)
            } finally {
                lock.unlock()
            }
        }

        this.selected = this[selected] ?: create(selected).also {
            if (named != null) Log.log(LogMessageType.PROFILES, LogLevels.WARN) { "The selected ${identifier.path} profile $named does not exist, using a new one named $selected" }
        }
        observe()
    }

    /** Loads the profiles, or defaults that are not saved where the disk does not let it: the client starts either way. */
    fun start() {
        try {
            load()
        } catch (error: IOException) {
            loadDefaults(error)
        } catch (error: DirectoryIteratorException) {
            loadDefaults(error.cause!!)
        }
        loaded()
    }

    /** Whether [file] may be there without its profile being loaded: it is neither written nor deleted. */
    internal fun hides(file: Path) = file in unmoved || file.parent == unlisted

    /** The profiles are there, read or as defaults. */
    protected open fun loaded() = Unit

    /** Defaults for the whole folder, which can not be read or created because of [error]: nothing in it is changed. */
    private fun loadDefaults(error: IOException) {
        Log.log(LogMessageType.PROFILES, LogLevels.WARN) { "Can not read the settings folder $root, using defaults. Changes to them are not saved: $error" }
        SettingsNotices += SettingsNotices.Notice(SettingsNotices.UNREADABLE, identifier.path)
        unlisted = root.toPath()
        selected = create(DEFAULT_NAME)
    }

    /** Damaged copies of secrets do not pile up: only the [newest] stays. */
    private fun prune(file: File, newest: Path?) {
        ignoreAll { KeptFiles.prune(file.toPath(), CORRUPT, newest) }
    }

    /** Sets the damaged or newer [file] aside; null where that fails. */
    private fun keep(file: File, error: Exception): Path? = try {
        if (error is NewerProfileException) KeptFiles.move(file.toPath(), ".newer", private) else KeptFiles.move(file.toPath(), CORRUPT, private).also { if (private) prune(file, it) }
    } catch (failure: IOException) {
        Log.log(LogMessageType.PROFILES, LogLevels.WARN) { "Can not rename $file: $failure" }
        null
    }

    /** Defaults for the [file] that can not be loaded; unless it was [kept] under another name it stays as it is and the profile is not saved. */
    private fun defaults(name: String, file: File, error: Exception, kept: Path?): P {
        Log.log(LogMessageType.PROFILES, LogLevels.WARN) { "Can not load profile $file, using defaults. ${if (kept == null) "Changes to it are not saved" else "The file was kept as $kept"}: ${ParseErrors.describe(error)}" }
        val key = when {
            kept == null -> SettingsNotices.UNREADABLE
            error is NewerProfileException -> SettingsNotices.NEWER
            else -> SettingsNotices.BROKEN
        }
        SettingsNotices += SettingsNotices.Notice(key, "${identifier.path}/${(kept ?: file.toPath()).fileName}")

        val storage = FileStorage(name, this, file)
        val profile = type.create(storage)
        storage.profile = profile
        storage.replaced = kept
        if (kept == null) {
            storage.locked = true
        } else {
            storage.created = write(profile)
            storage.invalidate()
        }
        return profile
    }

    private fun observe() {
        this::selected.observe(this) { ProfileIOManager.saveSelected(this) }

        if (ProfileOptions.hotReloading) {
            observe(root.toPath())
        }
    }

    private fun observe(root: Path) {
        FileWatcherService.watchAsync(root, setOf(ENTRY_MODIFY, ENTRY_CREATE)) { _, path ->
            val filename = path.fileName.toString()
            if (!filename.endsWith(FILE_SUFFIX)) return@watchAsync
            val storage = lock.acquired { profiles[filename.removeSuffix(FILE_SUFFIX)]?.storage }?.nullCast<FileStorage>() ?: return@watchAsync
            if (storage.path.toPath() != path) return@watchAsync
            ProfileIOManager.reload(storage)
        }
    }

    fun load(storage: FileStorage, data: ObjectNode): P {
        val profile = type.create(storage)
        storage.profile = profile
        update(profile, data, first = true)
        return profile
    }

    /** Puts [data] into [profile]. With [yields] a change that is not saved yet comes first: false then, and nothing is done. Only the [first] time the file can be one that an older version left. */
    fun update(profile: P, data: ObjectNode, yields: Boolean = false, first: Boolean = false): Boolean {
        val storage = profile.storage.nullCast<FileStorage>() ?: throw IllegalArgumentException("Storage not set!")
        if (yields && storage.invalid) return false
        val migrated = migrate(data)
        upgrade(data)
        if (migrated >= 0) CarriedSettings.mark(data)
        val carried = data.remove(CarriedSettings.FIELD) as? ObjectNode
        if (first) storage.carried = carried
        if (migrated >= 0) {
            Log.log(LogMessageType.PROFILES, LogLevels.INFO) { "Profile ${storage.name} (type=$identifier) was migrated from version $migrated to $latestVersion" }
            storage.invalidate()
        }
        profile.lock.lock()
        if (yields && migrated < 0 && storage.invalid) {
            profile.lock.unlock()
            return false
        }
        storage.updating = true
        try {
            unsafeUpdate(profile, data)
        } finally {
            storage.updating = false
            // storage.invalid = false
            profile.lock.unlock()
        }
        if (storage.dropped) storage.invalidate() // or the same file is kept and reported again at every start
        return true
    }

    fun unsafeUpdate(profile: P, data: ObjectNode) {
        sanitize(profile.storage, data)
        read(profile, data)
    }

    private fun read(profile: P, data: ObjectNode) {
        val injectable = InjectableValues.Std()
        injectable.addValue(type.clazz, profile)
        injectable.addValue(ProfileStorage::class.java, profile.storage)
        //  injectable.addValue(FileStorage::class.java, profile.storage)

        reader
            .withValueToUpdate(profile)
            .with(injectable)
            .readValue<P>(data)
    }

    /** Something in the file of [storage] can not be read: keeps a copy before a save drops it for good. */
    private fun keepDropped(storage: FileStorage) {
        val file = storage.path.toPath()
        if (Files.notExists(file)) return
        val kept = try {
            KeptFiles.copy(file, CORRUPT, private).also { if (private) prune(storage.path, it) }
        } catch (error: IOException) {
            Log.log(LogMessageType.PROFILES, LogLevels.WARN) { "Can not keep a copy of $file, changes to it are not saved: $error" }
            null
        }
        if (kept == null) {
            storage.unkept = true
            storage.locked = true
        }
        storage.dropped = kept != null
        SettingsNotices += SettingsNotices.Notice(if (kept == null) SettingsNotices.UNREADABLE else SettingsNotices.DROPPED, "${identifier.path}/${(kept ?: file).fileName}")
    }

    /** Removes each value that fails to read (a wrong type, for example) with a warning, or its entry when the value is missing, so the rest of the profile still loads. */
    private fun sanitize(storage: ProfileStorage?, data: ObjectNode) {
        val file = storage?.nullCast<FileStorage>()
        file?.unkept = false
        file?.dropped = false
        var kept = false
        while (true) {
            val error = try {
                read(type.create(null), data)
                return
            } catch (error: JsonMappingException) {
                error
            }
            val path = error.path
            val end = (path.size downTo 1).firstOrNull { end ->
                val parent = path.subList(0, end - 1).fold<JsonMappingException.Reference, JsonNode?>(data) { node, reference -> node?.get(reference) }
                val reference = path[end - 1]
                when (parent) {
                    is ObjectNode -> parent.remove(reference.fieldName ?: return@firstOrNull false) != null
                    is ArrayNode -> reference.index in 0 until parent.size() && parent.remove(reference.index) != null
                    else -> false
                }
            } ?: throw error
            if (!kept) file?.let(::keepDropped)
            kept = true
            Log.log(LogMessageType.PROFILES, LogLevels.WARN) { "Profile $storage: skipping ${path.subList(0, end).joinToString("") { if (it.index >= 0) "[${it.index}]" else ".${it.fieldName}" }.removePrefix(".")}: ${ParseErrors.describe(error)}" }
        }
    }

    private fun JsonNode.get(reference: JsonMappingException.Reference): JsonNode? = if (reference.index >= 0) get(reference.index) else reference.fieldName?.let { get(it) }

    fun create(name: String): P {
        if (!name.isValidName()) throw IllegalArgumentException("Invalid profile name!")
        val path = ProfileOptions.path / identifier.namespace / identifier.path / "$name.json"
        val storage = FileStorage(name, this, path.toFile())
        storage.locked = hides(path)
        val profile = type.create(storage)
        storage.profile = profile
        this.profiles[name] = profile

        if (!storage.locked) storage.created = write(profile)
        storage.invalidate()

        return profile
    }

    /**
     * Selects [profile] and returns [selected], which stays the same object: it takes the values and the file of [profile], and [profile] those it had.
     * What uses the selected profile holds on to it, and sees the switch as changes of its values.
     */
    fun select(profile: P): P = ProfileIOManager.exclusive { // a reload would put the values of one file into the other
        val current = selected
        if (current === profile) return@exclusive current
        val storage = current.storage?.nullCast<FileStorage>()
        val next = profile.storage?.nullCast<FileStorage>()
        if (storage == null || next == null) {
            selected = profile
            return@exclusive profile
        }
        SelectedProfiles.exchange(this, current, profile) {
            synchronized(storage) { // some saves do not go through the queue
                synchronized(next) { exchange(current, storage, profile, next) }
            }
        }
        if (ProfileOptions.saving && !next.locked && !next.path.exists()) next.renew() // another client deleted it, but it is used here
        for (changed in arrayOf(storage, next)) if (changed.invalid) ProfileIOManager.save(changed) // a save that was due looked for the other profile
        ProfileIOManager.saveSelected(this)
        current
    }

    /** Without the locks of the profiles: the observers it calls read them, on other threads with locks of their own. */
    private fun exchange(current: P, storage: FileStorage, profile: P, next: FileStorage) {
        storage.updating = true
        next.updating = true
        try {
            ProfileExchange.exchange(current, profile)
        } finally {
            storage.updating = false
            next.updating = false
        }
        lock.lock()
        try {
            current.storage = next
            next.profile = current
            profile.storage = storage
            storage.profile = profile
            profiles.remove(storage.name)
            profiles.remove(next.name)
            profiles[storage.name] = profile
            profiles[next.name] = current
        } finally {
            lock.unlock()
        }
    }

    /** Saves [profile] if it changed. The client writes the file in the background, and [ProfileIOManager.failed] hears of a failure then; otherwise it is thrown. */
    fun save(profile: P) {
        val storage = profile.storage?.nullCast<FileStorage>() ?: throw IllegalArgumentException("Storage unset!")
        synchronized(storage) { save(profile, storage) }
    }

    private fun save(profile: P, storage: FileStorage) {
        if (!storage.invalid || storage.locked) return
        val file = storage.path.toPath()
        storage.path.mkdirParent()
        if (storage.unread) {
            keepDropped(storage)
            storage.unread = false
            if (storage.locked) return
        }

        Log.log(LogMessageType.PROFILES, LogLevels.VERBOSE) { "Saving profile to $file" }
        profile.lock.acquire()
        storage.invalid = false // do it before actually saving it. If the data changes while writing it gets saved another time

        val previous = storage.written
        try {
            val own = write(profile, storage.carried)
            storage.written = own
            val like = storage.replaced
            var taken = false
            val merge = SaveQueue.Merge { base, mine, other -> merged(storage, base, mine, other).also { taken = it != null && it !== mine } }
            SaveQueue.instance.save(file, own, previous ?: storage.loaded, merge, private, { error ->
                if (error != null) ProfileIOManager.failed(storage, error) else ProfileIOManager.saved(storage)
                if (error == null && taken) ProfileIOManager.reload(storage) // the profile takes the values of the other client from the file
            }) { KeptFiles.replace(file, it, sync = true, private = private, like = like) }
            storage.loaded = null
        } catch (error: Throwable) {
            storage.written = previous
            storage.invalid = true
            throw error
        } finally {
            profile.lock.release()
        }
    }

    private fun write(profile: P, carried: ObjectNode? = null) = write(node(profile, carried))

    private fun node(profile: P, carried: ObjectNode?): ObjectNode {
        val node = Jackson.MAPPER.valueToTree<ObjectNode>(profile) // TODO: cache jacksonType
        node.put(VERSION, latestVersion)
        if (carried != null) node.replace(CarriedSettings.FIELD, carried)
        return node
    }

    /** [data] as this version writes it: what an older one left is no change of another client. Null if it is damaged or newer. */
    private fun current(data: ObjectNode): ObjectNode? {
        val converted = data.deepCopy()
        try {
            val migrated = migrate(converted)
            val upgraded = upgrade(converted)
            if (migrated < 0 && !upgraded) return data
            if (migrated >= 0) CarriedSettings.mark(converted)
            val carried = converted.remove(CarriedSettings.FIELD) as? ObjectNode
            val profile = type.create(null)
            sanitize(null, converted)
            read(profile, converted)
            return node(profile, carried)
        } catch (_: Exception) {
            return null
        }
    }

    private fun write(node: ObjectNode) = Jackson.MAPPER.writerWithDefaultPrettyPrinter().writeValueAsString(node).encodeNetwork()

    /** [own], made from [base], with what [other] changed since. Null if another client deleted the file and this one has nothing new for it or uses another profile. */
    private fun merged(storage: FileStorage, base: ByteArray?, own: ByteArray, other: ByteArray?): ByteArray? {
        val before = (base ?: storage.created)?.let(::tree)?.let(::current)
        val mine = tree(own)!!
        if (other == null) return if (base == null || before != mine && storage.profile === selected) own else null
        val theirs = tree(other)
        val version = theirs?.let { version(it[VERSION]) }
        if (theirs == null || version == null || version > latestVersion) { // damaged since, or for a newer client
            keepDropped(storage)
            return if (storage.locked) null else own
        }
        val merged = ProfileMerge.merge(before, mine, current(theirs) ?: return own)
        return if (merged == mine) own else write(merged)
    }

    private fun tree(bytes: ByteArray): ObjectNode? = try {
        Jackson.MAPPER.readTree(bytes) as? ObjectNode
    } catch (_: IOException) {
        null
    }

    fun delete(name: String) {
        delete(this[name] ?: return)
    }

    fun delete(profile: P) {
        val storage = profile.storage?.nullCast<FileStorage>() ?: throw IllegalArgumentException("Not storage set!")
        lock.lock()
        profile.storage = null
        this.profiles.remove(storage.name)
        lock.unlock()
        ProfileIOManager.delete(storage)
    }

    operator fun get(name: String): P? {
        lock.acquire()
        val profile = profiles[name]
        lock.release()
        return profile
    }

    override fun iterator(): Iterator<P> {
        return profiles.values.iterator()
    }

    fun init() {
        reader // init lazy value
    }

    companion object {
        private val MAPPER by lazy { Jackson.MAPPER.copy().enable(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES).registerModule(StrictSections) }

        const val DEFAULT_NAME = "Default"
        const val SELECTED = "selected"
        const val VERSION = "version"
        const val FILE_SUFFIX = ".json"
        private const val CORRUPT = ".corrupt"

        /** Files of older settings that could not be moved to their place, and those places: they are neither loaded nor written, or defaults would take the place for good. */
        @Volatile
        internal var unmoved: Set<Path> = emptySet()
    }
}
