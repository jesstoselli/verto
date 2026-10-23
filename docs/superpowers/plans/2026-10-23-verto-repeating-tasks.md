# Verto Repeating Tasks Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Let her mark several days in the task sheet (one independent task per day) or tick "Toda semana" to make a weekly series. Each occurrence starts from zero, missed ones vanish, and the next one shows a gentle "terça passou" trace.

**Architecture:**
- A series is a hidden `task` record carrying `repeatDays`/`seriesStart`/`seriesEnd`. Its steps are the template.
- Occurrences are ordinary `task` records with `seriesId` and a deterministic id derived from (seriesId, date), generated for the 7-day window by a new `SeriesRepository`.
- `TaskListRules` hides series and past occurrences and computes the trace.
- No API change: everything rides in the task JSON.

**Tech Stack:** Kotlin Multiplatform, Compose Multiplatform 1.12.2 / Material3 1.9.0, Room KMP 2.8.5, Koin 4.2.2, kotlinx-datetime.

**Spec:** `docs/superpowers/specs/2026-10-23-verto-repeating-tasks-design.md` (extends `2026-10-23-verto-list-first-design.md`).

## Global Constraints

- No API change, no new sync entity type. Series and occurrences are `task` records with extra JSON fields.
- DB migration is additive only (v4 → v5 auto-migration). Phones hold real data.
- Occurrence and occurrence-step ids are deterministic and valid GUID strings (`xxxxxxxx-xxxx-xxxx-xxxx-xxxxxxxxxxxx`, hex), because the server rejects invalid ids.
- Generation never overwrites an existing row, live or tombstoned. With an account signed in, it runs only after at least one completed pull (cursor ≠ 0).
- Missed occurrences never appear in the past, never in coral, never in the badge count.
- Weekly only; window = `TaskListRules.WEEK_DAYS` (7) days from today.
- UI copy in informal Portuguese; code in English. No new dependency.

## Review Focus

1. Two devices, or a reinstall, generating the same occurrence must produce the same id and no duplicate. Pinned in Task 1 (`occurrenceId_isStableAndAValidGuid`) and Task 3 (`ensure_isIdempotent`).
2. "Só esse dia" must survive a reinstall: a tombstone pulled for a day never seen locally still blocks regeneration. Pinned in Task 3 (`pulledTombstone_blocksRegeneration`).
3. A day turn while the app is open generates the new 7th day and hides yesterday's missed occurrence. Pinned in Task 4 (`dayTurn_generatesTheNewDay_andHidesTheMissedOne`).
4. Editing steps keeps checked steps (matched by title) in pending occurrences and never touches done ones. Pinned in Task 3 (`saveSeries_mergesStepsByTitle_andSkipsDone`).
5. A series created from a picked date weeks ahead must not generate earlier dates. Pinned in Task 3 (`seriesStart_isTheEarliestPickedDate`).

---

### Task 1: Series fields, DB v5 and deterministic ids

**Files:**
- Modify:
  - `shared/domain/src/commonMain/kotlin/com/verto/domain/model/Model.kt`
  - `shared/data/src/commonMain/kotlin/com/verto/data/db/Entities.kt`, `db/VertoDatabase.kt` (v5, `AutoMigration(4, 5)`), `db/Daos.kt`
  - `shared/data/src/commonMain/kotlin/com/verto/data/sync/Payloads.kt`, `sync/RemoteDecoder.kt`, `Mappers.kt`
- Create:
  - `shared/data/src/commonMain/kotlin/com/verto/data/DeterministicIds.kt`
  - `shared/data/schemas/.../5.json`
- Test: `db/MigrationTest.kt`, `sync/PayloadContractTest.kt`, `sync/RemoteDecoderTest.kt`, `DeterministicIdsTest.kt`

**Interfaces:**
- Produces:
```kotlin
data class Repeat(val days: Set<DayOfWeek>, val start: LocalDate, val end: LocalDate? = null) { val active: Boolean /* days non-empty and end == null */ }
// Task gains, last and defaulted:
//   val seriesId: String? = null   (set on occurrences)
//   val repeat: Repeat? = null     (set on the series record)
// Task.isSeries: Boolean get() = repeat != null
// TaskEntity gains: repeatDays: String? (ISO numbers "2,4"; "" when stopped), seriesStart: String?, seriesEnd: String?, seriesId: String?
//   (all nullable, @ColumnInfo default NULL)
// TaskPayload gains: repeatDays: List<Int>? = null, seriesStart: String? = null, seriesEnd: String? = null, seriesId: String? = null
object DeterministicIds { fun of(vararg parts: String): String }
// Stable 128-bit hash of the parts, rendered as a lowercase GUID with version nibble 8 and RFC-4122 variant bits.
// Occurrence id = of("occurrence", seriesId, date.toString()); occurrence step id = of("step", occurrenceId, index.toString()).
// TaskDao: suspend fun getIncludingDeleted(id: String): TaskEntity?  (if `get` already returns deleted rows, reuse it and say so)
```
- The decoder maps the payload fields into the entity. A record with none of the fields is a plain task (existing behaviour).

- [ ] **Step 1: Write the failing tests**
  - `MigrationTest.version4Database_upgradesWithSeriesColumnsNull`: build v4 with a task, open it, check the new columns are null and the row and outbox are kept.
  - `PayloadContractTest.seriesFields_roundTrip`: series entity → JSON has `"repeatDays":[2,4]` and `"seriesStart"`; occurrence → `"seriesId"`.
  - `RemoteDecoderTest.seriesAndOccurrence_decode`, and `tombstoneWithFullPayload_decodesAsDeletedRow`: deletedAt set, row returned.
  - `DeterministicIdsTest.occurrenceId_isStableAndAValidGuid`: the same parts give the same id; different dates give different ids; the id matches `^[0-9a-f]{8}-[0-9a-f]{4}-8[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$`.
- [ ] **Step 2: Run** `./gradlew :shared:data:jvmTest` → FAIL.
- [ ] **Step 3: Implement.**
- [ ] **Step 4: Run** `./gradlew :shared:domain:allTests :shared:data:jvmTest :composeApp:jvmTest` → PASS; `5.json` exists.
- [ ] **Step 5: Commit** `feat(data): series fields and deterministic occurrence ids`.

### Task 2: List rules for series, past occurrences and the trace

**Files:**
- Modify: `shared/domain/src/commonMain/kotlin/com/verto/domain/rules/TaskListRules.kt`
- Create: `shared/domain/src/commonMain/kotlin/com/verto/domain/rules/SeriesRules.kt`
- Test: `shared/domain/src/commonTest/.../rules/TaskListRulesTest.kt`, `SeriesRulesTest.kt`

**Interfaces:**
- Consumes: `Task.seriesId`, `Task.repeat`, `Repeat` (Task 1).
- Produces:
```kotlin
object SeriesRules {
    /** Dates in [today, today + window) on the series' weekdays, on or after start, before end (if any). */
    fun windowDates(repeat: Repeat, today: LocalDate, window: Int = TaskListRules.WEEK_DAYS): List<LocalDate>
}
// TaskItem gains `val missed: LocalDate? = null`.
```
- `TaskListRules.build` changes:
  - Series records (`isSeries`) never appear anywhere.
  - Occurrences (`seriesId != null`) dated before today are dropped from `days` and from `overdueCount`, whether done or not.
  - For each series, find its earliest pending occurrence X dated ≥ today, and the series occurrence P immediately before X by date.
  - If P is dated < today and not done, X's `missed` = P's date.
  - Using "immediately before" means that once she finishes X, the next occurrence's predecessor is X (done), so the trace never jumps forward.
  - Tombstoned rows never reach domain, so they leave no trace.

- [ ] **Step 1: Write the failing tests**
  - `SeriesRules.windowDates_tuesdayThursday`: from Fri 23/10 → [27/10, 29/10].
  - `windowDates_respectsStart` (start 4/11 → nothing in the window).
  - `windowDates_stoppedIsEmpty`.
  - `seriesRecords_areHidden`.
  - `pastOccurrences_areNotOverdue`: a pending occurrence on 20/10 → no past section, `overdueCount == 0`.
  - `nextOccurrence_carriesTheMissedDate`: the 20/10 occurrence pending, the 22/10 one pending → the 22/10 one is in the past, so the trace goes to the 27/10 item with `missed == 22/10`.
  - `doneLastTime_noTrace`.
  - `onlyTheNextOccurrenceGetsTheTrace`: 27/10 and 29/10 both in the window; only 27/10 has `missed`.
  - `finishingTheTracedOne_doesNotMoveTheTrace`: 27/10 done → 29/10 has `missed == null`.
- [ ] **Step 2: Run** `./gradlew :shared:domain:allTests` → FAIL.
- [ ] **Step 3: Implement.**
- [ ] **Step 4: Run** → PASS.
- [ ] **Step 5: Commit** `feat(domain): hide series and missed occurrences, trace the last miss`.

### Task 3: SeriesRepository (create, edit, generate, stop, copies)

**Files:**
- Create: `shared/data/src/commonMain/kotlin/com/verto/data/repository/SeriesRepository.kt`
- Modify: `Drafts.kt`, `TaskRepository.kt` (`draftFor` exposes the series), `ui/di/VertoModule.kt`
- Test: `shared/data/src/jvmTest/.../repository/SeriesRepositoryTest.kt`, `TaskRepositoryTest.kt`

**Interfaces:**
- Consumes: Task 1 fields and ids, `SeriesRules.windowDates` (Task 2), `TaskRepository.nextPositionOn`-style placement (end of day).
- Produces:
```kotlin
// TaskDraft gains: val seriesId: String? = null, val repeatDays: Set<DayOfWeek> = emptySet()
//   draftFor(occurrenceId) fills both from the series record.
fun interface GenerationGate { suspend fun open(): Boolean }   // Koin: signed out (TokenStore.load() == null) || LocalStore.cursor() > 0
class SeriesRepository(store: LocalStore, clock: Clock, ids: IdGenerator, gate: GenerationGate) {
    suspend fun saveCopies(draft: TaskDraft, dates: Set<LocalDate>): List<String>      // one independent task per date
    suspend fun createSeries(draft: TaskDraft, days: Set<DayOfWeek>, start: LocalDate, today: LocalDate): String  // returns series id; generates the window
    suspend fun saveSeries(occurrenceId: String, draft: TaskDraft, days: Set<DayOfWeek>, today: LocalDate)
    suspend fun deleteOccurrence(occurrenceId: String)                                  // "Só esse dia"
    suspend fun stopSeries(seriesId: String, today: LocalDate)                          // "Parar de repetir"
    suspend fun detach(occurrenceId: String, draft: TaskDraft, today: LocalDate)        // check turned off
    suspend fun ensureOccurrences(today: LocalDate)                                     // no-op when gate closed
}
```
- Spec rules (section "Dados e sync" and "Casos de borda"):
  - `createSeries`: start = the earliest picked date; the template steps go on the series record.
  - `ensureOccurrences`:
    - For each active series and each `windowDates` date, insert an occurrence only if no row with that id exists (deleted rows count).
    - Copy title/notes/urgent and fresh unchecked steps with deterministic ids.
    - Position = end of that day.
  - `saveSeries`:
    - Update the template and `repeatDays`.
    - For every pending (not done) occurrence dated ≥ today: apply title/notes/urgent, and merge steps by title (a kept title keeps its `doneAt`, new ones start unchecked, removed ones are tombstoned). Done or past occurrences are untouched.
    - Pending future occurrences on removed weekdays are tombstoned, the open one included.
    - Then `ensureOccurrences(today)`.
  - `stopSeries`: `repeatDays = ""`, `seriesEnd = today`, tombstone pending occurrences dated ≥ today. The series record itself stays.
  - `detach`: `stopSeries`, then the open occurrence loses its `seriesId` and is saved with the draft (resurrect it if `stopSeries` tombstoned it).
  - All writes go through `store.write { put(...) }`. Tombstones carry the full payload.

- [ ] **Step 1: Write the failing tests**
  - `createSeries_generatesTheWindow`: Tue+Thu created on Fri 23/10 → occurrences 27/10 and 29/10, each with the steps unchecked.
  - `ensure_isIdempotent`: run twice → same rows, no new outbox entries the second time.
  - `deletedOccurrence_isNotRegenerated`.
  - `pulledTombstone_blocksRegeneration`: apply a remote tombstone (full payload) for 27/10, then ensure → no live 27/10.
  - `gateClosed_generatesNothing`.
  - `seriesStart_isTheEarliestPickedDate`: start 4/11, today 23/10 → nothing generated.
  - `saveSeries_mergesStepsByTitle_andSkipsDone`.
  - `saveSeries_removedWeekday_tombstonesThoseOccurrences`.
  - `stopSeries_keepsDoneOnes`.
  - `detach_turnsTheOpenOneIntoAPlainTask`.
  - `saveCopies_makesIndependentTasks`: editing one leaves the other unchanged.
- [ ] **Step 2: Run** `./gradlew :shared:data:jvmTest --tests '*SeriesRepositoryTest*'` → FAIL.
- [ ] **Step 3: Implement.** Wire `SeriesRepository` and `GenerationGate` in `VertoModule`.
- [ ] **Step 4: Run** `./gradlew :shared:data:jvmTest :composeApp:jvmTest` → PASS.
- [ ] **Step 5: Commit** `feat(data): weekly series with generated occurrences`.

### Task 4: Generate from the list screen

**Files:**
- Modify: `composeApp/src/commonMain/kotlin/com/verto/ui/tasks/TasksViewModel.kt`, `ui/di/VertoModule.kt`
- Test: `composeApp/src/jvmTest/.../tasks/TasksViewModelTest.kt`, `UiTestGraph.kt` (adds `series` and an open gate)

**Interfaces:**
- Consumes: `SeriesRepository.ensureOccurrences` (Task 3).
- Produces: `TasksViewModel(tasks, series: SeriesRepository, ticker, zones, settings, saved)`. It calls `ensureOccurrences(today)` whenever the logical day changes, on `onResume()`, and whenever the set of active series ids observed from `observeTasks()` changes. That last trigger covers series that arrive by pull.

- [ ] **Step 1: Write the failing test** `dayTurn_generatesTheNewDay_andHidesTheMissedOne`: series Tue+Thu created Thu 22/10 and left pending, advance past 04:00 on Fri 23/10. The 22/10 occurrence is gone from `days`, `overdueCount == 0`, and the 27/10 item has `missed == 22/10`. Add `pulledSeries_generatesItsOccurrences`.
- [ ] **Step 2: Run** `./gradlew :composeApp:jvmTest --tests '*TasksViewModelTest*'` → FAIL.
- [ ] **Step 3: Implement.**
- [ ] **Step 4: Run** → PASS.
- [ ] **Step 5: Commit** `feat(tasks): keep the week of occurrences generated`.

### Task 5: Sheet: several days, "Toda semana", series edit and delete

**Files:**
- Modify:
  - `composeApp/src/commonMain/kotlin/com/verto/ui/tasks/TaskSheetViewModel.kt`, `TaskSheet.kt`
  - `ui/di/VertoModule.kt` (the VM gets `SeriesRepository`)
- Test: `composeApp/src/jvmTest/.../tasks/TaskSheetViewModelTest.kt`

**Interfaces:**
- Consumes: Tasks 3–4; `dateChoices`/`pickLabel` from `DayLabels.kt`.
- Produces:
  - `TaskSheetState` replaces `date: LocalDate?` with `dates: Set<LocalDate>` (empty = Sem data). It adds `weekly: Boolean`, `isSeries: Boolean` (editing an occurrence of a series) and `confirmDelete: Boolean`.
  - VM:
    - `toggleDate(date: LocalDate)`, `pickDate(date: LocalDate)` (replaces the previous picked date that is outside the quick pills), `setNoDate()`, `setWeekly(on: Boolean)`.
    - `delete()`: opens `confirmDelete` when `isSeries`, otherwise deletes as today.
    - `deleteOnlyThisDay()`, `stopRepeating()`, `cancelDelete()`.
- Rules (spec "O modal"):
  - The last selected day can't be deselected by tapping it.
  - "Sem data" clears days and hides "Toda semana".
  - The check shows when `dates` is not empty.
  - Save routes:
    - one date, no check → `TaskRepository.save`;
    - several dates, no check → `saveCopies`;
    - check on, new task → `createSeries(days = dates' weekdays, start = min(dates))`;
    - `isSeries` with the check on → `saveSeries`;
    - `isSeries` with the check off → `detach`.
  - Editing a series opens with `dates` = the series weekdays mapped onto the next 7 days, and `weekly = true`.
  - The delete dialog reads "Excluir só esse dia ou parar de repetir?", with "Só esse dia" / "Parar de repetir" / "Cancelar".
  - The UI renders pills as multi-select, plus a "Toda semana" checkbox row under them.

- [ ] **Step 1: Write the failing tests**
  - `severalDays_withoutCheck_makeCopies`.
  - `weeklyCheck_createsASeries`.
  - `lastDay_cannotBeDeselected`.
  - `noDate_clearsDaysAndCheck`.
  - `editingAnOccurrence_loadsWeekdaysAndCheck`.
  - `deleteOccurrence_asksFirst_thenOnlyThisDay`.
  - `stopRepeating_fromTheDialog`.
  - `uncheckOnOccurrence_detaches`.
- [ ] **Step 2: Run** `./gradlew :composeApp:jvmTest --tests '*TaskSheetViewModelTest*'` → FAIL.
- [ ] **Step 3: Implement** the VM, then the sheet UI.
- [ ] **Step 4: Run** `./gradlew :composeApp:jvmTest :androidApp:assembleDebug` → PASS.
- [ ] **Step 5: Commit** `feat(tasks): pick several days and repeat weekly`.

### Task 6: Card: repeat icon and the missed trace

**Files:**
- Modify: `composeApp/src/commonMain/kotlin/com/verto/ui/tasks/TaskCard.kt`, `DayLabels.kt`
- Create: `composeApp/src/commonMain/kotlin/com/verto/ui/tasks/SadBetta.kt` (small vector icon, `ImageVector` built in code)
- Test: `composeApp/src/jvmTest/.../tasks/DayLabelsTest.kt`

**Interfaces:**
- Consumes: `TaskItem.missed` (Task 2), `Task.seriesId`.
- Produces:
  - `fun missedLabel(missed: LocalDate, today: LocalDate): String` = `dayHeader(missed, today).name` lowercased + " passou". Examples: 22/10 with today 23/10 → "ontem passou"; 20/10 → "terça passou"; 10/10 → "10 de outubro passou".
  - The card shows a small repeat icon after the title when `seriesId != null`.
  - When `missed != null`, a grey `onSurfaceVariant` line appears under the title: the sad betta icon (16dp) followed by `missedLabel`.

- [ ] **Step 1: Write the failing test** `missedLabel_matchesTheHeaderNames`, with the three examples above.
- [ ] **Step 2: Run** → FAIL. **Step 3: Implement** (label, icon, card). **Step 4: Run** `./gradlew :composeApp:jvmTest :androidApp:assembleDebug` → PASS.
- [ ] **Step 5: Commit** `feat(tasks): repeat icon and a gentle trace for the missed one`.

### Task 7: Check on the emulator

- [ ] Install on the emulator (never her Pixel). Walk through:
  1. Create "Regar plantas" on Terça + Quinta with "Toda semana" → it appears on 27/10 and 29/10 with the repeat icon.
  2. Several days without the check → independent copies.
  3. Edit the series and add a step → both occurrences get it.
  4. Delete one occurrence → the dialog appears → "Só esse dia".
  5. "Parar de repetir".
  6. Simulate a miss: create the series with "Hoje" included, then move the emulator clock or the day start so today becomes yesterday. The next occurrence shows "… passou" with the sad betta, and the badge does not count it.
- [ ] Screenshot the sheet with the check and the card with the trace.
