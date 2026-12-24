package com.example.firebase

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

@Keep
@IgnoreExtraProperties
data class PublicUserProfile(
    @DocumentId val id: String = "",
    val uid: String = "",
    val handle: String = "",
    val displayName: String = "",
    val photoUrl: String? = null,
    val tierLabel: String = "FREE",
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ChatRoomDoc(
    @DocumentId val id: String = "",
    val roomType: String = "PUBLIC", // PUBLIC | GROUP | DM
    val name: String = "",
    val description: String? = null,
    val iconEmoji: String? = null,
    val ownerUid: String = "",
    val memberUids: List<String> = emptyList(),
    val inviteCode: String? = null,
    val passphraseLocked: Boolean = false,
    val autoKeyB64: String? = null,
    val keyFingerprint: String = "",
    val lastSenderName: String? = null,
    val lastPreview: String? = null,
    @ServerTimestamp val lastMessageAt: Timestamp? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ChatMessageDoc(
    @DocumentId val id: String = "",
    val roomType: String = "PUBLIC",
    val memberUids: List<String> = emptyList(),
    val senderUid: String = "",
    val senderName: String = "",
    val senderHandle: String = "",
    val senderPhoto: String? = null,
    val messageType: String = "TEXT", // TEXT | PHOTO | STICKER | LINK
    val ciphertext: String = "",
    val iv: String = "",
    val keyFingerprint: String = "",
    val encryptionMode: String = "AUTO_AES", // AUTO_AES | LOCKED_PBKDF2
    val replyToId: String? = null,
    val replyPreview: String? = null,
    val mentionedUids: List<String> = emptyList(),
    val stickerId: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ChatReactionDoc(
    @DocumentId val id: String = "",
    val roomType: String = "PUBLIC",
    val memberUids: List<String> = emptyList(),
    val senderUid: String = "",
    val emoji: String = "",
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ChatAlertDoc(
    @DocumentId val id: String = "",
    val fromUid: String = "",
    val fromName: String = "",
    val fromHandle: String? = null,
    val alertType: String = "MENTION", // MENTION | RATING_MENTION | DM | GROUP_INVITE | REPLY
    val roomId: String? = null,
    val subjectId: String? = null,
    val title: String = "",
    val preview: String = "",
    val readState: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null
)

data class DecryptedChatMessage(
    val doc: ChatMessageDoc,
    val text: String,
    val photoDataB64: String? = null,
    val linkUrl: String? = null,
    val linkLabel: String? = null,
    val decryptedOk: Boolean = true
)

data class ChatSticker(
    val id: String,
    val emoji: String,
    val label: String
)

object ChatStickers {
    val quickReactions = listOf("❤️", "🔥", "😂", "😮", "👍", "🎬")
    val all = listOf(
        ChatSticker("popcorn", "🍿", "Popcorn Time"),
        ChatSticker("fire", "🔥", "Pure Fire"),
        ChatSticker("heart", "💖", "Loved It"),
        ChatSticker("mindblown", "🤯", "Plot Twist"),
        ChatSticker("laugh", "😂", "So Funny"),
        ChatSticker("clap", "👏", "Masterpiece"),
        ChatSticker("anime", "⚡", "Anime Hype"),
        ChatSticker("music", "🎧", "Vibe Check"),
        ChatSticker("livetv", "📺", "Live Now"),
        ChatSticker("trophy", "🏆", "5 Stars")
    )

    fun byId(id: String?): ChatSticker? = all.firstOrNull { it.id == id }
}

enum class MentionCategory(val key: String, val label: String) {
    USER("user", "User"),
    MOVIE("movie", "Movie"),
    SERIES("series", "Series"),
    ANIME("anime", "Anime"),
    IPTV("iptv", "Live TV"),
    MUSIC("music", "Music"),
    RATING("rating", "Rating");

    companion object {
        fun fromKey(key: String): MentionCategory =
            entries.firstOrNull { it.key.equals(key, ignoreCase = true) } ?: MOVIE
    }
}

data class MentionSuggestion(
    val category: MentionCategory,
    val targetId: String,
    val displayTitle: String,
    val subtitle: String,
    val extraUrl: String = ""
) {
    fun toToken(): String {
        val safeTitle = displayTitle.replace("]", "").replace(":", " ").trim().take(60)
        return "@[${category.key}:$targetId:$safeTitle]"
    }
}

sealed class MessageSegment {
    data class Plain(val text: String) : MessageSegment()
    data class Mention(
        val category: MentionCategory,
        val targetId: String,
        val label: String
    ) : MessageSegment()
}

object MentionParser {
    // Matches @[category:id:Label] tokens cleanly across Android and Web
    private val TOKEN_REGEX = Regex("@\\[(user|movie|series|anime|iptv|music|rating):([^:\\]]+):([^\\]]+)\\]")
    private val HANDLE_REGEX = Regex("@([a-z0-9_.]{3,32})")

    fun parseSegments(input: String): List<MessageSegment> {
        if (input.isEmpty()) return emptyList()
        val result = mutableListOf<MessageSegment>()
        var cursor = 0
        for (match in TOKEN_REGEX.findAll(input)) {
            if (match.range.first > cursor) {
                result += MessageSegment.Plain(input.substring(cursor, match.range.first))
            }
            val cat = MentionCategory.fromKey(match.groupValues[1])
            val id = match.groupValues[2].trim()
            val label = match.groupValues[3].trim()
            result += MessageSegment.Mention(cat, id, label)
            cursor = match.range.last + 1
        }
        if (cursor < input.length) {
            result += MessageSegment.Plain(input.substring(cursor))
        }
        return result
    }

    fun extractMentionedUserUids(input: String): List<String> {
        val out = linkedSetOf<String>()
        for (match in TOKEN_REGEX.findAll(input)) {
            if (match.groupValues[1].equals("user", ignoreCase = true)) {
                val uid = match.groupValues[2].trim()
                if (uid.isNotEmpty()) out += uid
            }
        }
        return out.take(10)
    }

    fun extractRawHandles(input: String): Set<String> {
        val cleaned = input.replace(TOKEN_REGEX, " ").lowercase()
        return HANDLE_REGEX.findAll(cleaned).map { it.groupValues[1] }.toSet()
    }

    fun previewText(input: String, maxLen: Int = 96): String {
        val readable = TOKEN_REGEX.replace(input) { m -> "@${m.groupValues[3].trim()}" }
        return readable.replace(Regex("\\s+"), " ").trim().take(maxLen)
    }

    fun activeQueryAtCursor(text: String): String? {
        val atIdx = text.lastIndexOf('@')
        if (atIdx < 0) return null
        if (atIdx > 0 && !text[atIdx - 1].isWhitespace()) return null
        val tail = text.substring(atIdx + 1)
        if (tail.contains('[') || tail.contains(']') || tail.contains('\n')) return null
        if (tail.length > 28) return null
        return tail
    }

    fun replaceActiveQuery(text: String, token: String): String {
        val atIdx = text.lastIndexOf('@')
        if (atIdx < 0) return "$text $token "
        return text.substring(0, atIdx) + "$token "
    }
}
