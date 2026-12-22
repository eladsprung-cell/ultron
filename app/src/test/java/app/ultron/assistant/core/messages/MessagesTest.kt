package app.ultron.assistant.core.messages

import app.ultron.assistant.FakeAlerts
import app.ultron.assistant.FakeChatMessageDao
import app.ultron.assistant.FakeContacts
import app.ultron.assistant.actions.describe
import app.ultron.assistant.actions.visible
import app.ultron.assistant.core.phone.ContactNumber
import app.ultron.assistant.core.speech.Language
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [32], application = android.app.Application::class)
class MessagesTest {
    private fun alert(app: String, title: String, vararg lines: String, group: Boolean = false, reply: Boolean = true) =
        Alert("$app/$title", app, app.substringAfterLast('.'), title, lines.mapIndexed { i, it -> AlertLine(title, it, i + 1L) }, group, reply, true)

    @Test fun `one-time codes are found in both languages`() {
        listOf(
            "Your verification code is 482913", "G-482913 is your Google verification code", "קוד האימות שלך: 5521", "123 456 is your login code",
            "הסיסמה החד-פעמית שלך היא 884213", "Use OTP 9921 to sign in", "482913", "WhatsApp code: 123-456. Don't share it",
        ).forEach { assertTrue(it, MessageFilter.hasCode(it)) }
        listOf("See you at 1830", "It costs ₪4500", "נפגש ברחוב הרצל 1234", "Meet me at 18:30, bring the login page draft", "The code is ready for review")
            .forEach { assertFalse(it, MessageFilter.hasCode(it)) }
    }

    @Test fun `bank messages are hidden and friends are not`() {
        assertTrue(MessageFilter.isBank("com.leumi.leumiwallet", "Leumi", "Hi"))
        assertTrue(MessageFilter.isBank("com.samsung.android.messaging", "ISRACARD", "בוצעה עסקה בסך 120"))
        assertTrue(MessageFilter.isBank("com.samsung.android.messaging", "בנק הפועלים", "שלום"))
        assertFalse(MessageFilter.isBank("com.whatsapp", "Dani", "I am at the bank, back soon"))
        assertFalse(MessageFilter.isBank("com.whatsapp", "דני כהן", "אני בבנק"))
    }

    @Test fun `what did I miss hides codes and muted apps`() {
        val all = listOf(
            alert("com.whatsapp", "Dani", "Hi", "Are you there?"), alert("com.google.sms", "Google", "G-123456 is your verification code"),
            alert("com.instagram.android", "Instagram", "New follower"),
        )
        val (seen, hidden) = visible(all, setOf("com.instagram.android"))
        assertEquals(listOf("Dani"), seen.map { it.title })
        assertEquals(1, hidden)
        assertEquals("whatsapp:\nDani wrote: Hi. Are you there?", describe(seen, Language.ENGLISH))
        assertEquals("whatsapp:\nDani כתב/ה: Hi. Are you there?", describe(seen, Language.HEBREW))
    }

    @Test fun `messages are kept once and without codes`() = runBlocking {
        val dao = FakeChatMessageDao()
        val incoming = IncomingMessages(dao)
        val first = alert("com.whatsapp", "Dani", "Hi")
        incoming.save(listOf(first))
        incoming.save(listOf(alert("com.whatsapp", "Dani (2 messages)", "Hi", "Your code is 123456"), alert("com.other", "X", "Y")))
        assertEquals(listOf("Hi"), dao.saved.value.map { it.text })
    }

    @Test fun `finds contacts first and then people who wrote`() = runBlocking {
        val contacts = FakeContacts(ContactNumber("Dani Cohen", "050-1234567", "Mobile", false))
        val alerts = FakeAlerts(listOf(alert("com.whatsapp", "Noa", "Hi")))
        assertEquals(listOf("Dani Cohen"), findRecipients("dani", contacts, true, alerts.now.value).map { it.name })
        assertEquals(listOf(Recipient("Noa", null)), findRecipients("noa", contacts, true, alerts.now.value))
        assertTrue(findRecipients("dani", contacts, false, alerts.now.value).isEmpty())
    }
}
