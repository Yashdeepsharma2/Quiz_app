package com.studypur.quizx.student.quiz

import androidx.compose.ui.res.stringResource
import com.studypur.quizx.core.ui.R
import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import org.json.JSONArray
import org.json.JSONObject

@Composable
internal fun RoughWorkDialog(
    context: Context,
    attemptId: String,
    onDismiss: () -> Unit
) {
    var pages by remember(attemptId) { mutableStateOf(loadRoughPages(context, attemptId)) }
    var pageIndex by remember(attemptId) { mutableStateOf(0) }
    var activeStroke by remember { mutableStateOf<List<Offset>>(emptyList()) }
    val page = pages.getOrElse(pageIndex) { RoughPage() }

    LaunchedEffect(attemptId, pages) {
        saveRoughPages(context, attemptId, pages)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.quiz_rough_work)) },
        text = {
            Column {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Page ${pageIndex + 1}/${pages.size}")
                    Row {
                        TextButton(
                            enabled = pageIndex > 0,
                            onClick = { pageIndex -= 1 }
                        ) { Text(stringResource(R.string.quiz_prev)) }
                        TextButton(
                            enabled = pageIndex < pages.lastIndex,
                            onClick = { pageIndex += 1 }
                        ) { Text(stringResource(R.string.quiz_next)) }
                        TextButton(
                            onClick = {
                                pages = pages + RoughPage()
                                pageIndex = pages.lastIndex
                            }
                        ) { Text(stringResource(R.string.quiz_new)) }
                    }
                }

                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(260.dp)
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .pointerInput(pageIndex) {
                            detectDragGestures(
                                onDragStart = { offset ->
                                    activeStroke = listOf(offset)
                                },
                                onDrag = { change, _ ->
                                    activeStroke = activeStroke + change.position
                                },
                                onDragEnd = {
                                    if (activeStroke.size > 1) {
                                        pages = pages.updatePage(pageIndex) {
                                            it.copy(strokes = it.strokes + RoughStroke(activeStroke), redoStrokes = emptyList())
                                        }
                                    }
                                    activeStroke = emptyList()
                                },
                                onDragCancel = {
                                    activeStroke = emptyList()
                                }
                            )
                        }
                ) {
                    (page.strokes + RoughStroke(activeStroke).takeIf { activeStroke.size > 1 }.asList()).forEach { stroke ->
                        val path = Path()
                        stroke.points.forEachIndexed { index, point ->
                            if (index == 0) path.moveTo(point.x, point.y) else path.lineTo(point.x, point.y)
                        }
                        drawPath(
                            path = path,
                            color = androidx.compose.ui.graphics.Color.Black,
                            style = Stroke(width = 4f, cap = StrokeCap.Round)
                        )
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(
                        enabled = page.strokes.isNotEmpty(),
                        onClick = {
                            val last = page.strokes.last()
                            pages = pages.updatePage(pageIndex) {
                                it.copy(
                                    strokes = it.strokes.dropLast(1),
                                    redoStrokes = it.redoStrokes + last
                                )
                            }
                        }
                    ) { Text(stringResource(R.string.quiz_undo)) }
                    TextButton(
                        enabled = page.redoStrokes.isNotEmpty(),
                        onClick = {
                            val redo = page.redoStrokes.last()
                            pages = pages.updatePage(pageIndex) {
                                it.copy(
                                    strokes = it.strokes + redo,
                                    redoStrokes = it.redoStrokes.dropLast(1)
                                )
                            }
                        }
                    ) { Text(stringResource(R.string.quiz_redo)) }
                    TextButton(
                        onClick = {
                            pages = pages.updatePage(pageIndex) { RoughPage() }
                        }
                    ) { Text(stringResource(R.string.quiz_clear)) }
                }

                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(listOf("π", "√", "∑", "∞", "≤", "≥", "≠", "±", "÷", "×")) { symbol ->
                        Button(
                            onClick = {
                                pages = pages.updatePage(pageIndex) {
                                    it.copy(notes = (it.notes + symbol))
                                }
                            }
                        ) {
                            Text(symbol)
                        }
                    }
                }

                OutlinedTextField(
                    value = page.notes,
                    onValueChange = { next ->
                        pages = pages.updatePage(pageIndex) { it.copy(notes = next) }
                    },
                    label = { Text(stringResource(R.string.quiz_math)) },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 2
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.quiz_done)) }
        }
    )
}

private data class RoughStroke(val points: List<Offset> = emptyList())

private data class RoughPage(
    val strokes: List<RoughStroke> = emptyList(),
    val redoStrokes: List<RoughStroke> = emptyList(),
    val notes: String = ""
)

private fun <T> T?.asList(): List<T> = if (this == null) emptyList() else listOf(this)

private fun List<RoughPage>.updatePage(index: Int, transform: (RoughPage) -> RoughPage): List<RoughPage> =
    mapIndexed { i, page -> if (i == index) transform(page) else page }

private fun roughPrefs(context: Context) =
    context.applicationContext.getSharedPreferences("rough_work_${com.studypur.quizx.auth.session.GetSession.getUserId(context)}", Context.MODE_PRIVATE)

private fun loadRoughPages(context: Context, attemptId: String): List<RoughPage> {
    val raw = roughPrefs(context).getString(attemptId, null) ?: return listOf(RoughPage())
    return runCatching {
        val array = JSONArray(raw)
        List(array.length()) { pageIndex ->
            val page = array.getJSONObject(pageIndex)
            val strokesArray = page.optJSONArray("strokes") ?: JSONArray()
            val strokes = List(strokesArray.length()) { strokeIndex ->
                val pointsArray = strokesArray.getJSONArray(strokeIndex)
                RoughStroke(
                    points = List(pointsArray.length()) { pointIndex ->
                        val point = pointsArray.getJSONArray(pointIndex)
                        Offset(point.getDouble(0).toFloat(), point.getDouble(1).toFloat())
                    }
                )
            }
            RoughPage(strokes = strokes, notes = page.optString("notes"))
        }.ifEmpty { listOf(RoughPage()) }
    }.getOrDefault(listOf(RoughPage()))
}

private fun saveRoughPages(context: Context, attemptId: String, pages: List<RoughPage>) {
    val array = JSONArray()
    pages.forEach { page ->
        val pageObject = JSONObject()
        pageObject.put("notes", page.notes)
        val strokesArray = JSONArray()
        page.strokes.forEach { stroke ->
            val pointsArray = JSONArray()
            stroke.points.forEach { point ->
                pointsArray.put(JSONArray().put(point.x).put(point.y))
            }
            strokesArray.put(pointsArray)
        }
        pageObject.put("strokes", strokesArray)
        array.put(pageObject)
    }
    roughPrefs(context).edit().putString(attemptId, array.toString()).apply()
}
