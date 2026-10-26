# Verto Reminders Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Tasks with a day can be marked "Me lembrar" for Manhã, Tarde and/or Noite. Each marked period posts one notification per task, inexact and with a "Feito" action. The three times are editable in Ajustes, and the "Sem pressa" tab shows a neutral count.

**Architecture:**
- A pure `ReminderRules` in `shared/domain` computes upcoming (task, date, period, instant) slots and re-checks one at fire time.
- `shared/data` stores `reminders` on tasks (DB v7, sync payload) and a local "already fired" log.
- `androidApp` owns scheduling: AlarmManager inexact `setAndAllowWhileIdle`, a receiver that re-checks and posts, a "Feito" action receiver, and boot/time-change rescheduling. It sits behind a common `ReminderScheduler` interface that the rest of the app calls.

**Tech Stack:** Kotlin Multiplatform, Compose Multiplatform 1.12.2 / Material3 1.9.0, Room KMP 2.8.5, Koin 4.2.2, kotlinx-datetime, Android AlarmManager + NotificationManager (androidx.core `NotificationCompat` if already on the classpath, otherwise the platform `Notification.Builder`).

**Spec:** `docs/superpowers/specs/2026-10-26-verto-reminders-design.md`, which extends `2026-10-23-verto-list-first-design.md` and `2026-10-23-verto-repeating-tasks-design.md`.

## Global Constraints

- No `SCHEDULE_EXACT_ALARM` / `USE_EXACT_ALARM`. Manifest adds only `POST_NOTIFICATIONS` and `RECEIVE_BOOT_COMPLETED`.
- No API change. `reminders` rides in the task JSON as `["morning","afternoon","evening"]` (subset). An absent value means none.
- DB migration additive only (v6 → v7).
- Default times: Manhã 09:00, Tarde 14:00, Noite 19:00. They are device-local settings and are not synced.
- A (task, date, period) notifies at most once. Only future instants fire; no retroactive reminder.
- Quiet hours: a slot inside quiet hours moves to the quiet end on the same calendar day. If the quiet end falls on another calendar day, that slot is dropped.
- Overdue, not urgent: no reminders. Overdue and urgent: same periods every day until done or no longer urgent. Done, deleted, series template, or a past series occurrence: never.
- Copy (exact strings):
  - "Me lembrar", "Manhã", "Tarde", "Noite".
  - The Ajustes section is "Lembretes", with the error "Os horários precisam ficar em ordem: manhã, tarde, noite."
  - The permission hint: "Pra receber lembretes, libera as notificações do Verto nos ajustes do Android."
  - The notification channel is "Lembretes"; the action is "Feito".
  - Body: "N de M passos faltando" with steps, otherwise the period name. Overdue urgent: "Ficou de <dayHeader name lowercased>".
- UI copy in informal Portuguese; code in English. No new dependency beyond AndroidX already in the project.

## Review Focus

1. Rescheduling twice (app open, then a sync) must not post a slot twice. Pinned in Task 2 (`firedSlot_isNotOfferedAgain`) and by the receiver re-check in Task 5.
2. Moving a period's time forward the same day must re-arm only slots that haven't fired. Pinned in Task 1 (`movedTimeForward_offersTheNewInstant`) and Task 2 (`firedSlot_isNotOfferedAgain`).
3. A task finished from the notification while the app is closed shows as done when the app opens, and its later slots that day don't fire. Pinned in Task 5 (`feitoAction_finishesTask_andLaterSlotsSkip`, a JVM test of the action handler's common part).
4. Overnight quiet hours (22:00–08:00) with a 23:00 evening slot: dropped, not moved to tomorrow. Pinned in Task 1 (`slotInOvernightQuiet_isDropped`).
5. An urgent overdue task keeps reminding; a plain overdue one doesn't. Pinned in Task 1 (`overdueUrgent_keepsReminding`, `overduePlain_isSilent`).

---

### Task 1: Domain — periods, settings and ReminderRules

**Files:**
- Modify: `shared/domain/src/commonMain/kotlin/com/verto/domain/model/Model.kt`, `shared/domain/src/commonMain/kotlin/com/verto/domain/VertoSettings.kt`
- Create: `shared/domain/src/commonMain/kotlin/com/verto/domain/rules/ReminderRules.kt`
- Test: `shared/domain/src/commonTest/kotlin/com/verto/domain/rules/ReminderRulesTest.kt`

**Interfaces:**
- Produces:
```kotlin
enum class ReminderPeriod(val wire: String) { Morning("morning"), Afternoon("afternoon"), Evening("evening") }
// Task gains (last, defaulted): val reminders: Set<ReminderPeriod> = emptySet()
// VertoSettings gains: morningAt = LocalTime(9,0), afternoonAt = LocalTime(14,0), eveningAt = LocalTime(19,0)
//   plus fun timeOf(period: ReminderPeriod): LocalTime
data class ReminderSlot(val taskId: String, val date: LocalDate, val period: ReminderPeriod, val at: Instant) {
    val key: String  // "$taskId|$date|${period.wire}"
}
object ReminderRules {
    /** Future slots in (now, now + horizon], sorted by `at`. */
    fun upcoming(tasks: List<Task>, settings: VertoSettings, now: Instant, zone: TimeZone, horizon: Duration = 24.hours): List<ReminderSlot>
    /** Fire-time re-check: is this slot still owed? (not done/series/past-occurrence, still has the period, date rule holds) */
    fun stillDue(task: Task?, date: LocalDate, period: ReminderPeriod, today: LocalDate): Boolean
}
```
- Date rule: a slot exists for calendar date D when the task has `dueDate == D`, or when the task is urgent and `dueDate < D`. Only D = today and D = tomorrow are needed for a 24h horizon. Today here is the calendar date in `zone`, not the logical day.
- The instant is `D` at `timeOf(period)`, moved to `quietEnd` on D if inside quiet hours, and dropped if the quiet end isn't on D.

- [ ] **Step 1: Write the failing tests**
  - `taskToday_morningAndEvening_givesTwoSlots`.
  - `pastPeriod_isSkipped`: now 15:00, Manhã marked → no today slot.
  - `doneTask_hasNoSlots`, `seriesTemplate_hasNoSlots`, `pastOccurrence_hasNoSlots`.
  - `overduePlain_isSilent`.
  - `overdueUrgent_keepsReminding`: due yesterday, urgent, Manhã → a slot today 09:00 and tomorrow 09:00 within 24h of 08:00.
  - `slotInQuiet_movesToQuietEnd`: quiet 06:00–10:00, Manhã 09:00 → 10:00.
  - `slotInOvernightQuiet_isDropped`: quiet 22:00–08:00, Noite 23:00 → none.
  - `movedTimeForward_offersTheNewInstant`: Manhã 16:00, now 15:00 → a slot at 16:00 today.
  - `stillDue_rejectsDoneDeletedAndRemovedPeriod`.
  - `noPeriods_noSlots`.
- [ ] **Step 2: Run** `./gradlew :shared:domain:allTests` → FAIL.
- [ ] **Step 3: Implement.**
- [ ] **Step 4: Run** → PASS.
- [ ] **Step 5: Commit** `feat(domain): reminder periods and slots`.

### Task 2: Data — reminders column, payload, drafts, fired log, settings store

**Files:**
- Modify:
  - `shared/data/src/commonMain/kotlin/com/verto/data/db/Entities.kt`, `db/VertoDatabase.kt` (v7, `AutoMigration(6, 7)`)
  - `sync/Payloads.kt`, `sync/RemoteDecoder.kt`, `Mappers.kt`
  - `repository/Drafts.kt`, `TaskWrites.kt`, `TaskRepository.kt`, `SeriesRepository.kt`
  - `settings/SettingsRepository.kt`
  - `androidApp/src/main/kotlin/com/verto/android/PrefsSettingsStore.kt`
- Create: `shared/data/src/commonMain/kotlin/com/verto/data/repository/ReminderRepository.kt`, schema `7.json`
- Test: `MigrationTest`, `PayloadContractTest`, `RemoteDecoderTest`, `TaskRepositoryTest`, `SeriesRepositoryTest`, `ReminderRepositoryTest`

**Interfaces:**
- Consumes: Task 1.
- Produces:
  - `TaskEntity.reminders: String?`, comma-separated wire values. Null or "" means none.
  - `TaskPayload.reminders: List<String>? = null`.
  - `TaskDraft.reminders: Set<ReminderPeriod> = emptySet()`, loaded by `draftFor` and saved by every write path.
  - Series: the template stores the reminders, generated occurrences copy them, and series edits apply them to pending future occurrences like the other fields. `saveCopies` copies them.
  - A task saved with no date clears its reminders.
```kotlin
data class ReminderNotice(val taskId: String, val title: String, val stepsLeft: Int, val stepsTotal: Int, val dueDate: LocalDate, val urgent: Boolean)
class ReminderRepository(store: LocalStore, clock: Clock, zones: ZoneProvider, settings: SettingsSource) {
    suspend fun upcoming(): List<ReminderSlot>           // ReminderRules.upcoming over active tasks, minus already-fired keys
    suspend fun claim(taskId: String, date: LocalDate, period: ReminderPeriod): ReminderNotice?  // stillDue && not fired → marks fired, returns notice; else null
    // fired log lives in sync_state ("reminders_fired"), pruned of dates older than yesterday on each claim
}
```
  - `PrefsSettingsStore` persists the three times. Keys: `reminder_morning`, `reminder_afternoon`, `reminder_evening`.

- [ ] **Step 1: Write the failing tests**
  - `MigrationTest.version6Database_gainsRemindersNull`.
  - `PayloadContractTest.reminders_roundTrip`, plus an absent field → empty set.
  - `TaskRepositoryTest.reminders_saveAndLoad` and `noDate_clearsReminders`.
  - `SeriesRepositoryTest.occurrences_inheritReminders` and `saveSeries_appliesRemindersToPendingOccurrences`.
  - `ReminderRepositoryTest`:
    - `claim_marksFired_andReturnsNotice`;
    - `firedSlot_isNotOfferedAgain` (`upcoming` excludes it, and a second `claim` returns null);
    - `claim_doneTask_returnsNull`.
- [ ] **Step 2: Run** `./gradlew :shared:data:jvmTest` → FAIL.
- [ ] **Step 3: Implement** and register `ReminderRepository` in `VertoModule`.
- [ ] **Step 4: Run** `./gradlew :shared:domain:allTests :shared:data:jvmTest :composeApp:jvmTest` → PASS; `7.json` exists.
- [ ] **Step 5: Commit** `feat(data): store reminders and the fired log`.

### Task 3: Scheduler contract and triggers (common)

**Files:**
- Create: `shared/data/src/commonMain/kotlin/com/verto/data/reminders/ReminderScheduler.kt`
- Modify:
  - `composeApp/src/commonMain/kotlin/com/verto/ui/di/VertoModule.kt`
  - `SyncEngine` `afterPull` wiring
  - `composeApp/.../tasks/TasksViewModel.kt`, `settings/SettingsViewModel.kt`
  - `composeApp/src/jvmTest/.../UiTestGraph.kt`
- Test: `composeApp/src/jvmTest/.../settings/SettingsViewModelTest.kt`, `tasks/TasksViewModelTest.kt`

**Interfaces:**
- Produces:
```kotlin
fun interface ReminderScheduler { fun reschedule() }   // fire-and-forget; the platform impl does its work off the main thread
object NoReminders : ReminderScheduler { override fun reschedule() {} }
```
  - Koin: `single<ReminderScheduler>` is provided by the platform module (androidApp). Tests use a counting fake.
  - Triggers:
    - `afterPull` also calls `reschedule()`.
    - `TasksViewModel` calls it whenever the tasks it observes change (debounced 1s) and on `onResume`.
    - `SettingsViewModel` calls it after saving a reminder time or the quiet hours.
- `SettingsViewModel`/`SettingsUiState` gain `morning`, `afternoon`, `evening` digit strings and `setMorning`/`setAfternoon`/`setEvening`. They autosave each valid edit, enforcing Manhã < Tarde < Noite with the exact error copy. `SettingsScreen` gets the "Lembretes" section with three masked fields (reuse `ClockMask`).

- [ ] **Step 1: Write the failing tests**
  - `reminderTimes_saveWhenValidAndOrdered` (sets 08:30 → saved, reschedule count +1).
  - `reminderTimes_outOfOrder_showsTheError_andDoesNotSave`.
  - `TasksViewModelTest.taskChange_reschedules`.
- [ ] **Step 2: Run** `./gradlew :composeApp:jvmTest` → FAIL.
- [ ] **Step 3: Implement.**
- [ ] **Step 4: Run** `./gradlew :composeApp:jvmTest :androidApp:assembleDebug` → PASS. Bind `NoReminders` in androidApp for now; Task 5 replaces it.
- [ ] **Step 5: Commit** `feat(reminders): reschedule triggers and reminder times in Ajustes`.

### Task 4: Sheet — "Me lembrar" and the permission hint

**Files:**
- Modify: `composeApp/.../tasks/TaskSheetViewModel.kt`, `TaskSheet.kt`
- Create: `composeApp/src/commonMain/kotlin/com/verto/ui/tasks/NotificationPermission.kt` (`expect`/`actual` or an injected interface)
- Test: `composeApp/src/jvmTest/.../tasks/TaskSheetViewModelTest.kt`

**Interfaces:**
- Consumes: `TaskDraft.reminders` (Task 2), `VertoSettings.timeOf` (Task 1).
- Produces:
  - `TaskSheetState.reminders: Set<ReminderPeriod>` and `toggleReminder(period)`. `setNoDate()` clears reminders. Save passes `reminders` through every route.
  - `fun interface NotificationPermission { fun granted(): Boolean }`, provided by the platform. androidApp checks `POST_NOTIFICATIONS` on 33+; below 33 it is always true.
  - After a save with reminders when `granted()` is false, the VM sets `askNotificationPermission = true` once.
  - The composable launches the system permission request via an Activity-result launcher, from a small androidMain helper or a callback the screen supplies. If still denied, it shows the hint copy once (the `hintShown` flag lives in settings or `sync_state`).
  - The UI shows the "Me lembrar" section only when `dates` is non-empty. It has three multi-select pills, each with its time in smaller text ("Manhã 9:00").

- [ ] **Step 1: Write the failing tests**
  - `reminders_saveWithTheTask`.
  - `noDate_clearsReminders`.
  - `seriesEdit_carriesReminders`.
  - `saveWithReminders_withoutPermission_asksOnce`.
- [ ] **Step 2: Run** `./gradlew :composeApp:jvmTest --tests '*TaskSheetViewModelTest*'` → FAIL.
- [ ] **Step 3: Implement.**
- [ ] **Step 4: Run** `./gradlew :composeApp:jvmTest :androidApp:assembleDebug` → PASS.
- [ ] **Step 5: Commit** `feat(tasks): pick reminder periods in the sheet`.

### Task 5: Android — alarms, notifications, "Feito", boot

**Files:**
- Create in `androidApp/src/main/kotlin/com/verto/android/reminders/`: `AlarmReminderScheduler.kt`, `ReminderReceiver.kt`, `ReminderActionReceiver.kt`, `RescheduleReceiver.kt`, `ReminderNotifications.kt`
- Create: `shared/data/src/commonMain/kotlin/com/verto/data/reminders/ReminderActions.kt`, the common part of "Feito" and of fire handling
- Modify: `androidApp/src/main/AndroidManifest.xml`, `VertoApplication.kt` (bind the real scheduler, create the channel, reschedule at start)
- Test: `shared/data/src/jvmTest/.../reminders/ReminderActionsTest.kt`

**Interfaces:**
- Consumes: `ReminderRepository.upcoming/claim` (Task 2), `TaskRepository.setDone`, `ReminderScheduler` (Task 3).
- Produces:
```kotlin
class ReminderActions(reminders: ReminderRepository, tasks: TaskRepository) {
    suspend fun onFire(taskId: String, date: LocalDate, period: ReminderPeriod): ReminderNotice?   // = claim
    suspend fun onDone(taskId: String)                                                            // setDone(true)
}
```
- `AlarmReminderScheduler.reschedule()`:
  - Runs on `Dispatchers.IO` in an app scope. Cancels previously set alarms (their keys are kept in prefs), then sets one `setAndAllowWhileIdle(RTC_WAKEUP, at, pi)` per upcoming slot.
  - The PendingIntent request code is a stable hash of the slot key, with immutable flags; extras carry the taskId, date and period.
  - It also sets one extra alarm at the next horizon edge to reschedule.
- `ReminderReceiver`, via `goAsync()`:
  - `onFire`; on null, do nothing.
  - Otherwise post a notification: the id is a stable hash of the key; the tag is the taskId.
  - Title, and the body per Global Constraints. The body text is built in androidApp with `dayHeader` from composeApp (`missedLabel`-style) for the overdue case.
  - The content intent opens `MainActivity`. The "Feito" action goes to `ReminderActionReceiver`.
  - Finally `reschedule()`.
- `ReminderActionReceiver`: `onDone`, cancel every notification with that tag, `reschedule()`.
- `RescheduleReceiver`: `BOOT_COMPLETED`, `TIME_SET`, `TIMEZONE_CHANGED`, `MY_PACKAGE_REPLACED` → `reschedule()`.
- **In-app clearing:** when the tasks flow shows a task done or deleted, cancel its notifications by tag. Do this from the reschedule pass by comparing active notifications.
- **Manifest:** permissions `POST_NOTIFICATIONS` and `RECEIVE_BOOT_COMPLETED`; the receivers are not exported except `RescheduleReceiver` for system broadcasts.

- [ ] **Step 1: Write the failing test** `feitoAction_finishesTask_andLaterSlotsSkip`: task today with Manhã + Noite; `onFire(Manhã)` returns a notice; `onDone`; `onFire(Noite)` returns null; the task is done with all its steps.
- [ ] **Step 2: Run** `./gradlew :shared:data:jvmTest --tests '*ReminderActionsTest*'` → FAIL.
- [ ] **Step 3: Implement** `ReminderActions`, then the Android parts.
- [ ] **Step 4: Run** `./gradlew :shared:domain:allTests :shared:data:jvmTest :composeApp:jvmTest :androidApp:assembleDebug` → PASS.
- [ ] **Step 5: Commit** `feat(android): inexact reminder alarms with a Feito action`.

### Task 6: "Sem pressa" count

**Files:**
- Modify: `shared/domain/.../rules/TaskListRules.kt` (`TaskList.somedayPending: Int`), `composeApp/.../tasks/TasksScreen.kt`
- Test: `TaskListRulesTest`

- [ ] **Step 1: Write the failing test** `somedayPending_countsOnlyUndone`.
- [ ] **Step 2: Run** → FAIL.
- [ ] **Step 3: Implement.** The tab label "Sem pressa" gets a small neutral badge (`surfaceVariant` background, `onSurfaceVariant` text) with the count, hidden at 0.
- [ ] **Step 4: Run** `./gradlew :shared:domain:allTests :composeApp:jvmTest :androidApp:assembleDebug` → PASS.
- [ ] **Step 5: Commit** `feat(tasks): neutral count on Sem pressa`.

### Task 7: Check on the emulator

- [ ] Install on the emulator (never her Pixel). Then:
  1. Mark a task for today with Manhã and Noite. The permission prompt appears; allow it.
  2. In Ajustes, set Manhã to 2 minutes from now. The notification arrives within ~10 minutes (`adb shell dumpsys alarm | grep verto` shows the alarm).
  3. Tap "Feito" with the app closed. Open the app: the task is done, and Noite doesn't fire (reschedule; `dumpsys alarm` no longer lists it).
  4. Reboot the emulator → the alarms come back.
  5. Deny the permission on a fresh install → the hint shows once.
  6. Check the Sem pressa badge.
- [ ] Screenshot the sheet with "Me lembrar", the notification shade, and the Ajustes section.
