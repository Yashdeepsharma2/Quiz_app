package com.studypur.quizx.auth.session

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class UserRoleTest {

    @Test fun `parse OWNER`() {
        assertThat(UserRole.parse("OWNER")).isEqualTo(UserRole.OWNER)
    }

    @Test fun `parse is case-insensitive`() {
        assertThat(UserRole.parse("creator")).isEqualTo(UserRole.CREATOR)
        assertThat(UserRole.parse("Owner")).isEqualTo(UserRole.OWNER)
    }

    @Test fun `parse trims whitespace`() {
        assertThat(UserRole.parse("  STUDENT  ")).isEqualTo(UserRole.STUDENT)
    }

    @Test fun `parse falls back to STUDENT on unknown value`() {
        assertThat(UserRole.parse("ADMIN")).isEqualTo(UserRole.STUDENT)
        assertThat(UserRole.parse("")).isEqualTo(UserRole.STUDENT)
        assertThat(UserRole.parse(null)).isEqualTo(UserRole.STUDENT)
    }

    @Test fun `OWNER is creator-or-above`() {
        assertThat(UserRole.OWNER.isCreatorOrAbove).isTrue()
        assertThat(UserRole.OWNER.isOwner).isTrue()
    }

    @Test fun `CREATOR is creator-or-above but not owner`() {
        assertThat(UserRole.CREATOR.isCreatorOrAbove).isTrue()
        assertThat(UserRole.CREATOR.isOwner).isFalse()
    }

    @Test fun `STUDENT is neither creator nor owner`() {
        assertThat(UserRole.STUDENT.isCreatorOrAbove).isFalse()
        assertThat(UserRole.STUDENT.isOwner).isFalse()
    }

    @Test fun `homeRoute maps each role to its dashboard`() {
        assertThat(UserRole.STUDENT.homeRoute).isEqualTo("dashboard")
        assertThat(UserRole.CREATOR.homeRoute).isEqualTo("creator_dashboard")
        assertThat(UserRole.OWNER.homeRoute).isEqualTo("owner_dashboard")
    }
}
