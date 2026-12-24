package com.future.dialer.logic

import android.telecom.Call
import com.future.dialer.telecom.canHangUp
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CallStatesTest {
    @Test fun hangUpKeyEndsEveryLiveCall() {
        for (state in listOf(Call.STATE_ACTIVE, Call.STATE_DIALING, Call.STATE_CONNECTING, Call.STATE_HOLDING, Call.STATE_SELECT_PHONE_ACCOUNT)) {
            assertTrue("$state", canHangUp(state))
        }
        assertFalse(canHangUp(null))
        assertFalse(canHangUp(Call.STATE_RINGING))
        assertFalse(canHangUp(Call.STATE_DISCONNECTED))
    }
}
