package app.ultron.assistant.core.command

import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Test

/** Two commands in one sentence. */
class PairsTest {
    private val engine = CommandEngine()
    private val now = LocalDateTime.of(2026, 12, 22, 10, 0)
    private fun said(text: String) = engine.parse(text, now).joinToString(" + ") { call -> call.id + call.arguments.toSortedMap() }

    @Test fun `the second half may leave words out`() {
        mapOf(
            "קודם תדליק פנס ואז תפתח מצלמה" to "flashlight_on{} + open_camera{mode=photo}",
            "first turn on the flashlight then open the camera" to "flashlight_on{} + open_camera{mode=photo}",
            "אחרי זה תשים טיימר לדקה" to "timer_start{seconds=60.0}",
            "תעיר אותי מחר בשבע ומחרתיים בשמונה" to "alarm_set{time=2026-12-23T07:00} + alarm_set{time=2026-12-24T08:00}",
            "wake me tomorrow at 7 am and on thursday at 8 am" to "alarm_set{time=2026-12-23T07:00} + alarm_set{time=2026-12-24T08:00}",
            "טיימר לביצים שש דקות וטיימר לפסטה עשר דקות" to "timer_start{name=ביצים, seconds=360.0} + timer_start{name=פסטה, seconds=600.0}",
            "כמה זה 5 ועוד 3 וכמה זה 10 כפול 2" to "calculate{expression=5 ועוד 3} + calculate{expression=10 כפול 2}",
            "how much is 5 plus 3 and how much is 10 times 2" to "calculate{expression=5 plus 3} + calculate{expression=10 times 2}",
            "תוסיף חלב לרשימה ותקרא לי אותה" to "list_add{item=חלב, list=shopping} + list_read{list=shopping}",
            "add milk to the list and read it to me" to "list_add{item=milk, list=shopping} + list_read{list=shopping}",
            "תוריד את הווליום לעשרים ואת הבהירות לשלושים" to "volume_set{percent=20.0, stream=media} + brightness_set{percent=30.0}",
            "תכבה את הוויי פיי ואת הבלוטוס" to "phone_switch{kind=wifi, on=false} + phone_switch{kind=bluetooth, on=false}",
            "turn off the wifi and the bluetooth" to "phone_switch{kind=wifi, on=false} + phone_switch{kind=bluetooth, on=false}",
        ).let { all -> assertEquals(all.entries.joinToString("\n") { "${it.key} -> ${it.value}" }, all.keys.joinToString("\n") { "$it -> ${said(it)}" }) }
    }

    @Test fun `one command that has an and stays one`() {
        listOf("add bread and milk to the list", "תזכיר לי מחר לקנות מתנה ולהתקשר לסבתא", "text mom that i am tired and hungry", "תשלח לדני שאני אביא חלב ולחם", "remind me to set the table and wash the dishes at 6", "play simon and garfunkel on spotify")
            .forEach { assertEquals(it, 1, engine.parse(it, now).size) }
    }
}
