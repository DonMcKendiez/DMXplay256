package com.example.ui.screens.chat

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.firebase.ChatAlertDoc
import com.example.firebase.ChatMessageDoc
import com.example.firebase.ChatRoomDoc
import com.example.firebase.DecryptedChatMessage
import com.example.firebase.MentionCategory
import com.example.firebase.MentionSuggestion
import com.example.firebase.PublicUserProfile
import com.example.firebase.SocialChatCrypto
import com.example.firebase.SocialChatRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class ChatInboxFilter(val label: String) {
    ALL("All"),
    PUBLIC("Public"),
    GROUP("Groups"),
    DM("DMs"),
    ALERTS("Alerts")
}

class SocialChatsViewModel(
    private val appContext: Context,
    private val uid: String,
    private val tierLabel: String,
    private val repository: SocialChatRepository = SocialChatRepository(appContext)
) : ViewModel() {

    private val _myProfile = MutableStateFlow<PublicUserProfile?>(null)
    val myProfile: StateFlow<PublicUserProfile?> = _myProfile.asStateFlow()

    private val _publicProfiles = MutableStateFlow<List<PublicUserProfile>>(emptyList())
    val publicProfiles: StateFlow<List<PublicUserProfile>> = _publicProfiles.asStateFlow()

    private val _publicRooms = MutableStateFlow<List<ChatRoomDoc>>(emptyList())
    private val _memberRooms = MutableStateFlow<List<ChatRoomDoc>>(emptyList())

    val allRooms: StateFlow<List<ChatRoomDoc>> = combine(_publicRooms, _memberRooms) { pub, mem ->
        (mem + pub)
            .distinctBy { it.id }
            .sortedByDescending { it.lastMessageAt?.toDate()?.time ?: 0L }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _alerts = MutableStateFlow<List<ChatAlertDoc>>(emptyList())
    val alerts: StateFlow<List<ChatAlertDoc>> = _alerts.asStateFlow()

    val unreadAlertCount: StateFlow<Int> = _alerts
        .combine(_myProfile) { list, _ -> list.count { !it.readState } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    private val _activeFilter = MutableStateFlow(ChatInboxFilter.ALL)
    val activeFilter: StateFlow<ChatInboxFilter> = _activeFilter.asStateFlow()

    private val _activeRoom = MutableStateFlow<ChatRoomDoc?>(null)
    val activeRoom: StateFlow<ChatRoomDoc?> = _activeRoom.asStateFlow()

    private val _decryptedMessages = MutableStateFlow<List<DecryptedChatMessage>>(emptyList())
    val decryptedMessages: StateFlow<List<DecryptedChatMessage>> = _decryptedMessages.asStateFlow()

    private val _roomNeedsPassphrase = MutableStateFlow(false)
    val roomNeedsPassphrase: StateFlow<Boolean> = _roomNeedsPassphrase.asStateFlow()

    private val _replyTarget = MutableStateFlow<DecryptedChatMessage?>(null)
    val replyTarget: StateFlow<DecryptedChatMessage?> = _replyTarget.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    private val _isSending = MutableStateFlow(false)
    val isSending: StateFlow<Boolean> = _isSending.asStateFlow()

    private val activeRoomKeyCache = mutableMapOf<String, ByteArray>()
    private var messageListenerJob: Job? = null
    private var latestRawMessages: List<ChatMessageDoc> = emptyList()

    init {
        if (uid.isNotBlank()) {
            viewModelScope.launch {
                repository.ensurePublicProfile(tierLabel).onSuccess { profile ->
                    _myProfile.value = profile
                }
            }
            viewModelScope.launch {
                repository.observePublicProfiles().collect { _publicProfiles.value = it }
            }
            viewModelScope.launch {
                repository.observePublicRooms().collect { _publicRooms.value = it }
            }
            viewModelScope.launch {
                repository.observeMemberRooms(uid).collect { list ->
                    _memberRooms.value = list
                    _activeRoom.value?.let { cur ->
                        list.firstOrNull { it.id == cur.id }?.let { updated ->
                            _activeRoom.value = updated
                        }
                    }
                }
            }
            viewModelScope.launch {
                repository.observeMyAlerts(uid).collect { _alerts.value = it }
            }
        }
    }

    fun setFilter(filter: ChatInboxFilter) {
        _activeFilter.value = filter
    }

    fun clearStatus() {
        _statusMessage.value = null
    }

    fun setReplyTarget(msg: DecryptedChatMessage?) {
        _replyTarget.value = msg
    }

    fun openRoom(room: ChatRoomDoc) {
        _activeRoom.value = room
        _replyTarget.value = null
        val key = resolveAndCacheKey(room)
        _roomNeedsPassphrase.value = (room.passphraseLocked && key == null)
        messageListenerJob?.cancel()
        latestRawMessages = emptyList()
        _decryptedMessages.value = emptyList()

        messageListenerJob = viewModelScope.launch {
            repository.observeMessages(room, uid).collect { rawList ->
                latestRawMessages = rawList
                val activeKey = activeRoomKeyCache[room.id] ?: resolveAndCacheKey(room)
                _roomNeedsPassphrase.value = (room.passphraseLocked && activeKey == null)
                _decryptedMessages.value = rawList.map { doc ->
                    SocialChatCrypto.decryptToMessage(doc, activeKey)
                }
            }
        }
    }

    fun openRoomById(roomId: String) {
        allRooms.value.firstOrNull { it.id == roomId }?.let { openRoom(it) }
    }

    fun closeActiveRoom() {
        messageListenerJob?.cancel()
        messageListenerJob = null
        _activeRoom.value = null
        _replyTarget.value = null
        _decryptedMessages.value = emptyList()
        _roomNeedsPassphrase.value = false
    }

    private fun resolveAndCacheKey(room: ChatRoomDoc): ByteArray? {
        activeRoomKeyCache[room.id]?.let { cached ->
            if (room.keyFingerprint.isBlank() || SocialChatCrypto.fingerprint(cached) == room.keyFingerprint) {
                return cached
            }
        }
        val resolved = SocialChatCrypto.resolveRoomKey(appContext, room)
        if (resolved != null) {
            activeRoomKeyCache[room.id] = resolved
        }
        return resolved
    }

    fun unlockActiveRoom(passphrase: String) {
        val room = _activeRoom.value ?: return
        val clean = passphrase.trim()
        if (clean.length < 3) {
            _statusMessage.value = "Enter at least 3 characters for the room passphrase."
            return
        }
        viewModelScope.launch {
            try {
                val derived = SocialChatCrypto.derivePassphraseKey(clean, room.id)
                val fp = SocialChatCrypto.fingerprint(derived)
                if (room.keyFingerprint.isNotBlank() && fp != room.keyFingerprint) {
                    _statusMessage.value = "Passphrase does not match this room's encryption key."
                    return@launch
                }
                SocialChatCrypto.saveRoomKey(appContext, room.id, derived)
                activeRoomKeyCache[room.id] = derived
                _roomNeedsPassphrase.value = false
                _decryptedMessages.value = latestRawMessages.map {
                    SocialChatCrypto.decryptToMessage(it, derived)
                }
                _statusMessage.value = "Room unlocked securely on this device."
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _statusMessage.value = e.message ?: "Could not unlock room."
            }
        }
    }

    fun createRoom(
        roomType: String,
        name: String,
        description: String,
        iconEmoji: String,
        passphrase: String?,
        invitedMemberUids: List<String> = emptyList()
    ) {
        if (name.trim().isEmpty()) {
            _statusMessage.value = "Please enter a room or group name."
            return
        }
        viewModelScope.launch {
            repository.createRoom(
                roomType = roomType,
                name = name,
                description = description,
                iconEmoji = iconEmoji,
                passphrase = passphrase?.takeIf { it.isNotBlank() },
                invitedMemberUids = invitedMemberUids,
                myProfile = _myProfile.value
            ).onSuccess { room ->
                resolveAndCacheKey(room)
                _statusMessage.value = if (room.passphraseLocked) {
                    "Locked E2EE room '${room.name}' created!"
                } else {
                    "Created '${room.name}'!"
                }
                openRoom(room)
            }.onFailure { err ->
                _statusMessage.value = err.message ?: "Could not create room."
            }
        }
    }

    fun startDmWith(peer: PublicUserProfile) {
        viewModelScope.launch {
            repository.createOrOpenDm(peer, _myProfile.value)
                .onSuccess { dm ->
                    resolveAndCacheKey(dm)
                    openRoom(dm)
                }
                .onFailure { err ->
                    _statusMessage.value = err.message ?: "Could not open DM."
                }
        }
    }

    fun addMember(room: ChatRoomDoc, peer: PublicUserProfile) {
        viewModelScope.launch {
            repository.addMemberToGroup(room, peer, _myProfile.value)
                .onSuccess {
                    _statusMessage.value = "Added ${peer.displayName} to ${room.name}."
                }
                .onFailure { err ->
                    _statusMessage.value = err.message ?: "Could not add member."
                }
        }
    }

    fun sendText(text: String) {
        val room = _activeRoom.value ?: return
        val key = activeRoomKeyCache[room.id] ?: resolveAndCacheKey(room)
        if (key == null) {
            _roomNeedsPassphrase.value = true
            _statusMessage.value = "Unlock this room with its passphrase before sending."
            return
        }
        if (text.trim().isEmpty()) return
        val reply = _replyTarget.value
        _isSending.value = true
        viewModelScope.launch {
            repository.sendMessage(
                room = room,
                keyBytes = key,
                text = text,
                messageType = "TEXT",
                replyTo = reply,
                myProfile = _myProfile.value,
                knownProfiles = _publicProfiles.value
            ).onSuccess {
                _replyTarget.value = null
            }.onFailure { err ->
                _statusMessage.value = err.message ?: "Failed to send message."
            }
            _isSending.value = false
        }
    }

    fun sendSticker(stickerId: String, label: String) {
        val room = _activeRoom.value ?: return
        val key = activeRoomKeyCache[room.id] ?: resolveAndCacheKey(room) ?: run {
            _roomNeedsPassphrase.value = true
            return
        }
        viewModelScope.launch {
            repository.sendMessage(
                room = room,
                keyBytes = key,
                text = label,
                messageType = "STICKER",
                stickerId = stickerId,
                replyTo = _replyTarget.value,
                myProfile = _myProfile.value,
                knownProfiles = _publicProfiles.value
            ).onSuccess { _replyTarget.value = null }
                .onFailure { _statusMessage.value = it.message ?: "Failed to send sticker." }
        }
    }

    fun sendPhoto(uri: Uri, caption: String) {
        val room = _activeRoom.value ?: return
        val key = activeRoomKeyCache[room.id] ?: resolveAndCacheKey(room) ?: run {
            _roomNeedsPassphrase.value = true
            return
        }
        _isSending.value = true
        viewModelScope.launch {
            val b64 = SocialChatCrypto.compressPhotoToBase64(appContext, uri)
            if (b64.isNullOrBlank()) {
                _statusMessage.value = "Photo is too large or unsupported. Please try another image."
                _isSending.value = false
                return@launch
            }
            repository.sendMessage(
                room = room,
                keyBytes = key,
                text = caption.trim(),
                messageType = "PHOTO",
                photoDataB64 = b64,
                replyTo = _replyTarget.value,
                myProfile = _myProfile.value,
                knownProfiles = _publicProfiles.value
            ).onSuccess {
                _replyTarget.value = null
            }.onFailure { err ->
                _statusMessage.value = err.message ?: "Failed to upload photo."
            }
            _isSending.value = false
        }
    }

    fun sendLink(url: String, label: String, caption: String) {
        val room = _activeRoom.value ?: return
        val key = activeRoomKeyCache[room.id] ?: resolveAndCacheKey(room) ?: run {
            _roomNeedsPassphrase.value = true
            return
        }
        val cleanUrl = SocialChatCrypto.sanitizeSafeUrl(url)
        if (cleanUrl == null) {
            _statusMessage.value = "Enter a valid http:// or https:// media link."
            return
        }
        viewModelScope.launch {
            repository.sendMessage(
                room = room,
                keyBytes = key,
                text = caption.trim().ifEmpty { label.ifBlank { cleanUrl } },
                messageType = "LINK",
                linkUrl = cleanUrl,
                linkLabel = label.trim().ifEmpty { cleanUrl.removePrefix("https://").removePrefix("http://").take(42) },
                replyTo = _replyTarget.value,
                myProfile = _myProfile.value,
                knownProfiles = _publicProfiles.value
            ).onSuccess { _replyTarget.value = null }
                .onFailure { _statusMessage.value = it.message ?: "Failed to share link." }
        }
    }

    fun toggleReaction(messageId: String, emoji: String) {
        val room = _activeRoom.value ?: return
        viewModelScope.launch {
            repository.setReaction(room, messageId, emoji)
        }
    }

    fun observeReactions(messageId: String) =
        _activeRoom.value?.let { room -> repository.observeMessageReactions(room, messageId, uid) }

    fun deleteMessage(messageId: String) {
        val room = _activeRoom.value ?: return
        viewModelScope.launch {
            repository.deleteMessage(room.id, messageId)
                .onFailure { _statusMessage.value = it.message ?: "Could not delete message." }
        }
    }

    fun deleteRoom(roomId: String) {
        viewModelScope.launch {
            repository.deleteRoom(roomId).onSuccess {
                if (_activeRoom.value?.id == roomId) closeActiveRoom()
                _statusMessage.value = "Chat room removed."
            }.onFailure { _statusMessage.value = it.message ?: "Could not delete room." }
        }
    }

    fun markAlertRead(alertId: String) {
        viewModelScope.launch { repository.markAlertRead(alertId) }
    }

    fun markAllAlertsRead() {
        viewModelScope.launch { repository.markAllAlertsRead(_alerts.value) }
    }

    fun deleteAlert(alertId: String) {
        viewModelScope.launch { repository.deleteAlert(alertId) }
    }

    fun resolveDisplayNameForRoom(room: ChatRoomDoc): String {
        if (room.roomType != "DM") return room.name
        val peerUid = room.memberUids.firstOrNull { it != uid }
        val peer = _publicProfiles.value.firstOrNull { it.uid == peerUid }
        return peer?.displayName ?: room.name
    }

    fun buildMentionSuggestions(
        query: String,
        selectedCategory: MentionCategory?,
        catalogSuggestions: List<MentionSuggestion>
    ): List<MentionSuggestion> {
        val q = query.trim().lowercase()
        val users = _publicProfiles.value
            .filter { it.uid != uid }
            .map {
                MentionSuggestion(
                    category = MentionCategory.USER,
                    targetId = it.uid,
                    displayTitle = it.handle,
                    subtitle = "${it.displayName} • ${it.tierLabel}"
                )
            }
        val combined = users + catalogSuggestions
        return combined
            .filter { item ->
                (selectedCategory == null || item.category == selectedCategory) &&
                    (q.isEmpty() ||
                        item.displayTitle.lowercase().contains(q) ||
                        item.subtitle.lowercase().contains(q) ||
                        item.category.label.lowercase().contains(q))
            }
            .take(18)
    }

    override fun onCleared() {
        super.onCleared()
        messageListenerJob?.cancel()
        activeRoomKeyCache.clear()
    }
}
