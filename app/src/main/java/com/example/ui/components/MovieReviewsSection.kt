package com.example.ui.components

import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Reply
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.firebase.*
import com.example.ui.theme.*
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Locale

private val StarGoldStart = Color(0xFFFFD54F)
private val StarGoldEnd = Color(0xFFFF9800)

@Composable
fun MovieReviewsSection(
    titleId: String,
    fallbackScoreLabel: String? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val repository = remember(context) { ReviewsRepository(context) }
    val currentUser by Firebase.auth.authStateFlow().collectAsStateWithLifecycle(
        initialValue = Firebase.auth.currentUser
    )

    val comments by remember(titleId, currentUser?.uid) {
        if (currentUser != null) {
            repository.observeComments(titleId)
        } else {
            kotlinx.coroutines.flow.flowOf(emptyList())
        }
    }.collectAsStateWithLifecycle(initialValue = emptyList())

    var selectedStars by remember { mutableIntStateOf(5) }
    var commentDraft by remember { mutableStateOf("") }
    var isSubmitting by remember { mutableStateOf(false) }
    var authError by remember { mutableStateOf<String?>(null) }

    val averageRating = remember(comments, fallbackScoreLabel) {
        if (comments.isNotEmpty()) {
            comments.map { it.rating }.average()
        } else {
            val raw = fallbackScoreLabel?.toDoubleOrNull() ?: 0.0
            if (raw > 5.0) (raw / 2.0).coerceIn(0.0, 5.0) else raw.coerceIn(0.0, 5.0)
        }
    }

    val distribution = remember(comments) {
        val total = comments.size.coerceAtLeast(1)
        (5 downTo 1).map { star ->
            star to (comments.count { it.rating == star }.toFloat() / total.toFloat())
        }
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(
            text = "Ratings & Reviews",
            color = TextPrimary,
            fontSize = 19.sp,
            fontWeight = FontWeight.Bold
        )

        // Play Store-style rating summary card
        Surface(
            shape = RoundedCornerShape(26.dp),
            color = ObsidianCard,
            border = BorderStroke(1.dp, BorderGlow.copy(alpha = 0.7f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 18.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(20.dp)
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = if (averageRating > 0.0) String.format(Locale.US, "%.1f", averageRating) else "—",
                        color = TextPrimary,
                        fontSize = 42.sp,
                        fontWeight = FontWeight.ExtraBold,
                        lineHeight = 44.sp
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    StarRatingDisplay(
                        rating = averageRating,
                        starSize = 15.dp
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = when {
                            comments.size == 1 -> "1 review"
                            comments.isNotEmpty() -> "${comments.size} reviews"
                            else -> "Audience score"
                        },
                        color = TextSecondary,
                        fontSize = 11.sp
                    )
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    distribution.forEach { (star, ratio) ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "$star",
                                color = TextSecondary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.width(12.dp)
                            )
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(8.dp)
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(SurfaceVariantDark)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxHeight()
                                        .fillMaxWidth(ratio.coerceIn(0f, 1f))
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(
                                            Brush.horizontalGradient(
                                                listOf(ElectricBlue, CyanAccent)
                                            )
                                        )
                                )
                            }
                        }
                    }
                }
            }
        }

        // Write a review / Google Sign-In card
        Surface(
            shape = RoundedCornerShape(26.dp),
            color = SapphireElevated.copy(alpha = 0.85f),
            border = BorderStroke(1.dp, BorderGlow.copy(alpha = 0.7f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (currentUser == null) {
                    Text(
                        text = "Rate this title",
                        color = TextPrimary,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Sign in with Google to leave a star rating, write a comment, and reply to other viewers.",
                        color = TextSecondary,
                        fontSize = 13.sp,
                        lineHeight = 18.sp
                    )
                    if (!authError.isNullOrBlank()) {
                        Text(authError!!, color = Color(0xFFFCA5A5), fontSize = 12.sp)
                    }
                    GoogleSignInButton(
                        onAuthSuccess = {
                            authError = null
                        },
                        onAuthError = { msg ->
                            authError = msg
                        }
                    )
                } else {
                    Text(
                        text = "Rate this title",
                        color = TextPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold
                    )
                    InteractiveStarPicker(
                        selectedStars = selectedStars,
                        onStarSelected = { selectedStars = it }
                    )
                    OutlinedTextField(
                        value = commentDraft,
                        onValueChange = { if (it.length <= 1000) commentDraft = it },
                        placeholder = { Text("Share what you liked (no spoilers)...") },
                        shape = RoundedCornerShape(18.dp),
                        minLines = 2,
                        maxLines = 4,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = CyanAccent,
                            unfocusedBorderColor = Color.White.copy(alpha = 0.14f),
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextPrimary,
                            focusedContainerColor = ObsidianDark,
                            unfocusedContainerColor = ObsidianDark
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("review_comment_input")
                    )
                    Button(
                        onClick = {
                            val text = commentDraft.trim()
                            if (text.isEmpty() || isSubmitting) return@Button
                            scope.launch {
                                isSubmitting = true
                                val res = repository.postComment(titleId, selectedStars, text)
                                isSubmitting = false
                                res.onSuccess {
                                    commentDraft = ""
                                    Toast.makeText(context, "Review posted", Toast.LENGTH_SHORT).show()
                                }.onFailure { err ->
                                    Toast.makeText(
                                        context,
                                        err.message ?: "Could not post review",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                            }
                        },
                        enabled = commentDraft.isNotBlank() && !isSubmitting,
                        shape = RoundedCornerShape(24.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = ElectricBlue),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("post_review_button")
                    ) {
                        if (isSubmitting) {
                            CircularProgressIndicator(
                                color = Color.White,
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp
                            )
                        } else {
                            Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Post Rating & Comment", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        // Most recent comments at the top
        if (currentUser != null && comments.isEmpty()) {
            Text(
                text = "No reviews yet. Be the first to rate this title!",
                color = TextSecondary,
                fontSize = 13.sp,
                modifier = Modifier.padding(horizontal = 4.dp)
            )
        }

        comments.forEach { comment ->
            ReviewCommentCard(
                titleId = titleId,
                comment = comment,
                currentUserUid = currentUser?.uid,
                repository = repository
            )
        }
    }
}

@Composable
private fun ReviewCommentCard(
    titleId: String,
    comment: ReviewComment,
    currentUserUid: String?,
    repository: ReviewsRepository
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var showReplies by remember { mutableStateOf(false) }
    var showReplyComposer by remember { mutableStateOf(false) }
    var replyText by remember { mutableStateOf("") }
    var isSendingReply by remember { mutableStateOf(false) }

    val replies by remember(titleId, comment.id, showReplies) {
        if (showReplies) {
            repository.observeReplies(titleId, comment.id)
        } else {
            kotlinx.coroutines.flow.flowOf(emptyList())
        }
    }.collectAsStateWithLifecycle(initialValue = emptyList())

    val dateLabel = remember(comment.createdAt) {
        val dt = comment.createdAt?.toDate() ?: return@remember "Just now"
        SimpleDateFormat("MMM d, yyyy", Locale.getDefault()).format(dt)
    }

    Surface(
        shape = RoundedCornerShape(24.dp),
        color = ObsidianCard,
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.07f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                ReviewerAvatar(name = comment.authorName, photoUrl = comment.authorPhoto, size = 38.dp)
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = comment.authorName.ifBlank { "Viewer" },
                        color = TextPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        StarRatingDisplay(rating = comment.rating.toDouble(), starSize = 13.dp)
                        Text(dateLabel, color = TextSecondary, fontSize = 11.sp)
                    }
                }
                if (currentUserUid != null && currentUserUid == comment.authorUid) {
                    IconButton(
                        onClick = {
                            scope.launch {
                                repository.deleteComment(titleId, comment.id)
                            }
                        }
                    ) {
                        Icon(
                            Icons.Filled.DeleteOutline,
                            contentDescription = "Delete comment",
                            tint = TextSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            Text(
                text = comment.text,
                color = TextPrimary.copy(alpha = 0.92f),
                fontSize = 14.sp,
                lineHeight = 20.sp
            )

            Row(
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(
                    onClick = {
                        showReplyComposer = !showReplyComposer
                        if (showReplyComposer) showReplies = true
                    },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Icon(
                        Icons.AutoMirrored.Filled.Reply,
                        contentDescription = "Reply",
                        tint = CyanAccent,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Reply", color = CyanAccent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }

                if (comment.replyCount > 0 || showReplies) {
                    TextButton(
                        onClick = { showReplies = !showReplies },
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text(
                            text = if (showReplies) "Hide replies" else "View ${comment.replyCount} ${if (comment.replyCount == 1) "reply" else "replies"}",
                            color = TextSecondary,
                            fontSize = 12.sp
                        )
                    }
                }
            }

            AnimatedVisibility(visible = showReplyComposer) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OutlinedTextField(
                        value = replyText,
                        onValueChange = { if (it.length <= 600) replyText = it },
                        placeholder = { Text("Write a reply...") },
                        singleLine = true,
                        shape = RoundedCornerShape(22.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = CyanAccent,
                            unfocusedBorderColor = Color.White.copy(alpha = 0.14f),
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextPrimary,
                            focusedContainerColor = ObsidianDark,
                            unfocusedContainerColor = ObsidianDark
                        ),
                        modifier = Modifier.weight(1f)
                    )
                    FilledIconButton(
                        onClick = {
                            val trimmed = replyText.trim()
                            if (trimmed.isEmpty() || isSendingReply) return@FilledIconButton
                            scope.launch {
                                isSendingReply = true
                                val res = repository.postReply(titleId, comment.id, trimmed)
                                isSendingReply = false
                                res.onSuccess {
                                    replyText = ""
                                    showReplyComposer = false
                                    showReplies = true
                                }.onFailure { err ->
                                    Toast.makeText(
                                        context,
                                        err.message ?: "Reply failed",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                            }
                        },
                        enabled = replyText.isNotBlank() && !isSendingReply,
                        colors = IconButtonDefaults.filledIconButtonColors(containerColor = ElectricBlue),
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send reply", tint = Color.White)
                    }
                }
            }

            AnimatedVisibility(visible = showReplies && replies.isNotEmpty()) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 18.dp, top = 4.dp)
                ) {
                    replies.forEach { reply ->
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = SapphireElevated.copy(alpha = 0.72f),
                            border = BorderStroke(1.dp, BorderGlow.copy(alpha = 0.5f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.Top
                            ) {
                                ReviewerAvatar(name = reply.authorName, photoUrl = reply.authorPhoto, size = 28.dp)
                                Spacer(modifier = Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = reply.authorName.ifBlank { "Viewer" },
                                        color = CyanAccent,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = reply.text,
                                        color = TextPrimary.copy(alpha = 0.9f),
                                        fontSize = 13.sp,
                                        lineHeight = 18.sp
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ReviewerAvatar(name: String, photoUrl: String?, size: Dp) {
    if (!photoUrl.isNullOrBlank()) {
        AsyncImage(
            model = photoUrl,
            contentDescription = name,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(size)
                .clip(CircleShape)
        )
    } else {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(size)
                .clip(CircleShape)
                .background(Brush.linearGradient(listOf(ElectricBlue, CyanAccent)))
        ) {
            Text(
                text = name.trim().firstOrNull()?.uppercase() ?: "D",
                color = Color.White,
                fontSize = (size.value * 0.42f).sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
fun StarRatingDisplay(
    rating: Double,
    starSize: Dp = 16.dp
) {
    Row(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
        for (i in 1..5) {
            val filled = rating >= i - 0.35
            Icon(
                imageVector = if (filled) Icons.Filled.Star else Icons.Outlined.StarOutline,
                contentDescription = null,
                tint = if (filled) StarGoldStart else TextSecondary.copy(alpha = 0.45f),
                modifier = Modifier.size(starSize)
            )
        }
    }
}

@Composable
fun InteractiveStarPicker(
    selectedStars: Int,
    onStarSelected: (Int) -> Unit
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth()
    ) {
        for (star in 1..5) {
            val isActive = star <= selectedStars
            val scale by animateFloatAsState(
                targetValue = if (isActive) 1.08f else 0.96f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessMedium
                ),
                label = "star_scale_$star"
            )
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(
                        if (isActive) Brush.radialGradient(
                            listOf(StarGoldStart.copy(alpha = 0.25f), Color.Transparent)
                        ) else Brush.radialGradient(listOf(Color.Transparent, Color.Transparent))
                    )
                    .clickable { onStarSelected(star) }
                    .testTag("star_picker_$star")
            ) {
                Icon(
                    imageVector = if (isActive) Icons.Filled.Star else Icons.Outlined.StarOutline,
                    contentDescription = "Rate $star stars",
                    tint = if (isActive) {
                        if (star == 5) StarGoldEnd else StarGoldStart
                    } else TextSecondary.copy(alpha = 0.55f),
                    modifier = Modifier
                        .size(32.dp)
                        .scale(scale)
                )
            }
        }
        Spacer(modifier = Modifier.weight(1f))
        Text(
            text = when (selectedStars) {
                5 -> "Masterpiece"
                4 -> "Great"
                3 -> "Good"
                2 -> "Okay"
                else -> "Skip"
            },
            color = StarGoldStart,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold
        )
    }
}
