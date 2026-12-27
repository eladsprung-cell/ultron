package app.ultron.assistant.actions

import app.ultron.assistant.core.action.ActionGroup
import app.ultron.assistant.core.action.ActionResult
import app.ultron.assistant.core.action.LocalizedText
import app.ultron.assistant.core.action.UltronAction
import app.ultron.assistant.core.action.action
import app.ultron.assistant.core.action.done
import app.ultron.assistant.core.action.failed
import app.ultron.assistant.core.action.number
import app.ultron.assistant.core.action.text
import app.ultron.assistant.core.info.InfoTexts
import app.ultron.assistant.core.know.Handbook
import app.ultron.assistant.core.schedule.Now
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import javax.inject.Inject
import kotlin.math.roundToInt

/** Small answers from the phone itself: seasons, areas, calories and playing cards. */
class HandbookActions @Inject constructor(private val now: Now) : ActionGroup {
    private fun today(): LocalDate = Instant.ofEpochMilli(now.millis()).atZone(ZoneId.systemDefault()).toLocalDate()
    private fun said(value: Double) = InfoTexts.number(Math.round(value * 100) / 100.0)
    private fun days(count: Long) = when (count) { 0L -> LocalizedText("היום", "today"); 1L -> LocalizedText("מחר", "tomorrow"); 2L -> LocalizedText("בעוד יומיים", "in 2 days"); else -> LocalizedText("בעוד $count ימים", "in $count days") }

    override val actions: List<UltronAction> = listOf(
        action("season_left", "כמה זמן עד עונה או סוף שבוע", "How many days are left until a season of the year or the weekend", text("what", "עד מה", "summer, autumn, winter, spring or weekend")) {
            val today = today(); val what = it.text("what")
            if (what == "weekend") {
                if (today.dayOfWeek == DayOfWeek.FRIDAY || today.dayOfWeek == DayOfWeek.SATURDAY) return@action done("זה כבר סוף השבוע.", "It is the weekend now.")
                val left = days(ChronoUnit.DAYS.between(today, today.with(java.time.temporal.TemporalAdjusters.next(DayOfWeek.FRIDAY))))
                return@action done("יום שישי ${left.hebrew}.", "Friday is ${left.english}.")
            }
            val (season, date, left) = Handbook.season(what, today) ?: return@action ActionResult.NotUnderstood(LocalizedText("לא הבנתי איזו עונה.", "I did not understand which season."))
            done("${season.name.hebrew} מתחיל ${days(left).hebrew}, בערך ב-${date.dayOfMonth}.${date.monthValue}.", "${season.name.english} starts ${days(left).english}, around ${date.month.getDisplayName(java.time.format.TextStyle.FULL, java.util.Locale.ENGLISH)} ${date.dayOfMonth}.")
        },
        action("shape_area", "שטח של צורה", "The area of a circle, square, rectangle or triangle", text("shape", "צורה", "circle, square, rectangle or triangle"), number("a", "מידה", "The radius, the side, or the base"), number("b", "מידה שנייה", "The other side, or the height", required = false)) {
            val area = Handbook.area(it.text("shape"), it.number("a"), it.numberOrNull("b")) ?: return@action failed("צריך מידות גדולות מאפס, ולמלבן ולמשולש צריך שתיים.", "I need sizes above zero, and two of them for a rectangle or a triangle.")
            done("השטח הוא ${said(area)}, ביחידות מרובעות.", "The area is ${said(area)} square units.")
        },
        action("food_calories", "קלוריות במאכל", "About how many calories are in a usual portion of a common food", text("food", "מאכל", "The food")) {
            val food = Handbook.food(it.text("food")) ?: return@action ActionResult.NotUnderstood(LocalizedText("אין לי מספר למאכל הזה.", "I have no number for this food."))
val grams = Math.round(food.grams)
            done("${food.name.hebrew}, $grams גרם: בערך ${food.calories} קלוריות.", "${food.name.english}, $grams grams: about ${food.calories} calories.")
        },
        action("card_pick", "קלף אקראי", "Draws playing cards from a full deck", number("cards", "כמה קלפים", "How many. 1 when left out", required = false)) {
            val count = (it.numberOrNull("cards") ?: 1.0).roundToInt().coerceIn(1, 10)
            val drawn = DECK.shuffled().take(count)
            done(drawn.joinToString(", ") { card -> card.hebrew } + ".", drawn.joinToString(", ") { card -> card.english }.replaceFirstChar(Char::uppercase) + ".")
        },
    )

    internal companion object {
        private val SUITS = listOf(LocalizedText("לב", "hearts"), LocalizedText("יהלום", "diamonds"), LocalizedText("תלתן", "clubs"), LocalizedText("עלה", "spades"))
        private val RANKS = listOf(LocalizedText("אס", "ace")) + (2..10).map { LocalizedText("$it", "$it") } + listOf(LocalizedText("נסיך", "jack"), LocalizedText("מלכה", "queen"), LocalizedText("מלך", "king"))
        val DECK = SUITS.flatMap { suit -> RANKS.map { rank -> LocalizedText("${rank.hebrew} ${suit.hebrew}", "${rank.english} of ${suit.english}") } }
    }
}
