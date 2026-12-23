package app.ultron.assistant.core.info

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Geocoder
import app.ultron.assistant.core.speech.Language
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.Locale
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The user's own place, once, for a message that is shown before it is sent. Nothing is kept. */
class WhereIAm @Inject constructor(@param:ApplicationContext private val context: Context, private val finder: PlaceFinder) {
    /** The precise place is a choice in Android's own window. Without it the link points somewhere within about 2 kilometers. */
    val precise get() = context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
    suspend fun find(): Place? = finder.precise()
    fun link(place: Place) = String.format(Locale.ROOT, "https://maps.google.com/?q=%.6f,%.6f", place.latitude, place.longitude)
    suspend fun address(place: Place, language: Language): String? = withContext(Dispatchers.IO) {
        @Suppress("DEPRECATION") runCatching { Geocoder(context, language.locale).getFromLocation(place.latitude, place.longitude, 1)?.firstOrNull() }.getOrNull()
            ?.let { found -> listOfNotNull(found.thoroughfare, found.locality).distinct().joinToString(", ").ifEmpty { found.getAddressLine(0) } }
    }
}
