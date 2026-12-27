package app.ultron.assistant.core.routine

import android.content.Context
import androidx.core.content.edit
import app.ultron.assistant.core.info.Place
import app.ultron.assistant.core.names.NameMatcher
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONArray
import org.json.JSONObject

/** Places that the user named. They stay on the phone and go only to Android's own place service. */
@Singleton
class PlaceBook @Inject constructor(@ApplicationContext context: Context) {
    private val file = context.getSharedPreferences("places", Context.MODE_PRIVATE)
    val places = MutableStateFlow(read(file.getString("all", null) ?: "[]"))

    fun save(place: Place) = set(places.value.filter { it.name != place.name } + place)
    fun delete(name: String) = set(places.value.filter { it.name != name })
    fun set(all: List<Place>) { file.edit { putString("all", write(all)) }; places.value = all }

    /** What the user said about where the car is, such as "floor 3", for a car park without location. */
    val parkingNote: String? get() = file.getString("parking_note", null)
    val parkedAt: Long get() = file.getLong("parked_at", 0)
    fun parked(note: String?) = file.edit { putString("parking_note", note); putLong("parked_at", System.currentTimeMillis()) }

    fun find(name: String): Place? = NameMatcher.find(name, places.value) { place -> listOf(place.name) + HOME.filter { place.name.lowercase() in it }.flatten() }.firstOrNull()

    companion object {
        /** Different words for the same place. */
        private val HOME = listOf(setOf("home", "בית", "הבית", "הביתה", "house"), setOf("work", "עבודה", "העבודה", "office", "משרד", "המשרד"))
        fun write(all: List<Place>) = JSONArray(all.map { JSONObject().put("name", it.name).put("lat", it.latitude).put("lon", it.longitude) }).toString()
        fun read(json: String) = JSONArray(json).let { list -> List(list.length()) { list.getJSONObject(it) } }.map { Place(it.getString("name"), it.getDouble("lat"), it.getDouble("lon")) }
    }
}
