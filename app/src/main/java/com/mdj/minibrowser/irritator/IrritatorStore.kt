package com.mdj.minibrowser.irritator

import android.content.Context
import android.content.SharedPreferences

data class IrritatorPersistedRecord(
    val installTimestampMs: Long,
    val stageEligibilityDates: Map<Int, Long>,
    val completedStages: Map<Int, Long>,
    val activeStage: Int?,
    val masterOverrideActivated: Boolean,
    val permanentlyDisabled: Boolean
)

interface IrritatorClock {
    fun nowMillis(): Long
}

object SystemIrritatorClock : IrritatorClock {
    override fun nowMillis(): Long = System.currentTimeMillis()
}

interface IrritatorPersistence {
    fun ensureInitializedAndRead(): IrritatorPersistedRecord
    fun saveActiveStage(activeStage: Int?)
    fun markStageCompleted(stage: Int, completedAtMs: Long)
    fun activateMasterOverride(activatedAtMs: Long)
}

/**
 * Synchronous, durable SharedPreferences-backed store for IRRITATOR state.
 * Uses commit() on writes so critical state transitions survive immediate process death or reboot.
 */
class IrritatorStore(
    private val context: Context,
    private val clock: IrritatorClock = SystemIrritatorClock,
    prefsName: String = DEFAULT_PREFS_NAME
) : IrritatorPersistence {
    private val appContext = context.applicationContext
    private val prefs: SharedPreferences = appContext.getSharedPreferences(prefsName, Context.MODE_PRIVATE)

    @Synchronized
    override fun ensureInitializedAndRead(): IrritatorPersistedRecord {
        var installTimestampMs = prefs.getLong(KEY_INSTALL_TIMESTAMP_MS, 0L)
        if (installTimestampMs <= 0L) {
            installTimestampMs = resolveInitialInstallTimestamp()
            val eligibilityMap = IrritatorSchedule.calculateAllStageEligibilityTimestamps(installTimestampMs)
            prefs.edit().apply {
                putLong(KEY_INSTALL_TIMESTAMP_MS, installTimestampMs)
                eligibilityMap.forEach { (stage, dateMs) ->
                    putLong(stageEligibilityKey(stage), dateMs)
                }
            }.commit()
        }

        val eligibilityDates = (1..IrritatorConfig.TOTAL_STAGES).associateWith { stage ->
            val stored = prefs.getLong(stageEligibilityKey(stage), 0L)
            if (stored > 0L) {
                stored
            } else {
                val computed = IrritatorSchedule.calculateStageEligibilityTimestamp(installTimestampMs, stage)
                prefs.edit().putLong(stageEligibilityKey(stage), computed).commit()
                computed
            }
        }

        val completedStages = mutableMapOf<Int, Long>()
        for (stage in 1..IrritatorConfig.TOTAL_STAGES) {
            val completedAt = prefs.getLong(stageCompletedAtKey(stage), 0L)
            val isCompletedFlag = prefs.getBoolean(stageCompletedFlagKey(stage), false)
            if (isCompletedFlag || completedAt > 0L) {
                completedStages[stage] = completedAt
            }
        }

        val rawActiveStage = prefs.getInt(KEY_ACTIVE_STAGE, 0)
        val activeStage = rawActiveStage.takeIf { it in 1..IrritatorConfig.TOTAL_STAGES }
        val masterOverride = prefs.getBoolean(KEY_MASTER_OVERRIDE_ACTIVATED, false)
        val permanentlyDisabled = prefs.getBoolean(KEY_PERMANENTLY_DISABLED, false) || masterOverride

        return IrritatorPersistedRecord(
            installTimestampMs = installTimestampMs,
            stageEligibilityDates = eligibilityDates,
            completedStages = completedStages,
            activeStage = activeStage,
            masterOverrideActivated = masterOverride,
            permanentlyDisabled = permanentlyDisabled
        )
    }

    @Synchronized
    override fun saveActiveStage(activeStage: Int?) {
        prefs.edit()
            .putInt(KEY_ACTIVE_STAGE, activeStage ?: 0)
            .commit()
    }

    @Synchronized
    override fun markStageCompleted(stage: Int, completedAtMs: Long) {
        if (stage !in 1..IrritatorConfig.TOTAL_STAGES) return
        prefs.edit()
            .putBoolean(stageCompletedFlagKey(stage), true)
            .putLong(stageCompletedAtKey(stage), completedAtMs)
            .putInt(KEY_ACTIVE_STAGE, 0)
            .commit()
    }

    @Synchronized
    override fun activateMasterOverride(activatedAtMs: Long) {
        prefs.edit()
            .putBoolean(KEY_MASTER_OVERRIDE_ACTIVATED, true)
            .putBoolean(KEY_PERMANENTLY_DISABLED, true)
            .putLong(KEY_MASTER_OVERRIDE_AT_MS, activatedAtMs)
            .putInt(KEY_ACTIVE_STAGE, 0)
            .commit()
    }

    /**
     * Test-only helper for simulating time progression from a known installation timestamp
     * without affecting production startup semantics.
     */
    @Synchronized
    fun setInstallTimestampForTesting(installTimestampMs: Long) {
        val eligibilityMap = IrritatorSchedule.calculateAllStageEligibilityTimestamps(installTimestampMs)
        prefs.edit().apply {
            putLong(KEY_INSTALL_TIMESTAMP_MS, installTimestampMs)
            eligibilityMap.forEach { (stage, dateMs) ->
                putLong(stageEligibilityKey(stage), dateMs)
            }
        }.commit()
    }

    @Synchronized
    fun clearAllForTesting() {
        prefs.edit().clear().commit()
    }

    private fun resolveInitialInstallTimestamp(): Long {
        val packageInstallTime = runCatching {
            @Suppress("DEPRECATION")
            appContext.packageManager.getPackageInfo(appContext.packageName, 0).firstInstallTime
        }.getOrNull() ?: 0L
        val now = clock.nowMillis()
        return if (packageInstallTime in 1L..now) packageInstallTime else now
    }

    companion object {
        const val DEFAULT_PREFS_NAME = "mdj_irritator_state"
        private const val KEY_INSTALL_TIMESTAMP_MS = "install_timestamp_ms"
        private const val KEY_ACTIVE_STAGE = "active_stage"
        private const val KEY_MASTER_OVERRIDE_ACTIVATED = "master_override_activated"
        private const val KEY_PERMANENTLY_DISABLED = "permanently_disabled"
        private const val KEY_MASTER_OVERRIDE_AT_MS = "master_override_at_ms"

        private fun stageEligibilityKey(stage: Int) = "stage_${stage}_eligibility_ms"
        private fun stageCompletedFlagKey(stage: Int) = "stage_${stage}_completed"
        private fun stageCompletedAtKey(stage: Int) = "stage_${stage}_completed_at_ms"
    }
}
