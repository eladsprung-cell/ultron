package app.ultron.assistant.core.backup

import app.ultron.assistant.core.schedule.Kind
import app.ultron.assistant.core.schedule.Scheduled
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import app.ultron.assistant.core.data.Memory
import app.ultron.assistant.core.data.MemoryDao
import app.ultron.assistant.core.lists.ListDao
import app.ultron.assistant.core.lists.ListItem
import app.ultron.assistant.core.lists.UserList
import app.ultron.assistant.core.profile.GUEST
import app.ultron.assistant.core.profile.OWNER
import app.ultron.assistant.core.profile.ProfileKind
import app.ultron.assistant.core.profile.Profiles
import app.ultron.assistant.core.routine.PlaceBook
import app.ultron.assistant.core.routine.Routine
import app.ultron.assistant.core.routine.RoutineDao
import app.ultron.assistant.core.routine.Routines
import app.ultron.assistant.core.saved.SavedDao
import app.ultron.assistant.core.saved.SavedItem
import java.security.GeneralSecurityException
import java.security.SecureRandom
import java.time.LocalDate
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** Locks a backup with a password that only the user knows. Ultron does not keep the password. */
object BackupFile {
    private val HEADER = "ULTRON-BACKUP-1\n".toByteArray()
    private const val ROUNDS = 600_000
    private const val SALT = 16
    private const val IV = 12

    fun seal(text: String, password: String): ByteArray {
        val salt = ByteArray(SALT).also(SecureRandom()::nextBytes)
        val iv = ByteArray(IV).also(SecureRandom()::nextBytes)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key(password, salt), GCMParameterSpec(128, iv)); updateAAD(HEADER) }
        return HEADER + salt + iv + cipher.doFinal(text.toByteArray())
    }

    /** Null for a wrong password, a damaged file, or a file that is not a backup. */
    fun open(file: ByteArray, password: String): String? {
        if (file.size < HEADER.size + SALT + IV + 16 || !file.copyOf(HEADER.size).contentEquals(HEADER)) return null
        val salt = file.copyOfRange(HEADER.size, HEADER.size + SALT)
        val iv = file.copyOfRange(HEADER.size + SALT, HEADER.size + SALT + IV)
        return try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, key(password, salt), GCMParameterSpec(128, iv)); updateAAD(HEADER) }
            String(cipher.doFinal(file, HEADER.size + SALT + IV, file.size - HEADER.size - SALT - IV))
        } catch (_: GeneralSecurityException) {
            null
        }
    }

    private fun key(password: String, salt: ByteArray) =
        SecretKeySpec(SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(PBEKeySpec(password.toCharArray(), salt, ROUNDS, 256)).encoded, "AES")
}

data class BackupContents(val date: String, val memories: Int, val lists: Int, val items: Int, val routines: Int, val places: Int, val people: Int, val settings: Int, internal val json: JSONObject)

/** Memory, saved things without their pictures, alarms, reminders, lists, routines, places, people and settings. Never keys, smart home tokens, voices, messages or chats. */
class Backup @Inject constructor(
    private val memories: MemoryDao, private val lists: ListDao, private val routineDao: RoutineDao, private val routines: Routines,
    private val places: PlaceBook, private val profiles: Profiles, private val settings: DataStore<Preferences>, private val saved: SavedDao, private val taught: app.ultron.assistant.core.teach.TaughtDao, private val abilities: app.ultron.assistant.core.general.AbilityDao, private val phrases: app.ultron.assistant.core.command.PhraseDao, private val notes: app.ultron.assistant.core.notes.NoteDao? = null, private val schedule: app.ultron.assistant.core.schedule.Scheduler? = null,
) {
    suspend fun create(password: String): ByteArray = withContext(Dispatchers.Default) { BackupFile.seal(json().toString(), password) }

    internal suspend fun json(): JSONObject {
        fun <T> array(all: List<T>, one: (T) -> JSONObject) = JSONArray(all.map(one))
        return JSONObject().put("version", 1).put("date", LocalDate.now().toString())
            .put("memories", array(memories.everyone().filter { it.profile != GUEST }) { JSONObject().put("text", it.text).put("at", it.updatedAt).put("profile", it.profile) })
            .put("saved", array(saved.everyone().filter { it.profile != GUEST }) {
                JSONObject().put("title", it.title).put("text", it.text).put("link", it.link).put("address", it.address).put("phone", it.phone).put("date", it.date).put("price", it.price)
                    .put("app", it.app).put("appName", it.appName).put("at", it.savedAt).put("profile", it.profile).put("translated", it.translated)
            })
            .put("taught", array(taught.allNow()) { JSONObject().put("name", it.name).put("steps", it.steps).put("approved", it.approved) })
            .put("abilities", array(abilities.everyone().filter { it.profile != GUEST }) { JSONObject().put("name", it.name).put("steps", it.steps).put("profile", it.profile) })
            .put("shortcuts", array(phrases.everyone().filter { it.profile != GUEST }) { JSONObject().put("said", it.said).put("means", it.means).put("profile", it.profile) })
            .put("notes", array(notes?.everyone().orEmpty().filter { it.profile != GUEST }) { JSONObject().put("topic", it.topic).put("text", it.text).put("at", it.at).put("diary", it.diary).put("profile", it.profile) })
            // Not timers, and not the repeated question of a reminder that nobody answered.
            .put("alarms", array(schedule?.allNow().orEmpty().filter { it.kind != Kind.TIMER && it.followed == 0 }) {
                JSONObject().put("kind", it.kind.name).put("label", it.label).put("local", it.local).put("days", it.days).put("seconds", it.seconds).put("on", it.enabled)
            })
            .put("lists", JSONArray(lists.listsNow().map { it.name }))
            .put("items", array(lists.items().first()) { JSONObject().put("list", it.list).put("text", it.text).put("done", it.done) })
            .put("routines", array(routineDao.allNow()) { JSONObject().put("name", it.name).put("trigger", it.trigger).put("steps", it.steps).put("on", it.enabled) })
            .put("places", JSONArray(PlaceBook.write(places.places.value)))
            .put("people", array(profiles.state.value.people) { JSONObject().put("id", it.id).put("name", it.name).put("kind", it.kind.name) })
            .put("settings", JSONObject().also { all ->
                settings.data.first().asMap().forEach { (key, value) ->
                    all.put(key.name, JSONObject().put(value.javaClass.simpleName.takeIf { value !is Set<*> } ?: "Set", if (value is Set<*>) JSONArray(value) else value))
                }
            })
    }

    /** Null when the password is wrong or the file is damaged. Nothing is changed yet. */
    suspend fun open(file: ByteArray, password: String): BackupContents? = withContext(Dispatchers.Default) {
        val text = BackupFile.open(file, password) ?: return@withContext null
        try {
            val json = JSONObject(text)
            if (json.getInt("version") != 1) return@withContext null
            fun count(name: String) = json.getJSONArray(name).length()
            verify(json)
            BackupContents(json.getString("date"), count("memories"), count("lists"), count("items"), count("routines"), count("places"), count("people") - 2, json.getJSONObject("settings").length(), json)
        } catch (_: JSONException) {
            null
        } catch (_: IllegalArgumentException) {
            // A profile kind this version does not know, for example from a newer version.
            null
        }
    }

    /**
     * Reads every field that [restore] reads, before anything on the phone is deleted. A file from a newer
     * version or a damaged one then fails here, and not halfway through a restore that already deleted.
     */
    private fun verify(json: JSONObject) {
        fun all(name: String) = json.getJSONArray(name).let { list -> List(list.length()) { list.getJSONObject(it) } }
        all("people").forEach { ProfileKind.valueOf(it.getString("kind")); it.getInt("id"); it.getString("name") }
        all("memories").forEach { it.getString("text"); it.getLong("at"); it.getInt("profile") }
        if (json.has("saved")) all("saved").forEach { one -> listOf("title", "text", "app", "appName").forEach { one.getString(it) }; one.getLong("at"); one.getInt("profile") }
        if (json.has("taught")) all("taught").forEach { it.getString("name"); it.getString("steps"); it.getBoolean("approved") }
        if (json.has("shortcuts")) all("shortcuts").forEach { it.getString("said"); it.getString("means"); it.getInt("profile") }
        if (json.has("abilities")) all("abilities").forEach { it.getString("name"); it.getString("steps"); it.getInt("profile") }
        if (json.has("notes")) all("notes").forEach { it.getString("topic"); it.getString("text"); it.getLong("at"); it.getBoolean("diary"); it.getInt("profile") }
        alarms(json)
        json.getJSONArray("lists").let { names -> repeat(names.length()) { names.getString(it) } }
        all("items").forEach { it.getString("list"); it.getString("text"); it.getBoolean("done") }
        all("routines").forEach { it.getString("name"); it.getString("trigger"); it.getString("steps"); it.getBoolean("on") }
        PlaceBook.read(json.getJSONArray("places").toString())
        json.getJSONObject("settings").let { settings -> settings.keys().forEach { settings.getJSONObject(it) } }
    }

    /** Backups made before version 2.17.1 have none. */
    private fun alarms(json: JSONObject): List<Scheduled> = json.optJSONArray("alarms")?.let { list -> List(list.length()) { list.getJSONObject(it) } }.orEmpty().map { one ->
        try {
            Scheduled(kind = Kind.valueOf(one.getString("kind")), label = one.getString("label"), local = one.getString("local"), at = 0, days = one.getString("days"), seconds = one.getLong("seconds"), enabled = one.getBoolean("on"))
                .also { it.time; it.repeatDays }
        } catch (e: java.time.DateTimeException) {
            throw IllegalArgumentException(e)
        }
    }

    /** Alarms and reminders are only added, also with [replace]. [replace] deletes the rest of what is on the phone first. Otherwise only what is missing is added, and settings stay. */
    suspend fun restore(contents: BackupContents, replace: Boolean) {
        val json = contents.json
        fun all(name: String) = json.getJSONArray(name).let { list -> List(list.length()) { list.getJSONObject(it) } }
        if (replace) {
            profiles.state.value.people.filter { it.id > OWNER }.forEach { profiles.delete(it.id) }
            memories.everyone().forEach { memories.delete(it.id) }
            saved.everyone().forEach { saved.delete(it.id) }
            taught.allNow().forEach { taught.delete(it.id) }
            phrases.everyone().forEach { phrases.deleteShortcut(it.id) }
            abilities.everyone().forEach { abilities.delete(it.id) }
            notes?.everyone()?.forEach { notes.delete(it.id) }
            lists.items().first().forEach { lists.delete(it.id) }
            lists.listsNow().forEach { lists.deleteList(it.name) }
            routineDao.allNow().forEach { routines.delete(it.id) }
            places.set(emptyList())
        }
        // The same person can have another number on this phone.
        val people = all("people").associate { one ->
            val kind = ProfileKind.valueOf(one.getString("kind"))
            val old = one.getInt("id")
            old to if (old <= OWNER) old else (profiles.state.value.people.find { it.kind == kind && it.name == one.getString("name") } ?: profiles.add(one.getString("name"), kind)).id
        }
        val known = memories.everyone().map { it.profile to it.text }.toMutableSet()
        all("memories").forEach { one ->
            val memory = Memory(text = one.getString("text"), updatedAt = one.getLong("at"), profile = people[one.getInt("profile")] ?: return@forEach)
            if (known.add(memory.profile to memory.text)) memories.add(memory)
        }
        // Backups made before version 1.2 have no saved things.
        val known12 = saved.everyone().map { Triple(it.profile, it.title, it.savedAt) }.toMutableSet()
        if (json.has("saved")) all("saved").forEach { one ->
            fun text(name: String) = if (one.isNull(name)) null else one.getString(name)
            val item = SavedItem(
                title = one.getString("title"), text = one.getString("text"), link = text("link"), address = text("address"), phone = text("phone"), date = text("date"), price = text("price"),
                app = one.getString("app"), appName = one.getString("appName"), savedAt = one.getLong("at"), profile = people[one.getInt("profile")] ?: return@forEach, translated = text("translated"),
            )
            if (known12.add(Triple(item.profile, item.title, item.savedAt))) saved.add(item)
        }
        val learned = taught.allNow().map { it.name to it.steps }.toMutableSet()
        if (json.has("taught")) all("taught").forEach { one ->
            val task = app.ultron.assistant.core.teach.TaughtTask(name = one.getString("name"), steps = one.getString("steps"), approved = one.getBoolean("approved"))
            if (learned.add(task.name to task.steps)) taught.add(task)
        }
        val taughtWords = phrases.everyone().map { it.profile to it.said }.toMutableSet()
        if (json.has("shortcuts")) all("shortcuts").forEach { one ->
            val shortcut = app.ultron.assistant.core.command.Shortcut(said = one.getString("said"), means = one.getString("means"), profile = people[one.getInt("profile")] ?: return@forEach)
            if (taughtWords.add(shortcut.profile to shortcut.said)) phrases.add(shortcut)
        }
        val noted = notes?.everyone().orEmpty().map { Triple(it.profile, it.at, it.text) }.toMutableSet()
        if (json.has("notes")) all("notes").forEach { one ->
            val note = app.ultron.assistant.core.notes.Note(profile = people[one.getInt("profile")] ?: return@forEach, topic = one.getString("topic"), text = one.getString("text"), at = one.getLong("at"), diary = one.getBoolean("diary"))
            if (noted.add(Triple(note.profile, note.at, note.text))) notes?.add(note)
        }
        // Backups made before version 2.1 have no abilities.
        val able = abilities.everyone().map { it.profile to it.name }.toMutableSet()
        if (json.has("abilities")) all("abilities").forEach { one ->
            val ability = app.ultron.assistant.core.general.Ability(name = one.getString("name"), steps = one.getString("steps"), profile = people[one.getInt("profile")] ?: return@forEach)
            if (able.add(ability.profile to ability.name)) abilities.add(ability)
        }
        json.getJSONArray("lists").let { names -> repeat(names.length()) { lists.add(UserList(names.getString(it))) } }
        val items = lists.items().first().map { it.list to it.text }.toMutableSet()
        all("items").forEach { one -> ListItem(list = one.getString("list"), text = one.getString("text"), done = one.getBoolean("done")).let { if (items.add(it.list to it.text)) lists.add(it) } }
        val before = routineDao.allNow().map { it.trigger to it.steps }.toMutableSet()
        all("routines").forEach { one ->
            Routine(name = one.getString("name"), trigger = one.getString("trigger"), steps = one.getString("steps"), enabled = one.getBoolean("on")).let { if (before.add(it.trigger to it.steps)) routineDao.add(it) }
        }
        PlaceBook.read(json.getJSONArray("places").toString()).filter { place -> places.places.value.none { it.name == place.name } }.forEach(places::save)
        if (replace) settings.edit { saved -> saved.clear(); json.getJSONObject("settings").let { all -> all.keys().forEach { name -> put(saved, person(name, people) ?: return@forEach, all.getJSONObject(name)) } } }
        alarms(json).forEach { schedule?.adopt(it) }
        routines.arm()
    }

    /** "speech_rate_p3" belongs to person 3, who may be person 2 here. */
    private fun person(name: String, people: Map<Int, Int>): String? {
        val old = Regex("(.+)_p(\\d+)").matchEntire(name) ?: return name
        return people[old.groupValues[2].toInt()]?.let { "${old.groupValues[1]}_p$it" }
    }

    private fun put(saved: androidx.datastore.preferences.core.MutablePreferences, name: String, value: JSONObject) {
        if (!value.keys().hasNext()) return
        when (value.keys().next()) {
            "Boolean" -> saved[booleanPreferencesKey(name)] = value.getBoolean("Boolean")
            "Integer" -> saved[intPreferencesKey(name)] = value.getInt("Integer")
            "Float" -> saved[floatPreferencesKey(name)] = value.getDouble("Float").toFloat()
            "String" -> saved[stringPreferencesKey(name)] = value.getString("String")
            "Set" -> saved[stringSetPreferencesKey(name)] = value.getJSONArray("Set").let { list -> List(list.length()) { list.getString(it) } }.toSet()
        }
    }
}
