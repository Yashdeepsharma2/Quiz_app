package com.studypur.quizx.api.search

/**
 * One row in the search-as-you-type dropdown. Carries the doc id +
 * title + kind so [SearchScreen] can both render the row and route
 * directly to the result on tap.
 */
data class SearchSuggestion(
    val id: String,
    val title: String,
    val kind: SearchSuggestionKind
)

enum class SearchSuggestionKind { BATCH, TEST, CONTENT, CREATOR }
