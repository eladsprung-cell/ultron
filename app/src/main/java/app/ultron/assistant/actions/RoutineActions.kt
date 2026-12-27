package app.ultron.assistant.actions

import app.ultron.assistant.core.Navigator
import app.ultron.assistant.core.action.ActionGroup
import app.ultron.assistant.core.action.ActionResult
import app.ultron.assistant.core.action.Arguments
import app.ultron.assistant.core.action.Choice
import app.ultron.assistant.core.action.LocalizedText
import app.ultron.assistant.core.action.Preparation
import app.ultron.assistant.core.action.UltronAction
import app.ultron.assistant.core.action.action
import app.ultron.assistant.core.action.done
import app.ultron.assistant.core.action.failed
import app.ultron.assistant.core.action.flag
import app.ultron.assistant.core.action.rejected
import app.ultron.assistant.core.action.text
import app.ultron.assistant.core.command.tokenize
import app.ultron.assistant.core.control.LinkOpener
import app.ultron.assistant.core.info.Place
import app.ultron.assistant.core.info.PlaceFinder
import app.ultron.assistant.core.language.AppLanguage
import app.ultron.assistant.core.permission.AppPermission
import app.ultron.assistant.core.phone.Earbuds
import app.ultron.assistant.core.profile.OwnerCheck
import app.ultron.assistant.core.profile.ProfileKind
import app.ultron.assistant.core.profile.Profiles
import app.ultron.assistant.core.routine.PlaceBook
import app.ultron.assistant.core.routine.Routine
import app.ultron.assistant.core.routine.Routines
import app.ultron.assistant.core.routine.Trigger
import app.ultron.assistant.core.routine.TriggerKind
import app.ultron.assistant.core.settings.SettingsStore
import app.ultron.assistant.core.speech.Say
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import javax.inject.Inject

class RoutineActions @Inject constructor(private val routines: Routines, private val places: PlaceBook, private val finder: PlaceFinder, private val navigator: Navigator) : ActionGroup {
    private val nameOf = text("name", "שם השגרה", "The routine's name or part of it")

    private suspend fun one(arguments: Arguments, question: (Routine) -> LocalizedText?): Preparation {
        val found = routines.find(arguments.text("name"))
        return when (found.size) {
            0 -> Preparation.NotUnderstood(LocalizedText("אין שגרה כזאת.", "There is no such routine."))
            1 -> Preparation.Ready(mapOf("name" to found[0].name, "id" to found[0].id), question(found[0]))
            else -> Preparation.Choose(LocalizedText("איזו שגרה?", "Which routine?"), found.take(6).map { Choice(it.name, mapOf("name" to it.name, "id" to it.id)) })
        }
    }

    private suspend fun Arguments.routine(): Routine? = (values["id"] as Long?)?.let { routines.find(it) }
    private val gone = failed("השגרה כבר לא קיימת.", "The routine no longer exists.")

    override val actions: List<UltronAction> = listOf(
        action(
            "routine_create", "שגרה חדשה", "Creates a routine: commands that run by themselves at a time, when charging starts or stops, at a battery level, with a Bluetooth device, or at a saved place",
            text("when", "מתי", "When, in the user's words, such as: every morning at 7, when I connect to the car, when I arrive home"), text("commands", "מה לעשות", "The commands, in the user's words, joined with 'and'"),
            unlock = true, confirm = true,
            prepare = { arguments ->
                val trigger = Trigger.read(tokenize(arguments.text("when")).map { it.word })
                val steps = routines.split(arguments.text("commands"))
                val wrong = routines.wrongLine(steps)
                when {
                    trigger == null -> rejected("לא הבנתי מתי להפעיל את השגרה.", "I did not understand when the routine should run.")
                    steps.isEmpty() -> rejected("לא הבנתי מה השגרה צריכה לעשות.", "I did not understand what the routine should do.")
                    wrong != null -> rejected("\"$wrong\" לא יכול להיות חלק משגרה.", "\"$wrong\" cannot be part of a routine.")
                    trigger.kind in PLACES && places.find(trigger.name) == null ->
                        rejected("אני עוד לא יודע איפה זה ${trigger.name}. כשנמצאים שם, אומרים: \"תשמור את המקום הזה בשם ${trigger.name}\".", "I do not know where ${trigger.name} is yet. When you are there, say: \"Save this place as ${trigger.name}\".")
                    else -> {
                        // "Remind me to call mom when I get home" is for the next time, not for every day from now on.
                        val once = trigger.kind != TriggerKind.TIME && routines.onlyReminds(steps) && !EVERY.containsMatchIn(arguments.text("when"))
                        val moment = trigger.describe().let { if (once) LocalizedText("פעם אחת, ${it.hebrew}", "Once, ${it.english.replaceFirstChar(Char::lowercase)}") else it }
                        val list = steps.joinToString(", ")
                        val name = "${arguments.text("when")}: $list".take(60)
                        Preparation.Ready(mapOf("trigger" to trigger.copy(once = once).toJson(), "steps" to steps.joinToString("\n"), "name" to name), LocalizedText("${moment.hebrew}: $list. לשמור את השגרה?", "${moment.english}: $list. Save this routine?"))
                    }
                }
            },
        ) { chosen ->
            routines.save(Routine(name = chosen.text("name"), trigger = chosen.text("trigger"), steps = chosen.text("steps")))
            val note = if (Trigger.from(chosen.text("trigger")).kind in PLACES) LocalizedText(" כדי שזה יעבוד צריך לאשר מיקום \"כל הזמן\" במסך ההרשאות.", " For this to work, allow location \"all the time\" on the permissions screen.") else LocalizedText("", "")
            done("השגרה נשמרה.${note.hebrew}", "The routine is saved.${note.english}")
        },
        action("routine_list", "השגרות שלי", "Tells which routines exist") {
            val all = routines.allNow()
            if (all.isEmpty()) return@action done("אין עדיין שגרות.", "There are no routines yet.")
            fun line(routine: Routine, hebrew: Boolean) = routine.on.describe().let { if (hebrew) it.hebrew else it.english } + ": " + routine.commands.joinToString(", ") + if (routine.enabled) "" else if (hebrew) " (כבויה)" else " (off)"
            ActionResult.Done(LocalizedText(all.joinToString("\n") { line(it, true) }, all.joinToString("\n") { line(it, false) }), isPrivate = true)
        },
        action("routine_open", "מסך השגרות", "Opens the routines screen", unlock = true) { navigator.open("routines"); done("אלה השגרות.", "Here are the routines.") },
        action("routine_run", "הפעלת שגרה עכשיו", "Runs a routine now", nameOf, unlock = true, prepare = { one(it) { null } }) { chosen ->
            val run = routines.run(chosen.routine() ?: return@action gone, speak = false)
            ActionResult.Done(LocalizedText(run.text, run.text), isPrivate = true)
        },
        action("routine_enable", "הדלקת שגרה", "Turns a routine on", nameOf, unlock = true, prepare = { one(it) { null } }) { chosen ->
            routines.enable(chosen.routine() ?: return@action gone, true); done("השגרה פעילה.", "The routine is on.")
        },
        action("routine_disable", "כיבוי שגרה", "Turns a routine off without deleting it", nameOf, unlock = true, prepare = { one(it) { null } }) { chosen ->
            routines.enable(chosen.routine() ?: return@action gone, false); done("השגרה כבויה.", "The routine is off.")
        },
        action("routine_delete", "מחיקת שגרה", "Deletes a routine", nameOf, unlock = true, confirm = true, prepare = { one(it) { r -> LocalizedText("למחוק את השגרה \"${r.name}\"?", "Delete the routine \"${r.name}\"?") } }) { chosen ->
            routines.delete((chosen.routine() ?: return@action gone).id); done("השגרה נמחקה.", "The routine is deleted.")
        },
        action("place_save", "שמירת המקום הזה", "Saves where the phone is now under a name, for routines", text("name", "שם המקום", "The name of the place"), permissions = setOf(AppPermission.LOCATION), unlock = true) { arguments ->
            val name = arguments.text("name").trim()
            val here = finder.precise() ?: return@action failed("לא הצלחתי למצוא את המיקום. כדאי לבדוק שהמיקום דלוק.", "I could not find the location. Check that location is on.")
            places.save(Place(name, here.latitude, here.longitude))
            routines.arm()
            done("שמרתי את המקום הזה בשם $name.", "I saved this place as $name.")
        },
        action("place_delete", "מחיקת מקום שמור", "Deletes a saved place", text("name", "שם המקום", "The name of the place"), unlock = true, confirm = true, prepare = { arguments ->
            val place = places.find(arguments.text("name"))
            if (place == null) Preparation.NotUnderstood(LocalizedText("אין מקום שמור כזה.", "There is no such saved place."))
            else Preparation.Ready(mapOf("name" to place.name), LocalizedText("למחוק את המקום \"${place.name}\"?", "Delete the place \"${place.name}\"?"))
        }) { chosen -> places.delete(chosen.text("name")); routines.arm(); done("המקום נמחק.", "The place is deleted.") },
    )

    private companion object {
        val PLACES = setOf(TriggerKind.ARRIVE, TriggerKind.LEAVE)
        val EVERY = Regex("""\b(?:every|each|whenever|always)\b|כל פעם|תמיד""", RegexOption.IGNORE_CASE)
    }
}

class PeopleActions @Inject constructor(
    private val profiles: Profiles, private val check: OwnerCheck, private val navigator: Navigator, private val settings: SettingsStore,
    private val earbuds: Earbuds, private val links: LinkOpener,
) : ActionGroup {
    override val actions: List<UltronAction> = listOf(
        action("profile_switch", "החלפת פרופיל", "Switches to another person's profile", text("name", "שם", "The person's name, 'me' or 'guest'"), unlock = true, prepare = { arguments ->
            val person = profiles.find(arguments.text("name"))
            if (person == null) Preparation.NotUnderstood(LocalizedText("אין פרופיל כזה.", "There is no such profile.")) else Preparation.Ready(mapOf("name" to person.name, "id" to person.id))
        }) { chosen ->
            val person = profiles.state.value.find(chosen.values.getValue("id") as Int) ?: return@action failed("אין פרופיל כזה.", "There is no such profile.")
            profiles.choose(person.id, AppLanguage.current())
            when (person.kind) {
                ProfileKind.GUEST -> done("עברתי לפרופיל אורח. מה שנאמר כאן יימחק ביציאה ממנו.", "Switched to the guest profile. What is said here is deleted when leaving it.")
                ProfileKind.OWNER -> done("חזרתי לפרופיל הראשי.", "Back to the main profile.")
                else -> done("עברתי לפרופיל של ${person.name}.", "Switched to the profile of ${person.name}.")
            }
        },
        action("profile_who", "הפרופיל הנוכחי", "Tells whose profile is used now") {
            val person = profiles.state.value.now
            when (person.kind) {
                ProfileKind.OWNER -> done("זה הפרופיל הראשי.", "This is the main profile.")
                ProfileKind.GUEST -> done("זה פרופיל האורח.", "This is the guest profile.")
                else -> done("זה הפרופיל של ${person.name}.", "This is the profile of ${person.name}.")
            }
        },
        action("profile_open", "מסך הפרופילים", "Opens the profiles screen", unlock = true) { navigator.open("profiles"); done("אלה הפרופילים.", "Here are the profiles.") },
        action("kids_on", "מצב ילדים", "Turns Kids Mode on. Leaving it needs the phone's fingerprint or PIN", unlock = true) {
            if (!check.possible) return@action failed("קודם צריך להגדיר נעילת מסך בטלפון, אחרת כל ילד יוכל לצאת.", "First set a screen lock on the phone, or any child could leave.")
            val child = profiles.state.value.people.find { it.kind == ProfileKind.KID } ?: profiles.add("", ProfileKind.KID)
            profiles.choose(child.id, AppLanguage.current())
            done("מצב ילדים פועל.", "Kids Mode is on.")
        },
        action("kids_off", "יציאה ממצב ילדים", "Leaves Kids Mode, after the phone's fingerprint or PIN") {
            when {
                !profiles.kids -> done("מצב ילדים כבוי.", "Kids Mode is off.")
                check.ask() -> { profiles.choose(app.ultron.assistant.core.profile.OWNER, AppLanguage.current()); done("יצאתי ממצב ילדים.", "Kids Mode is off now.") }
                else -> failed("נשארים במצב ילדים.", "Staying in Kids Mode.")
            }
        },
        action("backup_open", "גיבוי ושחזור", "Opens the backup screen", unlock = true) { navigator.open("backup"); done("כאן מגבים ומשחזרים.", "Here you back up and restore.") },
        action("feedback_open", "שליחת משוב", "Opens Send Feedback, which copies technical details", unlock = true) { navigator.open("feedback"); done("אפשר לקרוא את הפרטים לפני ההעתקה.", "You can read the details before copying.") },
        action("proactive_set", "התראות יזומות", "Turns an alert that Ultron starts by himself on or off", text("which", "meetings, battery, flights או all", "meetings, battery, flights or all"), flag("on", "דלוק", "On or off"), unlock = true) { arguments ->
            val which = arguments.text("which").lowercase()
            val on = arguments.flag("on")
            if (which !in setOf("meetings", "battery", "flights", "all")) return@action failed("אפשר לבחור פגישות, סוללה, טיסות או הכול.", "Choose meetings, battery, flights or all.")
            settings.update { it.copy(alertMeetings = if (which in setOf("meetings", "all")) on else it.alertMeetings, alertBattery = if (which in setOf("battery", "all")) on else it.alertBattery, alertFlights = if (which in setOf("flights", "all")) on else it.alertFlights) }
            if (on) done("בסדר, אני אזכיר מעצמי.", "All right, I will tell you by myself.") else done("בסדר, לא אזכיר את זה מעצמי.", "All right, I will not bring it up by myself.")
        },
        action("find_earbuds", "חיפוש האוזניות", "Finds connected Bluetooth earbuds with a loud sound, or tells when they were last connected", confirm = true, prepare = {
            val name = earbuds.connected()
            if (name == null) Preparation.Ready(emptyMap(), harmless = true)
            else Preparation.Ready(mapOf("ring" to name), LocalizedText("אני עומד להשמיע צליל חזק מאוד ב-$name. קודם להוציא מהאוזניים! הן מחוץ לאוזניים?", "I am about to play a very loud sound in $name. Take them out of your ears first! Are they out?"))
        }) { chosen ->
            if (chosen.values["ring"] != null) return@action if (earbuds.ring()) done("השמעתי צליל חזק באוזניות.", "I played a loud sound in the earbuds.") else failed("האוזניות התנתקו.", "The earbuds disconnected.")
            val seen = earbuds.lastSeen() ?: return@action failed("האוזניות לא מחוברות, ואין לי מידע על חיבור קודם. אני יכול להשמיע צליל רק באוזניות מחוברות.", "No earbuds are connected, and I know of no earlier connection. I can play a sound only in connected earbuds.")
            val at = LocalDateTime.ofInstant(Instant.ofEpochMilli(seen.at), ZoneId.systemDefault())
            val moment = if (at.toLocalDate() == LocalDate.now()) LocalizedText("היום ב-${Say.time(at)}", "today at ${Say.time(at)}") else Say.date(at.toLocalDate()).let { LocalizedText("ב-${it.hebrew} ב-${Say.time(at)}", "on ${it.english} at ${Say.time(at)}") }
            val shown = seen.place?.let { links.open("geo:${it.latitude},${it.longitude}?q=${it.latitude},${it.longitude}", emptyList()) } == true
            val place = if (shown) LocalizedText(" המקום פתוח במפה.", " The place is open on the map.") else LocalizedText(" אין לי מיקום שמור.", " I have no saved place.")
            ActionResult.Done(LocalizedText("${seen.name} לא מחוברות. החיבור האחרון או הניתוק היה ${moment.hebrew}.${place.hebrew}", "${seen.name} are not connected. They last connected or disconnected ${moment.english}.${place.english}"), isPrivate = true)
        },
    )
}
