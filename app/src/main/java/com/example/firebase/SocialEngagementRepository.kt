package com.example.firebase

import android.content.Context
import android.util.Log
import com.example.R
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.tasks.await
import java.util.Locale

/**
 * Manages TikTok-style real-time content Likes and Channel Follows backed by
 * Firebase Firestore (named DB) with instant local SharedPreferences mirroring
 * so followed channels boost personalized recommendations even offline.
 */
object SocialEngagementRepository {
    private const val TAG = "SocialEngagement"
    private const val PREFS = "dmx_social_engagement"
    private const val KEY_LIKED_IDS = "liked_content_ids"
    private const val KEY_FOLLOWED_CHANNEL_IDS = "followed_channel_ids"
    private const val KEY_FOLLOWED_CHANNEL_NAMES = "followed_channel_names"
    private const val KEY_LOCAL_COUNTS = "local_like_counts"

    private val _likedIds = MutableStateFlow<Set<String>>(emptySet())
    val likedIds: StateFlow<Set<String>> = _likedIds.asStateFlow()

    private val _likeCounts = MutableStateFlow<Map<String, Long>>(emptyMap())
    val likeCounts: StateFlow<Map<String, Long>> = _likeCounts.asStateFlow()

    private val _followedChannelIds = MutableStateFlow<Set<String>>(emptySet())
    val followedChannelIds: StateFlow<Set<String>> = _followedChannelIds.asStateFlow()

    private val _followedChannelNames = MutableStateFlow<Set<String>>(emptySet())
    val followedChannelNames: StateFlow<Set<String>> = _followedChannelNames.asStateFlow()

    @Volatile
    private var loaded = false
    private val countListeners = mutableMapOf<String, ListenerRegistration>()
    private var userLikesListener: ListenerRegistration? = null
    private var userFollowsListener: ListenerRegistration? = null

    private fun db(context: Context): FirebaseFirestore =
        FirebaseFirestore.getInstance(context.applicationContext.getString(R.string.firestore_database_id))

    private fun uid(): String? = runCatching { FirebaseAuth.getInstance().currentUser?.uid }.getOrNull()?.takeIf { it.isNotBlank() }

    fun sanitizeDocId(raw: String): String =
        raw.trim().replace(Regex("[^a-zA-Z0-9_\\-]"), "_").take(120).ifBlank { "item_0" }

    fun channelKey(channelName: String): String =
        "ch_" + channelName.trim().lowercase(Locale.US).replace(Regex("[^a-z0-9]+"), "_").trim('_').take(80)

    fun ensureLoaded(context: Context) {
        if (!loaded) {
            val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            _likedIds.value = prefs.getStringSet(KEY_LIKED_IDS, emptySet())?.toSet() ?: emptySet()
            _followedChannelIds.value = prefs.getStringSet(KEY_FOLLOWED_CHANNEL_IDS, emptySet())?.toSet() ?: emptySet()
            _followedChannelNames.value = prefs.getStringSet(KEY_FOLLOWED_CHANNEL_NAMES, emptySet())?.toSet() ?: emptySet()
            val countsJson = prefs.getString(KEY_LOCAL_COUNTS, null)
            if (!countsJson.isNullOrBlank()) {
                runCatching {
                    val obj = org.json.JSONObject(countsJson)
                    val map = mutableMapOf<String, Long>()
                    obj.keys().forEach { k -> map[k] = obj.optLong(k, 0L).coerceAtLeast(0L) }
                    _likeCounts.value = map
                }
            }
            loaded = true
        }
        startUserListeners(context)
    }

    private fun persistLocal(context: Context) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val obj = org.json.JSONObject()
        _likeCounts.value.forEach { (k, v) -> obj.put(k, v) }
        prefs.edit()
            .putStringSet(KEY_LIKED_IDS, _likedIds.value)
            .putStringSet(KEY_FOLLOWED_CHANNEL_IDS, _followedChannelIds.value)
            .putStringSet(KEY_FOLLOWED_CHANNEL_NAMES, _followedChannelNames.value)
            .putString(KEY_LOCAL_COUNTS, obj.toString())
            .apply()
    }

    private fun startUserListeners(context: Context) {
        val currentUid = uid() ?: return
        val firestore = runCatching { db(context) }.getOrNull() ?: return

        if (userLikesListener == null) {
            userLikesListener = firestore.collection("users")
                .document(currentUid)
                .collection("likes")
                .addSnapshotListener { snap, err ->
                    if (err != null) {
                        Log.w(TAG, "User likes listen error: ${err.message}")
                        return@addSnapshotListener
                    }
                    if (snap != null) {
                        _likedIds.value = snap.documents.map { it.id }.toSet()
                        persistLocal(context)
                    }
                }
        }
        if (userFollowsListener == null) {
            userFollowsListener = firestore.collection("users")
                .document(currentUid)
                .collection("followedChannels")
                .addSnapshotListener { snap, err ->
                    if (err != null) {
                        Log.w(TAG, "User follows listen error: ${err.message}")
                        return@addSnapshotListener
                    }
                    if (snap != null) {
                        _followedChannelIds.value = snap.documents.map { it.id }.toSet()
                        _followedChannelNames.value = snap.documents
                            .mapNotNull { it.getString("channelName")?.trim()?.lowercase(Locale.US) }
                            .filter { it.isNotBlank() }
                            .toSet()
                        persistLocal(context)
                    }
                }
        }
    }

    fun observeLikeCount(context: Context, rawContentId: String) {
        ensureLoaded(context)
        val docId = sanitizeDocId(rawContentId)
        if (countListeners.containsKey(docId)) return
        if (uid() == null) return
        val firestore = runCatching { db(context) }.getOrNull() ?: return
        val reg = firestore.collection("contentLikes")
            .document(docId)
            .addSnapshotListener { snap, err ->
                if (err != null) {
                    Log.w(TAG, "Like count listen error for $docId: ${err.message}")
                    return@addSnapshotListener
                }
                val cnt = (snap?.get("count") as? Number)?.toLong()?.coerceAtLeast(0L) ?: 0L
                _likeCounts.value = _likeCounts.value + (docId to cnt)
            }
        countListeners[docId] = reg
    }

    fun isLiked(rawContentId: String): Boolean = _likedIds.value.contains(sanitizeDocId(rawContentId))

    fun getLikeCount(rawContentId: String): Long = _likeCounts.value[sanitizeDocId(rawContentId)] ?: 0L

    fun isChannelFollowed(channelName: String): Boolean {
        val cid = channelKey(channelName)
        return _followedChannelIds.value.contains(cid) ||
            _followedChannelNames.value.contains(channelName.trim().lowercase(Locale.US))
    }

    fun isChannelBoosted(candidateText: String): Boolean {
        if (_followedChannelNames.value.isEmpty() || candidateText.isBlank()) return false
        val lower = candidateText.lowercase(Locale.US)
        return _followedChannelNames.value.any { ch ->
            ch.length >= 3 && (lower.contains(ch) || lower.contains(ch.substringBefore(" ")))
        }
    }

    suspend fun toggleLike(
        context: Context,
        rawContentId: String,
        title: String,
        channelName: String = "",
        contentType: String = "movie"
    ): Result<Boolean> {
        ensureLoaded(context)
        val docId = sanitizeDocId(rawContentId)
        val wasLiked = _likedIds.value.contains(docId)
        val nowLiked = !wasLiked
        val prevCount = _likeCounts.value[docId] ?: 0L
        val nextCount = if (nowLiked) prevCount + 1L else (prevCount - 1L).coerceAtLeast(0L)

        // Optimistic TikTok-style update
        _likedIds.value = if (nowLiked) _likedIds.value + docId else _likedIds.value - docId
        _likeCounts.value = _likeCounts.value + (docId to nextCount)
        persistLocal(context)

        val currentUid = uid() ?: return Result.success(nowLiked)
        return try {
            val firestore = db(context)
            val userLikeRef = firestore.collection("users").document(currentUid).collection("likes").document(docId)
            val countRef = firestore.collection("contentLikes").document(docId)
            val safeTitle = title.trim().ifBlank { "DMXplay Title" }.take(200)
            val safeChannel = channelName.trim().take(120)
            val safeType = contentType.trim().ifBlank { "movie" }.take(32)

            firestore.runBatch { batch ->
                if (nowLiked) {
                    batch.set(
                        userLikeRef,
                        mapOf(
                            "contentId" to docId,
                            "title" to safeTitle,
                            "channelName" to safeChannel,
                            "contentType" to safeType,
                            "createdAt" to FieldValue.serverTimestamp()
                        )
                    )
                    if (prevCount == 0L) {
                        batch.set(
                            countRef,
                            mapOf(
                                "count" to FieldValue.increment(1L),
                                "title" to safeTitle,
                                "updatedAt" to FieldValue.serverTimestamp()
                            ),
                            SetOptions.merge()
                        )
                    } else {
                        batch.update(
                            countRef,
                            mapOf(
                                "count" to FieldValue.increment(1L),
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        )
                    }
                } else {
                    batch.delete(userLikeRef)
                    if (prevCount > 0L) {
                        batch.update(
                            countRef,
                            mapOf(
                                "count" to FieldValue.increment(-1L),
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        )
                    }
                }
            }.await()
            Result.success(nowLiked)
        } catch (e: Exception) {
            Log.w(TAG, "toggleLike Firestore sync failed (kept locally): ${e.message}")
            Result.failure(e)
        }
    }

    suspend fun toggleFollowChannel(
        context: Context,
        channelName: String,
        source: String = "youtube"
    ): Result<Boolean> {
        ensureLoaded(context)
        val cleanName = channelName.trim()
        if (cleanName.isBlank()) return Result.success(false)
        val cid = channelKey(cleanName)
        val wasFollowed = _followedChannelIds.value.contains(cid)
        val nowFollowed = !wasFollowed

        _followedChannelIds.value = if (nowFollowed) _followedChannelIds.value + cid else _followedChannelIds.value - cid
        val nameKey = cleanName.lowercase(Locale.US)
        _followedChannelNames.value = if (nowFollowed) _followedChannelNames.value + nameKey else _followedChannelNames.value - nameKey
        persistLocal(context)

        val currentUid = uid() ?: return Result.success(nowFollowed)
        return try {
            val ref = db(context).collection("users").document(currentUid).collection("followedChannels").document(cid)
            if (nowFollowed) {
                ref.set(
                    mapOf(
                        "channelId" to cid,
                        "channelName" to cleanName.take(120),
                        "source" to source.trim().ifBlank { "youtube" }.take(32),
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                ref.delete().await()
            }
            Result.success(nowFollowed)
        } catch (e: Exception) {
            Log.w(TAG, "toggleFollowChannel Firestore sync failed (kept locally): ${e.message}")
            Result.failure(e)
        }
    }

    fun formatCompactCount(count: Long): String = when {
        count >= 1_000_000L -> String.format(Locale.US, "%.1fM", count / 1_000_000.0)
        count >= 1_000L -> String.format(Locale.US, "%.1fK", count / 1_000.0)
        else -> count.toString()
    }

    fun releaseUserListeners() {
        userLikesListener?.remove(); userLikesListener = null
        userFollowsListener?.remove(); userFollowsListener = null
        countListeners.values.forEach { it.remove() }
        countListeners.clear()
    }
}
