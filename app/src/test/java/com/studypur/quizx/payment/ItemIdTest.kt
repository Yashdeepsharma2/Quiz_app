package com.studypur.quizx.payment

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ItemIdTest {

    @Test fun `Batch builds raw with batch_ prefix`() {
        val id = ItemId.Batch("abc123")
        assertThat(id.raw).isEqualTo("batch_abc123")
        assertThat(id.unprefixedId).isEqualTo("abc123")
    }

    @Test fun `Test builds raw with test_ prefix`() {
        val id = ItemId.Test("xyz789")
        assertThat(id.raw).isEqualTo("test_xyz789")
        assertThat(id.unprefixedId).isEqualTo("xyz789")
    }

    @Test fun `parseOrNull returns Batch for batch-prefixed input`() {
        val parsed = ItemId.parseOrNull("batch_foo")
        assertThat(parsed).isInstanceOf(ItemId.Batch::class.java)
        assertThat(parsed?.unprefixedId).isEqualTo("foo")
    }

    @Test fun `parseOrNull returns Test for test-prefixed input`() {
        val parsed = ItemId.parseOrNull("test_bar")
        assertThat(parsed).isInstanceOf(ItemId.Test::class.java)
        assertThat(parsed?.unprefixedId).isEqualTo("bar")
    }

    @Test fun `parseOrNull preserves underscores in the id portion`() {
        // This was the original bug: indexOf("_") + 1 stripped only the first _.
        // The new sealed type uses exact prefix length so internal underscores survive.
        val parsed = ItemId.parseOrNull("test_abc_def")
        assertThat(parsed?.unprefixedId).isEqualTo("abc_def")
    }

    @Test fun `parseOrNull returns null for unrecognised prefix`() {
        assertThat(ItemId.parseOrNull("foo_bar")).isNull()
    }

    @Test fun `parseOrNull returns null for null or blank`() {
        assertThat(ItemId.parseOrNull(null)).isNull()
        assertThat(ItemId.parseOrNull("")).isNull()
        assertThat(ItemId.parseOrNull("   ")).isNull()
    }

    @Test fun `toString returns raw form for logging`() {
        assertThat(ItemId.Batch("b1").toString()).isEqualTo("batch_b1")
    }
}
