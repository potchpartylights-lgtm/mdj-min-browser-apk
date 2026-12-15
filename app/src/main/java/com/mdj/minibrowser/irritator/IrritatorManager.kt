package com.mdj.minibrowser.irritator

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class IrritatorSessionPhase {
    INACTIVE,
    COUNTDOWN_TO_SHOW,
    SHOWING_INTERRUPTION,
    TEMPORARILY_DISMISSED,
    PERMANENT_LOCKOUT
}

data class IrritatorUiState(
    val activeStage: Int? = null,
    val latestEligibleStage: Int? = null,
    val sessionPhase: IrritatorSessionPhase = IrritatorSessionPhase.INACTIVE,
    val isOverlayVisible: Boolean = false,
    val isPermanentLockout: Boolean = false,
    val isPermanentlyDisabled: Boolean = false,
    val countdownRemainingSeconds: Int = 0,
    val overlayRemainingSeconds: Int = 0,
    val errorMessage: String? = null,
    val statusMessage: String? = null,
    val installTimestampMs: Long = 0L,
    val stageEligibilityDates: Map<Int, Long> = emptyMap(),
    val completedStages: Map<Int, Long> = emptyMap()
)

sealed interface IrritatorCodeResult {
    data object Empty : IrritatorCodeResult
    data object Invalid : IrritatorCodeResult
    data class StageUnlocked(val stage: Int) : IrritatorCodeResult
    data object MasterOverrideActivated : IrritatorCodeResult
}

/**
 * Coordinates stage schedule evaluation, 20s launch countdown / 20s interruption cycles (Stages 1..5),
 * Stage 6 permanent lockout, code validation, and Master Override deactivation.
 */
class IrritatorManager(
    private val store: IrritatorPersistence,
    private val clock: IrritatorClock = SystemIrritatorClock,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
) {
    private val _uiState = MutableStateFlow(IrritatorUiState())
    val uiState: StateFlow<IrritatorUiState> = _uiState.asStateFlow()

    private var timerJob: Job? = null

    @Volatile
    private var isExternalRequestPending: Boolean = false

    init {
        evaluateAndSync(isFreshLaunch = false)
    }

    /**
     * Called on each fresh application launch.
     * For Stages 1..5, starts a fresh 20-second countdown followed by a 20-second full-screen interruption.
     * For Stage 6, activates permanent lockout immediately.
     */
    fun onAppLaunched() {
        isExternalRequestPending = false
        evaluateAndSync(isFreshLaunch = true)
    }

    /**
     * Called when MainActivity resumes (including returning from Email/WhatsApp or unlocking device).
     * Re-evaluates schedule in case a new stage (e.g. Stage 6) became eligible, while preserving
     * any active Stage 1..5 interruption or external request state without accidentally dismissing it.
     */
    fun onAppResumed() {
        isExternalRequestPending = false
        evaluateAndSync(isFreshLaunch = false)
    }

    fun onExternalCodeRequestLaunched() {
        isExternalRequestPending = true
        _uiState.update { it.copy(errorMessage = null, statusMessage = null) }
    }

    fun onExternalCodeRequestReturned() {
        isExternalRequestPending = false
    }

    fun reportExternalLaunchError(message: String) {
        isExternalRequestPending = false
        _uiState.update { it.copy(errorMessage = message, statusMessage = null) }
    }

    fun clearFeedbackMessages() {
        _uiState.update { it.copy(errorMessage = null, statusMessage = null) }
    }

    fun submitCode(rawInput: String): IrritatorCodeResult {
        val current = _uiState.value
        val activeStage = current.activeStage
        val trimmed = rawInput.trim()

        if (trimmed.isEmpty()) {
            _uiState.update {
                it.copy(
                    errorMessage = "Please enter an access code.",
                    statusMessage = null
                )
            }
            return IrritatorCodeResult.Empty
        }

        if (IrritatorConfig.isMasterOverrideCode(trimmed)) {
            val nowMs = clock.nowMillis()
            store.activateMasterOverride(nowMs)
            cancelTimers()
            isExternalRequestPending = false
            val record = store.ensureInitializedAndRead()
            _uiState.value = IrritatorUiState(
                activeStage = null,
                latestEligibleStage = null,
                sessionPhase = IrritatorSessionPhase.INACTIVE,
                isOverlayVisible = false,
                isPermanentLockout = false,
                isPermanentlyDisabled = true,
                countdownRemainingSeconds = 0,
                overlayRemainingSeconds = 0,
                errorMessage = null,
                statusMessage = null,
                installTimestampMs = record.installTimestampMs,
                stageEligibilityDates = record.stageEligibilityDates,
                completedStages = record.completedStages
            )
            return IrritatorCodeResult.MasterOverrideActivated
        }

        if (activeStage == null) {
            return IrritatorCodeResult.Invalid
        }

        return if (IrritatorConfig.isStageCode(activeStage, trimmed)) {
            val nowMs = clock.nowMillis()
            store.markStageCompleted(activeStage, nowMs)
            cancelTimers()
            isExternalRequestPending = false
            val record = store.ensureInitializedAndRead()
            _uiState.value = IrritatorUiState(
                activeStage = null,
                latestEligibleStage = IrritatorSchedule.resolveLatestEligibleStage(
                    record.installTimestampMs,
                    nowMs
                ),
                sessionPhase = IrritatorSessionPhase.INACTIVE,
                isOverlayVisible = false,
                isPermanentLockout = false,
                isPermanentlyDisabled = record.permanentlyDisabled,
                countdownRemainingSeconds = 0,
                overlayRemainingSeconds = 0,
                errorMessage = null,
                statusMessage = null,
                installTimestampMs = record.installTimestampMs,
                stageEligibilityDates = record.stageEligibilityDates,
                completedStages = record.completedStages
            )
            IrritatorCodeResult.StageUnlocked(activeStage)
        } else {
            _uiState.update {
                it.copy(
                    errorMessage = "Invalid access code for Stage $activeStage. Please try again or request a code.",
                    statusMessage = null
                )
            }
            IrritatorCodeResult.Invalid
        }
    }

    private fun evaluateAndSync(isFreshLaunch: Boolean) {
        val nowMs = clock.nowMillis()
        val record = store.ensureInitializedAndRead()

        if (record.permanentlyDisabled || record.masterOverrideActivated) {
            cancelTimers()
            _uiState.value = IrritatorUiState(
                activeStage = null,
                latestEligibleStage = null,
                sessionPhase = IrritatorSessionPhase.INACTIVE,
                isOverlayVisible = false,
                isPermanentLockout = false,
                isPermanentlyDisabled = true,
                installTimestampMs = record.installTimestampMs,
                stageEligibilityDates = record.stageEligibilityDates,
                completedStages = record.completedStages
            )
            return
        }

        val latestEligible = IrritatorSchedule.resolveLatestEligibleStage(
            installTimestampMs = record.installTimestampMs,
            nowTimestampMs = nowMs
        )
        val activeStage = IrritatorSchedule.resolveActiveStage(
            installTimestampMs = record.installTimestampMs,
            nowTimestampMs = nowMs,
            completedStages = record.completedStages.keys,
            permanentlyDisabled = false
        )

        if (record.activeStage != activeStage) {
            store.saveActiveStage(activeStage)
        }

        if (activeStage == null) {
            cancelTimers()
            _uiState.value = IrritatorUiState(
                activeStage = null,
                latestEligibleStage = latestEligible,
                sessionPhase = IrritatorSessionPhase.INACTIVE,
                isOverlayVisible = false,
                isPermanentLockout = false,
                isPermanentlyDisabled = false,
                installTimestampMs = record.installTimestampMs,
                stageEligibilityDates = record.stageEligibilityDates,
                completedStages = record.completedStages
            )
            return
        }

        if (activeStage == IrritatorConfig.TOTAL_STAGES) {
            cancelTimers()
            _uiState.value = IrritatorUiState(
                activeStage = 6,
                latestEligibleStage = 6,
                sessionPhase = IrritatorSessionPhase.PERMANENT_LOCKOUT,
                isOverlayVisible = true,
                isPermanentLockout = true,
                isPermanentlyDisabled = false,
                countdownRemainingSeconds = 0,
                overlayRemainingSeconds = 0,
                errorMessage = _uiState.value.takeIf { it.activeStage == 6 }?.errorMessage,
                installTimestampMs = record.installTimestampMs,
                stageEligibilityDates = record.stageEligibilityDates,
                completedStages = record.completedStages
            )
            return
        }

        // Stages 1..5
        val prev = _uiState.value
        val sameStageRunning = prev.activeStage == activeStage &&
            prev.sessionPhase != IrritatorSessionPhase.INACTIVE

        if (!isFreshLaunch && sameStageRunning) {
            // Preserve current countdown / active interruption / temporary dismissal across resume
            _uiState.update {
                it.copy(
                    latestEligibleStage = latestEligible,
                    installTimestampMs = record.installTimestampMs,
                    stageEligibilityDates = record.stageEligibilityDates,
                    completedStages = record.completedStages
                )
            }
            return
        }

        startTimedCycleForStage(
            stage = activeStage,
            latestEligible = latestEligible,
            record = record
        )
    }

    private fun startTimedCycleForStage(
        stage: Int,
        latestEligible: Int?,
        record: IrritatorPersistedRecord
    ) {
        cancelTimers()
        _uiState.value = IrritatorUiState(
            activeStage = stage,
            latestEligibleStage = latestEligible,
            sessionPhase = IrritatorSessionPhase.COUNTDOWN_TO_SHOW,
            isOverlayVisible = false,
            isPermanentLockout = false,
            isPermanentlyDisabled = false,
            countdownRemainingSeconds = IrritatorConfig.LAUNCH_COUNTDOWN_SECONDS,
            overlayRemainingSeconds = IrritatorConfig.INTERRUPTION_DISPLAY_SECONDS,
            installTimestampMs = record.installTimestampMs,
            stageEligibilityDates = record.stageEligibilityDates,
            completedStages = record.completedStages
        )

        timerJob = scope.launch {
            var countdown = IrritatorConfig.LAUNCH_COUNTDOWN_SECONDS
            while (countdown > 0) {
                delay(1_000L)
                if (checkAndPromoteIfStageChanged(stage)) return@launch
                countdown--
                _uiState.update { state ->
                    if (state.activeStage == stage &&
                        state.sessionPhase == IrritatorSessionPhase.COUNTDOWN_TO_SHOW
                    ) {
                        state.copy(countdownRemainingSeconds = countdown)
                    } else {
                        state
                    }
                }
            }

            if (checkAndPromoteIfStageChanged(stage)) return@launch

            var displayRemaining = IrritatorConfig.INTERRUPTION_DISPLAY_SECONDS
            _uiState.update { state ->
                if (state.activeStage == stage) {
                    state.copy(
                        sessionPhase = IrritatorSessionPhase.SHOWING_INTERRUPTION,
                        isOverlayVisible = true,
                        countdownRemainingSeconds = 0,
                        overlayRemainingSeconds = displayRemaining,
                        errorMessage = null,
                        statusMessage = null
                    )
                } else {
                    state
                }
            }

            while (displayRemaining > 0) {
                delay(1_000L)
                if (checkAndPromoteIfStageChanged(stage)) return@launch
                if (isExternalRequestPending) {
                    // Keep interruption visible while user is reviewing email / WhatsApp externally
                    continue
                }
                displayRemaining--
                _uiState.update { state ->
                    if (state.activeStage == stage &&
                        state.sessionPhase == IrritatorSessionPhase.SHOWING_INTERRUPTION
                    ) {
                        state.copy(overlayRemainingSeconds = displayRemaining)
                    } else {
                        state
                    }
                }
            }

            if (checkAndPromoteIfStageChanged(stage)) return@launch

            _uiState.update { state ->
                if (state.activeStage == stage &&
                    state.sessionPhase == IrritatorSessionPhase.SHOWING_INTERRUPTION
                ) {
                    state.copy(
                        sessionPhase = IrritatorSessionPhase.TEMPORARILY_DISMISSED,
                        isOverlayVisible = false,
                        overlayRemainingSeconds = 0,
                        errorMessage = null,
                        statusMessage = null
                    )
                } else {
                    state
                }
            }
        }
    }

    private fun checkAndPromoteIfStageChanged(expectedStage: Int): Boolean {
        val nowMs = clock.nowMillis()
        val record = store.ensureInitializedAndRead()
        if (record.permanentlyDisabled || record.masterOverrideActivated) {
            _uiState.value = IrritatorUiState(
                activeStage = null,
                latestEligibleStage = null,
                sessionPhase = IrritatorSessionPhase.INACTIVE,
                isOverlayVisible = false,
                isPermanentLockout = false,
                isPermanentlyDisabled = true,
                installTimestampMs = record.installTimestampMs,
                stageEligibilityDates = record.stageEligibilityDates,
                completedStages = record.completedStages
            )
            return true
        }
        val currentActive = IrritatorSchedule.resolveActiveStage(
            installTimestampMs = record.installTimestampMs,
            nowTimestampMs = nowMs,
            completedStages = record.completedStages.keys,
            permanentlyDisabled = false
        )
        if (currentActive != expectedStage) {
            evaluateAndSync(isFreshLaunch = true)
            return true
        }
        return false
    }

    fun cancelTimers() {
        timerJob?.cancel()
        timerJob = null
    }

    companion object {
        fun create(
            context: Context,
            clock: IrritatorClock = SystemIrritatorClock,
            scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        ): IrritatorManager {
            return IrritatorManager(
                store = IrritatorStore(context = context, clock = clock),
                clock = clock,
                scope = scope
            )
        }
    }
}
