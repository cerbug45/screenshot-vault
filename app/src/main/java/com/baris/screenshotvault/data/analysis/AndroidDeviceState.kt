package com.baris.screenshotvault.data.analysis

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.os.PowerManager
import com.baris.screenshotvault.data.isTooHot
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

class AndroidDeviceState @Inject constructor(@ApplicationContext private val context: Context) : DeviceState {
    private val memory = context.getSystemService(ActivityManager::class.java)
    private val power = context.getSystemService(PowerManager::class.java)

    override fun isTooHot(): Boolean = context.isTooHot()

    override fun workers(pace: Pace): Int = ask(pace, ::workersFor)

    override fun readers(pace: Pace): Int = ask(pace, ::readersFor)

    private fun ask(pace: Pace, count: (Pace, Int, Long, Boolean, Boolean, Boolean) -> Int): Int {
        val info = ActivityManager.MemoryInfo().also(memory::getMemoryInfo)
        val isWarm = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && power.currentThermalStatus >= PowerManager.THERMAL_STATUS_MODERATE
        return count(pace, Runtime.getRuntime().availableProcessors(), info.availMem, memory.isLowRamDevice || info.lowMemory, isWarm, power.isPowerSaveMode)
    }
}
