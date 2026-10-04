package com.studypur.quizx.owner.finance

import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

internal fun formatInr(value: Double): String =
    NumberFormat.getCurrencyInstance(Locale("en", "IN")).format(value)

internal fun formatFinanceDate(millis: Long): String =
    if (millis <= 0L) "—" else SimpleDateFormat("dd MMM yyyy, HH:mm", Locale.getDefault()).format(Date(millis))

internal fun formatFinanceDay(date: String): String = date.ifBlank { "—" }

internal fun csvCell(value: Any?): String {
    val text = value?.toString().orEmpty()
    return "\"${text.replace("\"", "\"\"")}\""
}
