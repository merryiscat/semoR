package com.semo.alarm.services

import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 시작을 누른 뒤 서비스가 받아들이기 전에 리셋·삭제하면 그 시작은 버려져야 하고,
 * 그 뒤에 다시 누른 시작은 받아들여져야 한다.
 */
class TimerStartRequestsTest {

    private val requests = TimerStartRequests()
    private val timer = 3
    private val otherTimer = 4

    @Test
    fun issuedRequest_isAcceptedOnce() {
        val start = requests.issue(timer)

        assertTrue(requests.isPending(timer, start))
        assertTrue(requests.accept(timer, start))
        // 같은 명령이 두 번 와도 한 번만 시작한다
        assertFalse(requests.isPending(timer, start))
        assertFalse(requests.accept(timer, start))
    }

    @Test
    fun resetBeforeTheStartIsSent_dropsTheStart() {
        // 시작을 누르고 DB를 읽는 사이에 리셋했다
        val start = requests.issue(timer)
        requests.cancel(timer)

        assertFalse(requests.isPending(timer, start))
    }

    @Test
    fun resetBeforeTheServiceHandlesTheStart_dropsTheStart() {
        // 시작 명령은 보냈고, 서비스가 처리하기 전에 리셋했다
        val start = requests.issue(timer)
        assertTrue(requests.isPending(timer, start))
        requests.cancel(timer)

        assertFalse(requests.accept(timer, start))
    }

    @Test
    fun startAfterReset_isAccepted_andTheOldStartStaysDropped() {
        val oldStart = requests.issue(timer)
        requests.cancel(timer)
        val newStart = requests.issue(timer)

        assertNotEquals(oldStart, newStart)
        // 옛 명령이 먼저 도착해도 새 요청을 먹지 않는다
        assertFalse(requests.accept(timer, oldStart))
        assertTrue(requests.accept(timer, newStart))
    }

    @Test
    fun startAfterReset_survivesWhenTheOldStartArrivesLater() {
        val oldStart = requests.issue(timer)
        requests.cancel(timer)
        val newStart = requests.issue(timer)

        assertTrue(requests.accept(timer, newStart))
        assertFalse(requests.accept(timer, oldStart))
    }

    @Test
    fun resetAfterTheStartWasAccepted_doesNotAffectALaterStart() {
        val first = requests.issue(timer)
        assertTrue(requests.accept(timer, first))
        requests.cancel(timer)

        val second = requests.issue(timer)
        assertTrue(requests.accept(timer, second))
    }

    @Test
    fun pressingStartTwice_keepsOnlyTheLaterRequest() {
        val first = requests.issue(timer)
        val second = requests.issue(timer)

        assertFalse(requests.isPending(timer, first))
        assertFalse(requests.accept(timer, first))
        assertTrue(requests.accept(timer, second))
    }

    @Test
    fun reset_onlyDropsThatTimer() {
        val start = requests.issue(timer)
        val otherStart = requests.issue(otherTimer)
        requests.cancel(timer)

        assertFalse(requests.accept(timer, start))
        assertTrue(requests.accept(otherTimer, otherStart))
    }

    @Test
    fun request_isNotAcceptedForAnotherTimer() {
        val start = requests.issue(timer)

        assertFalse(requests.accept(otherTimer, start))
        assertTrue(requests.accept(timer, start))
    }

    @Test
    fun unknownRequest_isNotAccepted() {
        // 번호가 실리지 않은 명령, 프로세스가 죽기 전에 보낸 명령
        assertFalse(requests.accept(timer, -1L))
        assertFalse(requests.accept(timer, 1L))
    }

    @Test
    fun resetWithoutAnyRequest_isHarmless() {
        requests.cancel(timer)

        val start = requests.issue(timer)
        assertTrue(requests.accept(timer, start))
    }
}
