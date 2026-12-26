package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.data.model.CategorySection
import com.example.data.model.MovieSubject
import com.example.ui.theme.*

data class TrendingPerson(
    val name: String,
    val subtitle: String,
    val imageUrl: String = "",
    val accentHex: Long = 0xFF38BDF8
)

object DiscoveryCatalog {
    val TRENDING_ACTORS = listOf(
        TrendingPerson("Denzel Washington", "Hollywood", accentHex = 0xFF38BDF8),
        TrendingPerson("Zendaya", "Drama • Sci-Fi", accentHex = 0xFF818CF8),
        TrendingPerson("Funke Akindele", "Nollywood", accentHex = 0xFF34D399),
        TrendingPerson("Idris Elba", "Action • UK", accentHex = 0xFF60A5FA),
        TrendingPerson("Lupita Nyong'o", "Global • Sci-Fi", accentHex = 0xFFA78BFA),
        TrendingPerson("Ramsey Nouah", "Nollywood", accentHex = 0xFF2DD4BF),
        TrendingPerson("Michael B. Jordan", "Action • Drama", accentHex = 0xFFF59E0B),
        TrendingPerson("Viola Davis", "Award Winner", accentHex = 0xFFF472B6),
        TrendingPerson("Genevieve Nnaji", "Nollywood", accentHex = 0xFF38BDF8),
        TrendingPerson("Pedro Pascal", "Series • Action", accentHex = 0xFFFB923C),
        TrendingPerson("Tom Cruise", "Blockbuster", accentHex = 0xFF60A5FA),
        TrendingPerson("Keanu Reeves", "Action • Sci-Fi", accentHex = 0xFF22D3EE)
    )

    val TRENDING_ARTISTS = listOf(
        TrendingPerson("Burna Boy", "Afro-Fusion", accentHex = 0xFF34D399),
        TrendingPerson("Wizkid", "Afrobeats", accentHex = 0xFF38BDF8),
        TrendingPerson("Tems", "Alt-R&B", accentHex = 0xFFA78BFA),
        TrendingPerson("Rema", "Afrorave", accentHex = 0xFFF472B6),
        TrendingPerson("Ayra Starr", "Afropop", accentHex = 0xFF60A5FA),
        TrendingPerson("Davido", "Afrobeats", accentHex = 0xFFF59E0B),
        TrendingPerson("Asake", "Amapiano", accentHex = 0xFF2DD4BF),
        TrendingPerson("The Weeknd", "Synth-Pop", accentHex = 0xFF818CF8),
        TrendingPerson("SZA", "R&B • Soul", accentHex = 0xFFFB7185),
        TrendingPerson("Kendrick Lamar", "Hip-Hop", accentHex = 0xFF22D3EE),
        TrendingPerson("Drake", "Hip-Hop • R&B", accentHex = 0xFF60A5FA),
        TrendingPerson("Central Cee", "UK Drill", accentHex = 0xFF38BDF8)
    )

    val ALL_MOVIE_GENRES = listOf(
        "Action", "Adventure", "Animation", "Biography", "Comedy", "Crime",
        "Documentary", "Drama", "Family", "Fantasy", "History", "Horror",
        "Kids", "Music", "Mystery", "Nollywood", "Romance", "Sci-Fi",
        "Sports", "Thriller", "War", "Western"
    )

    val KID_SAFE_GENRES = listOf(
        "Family", "Animation", "Kids", "Adventure", "Comedy", "Fantasy", "Music", "Documentary", "Sports"
    )

    val MOOD_CHIPS = listOf(
        "Feel-Good", "Weekend Binge", "Mind-Bending", "Adrenaline Rush",
        "Heartwarming", "Epic Adventure", "Laugh Out Loud", "Late Night Chill"
    )

    val KID_SAFE_MOODS = listOf(
        "Feel-Good", "Heartwarming", "Epic Adventure", "Laugh Out Loud", "Bedtime Stories", "Science & Wonder"
    )

    val DECADE_CHIPS = listOf("2020s", "2010s", "2000s", "1990s", "Classics")

    val REGIONAL_CHIPS = listOf(
        "Nollywood", "Hollywood", "K-Drama", "Bollywood", "Anime", "UK Cinema", "African Series", "Latin Hits"
    )

    val MUSIC_GENRE_MOODS = listOf(
        "Afrobeats", "Amapiano", "Hip-Hop", "R&B", "Gospel", "Pop",
        "Afro-Fusion", "Highlife", "Drill", "Workout", "Chill Vibes", "Focus",
        "Party", "Throwback 2000s", "90s Classics", "Love Songs"
    )
}

object KidModeFilter {
    private val BLOCKED_GENRE_KEYWORDS = listOf(
        "horror", "thriller", "crime", "erotic", "adult", "slasher", "gore",
        "mystery", "war", "noir", "18+", "nc-17", "tv-ma", "r-rated", "mature"
    )
    private val BLOCKED_TITLE_KEYWORDS = listOf(
        "18+", "xxx", "erotic", "deadpool", "saw ", "conjuring", "exorcist",
        "scream", "insidious", "sinister", "terrifier", "john wick", "purge", "halloween"
    )
    private val SAFE_GENRE_KEYWORDS = listOf(
        "family", "kid", "kids", "animation", "cartoon", "anime", "adventure", "fantasy", "comedy"
    )

    fun isKidFriendly(movie: MovieSubject): Boolean {
        val rating = (movie.rating ?: "").uppercase()
        val combinedText = buildString {
            append(movie.name)
            append(' ')
            append(movie.description)
            append(' ')
            append(movie.genres.joinToString(" "))
        }.lowercase()

        if (BLOCKED_TITLE_KEYWORDS.any { combinedText.contains(it) }) return false
        if (movie.genres.any { g -> BLOCKED_GENRE_KEYWORDS.any { g.lowercase().contains(it) } }) return false
        if (rating.contains("TV-MA") || rating.contains("NC-17") || rating == "R" || rating.contains("18+")) return false

        // Keep explicitly safe items or general-audience items with no blocked markers
        return movie.genres.isEmpty() ||
            movie.genres.any { g -> SAFE_GENRE_KEYWORDS.any { g.lowercase().contains(it) } } ||
            !BLOCKED_GENRE_KEYWORDS.any { combinedText.contains(it) }
    }

    fun filterMovies(movies: List<MovieSubject>, isKidMode: Boolean): List<MovieSubject> {
        if (!isKidMode) return movies
        return movies.filter { isKidFriendly(it) }
    }

    fun filterSections(sections: List<CategorySection>, isKidMode: Boolean): List<CategorySection> {
        if (!isKidMode) return sections
        return sections.mapNotNull { sec ->
            val t = sec.title.lowercase()
            if (BLOCKED_GENRE_KEYWORDS.any { t.contains(it) }) return@mapNotNull null
            val safeItems = sec.items.filter { isKidFriendly(it) }
            if (safeItems.isEmpty()) null else sec.copy(items = safeItems)
        }
    }

    fun movieGenres(isKidMode: Boolean): List<String> =
        if (isKidMode) DiscoveryCatalog.KID_SAFE_GENRES else DiscoveryCatalog.ALL_MOVIE_GENRES

    fun moods(isKidMode: Boolean): List<String> =
        if (isKidMode) DiscoveryCatalog.KID_SAFE_MOODS else DiscoveryCatalog.MOOD_CHIPS
}

@Composable
fun TrendingPeopleRow(
    title: String,
    items: List<TrendingPerson>,
    isMusic: Boolean = false,
    testTagPrefix: String,
    onSelectPerson: (TrendingPerson) -> Unit,
    modifier: Modifier = Modifier
) {
    if (items.isEmpty()) return
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 18.dp, bottom = 6.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = if (isMusic) Icons.Filled.MusicNote else Icons.Filled.Movie,
                    contentDescription = null,
                    tint = CyanAccent,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = title,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary
                )
            }
            Icon(
                imageVector = Icons.Filled.ChevronRight,
                contentDescription = null,
                tint = TextSecondary,
                modifier = Modifier.size(18.dp)
            )
        }

        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            items(items, key = { it.name }) { person ->
                val accent = Color(person.accentHex)
                val initials = person.name
                    .split(" ")
                    .filter { it.isNotBlank() }
                    .take(2)
                    .joinToString("") { it.first().uppercaseChar().toString() }

                Column(
                    modifier = Modifier
                        .width(86.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .clickable { onSelectPerson(person) }
                        .padding(vertical = 4.dp)
                        .testTag("${testTagPrefix}_${person.name.lowercase().replace(" ", "_")}"),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        modifier = Modifier
                            .size(72.dp)
                            .clip(CircleShape)
                            .border(
                                width = 2.dp,
                                brush = Brush.linearGradient(listOf(accent, CyanAccent.copy(alpha = 0.5f))),
                                shape = CircleShape
                            )
                            .padding(3.dp)
                            .clip(CircleShape)
                            .background(
                                Brush.linearGradient(
                                    listOf(accent.copy(alpha = 0.36f), ObsidianCard, SapphireElevated)
                                )
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        if (person.imageUrl.isNotBlank()) {
                            AsyncImage(
                                model = person.imageUrl,
                                contentDescription = person.name,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clip(CircleShape)
                            )
                        } else {
                            Text(
                                text = initials,
                                color = Color.White,
                                fontSize = 20.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = person.name,
                        color = TextPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = person.subtitle,
                        color = TextSecondary,
                        fontSize = 10.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
    }
}

@Composable
fun DiscoveryFilterRail(
    title: String,
    chips: List<String>,
    selectedChip: String? = null,
    testTagPrefix: String,
    onSelectChip: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    if (chips.isEmpty()) return
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 12.dp)
    ) {
        Text(
            text = title,
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold,
            color = TextPrimary,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(chips, key = { it }) { chip ->
                val isSelected = selectedChip.equals(chip, ignoreCase = true)
                Surface(
                    onClick = { onSelectChip(chip) },
                    shape = RoundedCornerShape(999.dp),
                    color = if (isSelected) ElectricBlue.copy(alpha = 0.28f) else ObsidianCard,
                    border = BorderStroke(
                        width = 1.dp,
                        color = if (isSelected) CyanAccent else BorderGlow.copy(alpha = 0.55f)
                    ),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("${testTagPrefix}_${chip.lowercase().replace(" ", "_")}")
                ) {
                    Box(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = chip,
                            color = if (isSelected) CyanAccent else TextPrimary,
                            fontSize = 12.5.sp,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                        )
                    }
                }
            }
        }
    }
}
