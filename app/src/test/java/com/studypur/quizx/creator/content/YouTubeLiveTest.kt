package com.studypur.quizx.creator.content

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class YouTubeLiveTest {
    private val id = "abc123_XY-z"

    @Test fun acceptsShareLinks() {
        listOf("youtu.be/$id?si=test", "www.youtube.com/live/$id", "m.youtube.com/watch?a=b&v=$id",
            "youtube.com/embed/$id").forEach {
            assertThat(YouTubeLive.videoId("https://$it")).isEqualTo(id)
        }
        assertThat(YouTubeLive.videoId(YouTubeLive.watchUrl(id))).isEqualTo(id)
    }

    @Test fun rejectsInvalidLinksAndAgoraChannels() {
        listOf("https://youtu.be/short", "https://youtube.com.example.org/live/$id",
            "https://youtube.com/live/tmp/$id", "http://youtu.be/$id",
            "https://youtube.com/watch?v=$id&v=$id", "math_channel", "javascript:alert(1)").forEach {
            assertThat(YouTubeLive.videoId(it)).isNull()
        }
    }
}
