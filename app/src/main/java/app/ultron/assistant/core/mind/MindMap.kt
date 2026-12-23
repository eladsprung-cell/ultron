package app.ultron.assistant.core.mind

import app.ultron.assistant.core.friends.FriendLink
import app.ultron.assistant.core.general.Abilities
import app.ultron.assistant.core.lists.Lists
import app.ultron.assistant.core.memory.MemoryRepository
import app.ultron.assistant.core.profile.OWNER
import app.ultron.assistant.core.profile.Profiles
import app.ultron.assistant.core.routine.PlaceBook
import app.ultron.assistant.core.routine.Routines
import app.ultron.assistant.core.routine.TriggerKind
import app.ultron.assistant.core.teach.TaughtDao
import javax.inject.Inject
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.flow.first

enum class DotKind { ME, PERSON, PLACE, APP, LIST, ROUTINE, TASK, MEMORY }
/** [x] and [y] are from -1 to 1. [weight] grows with how often it was used. */
data class Dot(val kind: DotKind, val name: String, val x: Float, val y: Float, val weight: Int = 1, val links: List<Int> = emptyList())
data class Found(val kind: DotKind, val name: String, val weight: Int = 1, val text: String = name)

/** The map of what Ultron knows, from data that is already on the phone. */
class MindMap @Inject constructor(
    private val deeds: DeedDao, private val profiles: Profiles, private val lists: Lists, private val routines: Routines, private val places: PlaceBook,
    private val taught: TaughtDao, private val abilities: Abilities, private val memories: MemoryRepository, private val friends: FriendLink,
) {
    suspend fun dots(): List<Dot> {
        val state = profiles.state.value
        val used = deeds.allNow(state.now.id).filter { it.ok && it.about.isNotEmpty() }.groupingBy { it.about }.eachCount()
        fun used(name: String, kind: DotKind) = used.filterKeys { it.startsWith("$name=") }.map { Found(kind, it.key.substringAfter('='), it.value) }
        val all = mutableListOf<Found>()
        all += used("contact", DotKind.PERSON) + used("friend", DotKind.PERSON) + used("app", DotKind.APP)
        all += memories.allNow().map { Found(DotKind.MEMORY, it.text) }
        if (!state.kids) {
            // Lists, places and routines belong to everyone who uses the phone, but not to a child.
            abilities.begin()
            all += (listOf(Lists.SHOPPING, Lists.TASKS) + lists.names()).filter { lists.itemsOf(it).isNotEmpty() || it !in setOf(Lists.SHOPPING, Lists.TASKS) }.map { Found(DotKind.LIST, it) }
            all += places.places.value.map { Found(DotKind.PLACE, it.name) }
            all += routines.allNow().map { Found(DotKind.ROUTINE, it.name, text = it.steps + "\n" + if (it.on.kind in setOf(TriggerKind.ARRIVE, TriggerKind.LEAVE)) it.on.name else "") }
            all += abilities.all.value.map { Found(DotKind.TASK, it.name, text = it.steps) }
            all += taught.allNow().map { Found(DotKind.TASK, it.name) }
            if (state.now.id == OWNER) all += friends.state.first().friends.map { Found(DotKind.PERSON, it.name) }
        }
        return arrange(all)
    }

    companion object {
        /** More dots than this cannot be read on a phone. The lists above the map show everything. */
        const val MOST_OF_A_KIND = 8

        /** Every kind has its own part of the circle. The first dot is the user. */
        fun arrange(all: List<Found>): List<Dot> {
            val kept = all.groupBy { it.kind to it.name.trim().lowercase() }.values.map { same -> same.first().copy(weight = same.sumOf { it.weight }) }
                .groupBy { it.kind }.toSortedMap().mapValues { (_, some) -> some.sortedByDescending { it.weight }.take(MOST_OF_A_KIND) }
            val flat = kept.values.flatten()
            // A kind with more dots gets more room, and a gap separates the kinds.
            val slots = flat.size + kept.size
            var slot = 0
            val dots = kept.values.flatMap { some ->
                some.mapIndexed { i, one ->
                    val angle = 2 * PI * slot++ / slots - PI / 2
                    val far = if (i % 2 == 0) 0.92 else 0.62
                    one to ((cos(angle) * far).toFloat() to (sin(angle) * far).toFloat())
                }.also { slot++ }
            }
            return listOf(Dot(DotKind.ME, "", 0f, 0f)) + dots.map { (one, at) ->
                // A routine that opens an app, or starts at a place, is linked to it.
                val links = if (one.text == one.name && one.kind != DotKind.MEMORY) emptyList() else flat.indices.filter { flat[it] !== one && flat[it].kind != one.kind && flat[it].kind != DotKind.MEMORY && names(one.text, flat[it].name) }.map { it + 1 }
                Dot(one.kind, one.name, at.first, at.second, one.weight, links)
            }
        }

        private fun names(text: String, name: String) = name.length > 1 && Regex("(?<![\\p{L}\\p{N}])[והבלמ]?${Regex.escape(name.trim())}(?![\\p{L}\\p{N}])", RegexOption.IGNORE_CASE).containsMatchIn(text)
    }
}
