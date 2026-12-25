package app.ultron.assistant.core.names

import app.ultron.assistant.core.action.Gate
import app.ultron.assistant.core.action.LocalizedText
import app.ultron.assistant.core.settings.SettingsStore
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.map

/** What someone can be to the user, and the ways to say it. */
enum class Relation(val english: String, val hebrew: String, private val words: String) {
    BROTHER("brother", "אח", "brother|bro|אח|אחי|האח"), SISTER("sister", "אחות", "sister|sis|אחות|אחותי|האחות"),
    MOTHER("mother", "אמא", "mother|mom|mum|mommy|אמא|אימא|אמי"), FATHER("father", "אבא", "father|dad|daddy|אבא|אבי"),
    WIFE("wife", "אישה", "wife|אישה|אשתי|האישה"), HUSBAND("husband", "בעל", "husband|בעל|בעלי|הבעל"),
    GIRLFRIEND("girlfriend", "חברה", "girlfriend|חברה|חברתי|החברה"), BOYFRIEND("boyfriend", "בן זוג", "boyfriend|בן זוג|בן הזוג"), PARTNER("partner", "בת זוג", "partner|בת זוג|בת הזוג"),
    SON("son", "בן", "son|בן|הבן|בני"), DAUGHTER("daughter", "בת", "daughter|בת|הבת|בתי"),
    GRANDMOTHER("grandmother", "סבתא", "grandmother|grandma|סבתא"), GRANDFATHER("grandfather", "סבא", "grandfather|grandpa|סבא"),
    AUNT("aunt", "דודה", "aunt|דודה|הדודה"), UNCLE("uncle", "דוד", "uncle|דוד|הדוד"), COUSIN("cousin", "בן דוד", "cousin|בן דוד|בת דודה|בן הדוד|בת הדודה"),
    BOSS("boss", "בוס", "boss|manager|בוס|הבוס|בוסית|הבוסית|מנהל|המנהל|מנהלת|המנהלת"), TEACHER("teacher", "מורה", "teacher|מורה|המורה"),
    DOCTOR("doctor", "רופא", "doctor|רופא|הרופא|רופאה|הרופאה"), BEST_FRIEND("best friend", "החבר הכי טוב", "best friend|החבר הכי טוב|החברה הכי טובה"), NEIGHBOR("neighbor", "שכן", "neighbor|neighbour|שכן|השכן|שכנה|השכנה"),
    ROOMMATE("roommate", "שותף לדירה", "roommate|flatmate|שותף|השותף|שותפה|השותפה"), LANDLORD("landlord", "בעל הדירה", "landlord|landlady|בעל הבית|בעל הדירה|בעלת הדירה");

    private val all by lazy { words.split('|').toSet() }
    companion object {
        /** Instead of "I could not find my brother": how to say who it is. Null when [said] is no relation. */
        fun unknown(said: String): LocalizedText? = of(said)?.let { LocalizedText("אני עוד לא יודע מי זה. אפשר לומר: \"${it.hebrew} שלי זה\" ואז את השם. צריך להפעיל את \"מי זה מי\" בהגדרות > תוספות חכמות.", "I do not know who that is yet. You can say: \"my ${it.english} is\" and then the name. Who's who has to be on in Settings > Smart extras.") }

        fun of(said: String): Relation? {
            val plain = said.lowercase().trim().removePrefix("my ").removePrefix("the ").removeSuffix(" שלי").trim()
            return entries.find { plain in it.all }
        }
    }
}

/** Who is who to this person. Only what the user said, and only on the phone. Everyone in the phone's profiles has their own. */
@Singleton
class Relatives @Inject constructor(private val settings: SettingsStore, private val gate: Gate) {
    val all = settings.settings.map { read(it.relatives) }
    suspend fun save(relation: Relation, name: String) = settings.update { it.copy(relatives = write(read(it.relatives) + (relation to name.replace('\n', ' ').replace('\t', ' ').trim()))) }
    suspend fun forget(relation: Relation) = settings.update { it.copy(relatives = write(read(it.relatives) - relation)) }

    /** "my brother" becomes the name of the contact. Null for any other word, and then it is searched as it is. */
    suspend fun name(said: String): String? {
        val relation = Relation.of(said) ?: return null
        val now = settings.current()
        return if (!now.whosWho || gate.kids) null else read(now.relatives)[relation]
    }

    companion object {
        fun read(lines: String): Map<Relation, String> = lines.lines().mapNotNull { line -> val (key, name) = line.split('\t').takeIf { it.size == 2 } ?: return@mapNotNull null; Relation.entries.find { it.name == key }?.let { it to name } }.toMap()
        fun write(all: Map<Relation, String>) = all.entries.joinToString("\n") { "${it.key.name}\t${it.value}" }
    }
}
