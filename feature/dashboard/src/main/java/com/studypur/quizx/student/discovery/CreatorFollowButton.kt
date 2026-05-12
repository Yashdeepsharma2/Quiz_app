package com.studypur.quizx.student.discovery

import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.studypur.quizx.api.search.SearchApi
import com.studypur.quizx.auth.session.GetSession
import kotlinx.coroutines.launch

@Composable
fun CreatorFollowButton(
    creatorId: String
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val currentUserId = GetSession.getUserId(context).orEmpty()
    var isFollowing by remember(creatorId, currentUserId) { mutableStateOf(false) }
    var isWorking by remember(creatorId, currentUserId) { mutableStateOf(false) }

    LaunchedEffect(creatorId, currentUserId) {
        isFollowing = SearchApi.isFollowingCreator(currentUserId, creatorId)
    }

    if (currentUserId.isNotBlank() && currentUserId != creatorId) {
        TextButton(
            enabled = !isWorking,
            onClick = {
                coroutineScope.launch {
                    isWorking = true
                    val next = !isFollowing
                    if (SearchApi.setCreatorFollow(currentUserId, creatorId, next)) {
                        isFollowing = next
                    }
                    isWorking = false
                }
            }
        ) {
            Text(if (isFollowing) "Following" else "Follow")
        }
    }
}
