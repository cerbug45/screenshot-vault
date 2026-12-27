package com.baris.screenshotvault

import android.system.ErrnoException
import android.system.OsConstants
import androidx.sqlite.SQLiteException
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.baris.screenshotvault.data.backup.isDiskFull
import java.io.IOException
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DiskFullTest {
    @Test
    fun onlyAFullDiskCounts() {
        assertTrue(IOException("write failed", ErrnoException("write", OsConstants.ENOSPC)).isDiskFull())
        assertTrue(SQLiteException("Error code: 13, message: database or disk is full").isDiskFull())
        assertFalse(IOException("write failed", ErrnoException("write", OsConstants.EACCES)).isDiskFull())
        assertFalse(SQLiteException("Error code: 1300, message: other").isDiskFull())
        assertFalse(SQLiteException("Error code: 10, message: disk I/O error").isDiskFull())
        assertFalse(IOException("read failed").isDiskFull())
    }
}
