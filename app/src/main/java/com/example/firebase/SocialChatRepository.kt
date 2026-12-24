package com.example.firebase

import android.content.Context
import com.example.R
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.MetadataChanges
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.util.Locale
import kotlin.random.Random

class SocialChatRepository(
    private val context: Context,
    private val auth: FirebaseAuth = FirebaseAuth.getInstance()
) {
    private val firestore: FirebaseFirestore =
        FirebaseFirestore.getInstance(context.getString(R.string.firestore_database_id))

    private fun safeId(raw: String, fallback: String = "item"): String {
        val clean = raw.replace(Regex("[^a-zA-Z0-9_\\-]"), "_").trim('_')
        return clean.ifEmpty { fallback }.take(120)
    }

    private fun requireUser() =
        auth.currentUser ?: throw IllegalStateException("Sign in with Google to use DMXplay Chats.")

    fun deriveDefaultHandle(displayName: String?, email: String?, uid: String): String {
        val base = (displayName?.takeIf { it.isNotBlank() }
            ?: email?.substringBefore('@')
            ?: "viewer")
            .lowercase(Locale.ROOT)
            .replace(Regex("[^a-z0-9._]"), "")
            .take(18)
            .ifEmpty { "viewer" }
        val suffix = uid.replace(Regex("[^a-zA-Z0-9]"), "").lowercase(Locale.ROOT).take(4).ifEmpty { "dmx" }
        return ("${base}_$suffix").take(30)
    }

    suspend fun ensurePublicProfile(tierLabel: String = "FREE"): Result<PublicUserProfile> {
        return try {
            val user = requireUser()
            val ref = firestore.collection("publicProfiles").document(user.uid)
            val existing = try { ref.get().await() } catch (_: Exception) { null }
            val existingHandle = existing?.getString("handle")?.takeIf { it.length >= 3 }
            val handle = existingHandle ?: deriveDefaultHandle(user.displayName, user.email, user.uid)
            val displayName = (user.displayName?.takeIf { it.isNotBlank() }
                ?: user.email?.substringBefore('@')
                ?: "DMXplay Viewer").take(80)
            val safeTier = if (tierLabel in listOf("FREE", "PREMIUM", "LIFETIME")) tierLabel else "FREE"
            val payload = hashMapOf<String, Any?>(
                "uid" to user.uid,
                "handle" to handle,
                "displayName" to displayName,
                "photoUrl" to user.photoUrl?.toString()?.take(600)?.takeIf { it.isNotBlank() },
                "tierLabel" to safeTier,
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }
            ref.set(payload).await()
            Result.success(
                PublicUserProfile(
                    id = user.uid,
                    uid = user.uid,
                    handle = handle,
                    displayName = displayName,
                    photoUrl = payload["photoUrl"] as? String,
                    tierLabel = safeTier
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "publicProfiles")
            Result.failure(e)
        }
    }

    fun observePublicProfiles(): Flow<List<PublicUserProfile>> {
        if (auth.currentUser == null) return flowOf(emptyList())
        return firestore.collection("publicProfiles")
            .limit(80)
            .snapshots(MetadataChanges.EXCLUDE)
            .map { snap ->
                snap.documents.mapNotNull { doc ->
                    doc.toObject(PublicUserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        ?.copy(id = doc.id)
                }.sortedBy { it.displayName.lowercase(Locale.ROOT) }
            }
            .catch { error ->
                if (error is CancellationException) throw error
                handleFirestoreError(error, OperationType.LIST, "publicProfiles")
                emit(emptyList())
            }
    }

    fun observePublicRooms(): Flow<List<ChatRoomDoc>> {
        if (auth.currentUser == null) return flowOf(emptyList())
        return firestore.collection("chatRooms")
            .whereEqualTo("roomType", "PUBLIC")
            .limit(60)
            .snapshots(MetadataChanges.EXCLUDE)
            .map { snap ->
                snap.documents.mapNotNull { doc ->
                    doc.toObject(ChatRoomDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        ?.copy(id = doc.id)
                }.sortedByDescending { it.lastMessageAt?.toDate()?.time ?: 0L }
            }
            .catch { error ->
                if (error is CancellationException) throw error
                handleFirestoreError(error, OperationType.LIST, "chatRooms")
                emit(emptyList())
            }
    }

    fun observeMemberRooms(uid: String): Flow<List<ChatRoomDoc>> {
        if (uid.isBlank() || auth.currentUser == null) return flowOf(emptyList())
        return firestore.collection("chatRooms")
            .whereArrayContains("memberUids", uid)
            .limit(80)
            .snapshots(MetadataChanges.EXCLUDE)
            .map { snap ->
                snap.documents.mapNotNull { doc ->
                    doc.toObject(ChatRoomDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        ?.copy(id = doc.id)
                }.sortedByDescending { it.lastMessageAt?.toDate()?.time ?: 0L }
            }
            .catch { error ->
                if (error is CancellationException) throw error
                handleFirestoreError(error, OperationType.LIST, "chatRooms")
                emit(emptyList())
            }
    }

    fun observeMessages(room: ChatRoomDoc, uid: String): Flow<List<ChatMessageDoc>> {
        if (uid.isBlank() || auth.currentUser == null || room.id.isBlank()) return flowOf(emptyList())
        val base = firestore.collection("chatRooms").document(room.id).collection("messages")
        val query = if (room.roomType == "PUBLIC") {
            base.whereEqualTo("roomType", "PUBLIC")
        } else {
            base.whereArrayContains("memberUids", uid)
        }
        return query
            .limit(120)
            .snapshots(MetadataChanges.EXCLUDE)
            .map { snap ->
                snap.documents.mapNotNull { doc ->
                    doc.toObject(ChatMessageDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        ?.copy(id = doc.id)
                }.sortedBy { it.createdAt?.toDate()?.time ?: Long.MAX_VALUE }
            }
            .catch { error ->
                if (error is CancellationException) throw error
                handleFirestoreError(error, OperationType.LIST, "chatRooms/${room.id}/messages")
                emit(emptyList())
            }
    }

    fun observeMyAlerts(uid: String): Flow<List<ChatAlertDoc>> {
        if (uid.isBlank() || auth.currentUser == null) return flowOf(emptyList())
        return firestore.collection("users")
            .document(uid)
            .collection("chatAlerts")
            .limit(60)
            .snapshots(MetadataChanges.EXCLUDE)
            .map { snap ->
                snap.documents.mapNotNull { doc ->
                    doc.toObject(ChatAlertDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        ?.copy(id = doc.id)
                }.sortedByDescending { it.createdAt?.toDate()?.time ?: 0L }
            }
            .catch { error ->
                if (error is CancellationException) throw error
                handleFirestoreError(error, OperationType.LIST, "users/$uid/chatAlerts")
                emit(emptyList())
            }
    }

    suspend fun createRoom(
        roomType: String,
        name: String,
        description: String,
        iconEmoji: String,
        passphrase: String?,
        invitedMemberUids: List<String> = emptyList(),
        myProfile: PublicUserProfile? = null
    ): Result<ChatRoomDoc> {
        return try {
            val user = requireUser()
            val cleanType = if (roomType in listOf("PUBLIC", "GROUP", "DM")) roomType else "GROUP"
            val cleanName = name.trim().take(80).ifEmpty { "DMXplay Group" }
            val cleanDesc = description.trim().take(240).takeIf { it.isNotEmpty() }
            val roomRef = firestore.collection("chatRooms").document()
            val locked = !passphrase.isNullOrBlank()
            val keyBytes = if (locked) {
                SocialChatCrypto.derivePassphraseKey(passphrase!!, roomRef.id)
            } else {
                SocialChatCrypto.generateKey()
            }
            val fingerprint = SocialChatCrypto.fingerprint(keyBytes)
            val members = (listOf(user.uid) + invitedMemberUids).distinct().take(100)
            val inviteCode = if (cleanType == "GROUP") {
                val chars = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
                (1..6).map { chars[Random.nextInt(chars.length)] }.joinToString("")
            } else null

            val payload = hashMapOf<String, Any?>(
                "roomType" to cleanType,
                "name" to cleanName,
                "description" to cleanDesc,
                "iconEmoji" to iconEmoji.trim().take(16).ifEmpty { if (cleanType == "PUBLIC") "🎬" else "💬" },
                "ownerUid" to user.uid,
                "memberUids" to members,
                "inviteCode" to inviteCode,
                "passphraseLocked" to locked,
                "autoKeyB64" to if (locked) null else SocialChatCrypto.keyToBase64(keyBytes),
                "keyFingerprint" to fingerprint,
                "lastSenderName" to (myProfile?.displayName ?: user.displayName ?: "DMXplay Viewer").take(80),
                "lastPreview" to if (locked) "Encrypted room created" else "Room created — say hi!",
                "lastMessageAt" to FieldValue.serverTimestamp(),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }

            roomRef.set(payload).await()
            SocialChatCrypto.saveRoomKey(context, roomRef.id, keyBytes)

            // Notify invited members immediately
            val senderName = (myProfile?.displayName ?: user.displayName ?: "Someone").take(80)
            invitedMemberUids.filter { it != user.uid }.distinct().take(15).forEach { targetUid ->
                sendAlert(
                    targetUid = targetUid,
                    alertType = "GROUP_INVITE",
                    title = "Added to $cleanName",
                    preview = "$senderName added you to a ${if (locked) "locked " else ""}chat group.",
                    roomId = roomRef.id,
                    fromHandle = myProfile?.handle
                )
            }

            Result.success(
                ChatRoomDoc(
                    id = roomRef.id,
                    roomType = cleanType,
                    name = cleanName,
                    description = cleanDesc,
                    iconEmoji = payload["iconEmoji"] as? String,
                    ownerUid = user.uid,
                    memberUids = members,
                    inviteCode = inviteCode,
                    passphraseLocked = locked,
                    autoKeyB64 = payload["autoKeyB64"] as? String,
                    keyFingerprint = fingerprint,
                    lastSenderName = payload["lastSenderName"] as? String,
                    lastPreview = payload["lastPreview"] as? String
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "chatRooms")
            Result.failure(e)
        }
    }

    suspend fun createOrOpenDm(
        peer: PublicUserProfile,
        myProfile: PublicUserProfile?
    ): Result<ChatRoomDoc> {
        return try {
            val user = requireUser()
            if (peer.uid == user.uid) return Result.failure(IllegalArgumentException("Select another user to start a DM."))
            val sorted = listOf(user.uid, peer.uid).sorted()
            val dmId = safeId("dm_${sorted[0].take(16)}_${sorted[1].take(16)}")
            val ref = firestore.collection("chatRooms").document(dmId)
            val snap = try { ref.get().await() } catch (_: Exception) { null }
            if (snap != null && snap.exists()) {
                val existing = snap.toObject(ChatRoomDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    ?.copy(id = snap.id)
                if (existing != null) {
                    SocialChatCrypto.resolveRoomKey(context, existing)
                    return Result.success(existing)
                }
            }
            val keyBytes = SocialChatCrypto.generateKey()
            val fingerprint = SocialChatCrypto.fingerprint(keyBytes)
            val myName = (myProfile?.displayName ?: user.displayName ?: "Viewer").take(36)
            val dmName = "$myName & ${peer.displayName.take(36)}".take(80)
            val payload = hashMapOf<String, Any?>(
                "roomType" to "DM",
                "name" to dmName,
                "iconEmoji" to "🔒",
                "ownerUid" to user.uid,
                "memberUids" to sorted,
                "passphraseLocked" to false,
                "autoKeyB64" to SocialChatCrypto.keyToBase64(keyBytes),
                "keyFingerprint" to fingerprint,
                "lastSenderName" to myName,
                "lastPreview" to "Private encrypted DM started",
                "lastMessageAt" to FieldValue.serverTimestamp(),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }
            ref.set(payload).await()
            SocialChatCrypto.saveRoomKey(context, dmId, keyBytes)
            Result.success(
                ChatRoomDoc(
                    id = dmId,
                    roomType = "DM",
                    name = dmName,
                    iconEmoji = "🔒",
                    ownerUid = user.uid,
                    memberUids = sorted,
                    passphraseLocked = false,
                    autoKeyB64 = payload["autoKeyB64"] as? String,
                    keyFingerprint = fingerprint,
                    lastSenderName = myName,
                    lastPreview = "Private encrypted DM started"
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "chatRooms")
            Result.failure(e)
        }
    }

    suspend fun addMemberToGroup(room: ChatRoomDoc, peer: PublicUserProfile, myProfile: PublicUserProfile?): Result<Unit> {
        return try {
            val user = requireUser()
            if (room.roomType != "GROUP") return Result.failure(IllegalArgumentException("Only groups support adding members."))
            if (room.memberUids.contains(peer.uid)) return Result.success(Unit)
            val updated = (room.memberUids + peer.uid).distinct().take(100)
            firestore.collection("chatRooms").document(room.id)
                .update(
                    mapOf(
                        "memberUids" to updated,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            sendAlert(
                targetUid = peer.uid,
                alertType = "GROUP_INVITE",
                title = "Invited to ${room.name}",
                preview = "${myProfile?.displayName ?: user.displayName ?: "A friend"} added you to ${room.name}.",
                roomId = room.id,
                fromHandle = myProfile?.handle
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "chatRooms/${room.id}")
            Result.failure(e)
        }
    }

    suspend fun sendMessage(
        room: ChatRoomDoc,
        keyBytes: ByteArray,
        text: String,
        messageType: String = "TEXT",
        photoDataB64: String? = null,
        linkUrl: String? = null,
        linkLabel: String? = null,
        stickerId: String? = null,
        replyTo: DecryptedChatMessage? = null,
        myProfile: PublicUserProfile? = null,
        knownProfiles: List<PublicUserProfile> = emptyList()
    ): Result<String> {
        return try {
            val user = requireUser()
            val cleanText = text.trim().take(1600)
            val cleanUrl = SocialChatCrypto.sanitizeSafeUrl(linkUrl)
            val enc = SocialChatCrypto.encryptEnvelope(
                text = cleanText,
                keyBytes = keyBytes,
                photoDataB64 = photoDataB64,
                linkUrl = cleanUrl,
                linkLabel = linkLabel?.trim()?.take(80)
            )
            val mentioned = linkedSetOf<String>()
            mentioned.addAll(MentionParser.extractMentionedUserUids(cleanText))
            val rawHandles = MentionParser.extractRawHandles(cleanText)
            if (rawHandles.isNotEmpty()) {
                knownProfiles.forEach { p ->
                    if (p.handle.lowercase(Locale.ROOT) in rawHandles) mentioned.add(p.uid)
                }
            }
            val safeMentions = mentioned.filter { it.isNotBlank() }.take(10)
            val senderName = (myProfile?.displayName ?: user.displayName ?: "DMXplay Viewer").take(80)
            val senderHandle = (myProfile?.handle ?: deriveDefaultHandle(user.displayName, user.email, user.uid)).take(40)
            val roomRef = firestore.collection("chatRooms").document(room.id)
            val msgRef = roomRef.collection("messages").document()

            val msgMembers = if (room.roomType == "PUBLIC") emptyList() else room.memberUids.take(100)
            val msgPayload = hashMapOf<String, Any?>(
                "roomType" to room.roomType,
                "memberUids" to msgMembers,
                "senderUid" to user.uid,
                "senderName" to senderName,
                "senderHandle" to senderHandle,
                "senderPhoto" to (myProfile?.photoUrl ?: user.photoUrl?.toString())?.take(600)?.takeIf { it.isNotBlank() },
                "messageType" to messageType,
                "ciphertext" to enc.ciphertextBase64,
                "iv" to enc.ivBase64,
                "keyFingerprint" to enc.keyFingerprint,
                "encryptionMode" to if (room.passphraseLocked) "LOCKED_PBKDF2" else "AUTO_AES",
                "replyToId" to replyTo?.doc?.id?.take(128),
                "replyPreview" to replyTo?.let {
                    if (room.passphraseLocked) "Encrypted message"
                    else "${it.doc.senderName}: ${MentionParser.previewText(it.text, 60)}".take(120)
                },
                "mentionedUids" to safeMentions,
                "stickerId" to stickerId?.take(48),
                "createdAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }

            val lastPreview = when {
                room.passphraseLocked -> "🔒 Encrypted message"
                messageType == "PHOTO" -> "📷 Sent a photo"
                messageType == "STICKER" -> "${ChatStickers.byId(stickerId)?.emoji ?: "✨"} Sticker"
                messageType == "LINK" -> "🔗 Shared a link"
                else -> MentionParser.previewText(cleanText, 90).ifEmpty { "Sent a message" }
            }

            firestore.runBatch { batch ->
                batch.set(msgRef, msgPayload)
                batch.update(
                    roomRef,
                    mapOf(
                        "lastSenderName" to senderName,
                        "lastPreview" to lastPreview,
                        "lastMessageAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }.await()

            // Immediately fire alerts to @mentioned users, DM peer, or reply target
            val safePreview = if (room.passphraseLocked) "New encrypted message in ${room.name}" else lastPreview.take(150)
            safeMentions.filter { it != user.uid }.forEach { targetUid ->
                sendAlert(
                    targetUid = targetUid,
                    alertType = "MENTION",
                    title = "$senderName mentioned you",
                    preview = if (room.passphraseLocked) "In locked room ${room.name}" else "In ${room.name}: $safePreview".take(155),
                    roomId = room.id,
                    fromHandle = senderHandle
                )
            }
            replyTo?.doc?.senderUid?.takeIf { it != user.uid && it !in safeMentions }?.let { replyUid ->
                sendAlert(
                    targetUid = replyUid,
                    alertType = "REPLY",
                    title = "$senderName replied to you",
                    preview = safePreview,
                    roomId = room.id,
                    fromHandle = senderHandle
                )
            }
            if (room.roomType == "DM") {
                room.memberUids.filter { it != user.uid && it !in safeMentions && it != replyTo?.doc?.senderUid }.forEach { peerUid ->
                    sendAlert(
                        targetUid = peerUid,
                        alertType = "DM",
                        title = "New DM from $senderName",
                        preview = safePreview,
                        roomId = room.id,
                        fromHandle = senderHandle
                    )
                }
            }

            Result.success(msgRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "chatRooms/${room.id}/messages")
            Result.failure(e)
        }
    }

    fun observeMessageReactions(room: ChatRoomDoc, messageId: String, uid: String): Flow<List<ChatReactionDoc>> {
        if (uid.isBlank() || auth.currentUser == null) return flowOf(emptyList())
        val base = firestore.collection("chatRooms").document(room.id)
            .collection("messages").document(messageId).collection("reactions")
        val query = if (room.roomType == "PUBLIC") {
            base.whereEqualTo("roomType", "PUBLIC")
        } else {
            base.whereArrayContains("memberUids", uid)
        }
        return query.limit(40).snapshots(MetadataChanges.EXCLUDE)
            .map { snap ->
                snap.documents.mapNotNull {
                    it.toObject(ChatReactionDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        ?.copy(id = it.id)
                }
            }
            .catch { error ->
                if (error is CancellationException) throw error
                emit(emptyList())
            }
    }

    suspend fun setReaction(room: ChatRoomDoc, messageId: String, emoji: String): Result<Unit> {
        return try {
            val user = requireUser()
            val ref = firestore.collection("chatRooms").document(room.id)
                .collection("messages").document(messageId)
                .collection("reactions").document(user.uid)
            val existing = try { ref.get().await() } catch (_: Exception) { null }
            if (existing != null && existing.exists() && existing.getString("emoji") == emoji) {
                ref.delete().await()
            } else {
                val payload = mapOf(
                    "roomType" to room.roomType,
                    "memberUids" to (if (room.roomType == "PUBLIC") emptyList() else room.memberUids.take(100)),
                    "senderUid" to user.uid,
                    "emoji" to emoji.take(16),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                ref.set(payload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "chatRooms/${room.id}/messages/$messageId/reactions")
            Result.failure(e)
        }
    }

    suspend fun deleteMessage(roomId: String, messageId: String): Result<Unit> {
        return try {
            requireUser()
            firestore.collection("chatRooms").document(roomId)
                .collection("messages").document(messageId)
                .delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, "chatRooms/$roomId/messages/$messageId")
            Result.failure(e)
        }
    }

    suspend fun deleteRoom(roomId: String): Result<Unit> {
        return try {
            requireUser()
            firestore.collection("chatRooms").document(roomId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, "chatRooms/$roomId")
            Result.failure(e)
        }
    }

    suspend fun sendAlert(
        targetUid: String,
        alertType: String,
        title: String,
        preview: String,
        roomId: String? = null,
        subjectId: String? = null,
        fromHandle: String? = null
    ): Result<Unit> {
        return try {
            val user = requireUser()
            if (targetUid.isBlank() || targetUid == user.uid) return Result.success(Unit)
            val safeTarget = safeId(targetUid)
            val ref = firestore.collection("users").document(safeTarget).collection("chatAlerts").document()
            val payload = hashMapOf<String, Any?>(
                "fromUid" to user.uid,
                "fromName" to (user.displayName?.takeIf { it.isNotBlank() } ?: "DMXplay Viewer").take(80),
                "fromHandle" to fromHandle?.take(40),
                "alertType" to if (alertType in listOf("MENTION", "RATING_MENTION", "DM", "GROUP_INVITE", "REPLY")) alertType else "MENTION",
                "roomId" to roomId?.take(128),
                "subjectId" to subjectId?.take(128),
                "title" to title.trim().take(120).ifEmpty { "DMXplay Alert" },
                "preview" to preview.trim().take(160).ifEmpty { "Tap to view." },
                "readState" to false,
                "createdAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }
            ref.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "users/$targetUid/chatAlerts")
            Result.failure(e)
        }
    }

    suspend fun markAlertRead(alertId: String): Result<Unit> {
        return try {
            val user = requireUser()
            firestore.collection("users").document(user.uid)
                .collection("chatAlerts").document(alertId)
                .update("readState", true)
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "chatAlerts/$alertId")
            Result.failure(e)
        }
    }

    suspend fun markAllAlertsRead(alerts: List<ChatAlertDoc>): Result<Unit> {
        return try {
            val user = requireUser()
            val unread = alerts.filter { !it.readState && it.id.isNotBlank() }.take(50)
            if (unread.isEmpty()) return Result.success(Unit)
            firestore.runBatch { batch ->
                unread.forEach { alert ->
                    val ref = firestore.collection("users").document(user.uid)
                        .collection("chatAlerts").document(alert.id)
                    batch.update(ref, "readState", true)
                }
            }.await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "chatAlerts")
            Result.failure(e)
        }
    }

    suspend fun deleteAlert(alertId: String): Result<Unit> {
        return try {
            val user = requireUser()
            firestore.collection("users").document(user.uid)
                .collection("chatAlerts").document(alertId)
                .delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, "chatAlerts/$alertId")
            Result.failure(e)
        }
    }
}
