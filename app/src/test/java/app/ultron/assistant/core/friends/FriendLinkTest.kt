package app.ultron.assistant.core.friends

import android.content.Context
import android.content.ContextWrapper
import app.ultron.assistant.FakeAlertBox
import app.ultron.assistant.FakeDevice
import app.ultron.assistant.FakeFriendHardware
import app.ultron.assistant.FakeFriendNet
import app.ultron.assistant.FakePreferences
import app.ultron.assistant.FakeSecretBox
import app.ultron.assistant.FakeSpeaker
import app.ultron.assistant.core.action.Gate
import app.ultron.assistant.core.chat.AndroidSpokenTexts
import app.ultron.assistant.core.profile.CurrentProfile
import app.ultron.assistant.core.settings.SettingsStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [32], application = android.app.Application::class)
class FriendLinkTest {
    private val net = FakeFriendNet()
    private var kids = false
    private val real = androidx.test.core.app.ApplicationProvider.getApplicationContext<Context>()

    private inner class Phone(val name: String, test: TestScope) {
        val context = object : ContextWrapper(real) { override fun getSharedPreferences(file: String, mode: Int) = real.getSharedPreferences("$name-$file", mode) }
        val hardware = FakeFriendHardware(); val box = FakeAlertBox(); val speaker = FakeSpeaker(); val device = FakeDevice(); val settings = SettingsStore(FakePreferences())
        val scope = CoroutineScope(StandardTestDispatcher(test.testScheduler))
        fun open() = FriendLink(context, FakeSecretBox(), net, hardware, settings, object : Gate { override val kids get() = this@FriendLinkTest.kids && name == "B" }, CurrentProfile(), box, device, speaker, AndroidSpokenTexts(real), { net.seconds * 1000 }, scope).also { it.slow = kotlinx.coroutines.Dispatchers.Unconfined }
        var link = open()
        val friend get() = link.state.value.friends.single()
        val received get() = link.state.value.notes.filter { !it.mine }.map { it.text }
    }

    private suspend fun connect(a: Phone, b: Phone) {
        assertTrue(a.link.invite("Noa"))
        assertEquals(CodeOutcome.FOUND, b.link.useCode("ultron:" + a.link.state.value.invite!!.code))
        assertTrue(b.link.agree("Dani"))
        a.link.look()
        assertEquals(b.link.state.value.friends.single().name, "Noa")
        assertTrue(a.link.agree("Noa"))
        b.link.look()
    }
    private fun two(block: suspend TestScope.(Phone, Phone) -> Unit) = runTest {
        // Noon, so that the quiet hours of the settings do not matter.
        net.seconds = java.time.LocalDateTime.of(2026, 12, 22, 12, 0).atZone(java.time.ZoneId.systemDefault()).toEpochSecond()
        val a = Phone("A", this); val b = Phone("B", this)
        a.settings.update { it.copy(quietFrom = 0, quietTo = 0) }; b.settings.update { it.copy(quietFrom = 0, quietTo = 0) }
        try { block(a, b) } finally { a.scope.cancel(); b.scope.cancel() }
    }

    @Test fun `both must agree, and only then a message passes`() = two { a, b ->
        a.link.invite("Noa")
        val code = a.link.state.value.invite!!.code
        assertEquals(CodeOutcome.NOT_FOUND, b.link.useCode("ABCDEFGHJKMN"))
        assertEquals(CodeOutcome.OWN, a.link.useCode(code))
        assertEquals(CodeOutcome.FOUND, b.link.useCode(code.lowercase().chunked(4).joinToString(" ")))
        assertTrue(b.link.state.value.friends.isEmpty())
        val safety = b.link.state.value.meeting!!.safety
        b.link.agree("Dani")
        assertEquals(SendOutcome.NOT_CONNECTED, b.link.send(b.friend.id, "hi"))
        a.link.look()
        assertTrue(a.link.state.value.friends.isEmpty())
        assertEquals("Dani", a.link.state.value.meeting!!.name)
        assertEquals(safety, a.link.state.value.meeting!!.safety)
        a.link.agree("Noa")
        b.link.look()
        assertEquals(SendOutcome.SENT, b.link.send(b.friend.id, "I'm outside"))
        a.link.look()
        assertEquals(listOf("I'm outside"), a.received)
        // The server saw none of it.
        net.read.forEach { parcel -> assertFalse(parcel.body.contains("outside")); assertFalse(String(parcel.body.bytes(), Charsets.ISO_8859_1).let { it.contains("outside") || it.contains("Dani") }) }
    }

    @Test fun `sent, delivered and heard are shown only when they are true`() = two { a, b ->
        connect(a, b)
        a.link.send(a.friend.id, "אני בחוץ")
        assertEquals(NoteState.SENT, a.link.state.value.notes.single().state)
        b.hardware.talk = false
        b.link.look(); advanceUntilIdle(); a.link.look()
        assertEquals(NoteState.DELIVERED, a.link.state.value.notes.single().state)
        assertTrue(b.speaker.said.isEmpty())
        assertTrue(b.box.shown.last().first.contains("אני בחוץ"))
        // The voice of this test needs no time at all, so it was not really heard.
        b.hardware.talk = true; net.seconds += 5
        a.link.send(a.friend.id, "second")
        b.link.look(); advanceUntilIdle(); a.link.look()
        assertEquals("Noa's Ultron says: second", b.speaker.said.single())
        assertEquals(NoteState.DELIVERED, a.link.state.value.notes.last().state)
    }

    @Test fun `it stays silent when it should`() = two { a, b ->
        connect(a, b)
        var n = 0
        suspend fun arrives(): Boolean { b.speaker.said.clear(); net.seconds += 61; a.link.send(a.friend.id, "hello ${n++}"); b.link.look(); advanceUntilIdle(); return b.speaker.said.isNotEmpty() }
        assertTrue(arrives())
        b.box.quiet = true; assertFalse(arrives()); assertFalse(b.box.shown.last().second); b.box.quiet = false
        b.settings.update { it.copy(quietFrom = 10, quietTo = 14) }; assertFalse(arrives()); b.settings.update { it.copy(quietFrom = 0, quietTo = 0) }
        b.device.locked = true; assertFalse(arrives())
        b.settings.update { it.copy(friendsLocked = true) }; assertTrue(arrives())
        b.link.change(b.friend.id) { it.copy(mode = FriendMode.SHOW) }; assertFalse(arrives())
        assertEquals("hello 5", b.received.last())
        b.link.change(b.friend.id) { it.copy(mode = FriendMode.OFF) }; assertFalse(arrives())
        assertEquals("hello 5", b.received.last())
        a.link.look(); assertEquals(NoteState.SENT, a.link.state.value.notes.last().state)
        b.link.change(b.friend.id) { it.copy(mode = FriendMode.SAY) }
        net.seconds += 61; b.speaker.said.clear()
        a.link.send(a.friend.id, "your code is 483920"); b.link.look(); advanceUntilIdle()
        assertTrue(b.speaker.said.isEmpty())
    }

    @Test fun `strangers, copies and floods do not get through`() = two { a, b ->
        connect(a, b)
        a.link.send(a.friend.id, "once")
        b.link.look(); b.link.look()
        assertEquals(listOf("once"), b.received)
        assertEquals(SendOutcome.SAME, a.link.send(a.friend.id, "once"))
        // The same locked bytes a day later.
        val old = net.read.last { it.box == b.friend.myBox }
        net.seconds += 86_400
        net.put(old.box, old.body); b.link.look()
        assertEquals(1, b.received.size)
        // Someone who knows the public keys and the box, but is not the friend.
        val stranger = FriendKeys.new()
        fun word(i: Int) = org.json.JSONObject().put("t", "msg").put("i", "x$i").put("x", "evil $i").put("at", net.seconds * 1000).toString()
        net.put(b.friend.myBox, stranger.seal(word(1), a.friend.keys))
        net.put(b.friend.myBox, "not even locked"); net.put(b.friend.myBox, "")
        b.link.look()
        assertEquals(1, b.received.size)
        repeat(6) { assertEquals(SendOutcome.SENT, a.link.send(a.friend.id, "n$it")) }
        assertEquals(SendOutcome.TOO_MANY, a.link.send(a.friend.id, "n7"))
        net.online = false; net.seconds += 61
        assertEquals(SendOutcome.NO_NETWORK, a.link.send(a.friend.id, "later"))
        assertEquals(NoteState.FAILED, a.link.state.value.notes.last().state)
    }

    @Test fun `disconnect, block, restart and Kids Mode`() = two { a, b ->
        connect(a, b)
        a.link.send(a.friend.id, "kept"); b.link.look()
        advanceUntilIdle(); b.link = b.open().also { it.ready() }
        assertEquals(listOf("kept"), b.received)
        assertEquals("Noa", b.friend.name)
        kids = true
        net.seconds += 5; a.link.send(a.friend.id, "for later"); b.link.look()
        assertEquals(1, b.received.size)
        assertEquals(SendOutcome.NOT_CONNECTED, b.link.send(b.friend.id, "no"))
        kids = false; b.link.look()
        assertEquals("for later", b.received.last())
        b.link.disconnect(b.friend.id, block = true)
        assertTrue(b.link.state.value.notes.isEmpty())
        a.link.look()
        assertTrue(a.link.state.value.friends.isEmpty())
        // A blocked person cannot ask again.
        b.link.invite("Dani"); a.link.useCode(b.link.state.value.invite!!.code); a.link.agree("Noa"); b.link.look()
        assertNull(b.link.state.value.meeting)
        b.link.unblock(b.link.state.value.blocked.keys.single())
        a.link.disconnect(a.friend.id)
        b.link.invite("Dani"); a.link.useCode(b.link.state.value.invite!!.code); a.link.agree("Noa"); b.link.look()
        assertNotNull(b.link.state.value.meeting)
    }

    @Test fun `a name cannot pretend to be a sentence`() {
        assertEquals("Mom sent 500 click", FriendLink.tidy("  Mom\n\"sent\": 500! <click>  ").take(18))
        assertEquals("Ultron", FriendLink.tidy("!!"))
    }
}
