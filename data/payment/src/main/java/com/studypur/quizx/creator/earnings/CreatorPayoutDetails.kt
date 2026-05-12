package com.studypur.quizx.creator.earnings

data class CreatorPayoutDetails(
    val creatorId: String = "",
    val name: String = "",
    val upiId: String = "",
    val bankDetails: String = "" // Optional based on the Phase 8 requirements
)
