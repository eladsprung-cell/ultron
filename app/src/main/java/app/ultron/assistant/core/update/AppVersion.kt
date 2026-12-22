package app.ultron.assistant.core.update

data class AppVersion(val major: Int, val minor: Int, val patch: Int) : Comparable<AppVersion> {
    override fun compareTo(other: AppVersion) =
        compareValuesBy(this, other, AppVersion::major, AppVersion::minor, AppVersion::patch)

    override fun toString() = "$major.$minor.$patch"

    companion object {
        private val FORMAT = Regex("""v?(\d{1,4})\.(\d{1,4})\.(\d{1,4})""")

        fun parse(text: String): AppVersion? = FORMAT.matchEntire(text.trim())?.destructured
            ?.let { (major, minor, patch) -> AppVersion(major.toInt(), minor.toInt(), patch.toInt()) }
    }
}
