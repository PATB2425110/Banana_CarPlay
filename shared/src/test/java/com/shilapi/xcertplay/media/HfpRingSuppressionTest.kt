package com.shilapi.xcertplay.media

import android.media.AudioManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HfpRingSuppressionTest {
    @Test
    fun alertAndRingtoneTypesAreRecognizedCaseInsensitively() {
        assertTrue(HfpRingSuppression.isAlertOrRingtoneType("alert"))
        assertTrue(HfpRingSuppression.isAlertOrRingtoneType("RingTone"))
        assertTrue(HfpRingSuppression.isAlertOrRingtoneType("RING"))
        assertFalse(HfpRingSuppression.isAlertOrRingtoneType("media"))
        assertFalse(HfpRingSuppression.isAlertOrRingtoneType("default"))
        assertFalse(HfpRingSuppression.isAlertOrRingtoneType("compatibility"))
        assertFalse(HfpRingSuppression.isAlertOrRingtoneType("speechRecognition"))
    }

    @Test
    fun detectsAllExternalHfpAndRingSources() {
        assertNull(
            HfpRingSuppression.suppressionReason(
                isBluetoothScoOn = false,
                audioMode = AudioManager.MODE_NORMAL,
                headsetClientCallActive = false,
                headsetClientAudioActive = false,
                externalRingPlaybackActive = false,
            ),
        )
        assertEquals(
            "hfp_sco",
            HfpRingSuppression.suppressionReason(true, AudioManager.MODE_NORMAL, false, false, false),
        )
        assertEquals(
            "mode_ringtone",
            HfpRingSuppression.suppressionReason(false, AudioManager.MODE_RINGTONE, false, false, false),
        )
        assertEquals(
            "mode_in_call",
            HfpRingSuppression.suppressionReason(false, AudioManager.MODE_IN_CALL, false, false, false),
        )
        assertEquals(
            "mode_in_communication",
            HfpRingSuppression.suppressionReason(false, AudioManager.MODE_IN_COMMUNICATION, false, false, false),
        )
        assertEquals(
            "hfp_client_call",
            HfpRingSuppression.suppressionReason(false, AudioManager.MODE_NORMAL, true, false, false),
        )
        assertEquals(
            "hfp_client_audio",
            HfpRingSuppression.suppressionReason(false, AudioManager.MODE_NORMAL, false, true, false),
        )
        assertEquals(
            "external_ring_playback",
            HfpRingSuppression.suppressionReason(false, AudioManager.MODE_NORMAL, false, false, true),
        )
    }
}
