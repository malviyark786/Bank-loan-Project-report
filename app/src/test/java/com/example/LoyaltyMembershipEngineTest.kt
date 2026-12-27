package com.example

import com.example.loyalty.LoyaltyMembershipEngine
import com.example.loyalty.LoyaltyMembershipRecord
import com.example.loyalty.LoyaltyNotificationType
import com.example.loyalty.MembershipHistoryEventType
import com.example.loyalty.MembershipSettingsRecord
import com.example.loyalty.MembershipStatus
import com.example.loyalty.ReportTransactionRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LoyaltyMembershipEngineTest {

    private fun baseMembership(
        uid: String = "user_101",
        status: MembershipStatus = MembershipStatus.NOT_QUALIFIED,
        discountPct: Int = 0,
        startMs: Long = 0L,
        expiryMs: Long = 0L,
        annualCount: Int = 0,
        qualifyingCount: Int = 0,
        lifetimeCount: Int = 0,
        cycle: Int = 0,
        membershipId: String = ""
    ) = LoyaltyMembershipRecord(
        userId = uid,
        userEmail = "$uid@example.com",
        membershipId = membershipId,
        status = status.code,
        currentDiscountPct = discountPct,
        startDateMs = startMs,
        expiryDateMs = expiryMs,
        annualEligibleReportCount = annualCount,
        qualifyingReportCount = qualifyingCount,
        lifetimeEligibleReportCount = lifetimeCount,
        renewalCycleNumber = cycle
    )

    private fun livePaidTx(
        txId: String,
        uid: String = "user_101",
        paymentStatus: String = "VERIFIED_PAID",
        gatewayMode: String = "LIVE",
        completed: Boolean = true,
        refunded: Boolean = false,
        cancelled: Boolean = false,
        testTx: Boolean = false
    ) = ReportTransactionRecord(
        transactionId = txId,
        orderId = "ORD_$txId",
        reportId = "REP_$txId",
        userId = uid,
        paymentStatus = paymentStatus,
        gatewayMode = gatewayMode,
        completedFlag = completed,
        refundedFlag = refunded,
        cancelledFlag = cancelled,
        testTransactionFlag = testTx
    )

    @Test
    fun `all annual discount slabs map accurately with 32 percent cap`() {
        assertEquals(0, LoyaltyMembershipEngine.calculateNextYearDiscountSlab(0))
        assertEquals(0, LoyaltyMembershipEngine.calculateNextYearDiscountSlab(4))
        assertEquals(20, LoyaltyMembershipEngine.calculateNextYearDiscountSlab(5))
        assertEquals(20, LoyaltyMembershipEngine.calculateNextYearDiscountSlab(19))
        assertEquals(23, LoyaltyMembershipEngine.calculateNextYearDiscountSlab(20))
        assertEquals(23, LoyaltyMembershipEngine.calculateNextYearDiscountSlab(29))
        assertEquals(26, LoyaltyMembershipEngine.calculateNextYearDiscountSlab(30))
        assertEquals(26, LoyaltyMembershipEngine.calculateNextYearDiscountSlab(39))
        assertEquals(29, LoyaltyMembershipEngine.calculateNextYearDiscountSlab(40))
        assertEquals(29, LoyaltyMembershipEngine.calculateNextYearDiscountSlab(49))
        assertEquals(32, LoyaltyMembershipEngine.calculateNextYearDiscountSlab(50))
        assertEquals(32, LoyaltyMembershipEngine.calculateNextYearDiscountSlab(150))
    }

    @Test
    fun `excludes refunded, cancelled, failed, incomplete, and test transactions from eligibility`() {
        assertTrue(LoyaltyMembershipEngine.isTransactionEligibleForMembership(livePaidTx("tx_live_ok")))
        assertFalse(LoyaltyMembershipEngine.isTransactionEligibleForMembership(livePaidTx("tx_refunded", refunded = true)))
        assertFalse(LoyaltyMembershipEngine.isTransactionEligibleForMembership(livePaidTx("tx_cancelled", cancelled = true)))
        assertFalse(LoyaltyMembershipEngine.isTransactionEligibleForMembership(livePaidTx("tx_failed", paymentStatus = "FAILED")))
        assertFalse(LoyaltyMembershipEngine.isTransactionEligibleForMembership(livePaidTx("tx_incomplete", completed = false)))
        assertFalse(LoyaltyMembershipEngine.isTransactionEligibleForMembership(livePaidTx("tx_test_flag", testTx = true)))
        assertFalse(LoyaltyMembershipEngine.isTransactionEligibleForMembership(livePaidTx("tx_test_gw", gatewayMode = "TEST")))
    }

    @Test
    fun `auto activates on 5th eligible paid report and prevents duplicate transaction counting`() {
        val now = 1_750_000_000_000L
        var member = baseMembership()
        val seen = mutableSetOf<String>()

        for (i in 1..4) {
            val res = LoyaltyMembershipEngine.processReportTransactionForMembership(
                currentMembership = member,
                tx = livePaidTx("tx_$i"),
                nowMs = now + i * 1000L,
                processedTransactionIds = seen
            )
            seen.add("tx_$i")
            assertTrue(res.counted)
            assertFalse(res.duplicate)
            member = res.membership
            assertEquals(MembershipStatus.NOT_QUALIFIED, member.statusEnum)
            assertEquals(i, member.qualifyingReportCount)
        }

        // Duplicate transaction must be ignored idempotently
        val dup = LoyaltyMembershipEngine.processReportTransactionForMembership(
            currentMembership = member,
            tx = livePaidTx("tx_4"),
            nowMs = now + 4500L,
            processedTransactionIds = seen
        )
        assertTrue(dup.duplicate)
        assertFalse(dup.counted)
        assertEquals(MembershipStatus.NOT_QUALIFIED, dup.membership.statusEnum)

        // 5th paid report activates membership for 365 days at 20% discount
        val fifth = LoyaltyMembershipEngine.processReportTransactionForMembership(
            currentMembership = member,
            tx = livePaidTx("tx_5"),
            nowMs = now + 5000L,
            processedTransactionIds = seen
        )
        assertTrue(fifth.counted)
        assertEquals(MembershipStatus.ACTIVE, fifth.membership.statusEnum)
        assertEquals(20, fifth.membership.currentDiscountPct)
        assertTrue(fifth.membership.membershipId.startsWith("PPLM-"))
        assertEquals(
            LoyaltyMembershipEngine.MEMBERSHIP_VALIDITY_MS,
            fifth.membership.expiryDateMs - fifth.membership.startDateMs
        )
        assertEquals(5, fifth.membership.lifetimeEligibleReportCount)
        assertTrue(fifth.historyEvents.any { it.eventType == MembershipHistoryEventType.ACTIVATED })
        assertTrue(fifth.notifications.any { it.type == LoyaltyNotificationType.MEMBERSHIP_ACTIVATED })
    }

    @Test
    fun `tracks 20 report milestone and slab upgrades during active year`() {
        val start = 1_750_000_000_000L
        var member = baseMembership(
            membershipId = "PPLM-2026-SLAB01",
            status = MembershipStatus.ACTIVE,
            discountPct = 20,
            startMs = start,
            expiryMs = start + LoyaltyMembershipEngine.MEMBERSHIP_VALIDITY_MS,
            annualCount = 19,
            lifetimeCount = 24,
            cycle = 1
        )
        // 20th report hits 20-report milestone and upgrades next-year slab from 20% to 23%
        val res20 = LoyaltyMembershipEngine.processReportTransactionForMembership(
            currentMembership = member,
            tx = livePaidTx("tx_20"),
            nowMs = start + 10 * LoyaltyMembershipEngine.DAY_MS
        )
        member = res20.membership
        assertEquals(20, member.annualEligibleReportCount)
        // Active year keeps current year's 20% discount; earned 23% applies next year
        assertEquals(20, member.currentDiscountPct)
        assertTrue(res20.notifications.any { it.type == LoyaltyNotificationType.MILESTONE_20_REPORTS })
        assertTrue(res20.notifications.any { it.type == LoyaltyNotificationType.SLAB_UPGRADED })
        assertTrue(res20.historyEvents.any { it.eventType == MembershipHistoryEventType.SLAB_UPGRADED && it.newDiscountPct == 23 })
    }

    @Test
    fun `automatic annual renewal applies earned slab idempotently for all tiers`() {
        val start = 1_750_000_000_000L
        val expiry = start + LoyaltyMembershipEngine.MEMBERSHIP_VALIDITY_MS

        val cases = listOf(
            5 to 20,
            19 to 20,
            20 to 23,
            30 to 26,
            40 to 29,
            50 to 32,
            75 to 32
        )

        cases.forEach { (reports, expectedDiscount) ->
            val active = baseMembership(
                membershipId = "PPLM-2026-RNW$reports",
                status = MembershipStatus.ACTIVE,
                discountPct = 20,
                startMs = start,
                expiryMs = expiry,
                annualCount = reports,
                lifetimeCount = reports + 5,
                cycle = 1
            )
            val renewed = LoyaltyMembershipEngine.evaluateAnnualRenewal(active, expiry + 1000L)
            assertTrue("Expected renewal for $reports reports", renewed.renewed)
            assertFalse(renewed.expired)
            assertEquals(MembershipStatus.ACTIVE, renewed.membership.statusEnum)
            assertEquals(expectedDiscount, renewed.membership.currentDiscountPct)
            assertEquals(0, renewed.membership.annualEligibleReportCount)
            assertEquals(2, renewed.membership.renewalCycleNumber)
            assertEquals(reports + 5, renewed.membership.lifetimeEligibleReportCount)
            assertTrue(renewed.notifications.any { it.type == LoyaltyNotificationType.RENEWAL_COMPLETED })

            // Duplicate evaluation must be idempotent
            val duplicate = LoyaltyMembershipEngine.evaluateAnnualRenewal(renewed.membership, expiry + 2000L)
            assertFalse(duplicate.renewed)
            assertEquals(2, duplicate.membership.renewalCycleNumber)
        }
    }

    @Test
    fun `membership expires below 5 annual reports, preserves history, and re-qualifies after 5 paid reports`() {
        val start = 1_750_000_000_000L
        val expiry = start + LoyaltyMembershipEngine.MEMBERSHIP_VALIDITY_MS
        val activeLow = baseMembership(
            membershipId = "PPLM-2026-EXP01",
            status = MembershipStatus.ACTIVE,
            discountPct = 23,
            startMs = start,
            expiryMs = expiry,
            annualCount = 4,
            lifetimeCount = 29,
            cycle = 2
        )

        val expRes = LoyaltyMembershipEngine.evaluateAnnualRenewal(activeLow, expiry + 5000L)
        assertTrue(expRes.expired)
        assertFalse(expRes.renewed)
        assertEquals(MembershipStatus.EXPIRED, expRes.membership.statusEnum)
        assertEquals(0, expRes.membership.currentDiscountPct)
        assertEquals(29, expRes.membership.lifetimeEligibleReportCount)
        assertEquals("PPLM-2026-EXP01", expRes.membership.membershipId)
        assertTrue(expRes.notifications.any { it.type == LoyaltyNotificationType.MEMBERSHIP_EXPIRED })

        // Re-qualify with 5 new eligible paid reports
        var reMember = expRes.membership
        for (i in 1..5) {
            reMember = LoyaltyMembershipEngine.processReportTransactionForMembership(
                currentMembership = reMember,
                tx = livePaidTx("re_$i"),
                nowMs = expiry + 10_000L + i * 1000L
            ).membership
        }
        assertEquals(MembershipStatus.ACTIVE, reMember.statusEnum)
        assertEquals(20, reMember.currentDiscountPct)
        assertEquals("PPLM-2026-EXP01", reMember.membershipId)
        assertEquals(34, reMember.lifetimeEligibleReportCount)
        assertEquals(3, reMember.renewalCycleNumber)
    }

    @Test
    fun `suspension and revocation immediately stop future discounts while preserving history`() {
        val now = 1_750_000_000_000L
        val active = baseMembership(
            membershipId = "PPLM-2026-REV01",
            status = MembershipStatus.ACTIVE,
            discountPct = 29,
            startMs = now - 30 * LoyaltyMembershipEngine.DAY_MS,
            expiryMs = now + 335 * LoyaltyMembershipEngine.DAY_MS,
            annualCount = 12,
            lifetimeCount = 52,
            cycle = 2
        )

        // Suspend
        val suspended = LoyaltyMembershipEngine.applyAdminStatusChange(
            membership = active,
            targetStatus = MembershipStatus.SUSPENDED,
            reason = "Account under compliance review for duplicate referrals",
            actorUid = "admin_uid",
            actorEmail = "funinlife786@gmail.com",
            supportContact = "support@projectpro.in",
            nowMs = now
        )
        assertEquals(MembershipStatus.SUSPENDED, suspended.membership.statusEnum)
        assertEquals(0, suspended.membership.currentDiscountPct)
        assertEquals(52, suspended.membership.lifetimeEligibleReportCount)
        assertEquals(LoyaltyNotificationType.MEMBERSHIP_SUSPENDED, suspended.notification.type)

        val suspendedQuote = LoyaltyMembershipEngine.calculateCheckoutPricingQuote(
            eligibleReportChargeInr = 1000.0,
            membership = suspended.membership,
            nowMs = now
        )
        assertEquals(0, suspendedQuote.discountPct)
        assertEquals(0.0, suspendedQuote.discountAmountInr, 0.01)

        // Revoke
        val revoked = LoyaltyMembershipEngine.applyAdminStatusChange(
            membership = suspended.membership,
            targetStatus = MembershipStatus.REVOKED,
            reason = "Confirmed violation of Project Pro Loyalty Terms",
            actorUid = "admin_uid",
            actorEmail = "funinlife786@gmail.com",
            supportContact = "support@projectpro.in",
            nowMs = now + 5000L
        )
        assertEquals(MembershipStatus.REVOKED, revoked.membership.statusEnum)
        assertEquals(0, revoked.membership.currentDiscountPct)
        assertEquals(52, revoked.membership.lifetimeEligibleReportCount)
        assertEquals(LoyaltyNotificationType.MEMBERSHIP_REVOKED, revoked.notification.type)
        assertEquals(MembershipHistoryEventType.REVOKED, revoked.historyEvent.eventType)

        val revokedQuote = LoyaltyMembershipEngine.calculateCheckoutPricingQuote(
            eligibleReportChargeInr = 1000.0,
            membership = revoked.membership,
            nowMs = now + 10_000L
        )
        assertEquals(0, revokedQuote.discountPct)
        assertEquals(0.0, revokedQuote.discountAmountInr, 0.01)
    }

    @Test
    fun `checkout quote excludes taxes by default, excludes add-ons, and blocks incompatible coupons`() {
        val now = 1_750_000_000_000L
        val active = baseMembership(
            membershipId = "PPLM-2026-QT01",
            status = MembershipStatus.ACTIVE,
            discountPct = 20,
            startMs = now - LoyaltyMembershipEngine.DAY_MS,
            expiryMs = now + 300 * LoyaltyMembershipEngine.DAY_MS
        )
        val quoteDefault = LoyaltyMembershipEngine.calculateCheckoutPricingQuote(
            eligibleReportChargeInr = 1000.0,
            addOnChargeInr = 200.0,
            membership = active,
            settings = MembershipSettingsRecord(taxRatePct = 18.0, applyDiscountToTaxes = false, allowCouponStacking = false),
            couponCode = "WELCOME10",
            nowMs = now
        )
        assertEquals(20, quoteDefault.discountPct)
        assertEquals(200.0, quoteDefault.discountAmountInr, 0.01)
        assertEquals(216.0, quoteDefault.taxAmountInr, 0.01) // 18% of 1200 (not discounted)
        assertEquals(1216.0, quoteDefault.finalPayableInr, 0.01) // 800 + 200 + 216
        assertTrue(quoteDefault.couponBlockedReason.contains("cannot be combined"))

        // When pricing config explicitly permits discounting tax base
        val quoteDiscountedTax = LoyaltyMembershipEngine.calculateCheckoutPricingQuote(
            eligibleReportChargeInr = 1000.0,
            addOnChargeInr = 200.0,
            membership = active,
            settings = MembershipSettingsRecord(taxRatePct = 18.0, applyDiscountToTaxes = true, allowCouponStacking = false),
            nowMs = now
        )
        assertEquals(180.0, quoteDiscountedTax.taxAmountInr, 0.01) // 18% of (800 + 200)
        assertEquals(1180.0, quoteDiscountedTax.finalPayableInr, 0.01)
    }

    @Test
    fun `referral validation prevents self referral, duplicate email, and circular manipulation`() {
        assertFalse(
            LoyaltyMembershipEngine.validateReferralRegistration(
                referrerUid = "u1",
                referrerEmail = "owner@test.com",
                referredUid = "u1",
                referredEmail = "owner@test.com",
                existingReferredByUid = "",
                existingCircularReferral = false
            ).allowed
        )
        assertFalse(
            LoyaltyMembershipEngine.validateReferralRegistration(
                referrerUid = "u1",
                referrerEmail = "owner@test.com",
                referredUid = "u2",
                referredEmail = "OWNER@TEST.COM",
                existingReferredByUid = "",
                existingCircularReferral = false
            ).allowed
        )
        assertFalse(
            LoyaltyMembershipEngine.validateReferralRegistration(
                referrerUid = "u1",
                referrerEmail = "owner@test.com",
                referredUid = "u2",
                referredEmail = "new@test.com",
                existingReferredByUid = "u_other",
                existingCircularReferral = false
            ).allowed
        )
        assertFalse(
            LoyaltyMembershipEngine.validateReferralRegistration(
                referrerUid = "u1",
                referrerEmail = "owner@test.com",
                referredUid = "u2",
                referredEmail = "new@test.com",
                existingReferredByUid = "",
                existingCircularReferral = true
            ).allowed
        )
        assertTrue(
            LoyaltyMembershipEngine.validateReferralRegistration(
                referrerUid = "u1",
                referrerEmail = "owner@test.com",
                referredUid = "u2",
                referredEmail = "new@test.com",
                existingReferredByUid = "",
                existingCircularReferral = false
            ).allowed
        )
    }
}
