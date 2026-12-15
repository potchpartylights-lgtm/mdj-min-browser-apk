package com.mdj.minibrowser.irritator

import java.util.Calendar
import java.util.GregorianCalendar
import java.util.TimeZone

/**
 * Pure calendar-month stage eligibility calculator for the 6-stage IRRITATOR schedule.
 *
 * Each stage eligibility date is computed independently from the original installation date
 * to prevent cumulative drift across months with differing day counts.
 */
object IrritatorSchedule {

    fun calculateStageEligibilityTimestamp(
        installTimestampMs: Long,
        stage: Int,
        timeZone: TimeZone = TimeZone.getDefault()
    ): Long {
        require(stage in 1..IrritatorConfig.TOTAL_STAGES) {
            "Invalid IRRITATOR stage: $stage"
        }
        val installCal = GregorianCalendar(timeZone).apply {
            timeInMillis = installTimestampMs
        }
        val installYear = installCal.get(Calendar.YEAR)
        val installMonth = installCal.get(Calendar.MONTH)
        val installDay = installCal.get(Calendar.DAY_OF_MONTH)

        val totalMonths = installMonth + (stage * IrritatorConfig.MONTHS_PER_STAGE)
        val targetYear = installYear + (totalMonths / 12)
        val targetMonth = totalMonths % 12

        val probeCal = GregorianCalendar(timeZone).apply {
            clear()
            set(Calendar.YEAR, targetYear)
            set(Calendar.MONTH, targetMonth)
            set(Calendar.DAY_OF_MONTH, 1)
        }
        val maxDayInTargetMonth = probeCal.getActualMaximum(Calendar.DAY_OF_MONTH)
        val targetDay = minOf(installDay, maxDayInTargetMonth)

        return GregorianCalendar(timeZone).apply {
            clear()
            set(targetYear, targetMonth, targetDay, 0, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    fun calculateAllStageEligibilityTimestamps(
        installTimestampMs: Long,
        timeZone: TimeZone = TimeZone.getDefault()
    ): Map<Int, Long> {
        return (1..IrritatorConfig.TOTAL_STAGES).associateWith { stage ->
            calculateStageEligibilityTimestamp(installTimestampMs, stage, timeZone)
        }
    }

    /**
     * Returns the latest eligible stage (1..6) whose eligibility timestamp has been reached
     * at [nowTimestampMs], or null if no stage is eligible yet.
     */
    fun resolveLatestEligibleStage(
        installTimestampMs: Long,
        nowTimestampMs: Long,
        timeZone: TimeZone = TimeZone.getDefault()
    ): Int? {
        for (stage in IrritatorConfig.TOTAL_STAGES downTo 1) {
            val eligibilityMs = calculateStageEligibilityTimestamp(installTimestampMs, stage, timeZone)
            if (nowTimestampMs >= eligibilityMs) {
                return stage
            }
        }
        return null
    }

    /**
     * Determines the active stage to present right now:
     * - If permanently disabled or Master Override activated -> null
     * - Only the latest eligible stage is checked
     * - If the latest eligible stage is already completed -> null
     * - Unresolved prior stages never delay or replace a newer eligible stage
     */
    fun resolveActiveStage(
        installTimestampMs: Long,
        nowTimestampMs: Long,
        completedStages: Set<Int>,
        permanentlyDisabled: Boolean,
        timeZone: TimeZone = TimeZone.getDefault()
    ): Int? {
        if (permanentlyDisabled) return null
        val latestEligible = resolveLatestEligibleStage(installTimestampMs, nowTimestampMs, timeZone)
            ?: return null
        return if (completedStages.contains(latestEligible)) null else latestEligible
    }
}
