package com.studypur.quizx.common

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/**
 * Application-lifetime coroutine scope. Used for fire-and-forget work that must
 * outlive a particular ViewModel/Activity/Service (e.g. logout cleanup that
 * must run even if the screen is destroyed mid-call). Prefer ViewModel scopes
 * for anything UI-bound.
 *
 * The `SupervisorJob` keeps sibling jobs alive when one fails, and `Dispatchers.Default`
 * is fine for our typical workloads (Firestore client manages its own threads).
 */
object AppScope : CoroutineScope by CoroutineScope(SupervisorJob() + Dispatchers.Default)
