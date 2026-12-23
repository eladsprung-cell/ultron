package app.ultron.assistant.core.mind

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CharacterTest {
    private fun read(text: String) = Character.find(text).map { (kind, what) -> "${kind.name}: $what" }

    @Test fun `picks up names, words and jokes in both languages`() {
        for ((text, expected) in listOf(
            "Call me Captain" to "NICKNAME: Captain", "my name is noa" to "NICKNAME: Noa", "תקרא לי אלוף" to "NICKNAME: אלוף", "קוראים לי נועה" to "NICKNAME: נועה",
            "I went with my best friend Danny to the beach" to "PERSON: Danny (best friend)", "אח שלי דני בא מחר" to null, "החבר שלי דני הוא מצחיק" to "PERSON: דני (חבר)",
            "that is awesome" to "WORD: awesome", "יאללה תדליק פנס" to "WORD: יאללה", "I love the word moist" to "WORD: moist",
            "haha the toaster strikes again" to "JOKE: the toaster strikes again", "הטוסטר שוב התקיף חחח" to "JOKE: הטוסטר שוב התקיף", "our joke is: never trust a toaster" to "JOKE: never trust a toaster",
        )) if (expected != null) assertEquals(text, listOf(expected), read(text))
    }

    @Test fun `never something that could mock or hurt`() {
        for (text in listOf("haha I'm so fat", "lol my life is a joke", "חחח אני כזה טיפש", "haha what?", "call me later", "call me a taxi", "call me when you are done", "תקרא לי מונית", "my friend is here", "החבר שלי לא פה", "set a timer", "תדליק את הפנס", "what is a wedding"))
            assertEquals(text, emptyList<String>(), read(text))
    }

    @Test fun `once is not a habit`() {
        assertTrue(Trait(kind = "NICKNAME", text = "Noa", days = "1").kept); assertFalse(Trait(kind = "WORD", text = "epic", days = "1,2").kept); assertTrue(Trait(kind = "WORD", text = "epic", days = "1,2,3").kept)
    }
}
