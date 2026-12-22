package app.ultron.assistant.core.action

import app.ultron.assistant.core.permission.AppPermission
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ActionRegistryTest {
    private class FakeDevice(
        val granted: Set<AppPermission> = emptySet(),
        val online: Boolean = true,
        val locked: Boolean = false,
    ) : DeviceState {
        override fun isGranted(permission: AppPermission) = permission in granted
        override fun isOnline() = online
        override fun isLocked() = locked
    }

    private class FakeAction(override val definition: ActionDefinition) : UltronAction {
        var runs = 0
        override suspend fun execute(arguments: Map<String, Any>): ActionResult {
            runs++
            return ActionResult.Done()
        }
    }

    private val text = LocalizedText("פעולה", "Action")
    private fun action(id: String = "test_action", change: ActionDefinition.() -> ActionDefinition = { this }) =
        FakeAction(ActionDefinition(id, text).change())

    private fun registry(vararg actions: UltronAction, device: DeviceState = FakeDevice()) =
        ActionRegistry(actions.toSet(), device)

    @Test fun `empty registry knows nothing and runs nothing`() = runTest {
        val registry = registry()
        assertTrue(registry.definitions.isEmpty())
        assertNull(registry.find("flashlight_on"))
        assertEquals(ActionResult.UnknownAction("flashlight_on"), registry.run("flashlight_on"))
    }

    @Test fun `registered action runs`() = runTest {
        val action = action()
        assertEquals(ActionResult.Done(), registry(action).run("test_action"))
        assertEquals(1, action.runs)
    }

    @Test fun `duplicate and malformed definitions are rejected`() {
        assertThrows(IllegalArgumentException::class.java) { registry(action(), action()) }
        assertThrows(IllegalArgumentException::class.java) { registry(action("Bad ID")) }
        assertThrows(IllegalArgumentException::class.java) {
            registry(action { copy(description = LocalizedText("", "Only English")) })
        }
        val parameter = ActionParameter("level", ParameterType.NUMBER, text)
        assertThrows(IllegalArgumentException::class.java) {
            registry(action { copy(parameters = listOf(parameter, parameter)) })
        }
    }

    @Test fun `arguments must be known, present and of the right type`() = runTest {
        val action = action {
            copy(
                parameters = listOf(
                    ActionParameter("level", ParameterType.NUMBER, text),
                    ActionParameter("note", ParameterType.TEXT, text, required = false),
                ),
            )
        }
        val registry = registry(action)
        assertEquals(ActionResult.InvalidArguments(setOf("level")), registry.run("test_action"))
        assertEquals(
            ActionResult.InvalidArguments(setOf("level")),
            registry.run("test_action", mapOf("level" to "high")),
        )
        assertEquals(
            ActionResult.InvalidArguments(setOf("extra")),
            registry.run("test_action", mapOf("level" to 5, "extra" to 1)),
        )
        assertEquals(0, action.runs)
        assertEquals(ActionResult.Done(), registry.run("test_action", mapOf("level" to 5)))
    }

    @Test fun `missing permission, internet or unlock stops the action`() = runTest {
        val action = action {
            copy(
                requiredPermissions = setOf(AppPermission.MICROPHONE),
                needsInternet = true,
                needsUnlock = true,
            )
        }
        val mic = setOf(AppPermission.MICROPHONE)
        suspend fun runOn(device: DeviceState) = registry(action, device = device).run("test_action")

        assertEquals(ActionResult.PermissionsMissing(mic), runOn(FakeDevice()))
        assertEquals(ActionResult.NoInternet, runOn(FakeDevice(mic, online = false)))
        assertEquals(ActionResult.UnlockRequired, runOn(FakeDevice(mic, locked = true)))
        assertEquals(0, action.runs)
        assertEquals(ActionResult.Done(), runOn(FakeDevice(mic)))
    }

    @Test fun `sensitive action never runs without confirmation`() = runTest {
        val action = action { copy(needsConfirmation = true) }
        val registry = registry(action)
        val result = registry.run("test_action") as ActionResult.ConfirmationRequired
        assertEquals(text, result.pending.question)
        assertEquals(0, action.runs)
        assertEquals(ActionResult.Done(), registry.confirm(result.pending))
        assertEquals(1, action.runs)
    }

    @Test fun `phone locked after the question still blocks the action`() = runTest {
        var locked = false
        val device = object : DeviceState {
            override fun isGranted(permission: AppPermission) = true
            override fun isOnline() = true
            override fun isLocked() = locked
        }
        val action = action { copy(needsConfirmation = true, needsUnlock = true) }
        val registry = registry(action, device = device)
        val result = registry.run("test_action") as ActionResult.ConfirmationRequired
        locked = true
        assertEquals(ActionResult.UnlockRequired, registry.confirm(result.pending))
        assertEquals(0, action.runs)
    }
}
