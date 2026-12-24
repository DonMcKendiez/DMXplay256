package com.example.firebase

import android.content.Context
import androidx.annotation.Keep
import com.example.R
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.MetadataChanges
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

@Keep
@IgnoreExtraProperties
data class ReviewComment(
    @DocumentId val id: String = "",
    val authorUid: String = "",
    val authorName: String = "",
    val authorPhoto: String? = null,
    val rating: Int = 5,
    val text: String = "",
    val replyCount: Int = 0,
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ReviewReply(
    @DocumentId val id: String = "",
    val authorUid: String = "",
    val authorName: String = "",
    val authorPhoto: String? = null,
    val text: String = "",
    val createdAt: Timestamp? = null
)

class ReviewsRepository(
    context: Context,
    private val auth: FirebaseAuth = FirebaseAuth.getInstance()
) {
    private val firestore: FirebaseFirestore =
        FirebaseFirestore.getInstance(context.getString(R.string.firestore_database_id))

    private fun safeDocId(raw: String): String {
        val cleaned = raw.replace(Regex("[^a-zA-Z0-9_\\-]"), "_").trim('_')
        return cleaned.ifEmpty { "title_item" }.take(120)
    }

    fun observeComments(titleId: String): Flow<List<ReviewComment>> {
        val docId = safeDocId(titleId)
        val path = "titleReviews/$docId/comments"
        return firestore.collection("titleReviews")
            .document(docId)
            .collection("comments")
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(100)
            .snapshots(MetadataChanges.EXCLUDE)
            .map { snapshot ->
                snapshot.documents.mapNotNull { doc ->
                    doc.toObject(ReviewComment::class.java)?.copy(id = doc.id)
                }
            }
            .catch { error ->
                if (error is CancellationException) throw error
                handleFirestoreError(error, OperationType.LIST, path)
                emit(emptyList())
            }
    }

    fun observeReplies(titleId: String, commentId: String): Flow<List<ReviewReply>> {
        val docId = safeDocId(titleId)
        val safeCommentId = safeDocId(commentId)
        val path = "titleReviews/$docId/comments/$safeCommentId/replies"
        return firestore.collection("titleReviews")
            .document(docId)
            .collection("comments")
            .document(safeCommentId)
            .collection("replies")
            .orderBy("createdAt", Query.Direction.ASCENDING)
            .limit(50)
            .snapshots(MetadataChanges.EXCLUDE)
            .map { snapshot ->
                snapshot.documents.mapNotNull { doc ->
                    doc.toObject(ReviewReply::class.java)?.copy(id = doc.id)
                }
            }
            .catch { error ->
                if (error is CancellationException) throw error
                handleFirestoreError(error, OperationType.LIST, path)
                emit(emptyList())
            }
    }

    suspend fun postComment(
        titleId: String,
        rating: Int,
        text: String
    ): Result<String> {
        val user = auth.currentUser ?: return Result.failure(IllegalStateException("Sign in with Google to rate and comment."))
        val trimmed = text.trim().take(1000)
        if (trimmed.isEmpty()) return Result.failure(IllegalArgumentException("Write a short review before posting."))
        val clampedRating = rating.coerceIn(1, 5)
        val docId = safeDocId(titleId)
        val path = "titleReviews/$docId/comments"
        return try {
            val docRef = firestore.collection("titleReviews")
                .document(docId)
                .collection("comments")
                .document()
            val payload = hashMapOf<String, Any>(
                "authorUid" to user.uid,
                "authorName" to (user.displayName?.ifBlank { null } ?: "DMXplay Viewer").take(80),
                "rating" to clampedRating,
                "text" to trimmed,
                "replyCount" to 0,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            val photo = user.photoUrl?.toString()?.take(500)
            if (!photo.isNullOrBlank()) {
                payload["authorPhoto"] = photo
            }
            docRef.set(payload).await()
            dispatchRatingMentions(docId, trimmed, user.uid, (user.displayName?.ifBlank { null } ?: "DMXplay Viewer").take(80))
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun postReply(
        titleId: String,
        commentId: String,
        text: String
    ): Result<String> {
        val user = auth.currentUser ?: return Result.failure(IllegalStateException("Sign in with Google to reply."))
        val trimmed = text.trim().take(600)
        if (trimmed.isEmpty()) return Result.failure(IllegalArgumentException("Write a reply before sending."))
        val docId = safeDocId(titleId)
        val safeCommentId = safeDocId(commentId)
        val commentRef = firestore.collection("titleReviews")
            .document(docId)
            .collection("comments")
            .document(safeCommentId)
        val replyRef = commentRef.collection("replies").document()
        return try {
            val payload = hashMapOf<String, Any>(
                "authorUid" to user.uid,
                "authorName" to (user.displayName?.ifBlank { null } ?: "DMXplay Viewer").take(80),
                "text" to trimmed,
                "createdAt" to FieldValue.serverTimestamp()
            )
            val photo = user.photoUrl?.toString()?.take(500)
            if (!photo.isNullOrBlank()) {
                payload["authorPhoto"] = photo
            }
            firestore.runBatch { batch ->
                batch.set(replyRef, payload)
                batch.update(
                    commentRef,
                    mapOf(
                        "replyCount" to FieldValue.increment(1),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }.await()
            dispatchRatingMentions(docId, trimmed, user.uid, (user.displayName?.ifBlank { null } ?: "DMXplay Viewer").take(80))
            Result.success(replyRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "titleReviews/$docId/comments/$safeCommentId/replies")
            Result.failure(e)
        }
    }

    private suspend fun dispatchRatingMentions(
        titleId: String,
        text: String,
        senderUid: String,
        senderName: String
    ) {
        val handles = MentionParser.extractRawHandles(text)
        val explicitUids = MentionParser.extractMentionedUserUids(text)
        if (handles.isEmpty() && explicitUids.isEmpty()) return
        try {
            val targetUids = linkedSetOf<String>()
            targetUids.addAll(explicitUids)
            if (handles.isNotEmpty()) {
                val snap = firestore.collection("publicProfiles").limit(100).get().await()
                snap.documents.forEach { d ->
                    val h = d.getString("handle")?.lowercase() ?: return@forEach
                    val uid = d.getString("uid") ?: d.id
                    if (h in handles) targetUids.add(uid)
                }
            }
            val safePreview = MentionParser.previewText(text, 140)
            targetUids.filter { it.isNotBlank() && it != senderUid }.take(10).forEach { targetUid ->
                val alertRef = firestore.collection("users").document(targetUid).collection("chatAlerts").document()
                val alertPayload = mapOf(
                    "fromUid" to senderUid,
                    "fromName" to senderName,
                    "alertType" to "RATING_MENTION",
                    "subjectId" to titleId.take(128),
                    "title" to "$senderName mentioned you in a rating",
                    "preview" to safePreview.ifBlank { "Tap to view the review." },
                    "readState" to false,
                    "createdAt" to FieldValue.serverTimestamp()
                )
                alertRef.set(alertPayload).await()
            }
        } catch (_: Exception) {
            // Non-blocking alert dispatch
        }
    }

    suspend fun deleteComment(titleId: String, commentId: String): Result<Unit> {
        val docId = safeDocId(titleId)
        val safeCommentId = safeDocId(commentId)
        return try {
            firestore.collection("titleReviews")
                .document(docId)
                .collection("comments")
                .document(safeCommentId)
                .delete()
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, "titleReviews/$docId/comments/$safeCommentId")
            Result.failure(e)
        }
    }
}
