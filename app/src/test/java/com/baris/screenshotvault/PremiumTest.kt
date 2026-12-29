package com.baris.screenshotvault

import com.baris.screenshotvault.core.premium.AdPolicy
import com.baris.screenshotvault.core.premium.AdSituation
import com.baris.screenshotvault.core.premium.PurchaseCheck
import com.baris.screenshotvault.data.backup.BackupLog
import java.security.KeyPairGenerator
import java.security.Signature
import java.util.Base64
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PremiumTest {
    private val hour = 3_600_000L
    private val now = 1_800_000_000_000L
    private val usual = AdSituation(isPremium = false, since = now - 72 * hour, now = now, images = 200, isImporting = false)

    @Test
    fun bannersWaitUntilTheAppIsKnownAndInUse() {
        assertTrue(AdPolicy.showsBanner(usual))
        assertFalse("first day", AdPolicy.showsBanner(usual.copy(since = now - 3 * hour)))
        assertFalse("hardly any images", AdPolicy.showsBanner(usual.copy(images = 19)))
        assertFalse("something is going on", AdPolicy.showsBanner(usual.copy(isImporting = true)))
    }

    @Test
    fun premiumNeverSeesAnAd() {
        listOf(usual, usual.copy(images = 100_000), usual.copy(since = 0)).forEach { assertFalse(AdPolicy.showsBanner(it.copy(isPremium = true))) }
    }

    @Test
    fun goingBackAndForthDoesNotAskForMoreAds() {
        assertTrue(AdPolicy.asksAgain(null, failed = false, now))
        assertFalse(AdPolicy.asksAgain(now - 10 * hour, failed = false, now))
        assertFalse(AdPolicy.asksAgain(now - 30_000, failed = true, now))
        assertTrue(AdPolicy.asksAgain(now - 61_000, failed = true, now))
    }

    @Test
    fun aVideoOpensAToolForOneDay() {
        val until = now + AdPolicy.REWARD_MS
        assertTrue(AdPolicy.isOpen(until, now))
        assertTrue(AdPolicy.isOpen(until, now + 23 * hour))
        assertFalse(AdPolicy.isOpen(until, now + 24 * hour))
        assertFalse(AdPolicy.isOpen(null, now))
        assertFalse("the clock was set back", AdPolicy.isOpen(until, now - hour))
    }

    @Test
    fun videosAreLimitedInADay() {
        val two = listOf(now - hour, now - 2 * hour)
        assertTrue(AdPolicy.offersReward(two, now))
        assertFalse(AdPolicy.offersReward(two + (now - 3 * hour), now))
        assertTrue(AdPolicy.offersReward(two + (now - 25 * hour), now))
    }

    @Test
    fun onlyAPurchaseSignedByPlayCounts() {
        val pair = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
        val key = Base64.getEncoder().encodeToString(pair.public.encoded)
        val purchase = """{"productId":"premium","purchaseState":0}"""
        val signature = Signature.getInstance("SHA1withRSA").run {
            initSign(pair.private)
            update(purchase.toByteArray())
            Base64.getEncoder().encodeToString(sign())
        }
        assertTrue(PurchaseCheck.isGenuine(key, purchase, signature))
        assertFalse(PurchaseCheck.isGenuine(key, purchase.replace("0", "1"), signature))
        assertFalse(PurchaseCheck.isGenuine(key, purchase, ""))
        assertFalse(PurchaseCheck.isGenuine(key, purchase, "not base64!"))
        assertFalse(PurchaseCheck.isGenuine("wrong", purchase, signature))
        assertTrue("nothing to check against", PurchaseCheck.isGenuine("", purchase, signature))
    }

    @Test
    fun aBackupIsOnlyDueWhenThereIsSomethingToLose() {
        val day = 24 * hour
        assertEquals(listOf(false, true, false, true), listOf(BackupLog.isDue(0, 9, now), BackupLog.isDue(0, 10, now), BackupLog.isDue(now - 30 * day, 500, now), BackupLog.isDue(now - 46 * day, 500, now)))
    }
}
