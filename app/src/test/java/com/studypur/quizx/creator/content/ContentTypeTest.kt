package com.studypur.quizx.creator.content

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ContentTypeTest {

    @Test fun `parse returns each canonical name`() {
        assertThat(ContentType.parse("PDF")).isEqualTo(ContentType.PDF)
        assertThat(ContentType.parse("VIDEO")).isEqualTo(ContentType.VIDEO)
        assertThat(ContentType.parse("TEXT")).isEqualTo(ContentType.TEXT)
        assertThat(ContentType.parse("LIVE")).isEqualTo(ContentType.LIVE)
    }

    @Test fun `parse tolerates lowercase and mixed case (legacy data)`() {
        assertThat(ContentType.parse("pdf")).isEqualTo(ContentType.PDF)
        assertThat(ContentType.parse("Video")).isEqualTo(ContentType.VIDEO)
        assertThat(ContentType.parse("LiVe")).isEqualTo(ContentType.LIVE)
    }

    @Test fun `parse trims whitespace`() {
        assertThat(ContentType.parse("  TEXT  ")).isEqualTo(ContentType.TEXT)
    }

    @Test fun `parse falls back to UNKNOWN for unrecognised values`() {
        assertThat(ContentType.parse("AUDIO")).isEqualTo(ContentType.UNKNOWN)
        assertThat(ContentType.parse("")).isEqualTo(ContentType.UNKNOWN)
        assertThat(ContentType.parse(null)).isEqualTo(ContentType.UNKNOWN)
    }

    @Test fun `Content_contentType reflects the stored type string`() {
        val content = Content(contentId = "c1", type = "video")
        assertThat(content.contentType).isEqualTo(ContentType.VIDEO)
    }

    @Test fun `Content with garbage type degrades to UNKNOWN`() {
        val content = Content(contentId = "c1", type = "🎬")
        assertThat(content.contentType).isEqualTo(ContentType.UNKNOWN)
    }
}
