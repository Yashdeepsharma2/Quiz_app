package com.studypur.quizx.data.admin

data class StaffProfile(
    val userId: String = "",
    val permissions: List<String> = emptyList()
)
