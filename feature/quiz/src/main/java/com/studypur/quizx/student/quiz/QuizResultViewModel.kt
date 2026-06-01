package com.studypur.quizx.student.quiz

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.studypur.quizx.common.Logger
import com.studypur.quizx.data.test.rating.RatingRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class QuizResultUiState(
    val hasSubmittedRating: Boolean = false,
    val existingRatingStars: Int = 0,
    val existingReviewText: String = "",
    val isLoadingRating: Boolean = true,
    val isSubmittingRating: Boolean = false,
    val error: String? = null
)

@HiltViewModel
class QuizResultViewModel @Inject constructor(
    private val ratingRepository: RatingRepository
) : ViewModel() {

    private val _state = MutableStateFlow(QuizResultUiState())
    val state: StateFlow<QuizResultUiState> = _state.asStateFlow()

    fun loadUserRating(quizId: String, userId: String) {
        viewModelScope.launch {
            _state.update { it.copy(isLoadingRating = true) }
            try {
                val rating = ratingRepository.getUserRatingForQuiz(quizId, userId)
                if (rating != null) {
                    _state.update {
                        it.copy(
                            hasSubmittedRating = true,
                            existingRatingStars = rating.stars,
                            existingReviewText = rating.reviewText,
                            isLoadingRating = false
                        )
                    }
                } else {
                    _state.update { it.copy(hasSubmittedRating = false, isLoadingRating = false) }
                }
            } catch (e: Exception) {
                Logger.e("QuizResultVM", "Error loading rating", e)
                _state.update { it.copy(isLoadingRating = false, error = e.message) }
            }
        }
    }

    fun submitRating(quizId: String, userId: String, userName: String, stars: Int, reviewText: String) {
        if (stars == 0) return

        viewModelScope.launch {
            _state.update { it.copy(isSubmittingRating = true, error = null) }
            try {
                ratingRepository.submitRating(
                    quizId = quizId,
                    userId = userId,
                    userName = userName,
                    stars = stars,
                    reviewText = reviewText
                )
                _state.update {
                    it.copy(
                        hasSubmittedRating = true,
                        existingRatingStars = stars,
                        existingReviewText = reviewText,
                        isSubmittingRating = false
                    )
                }
            } catch (e: Exception) {
                Logger.e("QuizResultVM", "Error submitting rating", e)
                _state.update { it.copy(isSubmittingRating = false, error = e.message) }
            }
        }
    }
}
