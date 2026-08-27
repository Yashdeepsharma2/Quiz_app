package com.studypur.quizx.data.coupons

import com.google.firebase.firestore.FirebaseFirestore
import com.studypur.quizx.payment.Coupon
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.tasks.await

/**
 * Coupon CRUD for the owner-facing ManageCoupons screen.
 *
 * The coupon-application path (validation + discount calculation +
 * usedCount increment) lives **server-side** in
 * `createRazorpayOrder` + `verifyPayment` — never use this repository
 * to apply a coupon at checkout. It exists purely so the OWNER
 * dashboard can list, toggle, edit, and delete coupons without
 * reaching into Firestore directly.
 */
interface CouponRepository {
    suspend fun getAll(): List<Coupon>
    suspend fun getActiveGlobalCoupons(): List<Coupon>
    suspend fun upsert(coupon: Coupon)
    suspend fun setActive(couponId: String, isActive: Boolean)
    suspend fun delete(couponId: String)
}

@Singleton
class CouponRepositoryImpl @Inject constructor(
    private val firestore: FirebaseFirestore
) : CouponRepository {

    override suspend fun getAll(): List<Coupon> =
        firestore.collection(COLLECTION)
            .get()
            .await()
            .toObjects(Coupon::class.java)

    override suspend fun getActiveGlobalCoupons(): List<Coupon> =
        firestore.collection(COLLECTION)
            .whereEqualTo("isActive", true)
            .whereEqualTo("scope", "GLOBAL")
            .get()
            .await()
            .toObjects(Coupon::class.java)

    override suspend fun upsert(coupon: Coupon) {
        require(coupon.couponId.isNotBlank()) { "couponId required" }
        firestore.collection(COLLECTION).document(coupon.couponId).set(coupon).await()
    }

    override suspend fun setActive(couponId: String, isActive: Boolean) {
        firestore.collection(COLLECTION).document(couponId).update("isActive", isActive).await()
    }

    override suspend fun delete(couponId: String) {
        firestore.collection(COLLECTION).document(couponId).delete().await()
    }

    private companion object {
        const val COLLECTION = "coupons"
    }
}
