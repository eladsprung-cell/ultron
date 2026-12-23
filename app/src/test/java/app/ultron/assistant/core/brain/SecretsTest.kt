package app.ultron.assistant.core.brain

import org.junit.Assert.assertEquals
import org.junit.Test

class SecretsTest {
    @Test fun `secrets are hidden`() {
        mapOf(
            "My wifi password is Blue-horse" to "My wifi password is •••",
            "the password: abc123, thanks" to "the password: •••, thanks",
            "Your code is 482913" to "Your code is •••",
            "482913 is your WhatsApp code" to "••• is your WhatsApp code",
            "הקוד שלך: 482-913" to "הקוד שלך: •••",
            "my pin code is 4821" to "my pin code is •••",
            "The verification code 339-221 came" to "The verification code ••• came",
            "הסיסמה שלי היא כלבלב7" to "הסיסמה שלי היא •••",
            "קוד האימות הוא 123456" to "קוד האימות הוא •••",
            "pay with 4111 1111 1111 1111 now" to "pay with ••• now",
            "IL62 0108 0000 0009 9999 999 is my account" to "••• is my account",
            "use AIza" + "SyA1234567890abcdefghijklmnopqrstuv" to "use •••",
        ).forEach { (text, hidden) -> assertEquals(hidden, Secrets.hide(text)) }
    }

    @Test fun `ordinary text stays as it is`() {
        listOf(
            "Write code in Python that sorts 1000 numbers", "My password is not working, what can I do?", "What is a good password manager?",
            "Call me at +972 50 123 4567", "In 2024 the population was 9900000", "order 1234567890123 is late", "כתוב לי קוד שמחשב 1000 מספרים",
            "איך בוחרים סיסמה חזקה?", "כמה זה 1234 כפול 5678?", "The door code of ethics",
        ).forEach { assertEquals(it, Secrets.hide(it)) }
    }
}
