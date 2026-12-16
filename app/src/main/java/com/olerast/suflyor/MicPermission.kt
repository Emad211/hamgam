package com.olerast.suflyor

// Back on the first prompt also leaves rationale false. Only a transition proves denial.
internal fun permanentMicDenial(granted: Boolean?, before: Boolean, after: Boolean) =
    granted == false && before && !after
