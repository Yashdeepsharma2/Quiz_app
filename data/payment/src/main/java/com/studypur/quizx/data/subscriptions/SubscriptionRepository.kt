package com.studypur.quizx.data.subscriptions

import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.Query
import com.google.firebase.functions.FirebaseFunctions
import com.studypur.quizx.payment.SubscriptionPlan
import com.studypur.quizx.payment.UserSubscription
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await

/**
 * Reads + manages subscription state.
 *
 * Plan catalogue is open-read for the published-state subset (rule
 * enforced server-side). Active-subscription writes happen exclusively
 * through Cloud Functions because they touch the Razorpay
 * Subscriptions API.
 */
interface SubscriptionRepository {
    /** Live feed of PUBLISHED plans, sorted by priceInr ASC. */
    fun observePublishedPlans(): Flow<List<SubscriptionPlan>>

    /** Live feed of the calling user's subscriptions (any status). */
    fun observeMySubscriptions(userId: String): Flow<List<UserSubscription>>

    /**
     * Calls `createSubscription` Cloud Function. Returns the
     * Razorpay-side subscription id so the client can hand it to
     * the Razorpay Checkout SDK for first-charge confirmation.
     */
    suspend fun createSubscription(planId: String): CreateSubscriptionResult

    /**
     * Calls `cancelSubscription` CF. Cancellation is "non-renewing"
     * by default — the user keeps access until currentPeriodEnd.
     */
    suspend fun cancelSubscription(subscriptionId: String): Boolean
}

data class CreateSubscriptionResult(
    val razorpaySubscriptionId: String,
    val subscriptionId: String
)

@Singleton
class SubscriptionRepositoryImpl @Inject constructor(
    private val firestore: FirebaseFirestore,
    private val functions: FirebaseFunctions
) : SubscriptionRepository {

    override fun observePublishedPlans(): Flow<List<SubscriptionPlan>> = callbackFlow {
        var registration: ListenerRegistration? = null
        registration = firestore.collection(COLLECTION_PLANS)
            .whereEqualTo("state", SubscriptionPlan.STATE_PUBLISHED)
            .orderBy("priceInr", Query.Direction.ASCENDING)
            .addSnapshotListener { snap, err ->
                if (err != null) { close(err); return@addSnapshotListener }
                trySend(snap?.toObjects(SubscriptionPlan::class.java).orEmpty())
            }
        awaitClose { registration?.remove() }
    }

    override fun observeMySubscriptions(userId: String): Flow<List<UserSubscription>> = callbackFlow {
        var registration: ListenerRegistration? = null
        registration = firestore.collection(COLLECTION_SUBSCRIPTIONS)
            .whereEqualTo("userId", userId)
            .addSnapshotListener { snap, err ->
                if (err != null) { close(err); return@addSnapshotListener }
                trySend(snap?.toObjects(UserSubscription::class.java).orEmpty())
            }
        awaitClose { registration?.remove() }
    }

    override suspend fun createSubscription(planId: String): CreateSubscriptionResult {
        val payload = mapOf("planId" to planId)
        val result = functions.getHttpsCallable("createSubscription").call(payload).await()
        @Suppress("UNCHECKED_CAST")
        val data = result.data as? Map<String, Any?>
            ?: error("createSubscription returned empty response.")
        return CreateSubscriptionResult(
            razorpaySubscriptionId = data["razorpaySubscriptionId"] as? String
                ?: error("createSubscription missing razorpaySubscriptionId."),
            subscriptionId = data["subscriptionId"] as? String
                ?: error("createSubscription missing subscriptionId.")
        )
    }

    override suspend fun cancelSubscription(subscriptionId: String): Boolean {
        val payload = mapOf("subscriptionId" to subscriptionId)
        val result = functions.getHttpsCallable("cancelSubscription").call(payload).await()
        @Suppress("UNCHECKED_CAST")
        val data = result.data as? Map<String, Any?> ?: return false
        return data["success"] as? Boolean ?: false
    }

    private companion object {
        const val COLLECTION_PLANS = "subscriptionPlans"
        const val COLLECTION_SUBSCRIPTIONS = "subscriptions"
    }
}
