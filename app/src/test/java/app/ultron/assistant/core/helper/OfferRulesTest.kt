package app.ultron.assistant.core.helper

import app.ultron.assistant.core.control.ScreenItem
import app.ultron.assistant.core.control.ScreenView
import app.ultron.assistant.core.speech.Language
import java.io.File
import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pretend chats and pages in both languages. The numbers go to docs/PROGRESS.md. */
class OfferRulesTest {
    private val now = LocalDateTime.of(2026, 12, 23, 12, 0) // A Wednesday.
    private fun chat(vararg lines: String, app: String = "com.whatsapp", rtl: Boolean = false) = ScreenView(app, app, listOf(ScreenItem(1, "Chat", right = 1080)) + lines.mapIndexed { i, line ->
        val mine = line.startsWith("ME ")
        val right = mine != rtl
        ScreenItem(i + 2, line.removePrefix("ME "), left = if (right) 500 else 20, right = if (right) 1060 else 580, top = 100 * i)
    }, rtl = rtl)
    private fun page(vararg lines: String, app: String = "com.android.chrome") = ScreenView(app, app, lines.mapIndexed { i, line -> ScreenItem(i + 1, line, left = 20, right = 1060) })
    private fun kinds(view: ScreenView, mine: Language = Language.HEBREW) = OfferRules.find(view, now, mine).map { it.kind }

    private val english = "The city council said on Monday that the new line of the light rail is going to open in the spring, and that the first trains are already in the depot. " +
        "The tests have been going on for months, and the engineers say that most of the problems with the signals were found and fixed. "

    private val useful = listOf(
        chat("Are you home?", "ME I'll call you tomorrow") to OfferKind.REMINDER,
        chat("ME I will send you the file on Sunday at 10") to OfferKind.REMINDER,
        chat("ME I need to pay the plumber tomorrow at 9") to OfferKind.REMINDER,
        chat("מה קורה?", "ME אתקשר אליך מחר", rtl = true) to OfferKind.REMINDER,
        chat("ME אני אביא את הספר ביום ראשון", rtl = true) to OfferKind.REMINDER,
        chat("ME אשלח לך את זה מחר ב-10:00", rtl = true) to OfferKind.REMINDER,
        chat("Friday at 8 at my place?") to OfferKind.EVENT,
        chat("Dinner tomorrow at 19:30?") to OfferKind.EVENT,
        chat("Team meeting on Sunday at 14:00") to OfferKind.EVENT,
        chat("ניפגש מחר ב-20:00?", rtl = true) to OfferKind.EVENT,
        chat("ארוחת ערב אצלי ביום שישי ב-19:00", rtl = true) to OfferKind.EVENT,
        chat("יש אימון ביום חמישי ב-18:30", rtl = true) to OfferKind.EVENT,
        chat("אנחנו ברחוב דיזנגוף 99, תל אביב", rtl = true) to OfferKind.NAVIGATE,
        page("Cafe Noa", "12 Herzl Street, Tel Aviv", app = "com.instagram.android") to OfferKind.NAVIGATE,
        chat("המספר של השרברב 052-345 6789", rtl = true) to OfferKind.CALL,
        page("Contact us", "Call 03-522 1234") to OfferKind.CALL,
        page("Your parcel", "Tracking number RR123456789IL") to OfferKind.TRACK,
        page("Shipped with UPS", "1Z999AA10123456784") to OfferKind.TRACK,
        chat("ME היי", "אתה בא איתנו?", rtl = true) to OfferKind.REPLY,
        chat("ME hi", "Do you like the new one?") to OfferKind.REPLY,
        page(english) to OfferKind.TRANSLATE,
        page("הכתבה המלאה. ".repeat(5) + "העירייה הודיעה ביום שני שהקו החדש של הרכבת הקלה ייפתח באביב, ושהרכבות הראשונות כבר נמצאות בדיפו. ".repeat(3)) to OfferKind.TRANSLATE,
        page(english.repeat(5)) to OfferKind.SUMMARIZE,
    )
    private val nothing = listOf(
        chat("ok", "ME thanks"), chat("lol", "ME haha"), chat("ME I'll be fine"), chat("ME I won't call tomorrow"), chat("I can't make it tomorrow at 8, dinner is cancelled"),
        chat("ME we talked yesterday at 10"), chat("סבבה", "ME תודה", rtl = true), chat("ME אני לא אתקשר מחר", rtl = true), chat("לא יכול לבוא מחר ב-20:00 לארוחה", rtl = true),
        chat("היה כיף אתמול", rtl = true), page("Settings", "Wi-Fi", "Bluetooth"), page("Score 3:2", "Half time 45:00"), page("Price 1,299.90", "Add to cart"),
        page("Order 123456", "Delivered"), page("הגדרות", "רשת", "תצוגה"), chat("ME maybe I'll come tomorrow"), page("Playlist", "Song 1", "3:45"),
    )

    @Test fun `useful offers are found and nothing else is offered`() {
        val missed = useful.filter { (view, kind) -> kind !in kinds(view, if (kind == OfferKind.TRANSLATE && view.items.any { it.label.any { c -> c in 'א'..'ת' } }) Language.ENGLISH else Language.HEBREW) }
        val wrong = nothing.filter { kinds(it).isNotEmpty() }
        val report = "useful ${useful.size - missed.size} of ${useful.size}, wrong ${wrong.size} of ${nothing.size}\nMISSED\n${missed.joinToString("\n") { "${it.second}: ${it.first.items.drop(0).map { i -> i.label.take(60) }} -> ${kinds(it.first)}" }}\nWRONG\n${wrong.joinToString("\n") { "${it.items.map { i -> i.label }} -> ${kinds(it)}" }}"
        File("build/helper.txt").writeText(report)
        assertTrue(report, missed.isEmpty() && wrong.isEmpty())
    }

    @Test fun `private screens are always skipped`() {
        val own = "app.ultron.assistant"
        val private = listOf(
            page("Balance 1,200", app = "com.leumi.leumiwallet"), page("Pay", app = "com.paypal.android.p2pmobile"), page("Logins", app = "com.x8bit.bitwarden"), page("Codes", app = "com.google.android.apps.authenticator2"),
            page("Anything", app = "com.example.thevault"), page("Anything", app = "com.example.vault"), ScreenView("com.other.name", "The Vault", listOf(ScreenItem(1, "Hello"))),
            page("You've gone Incognito", "Search"), page("גלישה בסתר", "חיפוש"), ScreenView("com.shop", "Shop", listOf(ScreenItem(1, "x")), hasSecret = true),
            page("Your verification code is 482913", app = "com.whatsapp"), page("קוד האימות שלך הוא 482913", app = "com.whatsapp"), page("Card number", "Expiry date"), page("Chat", app = own), page("Hello", app = "com.skipped"),
            ScreenView("com.shop", "Shop", listOf(ScreenItem(1, "Password", field = true), ScreenItem(2, "Sign in", clickable = true))),
        )
        private.forEach { assertTrue(it.app + it.items, OfferRules.isPrivate(it, own, setOf("com.skipped"))) }
        listOf(page(english), chat("Friday at 8 at my place?")).forEach { assertFalse(OfferRules.isPrivate(it, own, emptySet())) }
    }

    @Test fun `unclear plans are told apart, and a bad answer is thrown away`() {
        assertEquals("dinner at my place on the weekend, after eight", OfferRules.unsure(chat("dinner at my place on the weekend, after eight"), now))
        assertEquals("נפגש בסופש בערב", OfferRules.unsure(chat("נפגש בסופש בערב", rtl = true), now))
        assertNull(OfferRules.unsure(chat("nice weather"), now))
        assertNull(OfferRules.unsure(page("dinner at my place on the weekend"), now))
        assertEquals(LocalDateTime.of(2026, 12, 25, 20, 0), OfferRules.answer("EVENT|2026-12-25T20:00", "x", "a", now)!!.time!!.time)
        listOf("NONE", "EVENT|2020-01-01T10:00", "EVENT|soon", "Sure! I sent it", "EVENT|2036-01-01T10:00").forEach { assertNull(it, OfferRules.answer(it, "x", "a", now)) }
    }

    @Test fun `a code is found next to its word, and an article about codes is not a secret`() {
        assertTrue(app.ultron.assistant.core.messages.MessageFilter.hasCode("word ".repeat(100) + "Your verification code is. 483920. Do not share it."))
        assertFalse(app.ultron.assistant.core.messages.MessageFilter.hasCode("The PIN was invented long ago. " + "Banks used it slowly. ".repeat(20) + "In 1967 the first machine opened."))
        assertEquals("call ••• now 1 2 3 4", OfferRules.forCloud("call 052-123 4567 now 1 2 3 4"))
    }

    @Test fun `personal numbers do not go to the cloud`() {
        val sent = OfferRules.forCloud("THEM: call 052-345 6789 or dana@example.com\nID 123456782\nYour code is 482913\nDinner at 19:30 for 4")
        listOf("6789", "dana@", "123456782", "482913").forEach { assertFalse(sent, it in sent) }
        assertTrue(sent, "Dinner at 19:30 for 4" in sent)
    }
}
