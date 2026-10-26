package com.verto.data.sync

import com.verto.data.DataGraph
import com.verto.data.Today
import com.verto.data.remote.AuthSession
import com.verto.data.remote.FakeVertoServer
import com.verto.data.remote.InMemoryTokenStore
import com.verto.data.repository.StepDraft
import com.verto.data.repository.TaskDraft
import com.verto.domain.model.InboxSource
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

class SyncEngineTest {

    private val server = FakeVertoServer()
    private val phone = DataGraph()
    private val otherPhone = DataGraph()

    @AfterTest
    fun close() {
        phone.db.close()
        otherPhone.db.close()
    }

    private fun DataGraph.engine(
        signedIn: Boolean = true,
        pullPage: Int = 500,
        afterPull: suspend () -> Unit = { series.ensureOccurrences(Today) },
    ): SyncEngine {
        val tokens = InMemoryTokenStore(if (signedIn) server.signedInSession() else null)
        return SyncEngine(store, server.api, AuthSession(server.api, tokens), clock, today = { Today }, pullPage = pullPage, afterPull = afterPull)
    }

    private fun taskPayload(title: String) = buildJsonObject {
        put("title", title)
        put("notes", null as String?)
        put("dueDate", null as String?)
        put("dueKind", null as String?)
        put("pinnedToToday", false)
        put("doneAt", null as String?)
        put("updatedAt", "2026-10-15T12:00:00Z")
    }

    @Test
    fun sync_pushesLocalChanges_andEmptiesTheOutbox() = runTest {
        val id = phone.tasks.save(TaskDraft(null, "Fazer IR"))

        val outcome = phone.engine().sync()

        assertIs<SyncOutcome.Synced>(outcome)
        assertEquals("Fazer IR", server.records.getValue("task" to id).payload.jsonObject["title"]?.jsonPrimitive?.content)
        assertTrue(phone.db.outboxDao().all().isEmpty())
        assertEquals(outcome.at, phone.store.lastSyncedAt())
    }

    @Test
    fun editDuringPush_isSentInTheSameSync() = runTest {
        val id = phone.tasks.save(TaskDraft(null, "antes"))
        server.onPush = {
            server.onPush = null
            phone.tasks.save(TaskDraft(id, "depois"))
        }

        phone.engine().sync()

        assertEquals("depois", server.records.getValue("task" to id).payload.jsonObject["title"]?.jsonPrimitive?.content)
        assertTrue(phone.db.outboxDao().all().isEmpty())
        assertEquals("depois", phone.tasks.observeTasks().first().single().title)
    }

    @Test
    fun sync_pullsChangesFromAnotherDevice_withoutSendingThemBack() = runTest {
        server.seed("task", "11111111-1111-1111-1111-111111111111", taskPayload("do tablet"))

        phone.engine().sync()

        assertEquals("do tablet", phone.tasks.observeTasks().first().single().title)
        assertTrue(phone.db.outboxDao().all().isEmpty())
        assertEquals(1, phone.store.cursor())
    }

    @Test
    fun localChange_winsOverTheServerCopy() = runTest {
        val id = phone.tasks.save(TaskDraft(null, "versão do celular"))
        server.seed("task", id, taskPayload("versão antiga do servidor"))

        phone.engine().sync()

        assertEquals("versão do celular", phone.tasks.observeTasks().first().single().title)
        assertEquals(
            "versão do celular",
            server.records.getValue("task" to id).payload.jsonObject["title"]?.jsonPrimitive?.content,
        )
    }

    @Test
    fun olderLocalEdit_isRefusedAsStale_andTheNewerOneComesBack() = runTest {
        val id = phone.tasks.save(TaskDraft(null, "editado offline, antes"))
        // The other phone edited it later and got there first.
        server.seed("task", id, taskPayload("feito no outro celular"), clientUpdatedAt = "2027-01-01T00:00:00Z")

        val outcome = phone.engine().sync()

        assertIs<SyncOutcome.Synced>(outcome)
        assertTrue(outcome.someRejected)
        assertEquals("feito no outro celular", phone.tasks.observeTasks().first().single().title)
        assertTrue(phone.db.outboxDao().all().isEmpty())
    }

    @Test
    fun tombstoneFromTheServer_hidesTheRecord() = runTest {
        val id = phone.tasks.save(TaskDraft(null, "lavar louça"))
        phone.engine().sync()
        server.seed("task", id, taskPayload("lavar louça"), deletedAt = "2026-10-15T13:00:00+00:00")

        phone.engine().sync()

        assertTrue(phone.tasks.observeTasks().first().isEmpty())
    }

    @Test
    fun pull_followsEveryPage() = runTest {
        repeat(5) { server.seed("task", "00000000-0000-0000-0000-00000000000$it", taskPayload("t$it")) }

        phone.engine(pullPage = 2).sync()

        assertEquals(5, phone.tasks.observeTasks().first().size)
        assertEquals(5, phone.store.cursor())
    }

    @Test
    fun rejectedRecord_leavesTheOutbox_andIsReported() = runTest {
        val bad = phone.tasks.save(TaskDraft(null, "o servidor recusa"))
        phone.tasks.save(TaskDraft(null, "o servidor aceita"))
        server.rejectIds += bad

        val outcome = phone.engine().sync()

        assertEquals(true, (outcome as SyncOutcome.Synced).someRejected)
        assertTrue(phone.db.outboxDao().all().isEmpty())
        assertEquals(1, server.records.size)
        assertEquals(2, phone.tasks.observeTasks().first().size)
    }

    @Test
    fun offline_keepsTheOutbox_andReportsFailure() = runTest {
        phone.tasks.save(TaskDraft(null, "sem rede"))
        server.offline = true

        val outcome = phone.engine().sync()

        assertIs<SyncOutcome.Failed>(outcome)
        assertEquals(1, phone.db.outboxDao().all().size)
    }

    @Test
    fun signedOut_touchesNothing() = runTest {
        phone.tasks.save(TaskDraft(null, "sem conta"))

        val outcome = phone.engine(signedIn = false).sync()

        assertEquals(SyncOutcome.SignedOut, outcome)
        assertEquals(1, phone.db.outboxDao().all().size)
        assertEquals(0, server.pushCalls)
    }

    @Test
    fun refreshRejected_reportsSessionExpired_andKeepsTheOutbox() = runTest {
        val engine = phone.engine()
        phone.tasks.save(TaskDraft(null, "três meses sem abrir"))
        server.expireAccessTokens()
        server.revokeRefreshTokens()

        val outcome = engine.sync()

        assertEquals(SyncOutcome.SessionExpired, outcome)
        assertEquals(1, phone.db.outboxDao().all().size)
    }

    @Test
    fun twoSyncsAtOnce_pushOnlyOnce() = runTest {
        phone.tasks.save(TaskDraft(null, "uma vez"))
        val engine = phone.engine()

        List(2) { async { engine.sync() } }.awaitAll()

        assertEquals(1, server.pushCalls)
    }

    @Test
    fun everything_reachesASecondPhone() = runTest {
        phone.inbox.capture("ideia solta", InboxSource.App)
        val taskId = phone.tasks.save(
            TaskDraft(null, "Fazer IR", steps = listOf(StepDraft(null, "abrir site"))),
        )
        phone.engine().sync()
        otherPhone.engine().sync()

        val db1 = phone.db
        val db2 = otherPhone.db
        assertEquals(db1.inboxDao().active().toSet(), db2.inboxDao().active().toSet())
        assertEquals(db1.taskDao().get(taskId), db2.taskDao().get(taskId))
        assertEquals(db1.stepDao().observeActive().first().toSet(), db2.stepDao().observeActive().first().toSet())
        assertTrue(db2.outboxDao().all().isEmpty())
    }

    @Test
    fun v1EraPayload_carriesItsUpdatedAtFromTheOutbox() = runTest {
        phone.db.outboxDao().enqueue(
            com.verto.data.db.OutboxEntity(
                entityType = "inbox_item",
                entityId = "22222222-2222-2222-2222-222222222222",
                payload = """{"text":"pão","createdAt":"2023-11-14T22:13:20Z","source":"app","state":"raw"}""",
                deletedAt = null,
                clientUpdatedAt = 1_700_000_000_000,
            ),
        )

        phone.engine().sync()

        val sent = server.records.getValue("inbox_item" to "22222222-2222-2222-2222-222222222222").payload.jsonObject
        assertEquals("2023-11-14T22:13:20Z", sent["updatedAt"]?.jsonPrimitive?.content)
    }

    @Test
    fun afterPull_runsOnceTheSyncIsRecorded() = runTest {
        var seenSyncedAt: kotlin.time.Instant? = null
        var calls = 0

        phone.engine(afterPull = { calls++; seenSyncedAt = phone.store.lastSyncedAt() }).sync()

        assertEquals(1, calls)
        assertEquals(phone.store.lastSyncedAt(), seenSyncedAt)
        assertTrue(seenSyncedAt != null)
    }

    @Test
    fun afterPull_isSkippedWhenTheSyncFails() = runTest {
        var calls = 0
        server.offline = true

        phone.engine(afterPull = { calls++ }).sync()

        assertEquals(0, calls)
    }

    @Test
    fun secondPhone_generatedOccurrence_neverOverwritesADoneOne() = runTest {
        val tueThu = setOf(kotlinx.datetime.DayOfWeek.TUESDAY, kotlinx.datetime.DayOfWeek.THURSDAY)
        val sid = phone.series.createSeries(TaskDraft(null, "Academia", steps = listOf(StepDraft(null, "alongar"))), tueThu, start = Today, today = Today)
        phone.engine().sync()
        otherPhone.engine().sync()
        val nextWeek = kotlinx.datetime.LocalDate(2026, 10, 30)
        val tuesday = com.verto.data.DeterministicIds.of("occurrence", sid, "2026-11-03")

        // A week later she finishes Tuesday on the first phone; the second one generates it before pulling.
        phone.series.ensureOccurrences(nextWeek)
        phone.tasks.setDone(tuesday, true)
        phone.engine().sync()
        otherPhone.series.ensureOccurrences(nextWeek)
        otherPhone.engine().sync()

        assertTrue(otherPhone.db.taskDao().get(tuesday)!!.doneAt != null)
        assertTrue(otherPhone.db.stepDao().forTask(tuesday).all { it.doneAt != null })
        assertTrue(server.records.getValue("task" to tuesday).payload.jsonObject["doneAt"] !is kotlinx.serialization.json.JsonNull)
    }

    @Test
    fun generationGate_waitsForACompletedSync() = runTest {
        val gate = com.verto.data.repository.firstSyncGate({ true }, phone.store)
        phone.store.applyRemote(emptyList(), cursor = 3, receivedAt = 0, today = Today)

        assertEquals(false, gate.open())

        phone.store.setLastSyncedAt(phone.clock.now())
        assertEquals(true, gate.open())

        assertEquals(true, com.verto.data.repository.firstSyncGate({ false }, otherPhone.store).open())
    }

    @Test
    fun serverDateFormat_withMicrosecondsAndOffset_isRead() = runTest {
        val id = phone.tasks.save(TaskDraft(null, "lavar louça"))
        phone.engine().sync()
        server.seed("task", id, taskPayload("lavar louça"), deletedAt = "2026-10-15T13:00:00.123456+00:00")

        phone.engine().sync()

        assertTrue(phone.tasks.observeTasks().first().isEmpty())
    }
}
