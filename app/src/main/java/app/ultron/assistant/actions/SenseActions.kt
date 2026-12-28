package app.ultron.assistant.actions

import android.hardware.SensorManager
import app.ultron.assistant.core.action.ActionGroup
import app.ultron.assistant.core.action.ActionResult
import app.ultron.assistant.core.action.LocalizedText
import app.ultron.assistant.core.action.UltronAction
import app.ultron.assistant.core.action.action
import app.ultron.assistant.core.action.done
import app.ultron.assistant.core.action.failed
import app.ultron.assistant.core.sense.PhoneSenses
import app.ultron.assistant.core.sense.PhoneSenses.Sense
import javax.inject.Inject
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** A compass, a spirit level, the light in the room and the air pressure. Everything is measured and said on the phone, and nothing is kept. */
class SenseActions @Inject constructor(private val senses: PhoneSenses) : ActionGroup {
    private suspend fun feel(sense: Sense): FloatArray? = if (senses.has(sense)) senses.feel(sense) else null
    private fun missing(sense: Sense): ActionResult = if (senses.has(sense)) failed("החיישן לא ענה. אפשר לנסות שוב.", "The sensor did not answer. Please try again.") else failed("בטלפון הזה אין חיישן כזה.", "This phone has no such sensor.")

    override val actions: List<UltronAction> = listOf(
        action("compass_read", "מצפן", "Which way the top of the phone points, by its own compass") {
            val felt = feel(Sense.ROTATION) ?: return@action missing(Sense.ROTATION)
            val turned = FloatArray(9); SensorManager.getRotationMatrixFromVector(turned, felt)
            // How much of the phone's top edge points at the sky. When it stands, "forward" has no direction.
            if (abs(turned[7]) > STANDS) return@action failed("צריך להחזיק את הטלפון שטוח, כמו מגש, ולשאול שוב.", "Hold the phone flat, like a tray, and ask again.")
            val degrees = (Math.toDegrees(SensorManager.getOrientation(turned, FloatArray(3))[0].toDouble()).roundToInt() + 360) % 360
            val way = WAYS[((degrees + 22.5) / 45).toInt() % 8]
            done("החלק העליון של הטלפון פונה ל${way.hebrew}, $degrees מעלות. מתכת ומגנטים בסביבה, וגם כיסוי עם מגנט, יכולים להטעות.", "The top of the phone points ${way.english}, $degrees degrees. Metal and magnets nearby, also in a case, can mislead it.")
        },
        action("level_check", "פלס", "Whether the surface under the phone is level, and how much it leans") {
            val (x, y, z) = (feel(Sense.GRAVITY) ?: return@action missing(Sense.GRAVITY)).let { Triple(it[0].toDouble(), it[1].toDouble(), it[2].toDouble()) }
            val pull = sqrt(x * x + y * y + z * z); if (pull < 1) return@action missing(Sense.GRAVITY)
            val lean = (Math.toDegrees(acos((abs(z) / pull).coerceIn(0.0, 1.0))) * 10).roundToInt() / 10.0
            when {
                lean <= LEVEL -> done("ישר.", "It is level.")
                lean > 45 -> done("הטלפון עומד ולא שוכב. צריך להניח אותו על המשטח ולשאול שוב.", "The phone is standing. Lay it on the surface and ask again.")
                else -> {
                    val high = if (abs(y) >= abs(x)) (if (y > 0) LocalizedText("העליון", "top") else LocalizedText("התחתון", "bottom")) else if ((x > 0) == (z > 0)) LocalizedText("הימני", "right") else LocalizedText("השמאלי", "left")
                    done("יש שיפוע של $lean מעלות. הצד ${high.hebrew} של הטלפון גבוה יותר.", "It leans $lean degrees. The ${high.english} side of the phone is higher.")
                }
            }
        },
        action("light_level", "כמה אור יש", "How bright it is around the phone, in lux") {
            val lux = (feel(Sense.LIGHT) ?: return@action missing(Sense.LIGHT))[0]
            val shown = if (lux < 10) (lux * 10).roundToInt() / 10.0 else lux.roundToInt()
            // The numbers to compare with are Android's own.
            val like = when {
                lux < 1 -> LocalizedText("כמעט חושך.", "It is almost dark.")
                lux >= SensorManager.LIGHT_SHADE -> LocalizedText("זה אור שמש.", "That is sunlight.")
                lux >= SensorManager.LIGHT_OVERCAST -> LocalizedText("זה כמו בחוץ ביום מעונן.", "That is like outside on an overcast day.")
                else -> LocalizedText("לשם השוואה, בחוץ ביום מעונן יש בערך 10,000.", "For comparison, outside on an overcast day it is about 10,000.")
            }
            done("בערך $shown לוקס. ${like.hebrew}", "About $shown lux. ${like.english}")
        },
        action("air_pressure", "לחץ האוויר", "The air pressure around the phone, by its own sensor") {
            val pressure = (feel(Sense.PRESSURE) ?: return@action missing(Sense.PRESSURE))[0].roundToInt()
            done("לחץ האוויר כאן הוא $pressure הקטופסקל. הממוצע בגובה הים הוא 1013.", "The air pressure here is $pressure hectopascals. The average at sea level is 1013.")
        },
    )

    private companion object {
        const val STANDS = 0.85f
        const val LEVEL = 0.5
        val WAYS = listOf(
            LocalizedText("צפון", "north"), LocalizedText("צפון-מזרח", "north-east"), LocalizedText("מזרח", "east"), LocalizedText("דרום-מזרח", "south-east"),
            LocalizedText("דרום", "south"), LocalizedText("דרום-מערב", "south-west"), LocalizedText("מערב", "west"), LocalizedText("צפון-מערב", "north-west"),
        )
    }
}
