package com.baris.screenshotvault.data

import android.content.Context
import android.os.Build
import android.os.PowerManager
import androidx.work.BackoffPolicy
import androidx.work.OneTimeWorkRequest
import java.util.concurrent.TimeUnit

/** True when the device is so hot that heavy work has to wait. Android only tells this since version 10. */
internal fun Context.isTooHot(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
    (getSystemService(Context.POWER_SERVICE) as PowerManager).currentThermalStatus >= PowerManager.THERMAL_STATUS_SEVERE

/** Waits a little longer each time. The default doubles the wait, which could leave images unread hours after cooling. */
internal fun OneTimeWorkRequest.Builder.retryingSoon(): OneTimeWorkRequest.Builder =
    setBackoffCriteria(BackoffPolicy.LINEAR, 30, TimeUnit.SECONDS)
