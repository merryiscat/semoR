package com.semo.alarm.services

import com.semo.alarm.utils.TimerClock
import com.semo.alarm.utils.TimerEnd
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 끝나는 시각 계산: 남은 시간, 지났는지, 되살릴 때 어떻게 할지.
 *
 * 시각은 두 가지로 적는다. elapsed는 부팅 뒤 흐른 시간, wall은 시계 시각이다.
 */
class TimerEndCalculationTest {

    private val boot = 7

    private fun clock(elapsed: Long, wall: Long, bootCount: Int = boot) =
        TimerClock(elapsedMillis = elapsed, wallMillis = wall, bootCount = bootCount)

    // 부팅 뒤 100초, 시계 1,000,000초에 20분 타이머를 시작했다
    private val startedAt = clock(elapsed = 100_000L, wall = 1_000_000_000L)
    private val twentyMinutes = 20 * 60 * 1000L
    private val end = timerEndAfter(startedAt, twentyMinutes, "반숙란")

    // --- 끝나는 시각 ---

    @Test
    fun endAfter_addsDurationToBothClocks() {
        assertEquals(
            TimerEnd(elapsedMillis = 1_300_000L, wallMillis = 1_001_200_000L, bootCount = boot, timerName = "반숙란"),
            end
        )
    }

    // --- 남은 시간 ---

    @Test
    fun remaining_atStart_isTheWholeDuration() {
        assertEquals(twentyMinutes, timerRemainingMillis(end, startedAt))
        assertEquals(1200, timerRemainingSeconds(end, startedAt))
    }

    @Test
    fun remaining_sameBoot_followsElapsedTime() {
        val fiveMinutesLater = clock(elapsed = 400_000L, wall = 1_000_300_000L)
        assertEquals(15 * 60 * 1000L, timerRemainingMillis(end, fiveMinutesLater))
    }

    @Test
    fun remaining_sameBoot_ignoresClockSetForward() {
        // 5분 지났는데 시계를 한 시간 앞으로 돌렸다
        val now = clock(elapsed = 400_000L, wall = 1_000_300_000L + 3_600_000L)
        assertEquals(15 * 60 * 1000L, timerRemainingMillis(end, now))
        assertFalse(hasTimerEnded(end, now))
    }

    @Test
    fun remaining_sameBoot_ignoresClockSetBack() {
        // 20분이 다 지났는데 시계를 한 시간 뒤로 돌렸다
        val now = clock(elapsed = 1_300_000L, wall = 1_001_200_000L - 3_600_000L)
        assertEquals(0L, timerRemainingMillis(end, now))
        assertTrue(hasTimerEnded(end, now))
    }

    @Test
    fun remaining_afterReboot_followsWallClock() {
        // 시작 5분 뒤 재부팅해서 부팅 뒤 흐른 시간은 30초뿐이다
        val now = clock(elapsed = 30_000L, wall = 1_000_300_000L, bootCount = boot + 1)
        assertEquals(15 * 60 * 1000L, timerRemainingMillis(end, now))
    }

    @Test
    fun remaining_afterReboot_doesNotTrustLargerElapsedTime() {
        // 재부팅 뒤 오래 켜 두어 부팅 뒤 흐른 시간이 끝나는 시각의 값을 넘었어도 시계 시각으로 잰다
        val now = clock(elapsed = 9_000_000L, wall = 1_000_300_000L, bootCount = boot + 1)
        assertEquals(15 * 60 * 1000L, timerRemainingMillis(end, now))
        assertFalse(hasTimerEnded(end, now))
    }

    @Test
    fun remaining_unknownBootCount_followsWallClock() {
        val unknownEnd = end.copy(bootCount = -1)
        val now = clock(elapsed = 400_000L, wall = 1_000_600_000L, bootCount = -1)
        assertEquals(10 * 60 * 1000L, timerRemainingMillis(unknownEnd, now))
    }

    @Test
    fun remaining_pastTheEnd_isNegativeByTheTimePassed() {
        val now = clock(elapsed = 1_300_000L + 4_500L, wall = 1_001_204_500L)
        assertEquals(-4_500L, timerRemainingMillis(end, now))
    }

    // --- 남은 초 ---

    @Test
    fun remainingSeconds_dropsTheFraction() {
        val now = clock(elapsed = 1_300_000L - 1_999L, wall = 1_001_198_001L)
        assertEquals(1, timerRemainingSeconds(end, now))
    }

    @Test
    fun remainingSeconds_lastSecond_isZero() {
        val now = clock(elapsed = 1_300_000L - 999L, wall = 1_001_199_001L)
        assertEquals(0, timerRemainingSeconds(end, now))
    }

    @Test
    fun remainingSeconds_pastTheEnd_isZero() {
        val now = clock(elapsed = 1_300_000L + 60_000L, wall = 1_001_260_000L)
        assertEquals(0, timerRemainingSeconds(end, now))
    }

    @Test
    fun remainingSeconds_hugeValue_doesNotOverflow() {
        val farEnd = end.copy(elapsedMillis = Long.MAX_VALUE)
        assertEquals(Int.MAX_VALUE, timerRemainingSeconds(farEnd, startedAt))
    }

    // --- 지났는지 ---

    @Test
    fun hasEnded_oneMillisecondBefore_isFalse() {
        assertFalse(hasTimerEnded(end, clock(elapsed = 1_299_999L, wall = 1_001_199_999L)))
    }

    @Test
    fun hasEnded_exactlyAtTheEnd_isTrue() {
        assertTrue(hasTimerEnded(end, clock(elapsed = 1_300_000L, wall = 1_001_200_000L)))
    }

    @Test
    fun hasEnded_afterReboot_usesWallClock() {
        assertFalse(hasTimerEnded(end, clock(elapsed = 5_000L, wall = 1_001_199_999L, bootCount = boot + 1)))
        assertTrue(hasTimerEnded(end, clock(elapsed = 5_000L, wall = 1_001_200_000L, bootCount = boot + 1)))
    }

    // --- 서비스가 돌리고 있는 타이머의 기록을 지금 시계 기준으로 다시 적기 ---

    @Test
    fun refresh_withoutClockChange_keepsTheRecord() {
        val fiveMinutesLater = clock(elapsed = 400_000L, wall = 1_000_300_000L)
        assertEquals(end, refreshRunningTimerEnd(end, fiveMinutesLater))
    }

    @Test
    fun refresh_afterClockChange_keepsTheRunAndTheTimeLeft() {
        // 5분 지났고 시계를 한 시간 앞으로 돌렸다
        val now = clock(elapsed = 400_000L, wall = 1_000_300_000L + 3_600_000L)
        val refreshed = refreshRunningTimerEnd(end, now)

        // 실행을 가리키는 값(서비스의 카운트다운, 종료 알람과 같은 값)과 이름은 그대로다
        assertEquals(end.elapsedMillis, refreshed.elapsedMillis)
        assertEquals(end.timerName, refreshed.timerName)
        assertEquals(15 * 60 * 1000L, timerRemainingMillis(refreshed, now))
        // 시계 시각만 지금 시계에서 15분 뒤로 바뀐다
        assertEquals(now.wallMillis + 15 * 60 * 1000L, refreshed.wallMillis)
    }

    @Test
    fun refresh_afterClockSetForward_thenReboot_resumesWithTheRealTimeLeft() {
        // 20분 타이머를 5분 돌린 뒤 시계를 한 시간 앞으로 옮겼다
        val afterClockChange = clock(elapsed = 400_000L, wall = 1_000_300_000L + 3_600_000L)
        val refreshed = refreshRunningTimerEnd(end, afterClockChange)

        // 2분 뒤 재부팅이 끝났다. 실제로는 13분이 남아 있다.
        val afterReboot = clock(elapsed = 30_000L, wall = afterClockChange.wallMillis + 120_000L, bootCount = boot + 1)

        // 다시 적지 않은 기록으로는 옛 시계 기준이라 47분 전에 끝난 것으로 보인다
        assertEquals(-47 * 60 * 1000L, timerRemainingMillis(end, afterReboot))
        assertEquals(TimerRecovery.Finish(ring = false), recoverRunningTimer(end, afterReboot))

        // 다시 적은 기록으로는 남은 13분으로 이어 돌린다
        val recovery = recoverRunningTimer(refreshed, afterReboot) as TimerRecovery.Resume
        assertEquals(13 * 60, recovery.remainingSeconds)
        assertEquals(13 * 60 * 1000L, timerRemainingMillis(recovery.end, afterReboot))
    }

    @Test
    fun refresh_afterClockSetBack_thenReboot_doesNotRunAnHourLonger() {
        // 20분 타이머를 5분 돌린 뒤 시계를 한 시간 뒤로 옮겼다
        val afterClockChange = clock(elapsed = 400_000L, wall = 1_000_300_000L - 3_600_000L)
        val refreshed = refreshRunningTimerEnd(end, afterClockChange)

        val afterReboot = clock(elapsed = 30_000L, wall = afterClockChange.wallMillis + 120_000L, bootCount = boot + 1)

        // 다시 적지 않은 기록으로는 73분이 남은 것으로 보인다
        assertEquals(73 * 60 * 1000L, timerRemainingMillis(end, afterReboot))
        assertEquals(13 * 60 * 1000L, timerRemainingMillis(refreshed, afterReboot))
    }

    @Test
    fun refresh_afterClockChange_thenRebootAfterTheEnd_finishes() {
        val afterClockChange = clock(elapsed = 400_000L, wall = 1_000_300_000L + 3_600_000L)
        val refreshed = refreshRunningTimerEnd(end, afterClockChange)

        // 끝나고 10초 뒤에 부팅이 끝났다
        val afterReboot = clock(
            elapsed = 20_000L,
            wall = afterClockChange.wallMillis + 15 * 60 * 1000L + 10_000L,
            bootCount = boot + 1
        )
        assertEquals(TimerRecovery.Finish(ring = true), recoverRunningTimer(refreshed, afterReboot))
    }

    @Test
    fun refresh_unknownBootCount_measuresByElapsedTime() {
        // 부팅 횟수를 읽지 못해도, 서비스가 돌리고 있는 타이머는 부팅 뒤 흐른 시간으로 잰다
        val unknownEnd = end.copy(bootCount = -1)
        val now = clock(elapsed = 400_000L, wall = 1_000_300_000L + 3_600_000L, bootCount = -1)
        val refreshed = refreshRunningTimerEnd(unknownEnd, now)

        assertEquals(unknownEnd.elapsedMillis, refreshed.elapsedMillis)
        // 다시 적은 뒤에는 시계 시각으로 재도 남은 시간이 같다
        assertEquals(15 * 60 * 1000L, timerRemainingMillis(refreshed, now))
    }

    @Test
    fun refresh_writesTheCurrentBootCount() {
        val unknownEnd = end.copy(bootCount = -1)
        val now = clock(elapsed = 400_000L, wall = 1_000_300_000L)
        assertEquals(boot, refreshRunningTimerEnd(unknownEnd, now).bootCount)
    }

    // --- 되살리기 ---

    @Test
    fun recover_withoutEndTime_pauses() {
        assertEquals(TimerRecovery.Pause, recoverRunningTimer(null, startedAt))
    }

    @Test
    fun recover_beforeTheEnd_resumesWithTheTimeLeft() {
        val now = clock(elapsed = 400_000L, wall = 1_000_300_000L)
        val recovery = recoverRunningTimer(end, now) as TimerRecovery.Resume
        assertEquals(900, recovery.remainingSeconds)
        assertEquals(end, recovery.end)
    }

    @Test
    fun recover_afterReboot_rewritesTheEndForTheNewBoot() {
        val now = clock(elapsed = 30_000L, wall = 1_000_300_000L, bootCount = boot + 1)
        val recovery = recoverRunningTimer(end, now) as TimerRecovery.Resume

        assertEquals(900, recovery.remainingSeconds)
        assertEquals(
            TimerEnd(elapsedMillis = 930_000L, wallMillis = 1_001_200_000L, bootCount = boot + 1, timerName = "반숙란"),
            recovery.end
        )
        // 새로 적은 끝나는 시각은 같은 부팅 안에서 남은 시간이 그대로다
        assertEquals(15 * 60 * 1000L, timerRemainingMillis(recovery.end, now))
    }

    @Test
    fun recover_sameBootAfterClockChange_keepsElapsedEndAndRefreshesWallEnd() {
        // 5분 지났고 시계를 한 시간 앞으로 돌렸다
        val now = clock(elapsed = 400_000L, wall = 1_000_300_000L + 3_600_000L)
        val recovery = recoverRunningTimer(end, now) as TimerRecovery.Resume

        assertEquals(end.elapsedMillis, recovery.end.elapsedMillis)
        assertEquals(now.wallMillis + 15 * 60 * 1000L, recovery.end.wallMillis)
    }

    @Test
    fun recover_lastSecond_stillResumes() {
        val now = clock(elapsed = 1_299_500L, wall = 1_001_199_500L)
        val recovery = recoverRunningTimer(end, now) as TimerRecovery.Resume
        assertEquals(0, recovery.remainingSeconds)
        assertEquals(500L, timerRemainingMillis(recovery.end, now))
    }

    @Test
    fun recover_exactlyAtTheEnd_finishesAndRings() {
        val now = clock(elapsed = 1_300_000L, wall = 1_001_200_000L)
        assertEquals(TimerRecovery.Finish(ring = true), recoverRunningTimer(end, now))
    }

    @Test
    fun recover_justEnded_finishesAndRings() {
        val now = clock(elapsed = 1_300_000L + TIMER_RING_GRACE_MILLIS, wall = 1_001_200_000L + TIMER_RING_GRACE_MILLIS)
        assertEquals(TimerRecovery.Finish(ring = true), recoverRunningTimer(end, now))
    }

    @Test
    fun recover_endedLongAgo_finishesWithoutRinging() {
        val late = TIMER_RING_GRACE_MILLIS + 1
        val now = clock(elapsed = 1_300_000L + late, wall = 1_001_200_000L + late)
        assertEquals(TimerRecovery.Finish(ring = false), recoverRunningTimer(end, now))
    }

    @Test
    fun recover_endedWhileTheDeviceWasOff_finishesWithoutRinging() {
        // 끝나고 세 시간 뒤에 부팅했다
        val now = clock(elapsed = 20_000L, wall = 1_001_200_000L + 3 * 3_600_000L, bootCount = boot + 1)
        assertEquals(TimerRecovery.Finish(ring = false), recoverRunningTimer(end, now))
    }

    @Test
    fun recover_endedDuringReboot_finishesAndRings() {
        // 끝나고 10초 뒤에 부팅이 끝났다
        val now = clock(elapsed = 20_000L, wall = 1_001_210_000L, bootCount = boot + 1)
        assertEquals(TimerRecovery.Finish(ring = true), recoverRunningTimer(end, now))
    }

    // --- DB 상태와 끝나는 시각 기록이 다를 때 ---

    @Test
    fun recoverTimer_runningInDb_followsTheEndRecord() {
        val now = clock(elapsed = 400_000L, wall = 1_000_300_000L)
        assertEquals(recoverRunningTimer(end, now), recoverTimer(TimerDbState.RUNNING, end, now))
        assertEquals(900, (recoverTimer(TimerDbState.RUNNING, end, now) as TimerRecovery.Resume).remainingSeconds)
    }

    @Test
    fun recoverTimer_runningInDbWithoutEndRecord_pauses() {
        assertEquals(TimerRecovery.Pause, recoverTimer(TimerDbState.RUNNING, null, startedAt))
    }

    @Test
    fun recoverTimer_startAcceptedButDbNotWrittenYet_resumes() {
        // 시작을 받아들여 기록을 남긴 직후, DB에 실행 상태가 쓰이기 전에 프로세스가 죽었다가 5분 뒤 다시 떴다
        val now = clock(elapsed = 400_000L, wall = 1_000_300_000L)
        val recovery = recoverTimer(TimerDbState.NOT_RUNNING, end, now) as TimerRecovery.Resume

        assertEquals(900, recovery.remainingSeconds)
        assertEquals(end, recovery.end)
    }

    @Test
    fun recoverTimer_notRunningInDb_afterReboot_resumesFromTheWallClock() {
        val now = clock(elapsed = 30_000L, wall = 1_000_300_000L, bootCount = boot + 1)
        val recovery = recoverTimer(TimerDbState.NOT_RUNNING, end, now) as TimerRecovery.Resume

        assertEquals(900, recovery.remainingSeconds)
        assertEquals(15 * 60 * 1000L, timerRemainingMillis(recovery.end, now))
    }

    @Test
    fun recoverTimer_notRunningInDb_justEnded_finishesAndRings() {
        val now = clock(elapsed = 1_300_000L + 5_000L, wall = 1_001_205_000L)
        assertEquals(TimerRecovery.Finish(ring = true), recoverTimer(TimerDbState.NOT_RUNNING, end, now))
    }

    @Test
    fun recoverTimer_notRunningInDb_endedLongAgo_finishesWithoutRinging() {
        val late = TIMER_RING_GRACE_MILLIS + 1
        val now = clock(elapsed = 1_300_000L + late, wall = 1_001_200_000L + late)
        assertEquals(TimerRecovery.Finish(ring = false), recoverTimer(TimerDbState.NOT_RUNNING, end, now))
    }

    @Test
    fun recoverTimer_notRunningInDbWithoutEndRecord_leavesItAlone() {
        // 멈췄거나 리셋했거나 끝난 타이머: 기록은 그때 곧바로 지워졌다
        assertEquals(TimerRecovery.Leave, recoverTimer(TimerDbState.NOT_RUNNING, null, startedAt))
    }

    @Test
    fun recoverTimer_deletedTimer_discardsTheEndRecord() {
        // 아직 끝나지 않았어도, 이미 끝났어도 지워진 타이머는 되살리지도 울리지도 않는다
        val beforeTheEnd = clock(elapsed = 400_000L, wall = 1_000_300_000L)
        val justAfterTheEnd = clock(elapsed = 1_300_000L + 5_000L, wall = 1_001_205_000L)

        assertEquals(TimerRecovery.Discard, recoverTimer(TimerDbState.MISSING, end, beforeTheEnd))
        assertEquals(TimerRecovery.Discard, recoverTimer(TimerDbState.MISSING, end, justAfterTheEnd))
    }

    @Test
    fun recoverTimer_deletedTimerWithoutEndRecord_leavesItAlone() {
        // 지우는 중인 타이머: 기록은 DB에서 지워지기 전에 먼저 지워진다
        assertEquals(TimerRecovery.Leave, recoverTimer(TimerDbState.MISSING, null, startedAt))
    }
}
