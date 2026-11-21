package site.hammerlimbo.unhinged.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReaderStatusTest {
    @Test
    fun prefersThePhoneAndSaysWhenTheCloudReadsInstead() {
        assertEquals(ReaderState.DEVICE, readerState(DeviceModel.AVAILABLE, true, null))
        assertEquals(ReaderState.DOWNLOADING, readerState(DeviceModel.DOWNLOADING, true, null))
        assertEquals(ReaderState.CLOUD, readerState(DeviceModel.NONE, true, null))
    }

    @Test
    fun offlineReadsOnThePhoneOrFallsBackToTheRules() {
        assertEquals(ReaderState.OFFLINE_DEVICE, readerState(DeviceModel.AVAILABLE, false, null))
        assertEquals(ReaderState.OFFLINE_RULES, readerState(DeviceModel.NONE, false, null))
        assertFalse(ReaderState.OFFLINE_RULES.modelCanRead)
        assertTrue(ReaderState.OFFLINE_DEVICE.modelCanRead)
    }

    @Test
    fun saysWhenTheAllowanceIsUsedUpOrTheAppIsRefused() {
        assertEquals(ReaderState.QUOTA_DEVICE, readerState(DeviceModel.AVAILABLE, true, CloudProblem.QUOTA))
        assertEquals(ReaderState.QUOTA_RULES, readerState(DeviceModel.NONE, true, CloudProblem.QUOTA))
        assertEquals(ReaderState.BLOCKED, readerState(DeviceModel.NONE, true, CloudProblem.APP_CHECK))
        assertEquals(ReaderState.DEVICE, readerState(DeviceModel.AVAILABLE, true, CloudProblem.APP_CHECK))
        assertEquals(ReaderState.RULES, readerState(DeviceModel.AVAILABLE, true, null, configured = false))
    }

    @Test
    fun readsTheProblemFromAnError() {
        assertEquals(CloudProblem.QUOTA, cloudProblemOf(RuntimeException("You exceeded your current quota")))
        assertEquals(CloudProblem.APP_CHECK, cloudProblemOf(RuntimeException("401 Firebase App Check token is invalid")))
        assertEquals(CloudProblem.NETWORK, cloudProblemOf(java.net.UnknownHostException("Unable to resolve host")))
    }
}
