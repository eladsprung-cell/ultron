package app.ultron.assistant.core.transit

/** "Get off here". Decides when to warn, from the location and, when that is weak, from the timetable. */
class RideWatch(private val lat: Double, private val lon: Double, train: Boolean, private val planned: Long?) {
    enum class Warning { SOON, NOW, WEAK, SOON_BY_TIMETABLE, NOW_BY_TIMETABLE, PASSED }

    // A train needs more time to slow down, and people need more time to get to the door.
    private val soon = if (train) 3_000.0 else 900.0
    private val here = if (train) 450.0 else 180.0
    private var lastGood = 0L
    private var nearest = Double.MAX_VALUE
    private val said = mutableSetOf<Warning>()
    val finished get() = Warning.NOW in said || Warning.PASSED in said
    var distance: Double? = null
        private set

    fun start(now: Long) { lastGood = now }
    private fun once(warning: Warning) = warning.takeIf { said.add(it) }

    fun fix(latitude: Double, longitude: Double, accuracy: Float, speed: Float, now: Long): Warning? {
        // Such a location could be a whole stop away.
        if (accuracy > 250) return clock(now)
        lastGood = now
        said -= Warning.WEAK
        val far = meters(lat, lon, latitude, longitude).also { distance = it }
        nearest = minOf(nearest, far)
        return when {
            far <= here -> once(Warning.NOW)
            // It was close and is now driving away: the stop was missed between two locations.
            nearest < soon && far > nearest + 400 && Warning.SOON in said -> once(Warning.PASSED)
            // At this speed, less than two minutes are left.
            far <= soon || speed > 3 && far / speed < 110 -> once(Warning.SOON)
            else -> null
        }
    }

    /** Called every few seconds, also when there is no location at all. */
    fun clock(now: Long): Warning? {
        if (now - lastGood < 75_000) return null
        planned?.let { if (now >= it - 30_000) return once(Warning.NOW_BY_TIMETABLE) else if (now >= it - 150_000) return once(Warning.SOON_BY_TIMETABLE) }
        return once(Warning.WEAK)
    }
}
