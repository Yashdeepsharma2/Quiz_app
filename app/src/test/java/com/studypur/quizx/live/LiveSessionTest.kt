package com.studypur.quizx.live

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class LiveSessionTest {

    @Test fun `parse handles canonical values`() {
        assertThat(LiveSessionStatus.parse("LOBBY")).isEqualTo(LiveSessionStatus.LOBBY)
        assertThat(LiveSessionStatus.parse("IN_QUESTION")).isEqualTo(LiveSessionStatus.IN_QUESTION)
        assertThat(LiveSessionStatus.parse("IN_REVEAL")).isEqualTo(LiveSessionStatus.IN_REVEAL)
        assertThat(LiveSessionStatus.parse("ENDED")).isEqualTo(LiveSessionStatus.ENDED)
    }

    @Test fun `parse is case-insensitive`() {
        assertThat(LiveSessionStatus.parse("lobby")).isEqualTo(LiveSessionStatus.LOBBY)
        assertThat(LiveSessionStatus.parse("In_Question")).isEqualTo(LiveSessionStatus.IN_QUESTION)
    }

    @Test fun `parse falls back to LOBBY on garbage or null`() {
        assertThat(LiveSessionStatus.parse(null)).isEqualTo(LiveSessionStatus.LOBBY)
        assertThat(LiveSessionStatus.parse("")).isEqualTo(LiveSessionStatus.LOBBY)
        assertThat(LiveSessionStatus.parse("WAT")).isEqualTo(LiveSessionStatus.LOBBY)
    }

    @Test fun `LiveSession statusEnum derives from raw string`() {
        val s = LiveSession(status = "ENDED")
        assertThat(s.statusEnum).isEqualTo(LiveSessionStatus.ENDED)
    }
}
