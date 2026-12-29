package com.baris.screenshotvault

import com.baris.screenshotvault.core.premium.AdPolicy
import com.baris.screenshotvault.core.premium.AdSituation
import com.baris.screenshotvault.core.premium.Entitlement
import com.baris.screenshotvault.core.premium.PurchaseCheck
import com.baris.screenshotvault.data.backup.BackupLog
import java.security.KeyPairGenerator
import java.security.Signature
import java.util.Base64
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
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

    /** Made once with the Worker's own code and a key of its own, so that both ends keep to the same form. */
    @Test
    fun onlyTimeSignedByTheServerCounts() {
        val key = "MIIBIjANBgkqhkiG9w0BAQEFAAOCAQ8AMIIBCgKCAQEAvFcvVEID5W7ccEZKDzbfC/BOPpR+8wIdBXlAWu/F+DFW1vjI5vstTXlFotbdZTI/51L9aHJSElGZ/jXynp/zuryBh9rHsBwK2PxceT7xwa3QqsoGTEIIDtBnXhA8MXqzpwlgGrJrq3mj2AovGxiiymYsXnzUCEl3Db5P+/vPje7EvPHpkNBbDOXu/3ar5NXNjliEfJ5swrqcwScAp6eXPN5bC6EnVjhGCP+qzgqH80UjMKWsDePogEgpjH/TmfIfR8/+hGqg+0Y9rKOUoxRjVsa/9jetQsPvRw2s6LR1dt66j9r4vUoBCZ/kiQvpE2+uoF3fUl04fcyqEtjvj261ZwIDAQAB"
        val token = "c3YxOmFiYzEyMzoxODAwMDg2NDAwOjE3OTk5OTAwMDA.QHp8mxrVbHz2-PesL7FaPD_UEOHgaVh-Nxdu0EZbjoTlQxHIUdLBGKpB05eqRvyNDs9FOW5a1nHCA8af8hKaVn7WF7dLsSV_88MmneV8ZDENx-8ZqZG3_e8uKp37ke9wsS0eiC8r7M6ZgwJ8Ll6d3c_AbEUx3daVN09yv_UajntLyosf7OxIBmtor9LazmqUVWkIDk1f5xii_nLQXqq4V_DyibJN5ZCCO5gdqUrMOj_gCJLXljbUl2gifLxdUIpKa2Kt-3lgYPpe7mrnL6IL33RqqZiJg7EsbxRlODCR5SespgaKoUovmGCc5qIBJGnjbiLoOMdFfqw3IKBpNJkoXg"
        val given = checkNotNull(Entitlement.read(key, token))
        assertEquals(Entitlement("abc123", until = 1_800_086_400, issued = 1_799_990_000), given)

        val (payload, signature) = token.split('.')
        val longer = Base64.getUrlEncoder().withoutPadding().encodeToString("sv1:abc123:1900000000:1799990000".toByteArray())
        listOf("$longer.$signature", payload, "$payload.", "$payload.AAAA", "$payload.$signature.x", "", null).forEach { assertNull(it, Entitlement.read(key, it)) }
        val other = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair().public.encoded
        assertNull(Entitlement.read(Base64.getEncoder().encodeToString(other), token))
        assertNull(Entitlement.read("not a key", token))
    }

    @Test
    fun settingTheClockBackDoesNotMakeACodeLast() {
        val given = Entitlement("abc123", until = 1_000, issued = 0)
        assertTrue(given.isRunning(now = 999, latest = 0))
        assertFalse(given.isRunning(now = 1_000, latest = 0))
        assertFalse(given.isRunning(now = 10, latest = 1_500))
    }

    @Test
    fun aBackupIsOnlyDueWhenThereIsSomethingToLose() {
        val day = 24 * hour
        assertEquals(listOf(false, true, false, true), listOf(BackupLog.isDue(0, 9, now), BackupLog.isDue(0, 10, now), BackupLog.isDue(now - 30 * day, 500, now), BackupLog.isDue(now - 46 * day, 500, now)))
    }
}
