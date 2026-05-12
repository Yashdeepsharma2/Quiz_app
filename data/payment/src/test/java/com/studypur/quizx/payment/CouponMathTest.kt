package com.studypur.quizx.payment

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class CouponMathTest {

    /**
     * A "perfect" coupon with no constraints — used as a baseline that
     * each test can mutate one field at a time.
     */
    private fun unconstrained(
        type: String = "PERCENT",
        value: Double = 10.0,
        max: Double = 0.0,
        min: Double = 0.0,
        expiry: Long = 0L,
        usageLimit: Int = 0,
        used: Int = 0,
        active: Boolean = true
    ) = Coupon(
        couponId = "c1",
        code = "TEST",
        discountType = type,
        discountValue = value,
        maxDiscount = max,
        minAmount = min,
        expiryDate = expiry,
        usageLimit = usageLimit,
        usedCount = used,
        isActive = active
    )

    @Test
    fun `PERCENT discount applies straight percentage when no max cap`() {
        val res = CouponMath.apply(unconstrained(type = "PERCENT", value = 20.0), currentPrice = 1000.0)

        assertThat(res.valid).isTrue()
        assertThat(res.reason).isNull()
        assertThat(res.finalPrice).isEqualTo(800.0) // 1000 - 20%
    }

    @Test
    fun `PERCENT discount caps at maxDiscount when uncapped value would exceed it`() {
        val res = CouponMath.apply(
            unconstrained(type = "PERCENT", value = 50.0, max = 200.0),
            currentPrice = 1000.0
        )

        // 50% of 1000 = 500; capped to 200; 1000 - 200 = 800.
        assertThat(res.finalPrice).isEqualTo(800.0)
    }

    @Test
    fun `PERCENT discount ignores maxDiscount when zero or negative`() {
        val res = CouponMath.apply(
            unconstrained(type = "PERCENT", value = 50.0, max = 0.0),
            currentPrice = 1000.0
        )

        // No cap → full 50% off.
        assertThat(res.finalPrice).isEqualTo(500.0)
    }

    @Test
    fun `FLAT discount subtracts the value as-is`() {
        val res = CouponMath.apply(
            unconstrained(type = "FLAT", value = 150.0),
            currentPrice = 999.0
        )

        assertThat(res.finalPrice).isEqualTo(849.0)
    }

    @Test
    fun `FLAT discount cannot drive the final price below zero`() {
        val res = CouponMath.apply(
            unconstrained(type = "FLAT", value = 5000.0),
            currentPrice = 100.0
        )

        assertThat(res.valid).isTrue()
        assertThat(res.finalPrice).isEqualTo(0.0)
    }

    @Test
    fun `inactive coupon is rejected before any math runs`() {
        val res = CouponMath.apply(unconstrained(active = false), currentPrice = 1000.0)

        assertThat(res.valid).isFalse()
        assertThat(res.reason).isEqualTo(CouponMath.Reason.INACTIVE)
        assertThat(res.finalPrice).isEqualTo(1000.0) // unchanged
    }

    @Test
    fun `expired coupon is rejected when now is past expiryDate`() {
        val res = CouponMath.apply(
            unconstrained(expiry = 1_000L),
            currentPrice = 1000.0,
            now = 2_000L
        )

        assertThat(res.valid).isFalse()
        assertThat(res.reason).isEqualTo(CouponMath.Reason.EXPIRED)
    }

    @Test
    fun `expiryDate of zero means no expiry (never rejected)`() {
        val res = CouponMath.apply(
            unconstrained(expiry = 0L),
            currentPrice = 1000.0,
            now = Long.MAX_VALUE
        )

        assertThat(res.valid).isTrue()
    }

    @Test
    fun `usage limit blocks once usedCount reaches the cap`() {
        val res = CouponMath.apply(
            unconstrained(usageLimit = 100, used = 100),
            currentPrice = 1000.0
        )

        assertThat(res.valid).isFalse()
        assertThat(res.reason).isEqualTo(CouponMath.Reason.USAGE_LIMIT)
    }

    @Test
    fun `usageLimit of zero means unlimited`() {
        val res = CouponMath.apply(
            unconstrained(usageLimit = 0, used = 999_999),
            currentPrice = 1000.0
        )

        assertThat(res.valid).isTrue()
    }

    @Test
    fun `cart below minAmount is rejected`() {
        val res = CouponMath.apply(unconstrained(min = 500.0), currentPrice = 499.0)

        assertThat(res.valid).isFalse()
        assertThat(res.reason).isEqualTo(CouponMath.Reason.MIN_AMOUNT_NOT_MET)
    }

    @Test
    fun `cart equal to minAmount is allowed`() {
        val res = CouponMath.apply(unconstrained(min = 500.0), currentPrice = 500.0)

        assertThat(res.valid).isTrue()
    }

    @Test
    fun `unknown discount type is rejected as a misconfigured coupon`() {
        val res = CouponMath.apply(
            unconstrained(type = "BANANA"),
            currentPrice = 1000.0
        )

        assertThat(res.valid).isFalse()
        assertThat(res.reason).isEqualTo(CouponMath.Reason.INVALID_DISCOUNT_TYPE)
    }

    @Test
    fun `validation order matches server side - active before expiry before usage before minAmount`() {
        // An inactive AND expired AND over-limit AND too-cheap coupon should
        // fail with INACTIVE because that check runs first. Mirrors the
        // server-side `resolveDiscount` order so client and server agree on
        // the message users see.
        val res = CouponMath.apply(
            unconstrained(active = false, expiry = 1L, usageLimit = 1, used = 5, min = 9999.0),
            currentPrice = 100.0,
            now = 9_999L
        )

        assertThat(res.reason).isEqualTo(CouponMath.Reason.INACTIVE)
    }
}
