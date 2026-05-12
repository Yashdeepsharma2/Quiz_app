package com.studypur.quizx.common

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class UtilsTest {

    @Test fun `formatRupees skips decimal when whole`() {
        assertThat(Utils.formatRupees(1234.0)).isEqualTo("₹1,234")
    }

    @Test fun `formatRupees keeps two decimals when fractional`() {
        assertThat(Utils.formatRupees(99.5)).isEqualTo("₹99.50")
    }

    @Test fun `formatMmSs pads single digit minutes and seconds`() {
        assertThat(Utils.formatMmSs(7)).isEqualTo("00:07")
        assertThat(Utils.formatMmSs(65)).isEqualTo("01:05")
        assertThat(Utils.formatMmSs(0)).isEqualTo("00:00")
        assertThat(Utils.formatMmSs(-5)).isEqualTo("00:00") // never negative
    }

    @Test fun `relativeTime maps to expected buckets`() {
        val now = 1_000_000_000_000L
        assertThat(Utils.relativeTime(now, now)).isEqualTo("just now")
        assertThat(Utils.relativeTime(now - 5 * 60_000L, now)).isEqualTo("5m ago")
        assertThat(Utils.relativeTime(now - 3 * 60 * 60_000L, now)).isEqualTo("3h ago")
        assertThat(Utils.relativeTime(now - 5 * 24 * 60 * 60_000L, now)).isEqualTo("5d ago")
    }

    @Test fun `truncate respects max length and ends with ellipsis`() {
        val s = "this string is intentionally a bit on the longer side"
        val truncated = Utils.truncate(s, 20)
        assertThat(truncated.length).isAtMost(21) // 20 chars + ellipsis (1 codepoint)
        assertThat(truncated).endsWith("…")
    }

    @Test fun `truncate returns short string unchanged`() {
        assertThat(Utils.truncate("short", 100)).isEqualTo("short")
    }
}
