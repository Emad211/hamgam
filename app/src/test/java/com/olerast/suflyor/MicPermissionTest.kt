package com.olerast.suflyor

import org.junit.Assert.*
import org.junit.Test

class MicPermissionTest {
    @Test fun onlyARefusalThatRemovesRationaleIsPermanent() {
        assertFalse(permanentMicDenial(false, false, false))
        assertFalse(permanentMicDenial(false, false, true))
        assertFalse(permanentMicDenial(null, true, false))
        assertFalse(permanentMicDenial(true, true, false))
        assertTrue(permanentMicDenial(false, true, false))
    }
}
