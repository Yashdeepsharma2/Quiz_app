package com.studypur.quizx.student.materials

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.studypur.quizx.auth.session.GetSession
import com.studypur.quizx.common.Logger
import com.studypur.quizx.common.NetworkUtils
import com.studypur.quizx.creator.batch.Chapter
import com.studypur.quizx.creator.batch.Subject
import com.studypur.quizx.creator.content.Content
import com.studypur.quizx.data.content.ContentRepository
import com.studypur.quizx.data.batch.BatchRepository
import com.studypur.quizx.data.curriculum.ChapterRepository
import com.studypur.quizx.data.curriculum.SubjectRepository
import com.studypur.quizx.data.enrollments.EnrollmentRepository
import com.studypur.quizx.offline.CacheManager
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class MaterialsUiState(
    val isLoading: Boolean = true,
    val subjects: List<Subject> = emptyList(),
    val chaptersBySubject: Map<String, List<Chapter>> = emptyMap(),
    val contentsByChapter: Map<String, List<Content>> = emptyMap(),
    val isEnrolled: Boolean = false,
    val error: Throwable? = null
)

@HiltViewModel
class MaterialsViewModel @Inject constructor(
    private val subjects: SubjectRepository,
    private val chapters: ChapterRepository,
    private val contents: ContentRepository,
    private val enrollments: EnrollmentRepository,
    private val batchRepo: BatchRepository,
    @ApplicationContext private val appContext: Context
) : ViewModel() {

    private val _state = MutableStateFlow(MaterialsUiState())
    val state: StateFlow<MaterialsUiState> = _state.asStateFlow()

    fun load(batchId: String) {
        viewModelScope.launch {
            _state.update { it.copy(isLoading = true, error = null) }
            val userId = GetSession.getUserId(appContext) ?: run {
                _state.update { it.copy(isLoading = false) }
                return@launch
            }

            // 1. Hydrate from cache so something renders immediately even
            //    while the network round-trips below are in flight. Pulled
            //    onto Dispatchers.IO because CacheManager hits SharedPrefs.
            val cached = withContext(Dispatchers.IO) { loadFromCache(batchId) }
            if (cached.subjects.isNotEmpty()) {
                _state.update {
                    it.copy(
                        isLoading = false,
                        subjects = cached.subjects,
                        chaptersBySubject = cached.chaptersBySubject,
                        contentsByChapter = cached.contentsByChapter
                    )
                }
            }

            if (!NetworkUtils.isNetworkAvailable(appContext)) {
                // Fully offline: assume enrolled if we have cached content
                // (the original screen used the same heuristic). When we
                // add a cached enrollment list this can become authoritative.
                _state.update {
                    it.copy(isLoading = false, isEnrolled = cached.subjects.isNotEmpty())
                }
                return@launch
            }

            // 2. Network refresh: enrollment, subjects, then per-subject
            //    chapters in parallel, then per-chapter contents in
            //    parallel. Original screen issued these serially which on
            //    a typical 5-subject batch was 5 + (5*N_chapters) sequential
            //    round-trips. The async/awaitAll fans the per-subject and
            //    per-chapter waves out concurrently.
            try {
                val enrolled = enrollments.isEnrolledIn(userId, batchId)
                val batch = batchRepo.getBatch(batchId)

                val serverSubjects = subjects.getSubjectsForBatch(batchId)
                    .sortedBy { it.orderIndex }
                viewModelScope.launch(Dispatchers.IO) {
                    runCatching { CacheManager.saveSubjects(appContext, serverSubjects) }
                }

                val chaptersBySubject: Map<String, List<Chapter>> = coroutineScope {
                    serverSubjects.map { s ->
                        async {
                            val list = chapters.getChaptersForSubject(s.subjectId)
                                .sortedBy { it.orderIndex }
                            viewModelScope.launch(Dispatchers.IO) {
                                runCatching { CacheManager.saveChapters(appContext, list) }
                            }
                            s.subjectId to list
                        }
                    }.awaitAll().toMap()
                }

                val allChapterIds = chaptersBySubject.values.flatten().map { it.chapterId }
                val contentsByChapter: Map<String, List<Content>> = coroutineScope {
                    allChapterIds.map { chId ->
                        async {
                            val list = contents.getContentsForChapter(chId)
                            viewModelScope.launch(Dispatchers.IO) {
                                runCatching { CacheManager.saveContents(appContext, list) }
                            }
                            chId to list
                        }
                    }.awaitAll().toMap()
                }

                val processedContents = if (batch?.isDemo == true) {
                    contentsByChapter.mapValues { entry ->
                        entry.value.map { content ->
                            content.copy(isFreePreview = true)
                        }
                    }
                } else contentsByChapter

                _state.update {
                    it.copy(
                        isLoading = false,
                        subjects = serverSubjects,
                        chaptersBySubject = chaptersBySubject,
                        contentsByChapter = processedContents,
                        isEnrolled = enrolled
                    )
                }
            } catch (e: Exception) {
                Logger.e("MaterialsVM", "load failed", e)
                if (_state.value.subjects.isEmpty()) {
                    _state.update { it.copy(isLoading = false, error = e) }
                } else {
                    _state.update { it.copy(isLoading = false) }
                }
            }
        }
    }

    private data class CacheSnapshot(
        val subjects: List<Subject>,
        val chaptersBySubject: Map<String, List<Chapter>>,
        val contentsByChapter: Map<String, List<Content>>
    )

    private suspend fun loadFromCache(batchId: String): CacheSnapshot {
        val cs = CacheManager.getCachedSubjects(appContext, batchId)
        if (cs.isEmpty()) {
            return CacheSnapshot(emptyList(), emptyMap(), emptyMap())
        }
        val ch = mutableMapOf<String, List<Chapter>>()
        val cn = mutableMapOf<String, List<Content>>()
        for (subject in cs) {
            val cachedChaps = CacheManager.getCachedChapters(appContext, subject.subjectId)
            ch[subject.subjectId] = cachedChaps
            for (chapter in cachedChaps) {
                cn[chapter.chapterId] = CacheManager.getCachedContents(appContext, chapter.chapterId)
            }
        }
        return CacheSnapshot(cs, ch, cn)
    }
}
