package com.verto.desktop

import com.verto.data.remote.Session
import com.verto.data.remote.TokenStore
import kotlinx.serialization.json.Json

/**
 * The session lives in the login Keychain, through the `security` tool every Mac ships with, so it is
 * encrypted at rest and never sits in a plain file next to the database.
 */
class KeychainTokenStore(private val run: (List<String>) -> CommandResult = ::runCommand) : TokenStore {

    override fun load(): Session? {
        val result = run(listOf("security", "find-generic-password", "-a", ACCOUNT, "-s", SERVICE, "-w"))
        if (result.exitCode != 0) return null
        return try {
            Json.decodeFromString(Session.serializer(), result.output.trim())
        } catch (_: Exception) {
            null
        }
    }

    override fun save(session: Session?) {
        if (session == null) {
            run(listOf("security", "delete-generic-password", "-a", ACCOUNT, "-s", SERVICE))
            return
        }
        // -U replaces an existing item instead of failing on it.
        run(listOf("security", "add-generic-password", "-a", ACCOUNT, "-s", SERVICE, "-U", "-w", Json.encodeToString(Session.serializer(), session)))
    }

    companion object {
        const val SERVICE = "com.verto.desktop"
        const val ACCOUNT = "session"
    }
}

data class CommandResult(val exitCode: Int, val output: String)

fun runCommand(command: List<String>): CommandResult {
    val process = ProcessBuilder(command).redirectErrorStream(false).start()
    val output = process.inputStream.bufferedReader().readText()
    return CommandResult(process.waitFor(), output)
}
