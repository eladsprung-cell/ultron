package app.ultron.assistant.core.names

import app.ultron.assistant.core.settings.SettingsStore
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.map

/** How to say one name. [others] are more ways in which the same name is written. */
data class SaidName(val name: String, val said: String, val others: List<String> = emptyList()) {
    fun write() = (listOf(name, said) + others).joinToString("\t")
    companion object { fun read(line: String) = line.split('\t').takeIf { it.size >= 2 && it[0].isNotBlank() && it[1].isNotBlank() }?.let { SaidName(it[0], it[1], it.drop(2)) } }
}

/** Kept in the settings, and so also in the backup. Only what is spoken changes, never what is written. */
@Singleton
class SaidNames @Inject constructor(private val settings: SettingsStore) {
    val all = settings.settings.map { now -> now.saidNames.mapNotNull(SaidName::read).sortedBy { it.name } }

    suspend fun save(name: String, said: String, others: List<String> = emptyList()) {
        val clean = SaidName(tidy(name), tidy(said), others.map(::tidy).filter { it.isNotEmpty() && !it.equals(tidy(name), true) }.distinct())
        if (clean.name.isEmpty() || clean.said.isEmpty()) return
        settings.update { now -> now.copy(saidNames = (now.saidNames.filterNot { SaidName.read(it)?.name.equals(clean.name, true) } + clean.write()).takeLast(MOST).toSet()) }
    }
    suspend fun forget(name: String) = settings.update { now -> now.copy(saidNames = now.saidNames.filterNot { SaidName.read(it)?.name == name }.toSet()) }
    private fun tidy(text: String) = text.replace(Regex("""\s+"""), " ").trim().take(60)

    companion object {
        private const val MOST = 200
        /** Whole words only. A Hebrew letter in front, as in "לדני", stays. */
        fun apply(text: String, names: Set<String>): String = names.mapNotNull(SaidName::read).flatMap { one -> (listOf(one.name) + one.others).map { it to one.said } }.sortedByDescending { it.first.length }.fold(text) { now, (name, said) ->
            if (!now.contains(name, ignoreCase = true)) now else Regex("""(?<![\p{L}\p{M}])([ובלמשהכ]{0,3})${Regex.escape(name)}(?![\p{L}\p{M}])""", RegexOption.IGNORE_CASE).replace(now) { it.groupValues[1] + said }
        }
    }
}
