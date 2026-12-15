package com.mdj.minibrowser

import com.mdj.minibrowser.irritator.IrritatorClock
import com.mdj.minibrowser.irritator.IrritatorCodeResult
import com.mdj.minibrowser.irritator.IrritatorConfig
import com.mdj.minibrowser.irritator.IrritatorManager
import com.mdj.minibrowser.irritator.IrritatorPersistedRecord
import com.mdj.minibrowser.irritator.IrritatorPersistence
import com.mdj.minibrowser.irritator.IrritatorSchedule
import com.mdj.minibrowser.irritator.IrritatorSessionPhase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.GregorianCalendar
import java.util.TimeZone

@OptIn(ExperimentalCoroutinesApi::class)
class IrritatorUnitTest {

    private class FakeClock(var nowMs: Long) : IrritatorClock {
        override fun nowMillis(): Long = nowMs
    }

    private class InMemoryIrritatorStore(
        initialInstallMs: Long
    ) : IrritatorPersistence {
        var installTimestampMs: Long = initialInstallMs
        val eligibilityDates: Map<Int, Long> =
            IrritatorSchedule.calculateAllStageEligibilityTimestamps(initialInstallMs)
        val completedStages = mutableMapOf<Int, Long>()
        var activeStage: Int? = null
        var masterOverrideActivated: Boolean = false
        var permanentlyDisabled: Boolean = false

        override fun ensureInitializedAndRead(): IrritatorPersistedRecord {
            return IrritatorPersistedRecord(
                installTimestampMs = installTimestampMs,
                stageEligibilityDates = eligibilityDates,
                completedStages = completedStages.toMap(),
                activeStage = activeStage,
                masterOverrideActivated = masterOverrideActivated,
                permanentlyDisabled = permanentlyDisabled
            )
        }

        override fun saveActiveStage(activeStage: Int?) {
            this.activeStage = activeStage
        }

        override fun markStageCompleted(stage: Int, completedAtMs: Long) {
            completedStages[stage] = completedAtMs
            activeStage = null
        }

        override fun activateMasterOverride(activatedAtMs: Long) {
            masterOverrideActivated = true
            permanentlyDisabled = true
            activeStage = null
        }
    }

    private val utc = TimeZone.getTimeZone("UTC")

    private fun utcDate(year: Int, monthZeroBased: Int, day: Int, hour: Int = 10): Long {
        return GregorianCalendar(utc).apply {
            clear()
            set(year, monthZeroBased, day, hour, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    private fun localDate(year: Int, monthZeroBased: Int, day: Int, hour: Int = 10): Long {
        return GregorianCalendar().apply {
            clear()
            set(year, monthZeroBased, day, hour, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    @Test
    fun `calendar month schedule matches critical example and clamps month ends independently`() {
        // Critical Example: Jan 1 -> Apr 1, Jul 1, Oct 1, Jan 1, Apr 1, Jul 1
        val jan1 = utcDate(2026, Calendar.JANUARY, 1)
        assertEquals(utcDate(2026, Calendar.APRIL, 1, 0), IrritatorSchedule.calculateStageEligibilityTimestamp(jan1, 1, utc))
        assertEquals(utcDate(2026, Calendar.JULY, 1, 0), IrritatorSchedule.calculateStageEligibilityTimestamp(jan1, 2, utc))
        assertEquals(utcDate(2026, Calendar.OCTOBER, 1, 0), IrritatorSchedule.calculateStageEligibilityTimestamp(jan1, 3, utc))
        assertEquals(utcDate(2027, Calendar.JANUARY, 1, 0), IrritatorSchedule.calculateStageEligibilityTimestamp(jan1, 4, utc))
        assertEquals(utcDate(2027, Calendar.APRIL, 1, 0), IrritatorSchedule.calculateStageEligibilityTimestamp(jan1, 5, utc))
        assertEquals(utcDate(2027, Calendar.JULY, 1, 0), IrritatorSchedule.calculateStageEligibilityTimestamp(jan1, 6, utc))

        // Jan 31 clamping without cumulative drift
        val jan31 = utcDate(2026, Calendar.JANUARY, 31)
        assertEquals(utcDate(2026, Calendar.APRIL, 30, 0), IrritatorSchedule.calculateStageEligibilityTimestamp(jan31, 1, utc))
        assertEquals(utcDate(2026, Calendar.JULY, 31, 0), IrritatorSchedule.calculateStageEligibilityTimestamp(jan31, 2, utc))
        assertEquals(utcDate(2026, Calendar.OCTOBER, 31, 0), IrritatorSchedule.calculateStageEligibilityTimestamp(jan31, 3, utc))
        assertEquals(utcDate(2027, Calendar.JANUARY, 31, 0), IrritatorSchedule.calculateStageEligibilityTimestamp(jan31, 4, utc))
        assertEquals(utcDate(2027, Calendar.APRIL, 30, 0), IrritatorSchedule.calculateStageEligibilityTimestamp(jan31, 5, utc))
        assertEquals(utcDate(2027, Calendar.JULY, 31, 0), IrritatorSchedule.calculateStageEligibilityTimestamp(jan31, 6, utc))

        // Leap year handling: Nov 30, 2027 + 3 months = Feb 29, 2028
        val nov30_2027 = utcDate(2027, Calendar.NOVEMBER, 30)
        assertEquals(utcDate(2028, Calendar.FEBRUARY, 29, 0), IrritatorSchedule.calculateStageEligibilityTimestamp(nov30_2027, 1, utc))
        assertEquals(utcDate(2028, Calendar.MAY, 30, 0), IrritatorSchedule.calculateStageEligibilityTimestamp(nov30_2027, 2, utc))
    }

    @Test
    fun `all 7 access codes validate strictly for their assigned stage or master override`() {
        val codes = mapOf(
            1 to "%%2000%%",
            2 to "%%2100%%",
            3 to "%%2200%%",
            4 to "%%2300%%",
            5 to "%%2400%%",
            6 to "%%2500%%"
        )
        for ((stage, code) in codes) {
            assertTrue("Stage $stage code failed", IrritatorConfig.isStageCode(stage, code))
            assertFalse("Master check matched stage $stage code", IrritatorConfig.isMasterOverrideCode(code))
            for (otherStage in 1..6) {
                if (otherStage != stage) {
                    assertFalse("Cross-stage code $stage matched $otherStage", IrritatorConfig.isStageCode(otherStage, code))
                }
            }
        }
        assertTrue(IrritatorConfig.isMasterOverrideCode("%%710222%%"))
        for (stage in 1..6) {
            assertFalse(IrritatorConfig.isStageCode(stage, "%%710222%%"))
        }
        assertFalse(IrritatorConfig.isStageCode(1, ""))
        assertFalse(IrritatorConfig.isStageCode(1, "2000"))
        assertFalse(IrritatorConfig.isMasterOverrideCode("710222"))
    }

    @Test
    fun `no activation before 3 months and unresolved stages advance on schedule`() {
        val install = localDate(2026, Calendar.JANUARY, 1)
        val clock = FakeClock(localDate(2026, Calendar.MARCH, 31, 23))
        val dispatcher = StandardTestDispatcher()
        val scope = TestScope(dispatcher)
        val store = InMemoryIrritatorStore(install)
        val manager = IrritatorManager(store, clock, scope)

        manager.onAppLaunched()
        assertNull(manager.uiState.value.activeStage)
        assertFalse(manager.uiState.value.isOverlayVisible)
        assertEquals(IrritatorSessionPhase.INACTIVE, manager.uiState.value.sessionPhase)

        // Stage 1 becomes eligible April 1
        clock.nowMs = localDate(2026, Calendar.APRIL, 1, 0)
        manager.onAppLaunched()
        assertEquals(1, manager.uiState.value.activeStage)
        assertEquals(IrritatorSessionPhase.COUNTDOWN_TO_SHOW, manager.uiState.value.sessionPhase)

        // Stage 1 remains unresolved; July 1 replaces it with Stage 2
        clock.nowMs = localDate(2026, Calendar.JULY, 1, 0)
        manager.onAppLaunched()
        assertEquals(2, manager.uiState.value.activeStage)

        // Stage 1 code does NOT unlock Stage 2
        assertEquals(IrritatorCodeResult.Invalid, manager.submitCode("%%2000%%"))
        assertEquals(2, manager.uiState.value.activeStage)
        assertFalse(manager.uiState.value.errorMessage.orEmpty().contains("%%"))

        // Stage 2 code unlocks Stage 2 and does NOT resurrect Stage 1
        assertEquals(IrritatorCodeResult.StageUnlocked(2), manager.submitCode("%%2100%%"))
        assertNull(manager.uiState.value.activeStage)
        assertTrue(store.completedStages.containsKey(2))
        assertFalse(store.completedStages.containsKey(1))

        // October 1 still activates Stage 3 on original schedule
        clock.nowMs = localDate(2026, Calendar.OCTOBER, 1, 0)
        manager.onAppLaunched()
        assertEquals(3, manager.uiState.value.activeStage)
        assertEquals(IrritatorCodeResult.StageUnlocked(3), manager.submitCode("%%2200%%"))

        clock.nowMs = localDate(2027, Calendar.JANUARY, 1, 0)
        manager.onAppLaunched()
        assertEquals(4, manager.uiState.value.activeStage)
        assertEquals(IrritatorCodeResult.StageUnlocked(4), manager.submitCode("%%2300%%"))

        clock.nowMs = localDate(2027, Calendar.APRIL, 1, 0)
        manager.onAppLaunched()
        assertEquals(5, manager.uiState.value.activeStage)
        assertEquals(IrritatorCodeResult.StageUnlocked(5), manager.submitCode("%%2400%%"))

        manager.cancelTimers()
    }

    @Test
    fun `stages 1 to 5 enforce 20s countdown then 20s interruption then temporary dismissal repeatedly`() {
        val install = localDate(2026, Calendar.JANUARY, 15)
        val clock = FakeClock(localDate(2026, Calendar.APRIL, 15, 9))
        val dispatcher = StandardTestDispatcher()
        val scope = TestScope(dispatcher)
        val store = InMemoryIrritatorStore(install)
        val manager = IrritatorManager(store, clock, scope)

        manager.onAppLaunched()
        scope.runCurrent()
        assertEquals(20, manager.uiState.value.countdownRemainingSeconds)
        assertFalse(manager.uiState.value.isOverlayVisible)

        scope.advanceTimeBy(20_000L)
        scope.runCurrent()
        assertEquals(IrritatorSessionPhase.SHOWING_INTERRUPTION, manager.uiState.value.sessionPhase)
        assertTrue(manager.uiState.value.isOverlayVisible)
        assertEquals(20, manager.uiState.value.overlayRemainingSeconds)

        // Pause auto-dismissal while awaiting external Email/WhatsApp return
        manager.onExternalCodeRequestLaunched()
        scope.advanceTimeBy(30_000L)
        scope.runCurrent()
        assertTrue(manager.uiState.value.isOverlayVisible)
        assertEquals(20, manager.uiState.value.overlayRemainingSeconds)

        // Return from canceled external request -> resumes remaining 20s and then temporarily dismisses
        manager.onAppResumed()
        assertTrue(manager.uiState.value.isOverlayVisible)
        scope.advanceTimeBy(20_000L)
        scope.runCurrent()
        assertEquals(IrritatorSessionPhase.TEMPORARILY_DISMISSED, manager.uiState.value.sessionPhase)
        assertFalse(manager.uiState.value.isOverlayVisible)
        assertFalse(store.completedStages.containsKey(1))

        // Reopen app -> fresh 20s countdown repeats
        manager.onAppLaunched()
        scope.runCurrent()
        assertEquals(IrritatorSessionPhase.COUNTDOWN_TO_SHOW, manager.uiState.value.sessionPhase)
        assertEquals(20, manager.uiState.value.countdownRemainingSeconds)
        assertFalse(manager.uiState.value.isOverlayVisible)

        manager.cancelTimers()
    }

    @Test
    fun `stage 6 permanent lockout and master override survive simulated restarts and reboots`() {
        val install = localDate(2026, Calendar.JANUARY, 1)
        val clock = FakeClock(localDate(2027, Calendar.JULY, 1, 0))
        val dispatcher = StandardTestDispatcher()
        val store = InMemoryIrritatorStore(install)

        val manager1 = IrritatorManager(store, clock, TestScope(dispatcher))
        manager1.onAppLaunched()
        assertEquals(6, manager1.uiState.value.activeStage)
        assertEquals(IrritatorSessionPhase.PERMANENT_LOCKOUT, manager1.uiState.value.sessionPhase)
        assertTrue(manager1.uiState.value.isOverlayVisible)
        assertTrue(manager1.uiState.value.isPermanentLockout)
        assertEquals("STAGE 6 — SIX", IrritatorConfig.formatStageLabel(6))

        // Simulated restart/reboot with new IrritatorManager
        val manager2 = IrritatorManager(store, clock, CoroutineScope(SupervisorJob() + dispatcher))
        manager2.onAppLaunched()
        assertTrue(manager2.uiState.value.isOverlayVisible)
        assertTrue(manager2.uiState.value.isPermanentLockout)

        // Wrong code keeps Stage 6 locked
        assertEquals(IrritatorCodeResult.Invalid, manager2.submitCode("%%2400%%"))
        assertTrue(manager2.uiState.value.isOverlayVisible)

        // Stage 6 dedicated code unlocks Stage 6 on a Stage-6-locked store
        val stage6UnlockStore = InMemoryIrritatorStore(install)
        val stage6UnlockManager = IrritatorManager(stage6UnlockStore, clock, CoroutineScope(SupervisorJob() + dispatcher))
        stage6UnlockManager.onAppLaunched()
        assertEquals(IrritatorCodeResult.StageUnlocked(6), stage6UnlockManager.submitCode("%%2500%%"))
        assertFalse(stage6UnlockManager.uiState.value.isOverlayVisible)
        assertNull(stage6UnlockManager.uiState.value.activeStage)

        // Master Override disables IRRITATOR permanently across restarts
        assertEquals(IrritatorCodeResult.MasterOverrideActivated, manager2.submitCode("%%710222%%"))
        assertTrue(manager2.uiState.value.isPermanentlyDisabled)
        assertFalse(manager2.uiState.value.isOverlayVisible)

        val manager3 = IrritatorManager(store, clock, CoroutineScope(SupervisorJob() + dispatcher))
        manager3.onAppLaunched()
        assertTrue(manager3.uiState.value.isPermanentlyDisabled)
        assertFalse(manager3.uiState.value.isOverlayVisible)
        assertNull(manager3.uiState.value.activeStage)
    }

    @Test
    fun `email and whatsapp request templates share identical body and exact configured endpoints`() {
        assertEquals("mdjdevelopingteam@gmail.com", IrritatorConfig.DESTINATION_EMAIL)
        assertEquals("+27825791103", IrritatorConfig.WHATSAPP_DESTINATION_NUMBER)
        assertEquals("27825791103", IrritatorConfig.whatsappDigitsNumber())
        assertEquals("IRRITATOR – CODE REQUEST – STAGE 3", IrritatorConfig.buildEmailSubject(3))

        val body = IrritatorConfig.buildRequestMessageBody(
            stage = 3,
            deviceModel = "Pixel 9",
            appVersion = "1.18 (19)",
            requestDateTime = "2026-10-01 09:00:00 UTC",
            requestId = "IRR-S3-ABCDEF12"
        )
        val expected = """
            IRRITATOR CODE REQUEST

            Please provide the access code required to unlock the current IRRITATOR stage.

            Application: IRRITATOR
            Current stage: 3
            Device model: Pixel 9
            Application version: 1.18 (19)
            Request date and time: 2026-10-01 09:00:00 UTC
            Request identification: IRR-S3-ABCDEF12

            Please provide the applicable access code.
        """.trimIndent()
        assertEquals(expected, body)

        assertEquals(
            "I am in the mood to irritate you.\n" +
                "There is a way for you to stop me.\n" +
                "☕ Buy me a coffee!!! ☕",
            IrritatorConfig.CUSTOM_MESSAGE
        )
    }
}
