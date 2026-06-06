package com.studypur.quizx.creator.series

import com.google.firebase.firestore.ServerTimestamp
import java.util.Date

data class SeriesModel(
    val seriesId: String = "",
    val title: String = "",
    val description: String = "",
    val testIds: List<String> = emptyList(),
    val createdBy: String = "",
    val price: Double = 0.0,
    val discountedPrice: Double = 0.0,
    val isPaid: Boolean = false,
    @ServerTimestamp val createdAt: Date? = null,
    val title_lowercase: String = "",
    val keywords: List<String> = emptyList()
)
