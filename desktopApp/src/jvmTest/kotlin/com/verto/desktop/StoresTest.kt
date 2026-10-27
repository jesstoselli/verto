package com.verto.desktop

import com.verto.data.remote.Session
import com.verto.domain.VertoSettings
import kotlinx.datetime.LocalTime
import java.util.prefs.Preferences
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class StoresTest {

    /** Stands in for `security`: one password per (account, service), like the Keychain. */
    private class FakeSecurity {
        var stored: String? = null
        val calls = mutableListOf<List<String>>()

        fun run(command: List<String>): CommandResult {
            calls += command
            return when (command[1]) {
                "add-generic-password" -> CommandResult(0, "").also { stored = command[command.indexOf("-w") + 1] }
                "find-generic-password" -> stored?.let { CommandResult(0, "$it\n") } ?: CommandResult(44, "")
                "delete-generic-password" -> CommandResult(0, "").also { stored = null }
                else -> error("unexpected $command")
            }
        }
    }

    private val node = Preferences.userRoot().node("com/verto/desktop-test-${System.nanoTime()}")

    @AfterTest
    fun clean() = node.removeNode()

    @Test
    fun keychain_savesLoadsAndForgetsTheSession() {
        val security = FakeSecurity()
        val store = KeychainTokenStore(security::run)
        val session = Session("access", "refresh", "jess@example.com")

        assertNull(store.load())
        store.save(session)
        assertEquals(session, store.load())
        assertEquals(listOf("-U"), security.calls.first { it[1] == "add-generic-password" }.filter { it == "-U" })

        store.save(null)
        assertNull(store.load())
    }

    @Test
    fun keychain_garbage_readsAsSignedOut() {
        val security = FakeSecurity().apply { stored = "not json" }
        assertNull(KeychainTokenStore(security::run).load())
    }

    @Test
    fun settings_roundTrip_andStartEmpty() {
        val store = PrefsSettingsStore(node)
        assertNull(store.load())

        val settings = VertoSettings(dayStartsAt = LocalTime(3, 0), quietStart = LocalTime(23, 0), morningAt = LocalTime(8, 30))
        store.save(settings)

        assertEquals(settings, PrefsSettingsStore(node).load())
    }
}
