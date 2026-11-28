package gopesh.percinel.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import gopesh.percinel.data.Entry
import gopesh.percinel.data.Insights
import gopesh.percinel.data.Tmdb
import kotlinx.coroutines.launch
import java.time.Month
import java.time.format.TextStyle
import java.util.Locale

/**
 * The year in review, told as a run of story-sized cards — swipe or tap through, share any one
 * straight to a status. Every card is drawn from local data; nothing is uploaded.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FilmYearScreen(
    years: List<Int>,
    yearOf: (Int) -> Insights.FilmYear,
    name: String,
    needsEnrich: Boolean,
    onEnrich: () -> Unit,
    onBack: () -> Unit,
    initialYear: Int? = null,
) {
    var year by remember { mutableStateOf(initialYear?.takeIf { it in years } ?: years.firstOrNull() ?: 0) }
    val fy = remember(year, yearOf) { yearOf(year) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text("Your $year in film", fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    titleContentColor = MaterialTheme.colorScheme.onBackground,
                    navigationIconContentColor = MaterialTheme.colorScheme.onBackground,
                ),
            )
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            if (years.size > 1) {
                Row(
                    Modifier.padding(start = 20.dp, end = 20.dp, bottom = 8.dp)
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    years.forEach { y ->
                        FilterChip(
                            selected = y == year,
                            onClick = { year = y },
                            label = { Text(y.toString()) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primary,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                            ),
                        )
                    }
                }
            }

            if (fy.isEmpty) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("Nothing logged in $year yet", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                return@Column
            }

            // A different year is a different story: start it fresh from its first card.
            key(year) { Story(fy, name, needsEnrich, onEnrich) }
        }
    }
}

private class Slide(val content: @Composable ColumnScope.() -> Unit)

@Composable
private fun ColumnScope.Story(fy: Insights.FilmYear, name: String, needsEnrich: Boolean, onEnrich: () -> Unit) {
    val slides = remember(fy, name) { slidesFor(fy, name) }
    val pager = rememberPagerState { slides.size }
    val scope = rememberCoroutineScope()
    // One capture layer per card; only the card on screen is ever shared.
    val layers: List<GraphicsLayer> = slides.map { rememberShareLayer() }

    // Story-style progress: one segment per card, filled up to the current one.
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp)
            .semantics { contentDescription = "Card ${pager.currentPage + 1} of ${slides.size}" },
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        slides.indices.forEach { i ->
            Box(
                Modifier.weight(1f).height(3.dp).background(
                    if (i <= pager.currentPage) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.outline,
                    RoundedCornerShape(2.dp),
                ),
            )
        }
    }

    BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
        // The largest 9:16 card that fits — the shape Instagram and WhatsApp statuses use.
        val cardH: Dp = minOf(maxHeight - 8.dp, (maxWidth - 40.dp) * 16f / 9f)
        val cardW: Dp = cardH * 9f / 16f
        HorizontalPager(
            state = pager,
            pageSpacing = 16.dp,
            modifier = Modifier.fillMaxSize().pointerInput(slides.size) {
                // Tap the right side for the next card, the left for the previous — like stories.
                detectTapGestures { pos ->
                    val target = if (pos.x > size.width / 2) pager.currentPage + 1 else pager.currentPage - 1
                    if (target in slides.indices) scope.launch { pager.animateScrollToPage(target) }
                }
            },
        ) { page ->
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Shareable(layers[page]) {
                    StoryCard(fy.year, name, Modifier.size(cardW, cardH), slides[page].content)
                }
            }
        }
    }

    Row(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ShareMenu(
            layer = layers[pager.currentPage],
            fileName = "percinel-${fy.year}-${pager.currentPage + 1}",
            caption = "My ${fy.year} in film — logged with percinel",
            chooserTitle = "Share this card",
        )
        Spacer(Modifier.weight(1f))
        if (needsEnrich) {
            // Hours, genres and people need a one-time lookup; say so rather than show gaps.
            TextButton(onClick = onEnrich) {
                Text("Fill in hours & genres", color = MaterialTheme.colorScheme.primary, fontSize = 13.sp)
            }
        } else {
            Text(
                "${pager.currentPage + 1} / ${slides.size}",
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(end = 8.dp),
            )
        }
    }
}

/** Only the cards there's something true to say on — a sparse year gets a short story. */
private fun slidesFor(fy: Insights.FilmYear, name: String): List<Slide> = buildList {
    add(Slide { Cover(fy, name) })
    add(Slide { Count(fy) })
    if (fy.minutes > 0) add(Slide { Time(fy) })
    if (fy.busiestMonth != null) add(Slide { Rhythm(fy) })
    if (fy.topGenres.isNotEmpty()) add(Slide { Genres(fy) })
    fy.best?.let { best -> add(Slide { Spotlight("Your top-rated", best, best.rating?.let { "${formatRating(it)} / 10" }) }) }
    // A name with one film is a coincidence, not a pattern — only repeat appearances count.
    if (fy.topDirectors.any { it.second > 1 } || fy.topActors.any { it.second > 1 }) add(Slide { People(fy) })
    fy.mostRewatched?.let { (film, times) ->
        add(Slide { Spotlight("You couldn't stop watching", film, "$times times this year") })
    }
    add(Slide { Summary(fy) })
}

// ---------------------------------------------------------------------------- the card

/** The shared frame: same size on screen and in the PNG, branded, so a card stands on its own. */
@Composable
private fun StoryCard(year: Int, name: String, modifier: Modifier, content: @Composable ColumnScope.() -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(20.dp),
        modifier = modifier,
    ) {
        Column(Modifier.fillMaxSize().padding(24.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Wordmark(fontSize = 15.sp)
                Spacer(Modifier.width(8.dp))
                Text(
                    if (name.isNotBlank()) "· $name · $year" else "· $year",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Column(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.Center, content = content)
        }
    }
}

@Composable
private fun Kicker(text: String) {
    Text(
        text.uppercase(),
        fontSize = 12.sp,
        letterSpacing = 1.2.sp,
        fontWeight = FontWeight.Medium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun Huge(text: String, size: Int = 64) {
    Text(
        text,
        fontSize = size.sp,
        lineHeight = (size * 1.05f).sp,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.primary,
        maxLines = 3,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(top = 10.dp),
    )
}

@Composable
private fun Line(text: String, top: Dp = 14.dp, muted: Boolean = true) {
    Text(
        text,
        fontSize = 17.sp,
        lineHeight = 23.sp,
        color = if (muted) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.padding(top = top),
    )
}

private fun plural(n: Int, one: String, many: String = "${one}s") = "$n ${if (n == 1) one else many}"

// ---------------------------------------------------------------------------- the slides

@Composable
private fun Cover(fy: Insights.FilmYear, name: String) {
    Kicker(if (name.isNotBlank()) "$name's year in film" else "Your year in film")
    Huge(fy.year.toString(), size = 96)
    Line("${plural(fy.films, "film")} · ${plural(fy.viewings, "watch", "watches")}", top = 8.dp)
    Line("Here's how it went.", top = 40.dp, muted = false)
}

@Composable
private fun Count(fy: Insights.FilmYear) {
    Kicker("You watched")
    Huge(fy.films.toString(), size = 96)
    Line(if (fy.films == 1) "film" else "films", top = 0.dp, muted = false)
    val parts = buildList {
        if (fy.movies > 0) add(plural(fy.movies, "movie"))
        if (fy.series > 0) add("${fy.series} series")
    }
    if (parts.isNotEmpty()) Line(parts.joinToString(" · "))
    if (fy.rewatches > 0) Line("plus ${plural(fy.rewatches, "rewatch", "rewatches")}", top = 4.dp)
    fy.first?.let { Line("It all started with ${it.title} on ${formatShortDay(it.watchedAt)}.", top = 28.dp) }
}

@Composable
private fun Time(fy: Insights.FilmYear) {
    Kicker("Time in front of the screen")
    Huge("${fy.hours}h", size = 96)
    val days = fy.hours / 24
    Line(
        when {
            days >= 2 -> "That's more than $days whole days."
            days == 1 -> "That's more than a whole day."
            else -> "${fy.minutes} minutes, one story at a time."
        },
    )
    if (fy.longestStreak > 1) Line("Longest run: ${fy.longestStreak} days in a row.", top = 6.dp)
}

@Composable
private fun Rhythm(fy: Insights.FilmYear) {
    val (busiest, count) = fy.busiestMonth ?: return
    Kicker("Your busiest month")
    Huge(Month.of(busiest).getDisplayName(TextStyle.FULL, Locale.getDefault()), size = 52)
    Line(plural(count, "watch", "watches"), top = 4.dp)
    MonthBars(fy.monthly, busiest, Modifier.padding(top = 28.dp))
}

/** Twelve bars, January to December, the busiest one in full ink. */
@Composable
private fun MonthBars(monthly: List<Int>, busiest: Int, modifier: Modifier = Modifier) {
    val max = (monthly.maxOrNull() ?: 0).coerceAtLeast(1)
    Row(
        modifier.fillMaxWidth().height(140.dp).semantics {
            contentDescription = "Watches per month: " + monthly.withIndex().joinToString(", ") { (i, n) ->
                "${Month.of(i + 1).getDisplayName(TextStyle.SHORT, Locale.getDefault())} $n"
            }
        },
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        monthly.forEachIndexed { i, n ->
            // The bar takes its share of the tallest month; a spacer above takes the rest.
            val share = (n.toFloat() / max).coerceIn(0.02f, 1f)
            Column(Modifier.weight(1f).fillMaxHeight()) {
                if (share < 1f) Spacer(Modifier.weight(1f - share))
                Box(
                    Modifier.fillMaxWidth()
                        .weight(share)
                        .background(
                            MaterialTheme.colorScheme.primary.copy(alpha = if (i + 1 == busiest) 1f else 0.35f),
                            RoundedCornerShape(3.dp),
                        ),
                )
                Text(
                    Month.of(i + 1).getDisplayName(TextStyle.NARROW, Locale.getDefault()),
                    fontSize = 10.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 4.dp),
                )
            }
        }
    }
}

@Composable
private fun Genres(fy: Insights.FilmYear) {
    val (top, n) = fy.topGenres.first()
    Kicker("You kept coming back to")
    Huge(top, size = 56)
    Line(plural(n, "film"), top = 4.dp)
    fy.topGenres.drop(1).take(3).forEachIndexed { i, (g, c) ->
        Line("${i + 2}.  $g · $c", top = if (i == 0) 28.dp else 6.dp, muted = false)
    }
}

@Composable
private fun Spotlight(kicker: String, film: Entry, detail: String?) {
    Kicker(kicker)
    // No poster (a manual or unmatched entry) → the title carries the card on its own.
    if (film.posterPath != null) {
        PosterImage(
            posterUrl = Tmdb.posterUrl(film.posterPath, "w500"),
            mediaType = film.mediaType,
            modifier = Modifier.padding(top = 16.dp).width(168.dp).height(252.dp),
        )
    }
    Text(
        film.title,
        fontSize = if (film.posterPath != null) 28.sp else 40.sp,
        lineHeight = if (film.posterPath != null) 32.sp else 44.sp,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onSurface,
        maxLines = 3,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(top = 18.dp),
    )
    if (detail != null) {
        Text(
            detail,
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(top = 6.dp),
        )
    }
}

@Composable
private fun People(fy: Insights.FilmYear) {
    Kicker("The people behind it")
    fy.topDirectors.firstOrNull()?.takeIf { it.second > 1 }?.let { (who, n) ->
        Line("Director you watched most", top = 20.dp)
        Huge(who, size = 34)
        Line(plural(n, "film"), top = 2.dp)
    }
    fy.topActors.firstOrNull()?.takeIf { it.second > 1 }?.let { (who, n) ->
        Line("On screen most", top = 28.dp)
        Huge(who, size = 34)
        Line(plural(n, "film"), top = 2.dp)
    }
}

/** Everything on one card — for sharing the whole year in a single image. */
@Composable
private fun Summary(fy: Insights.FilmYear) {
    Kicker("The whole year")
    Huge("${fy.year} in film", size = 36)
    Row(Modifier.padding(top = 22.dp)) {
        BigStat(fy.films.toString(), if (fy.films == 1) "film" else "films", Modifier.weight(1f))
        BigStat(if (fy.minutes > 0) "${fy.hours}h" else "—", "watched", Modifier.weight(1f))
        BigStat(fy.avgRating?.let { String.format(Locale.US, "%.1f", it) } ?: "—", "average", Modifier.weight(1f))
    }
    fy.topGenres.firstOrNull()?.let { (genre, count) -> CardLine("Most watched", "$genre · ${plural(count, "film")}") }
    fy.best?.let { b -> b.rating?.let { CardLine("Your best", "${b.title} · ${formatRating(it)}") } }
    fy.busiestMonth?.let { (month, count) ->
        val label = Month.of(month).getDisplayName(TextStyle.FULL, Locale.getDefault())
        CardLine("Busiest month", "$label · ${plural(count, "watch", "watches")}")
    }
    fy.topDirectors.firstOrNull()?.takeIf { it.second > 1 }?.let { (who, _) -> CardLine("Top director", who) }

    val extras = buildList {
        if (fy.movies > 0) add(plural(fy.movies, "movie"))
        if (fy.series > 0) add("${fy.series} series")
        if (fy.rewatches > 0) add(plural(fy.rewatches, "rewatch", "rewatches"))
        if (fy.longestStreak > 1) add("${fy.longestStreak}-day streak")
    }
    if (extras.isNotEmpty()) {
        Text(
            extras.joinToString("  ·  "),
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 18.dp),
        )
    }
}

@Composable
private fun BigStat(value: String, label: String, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(value, fontSize = 28.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
        Text(label, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun CardLine(label: String, value: String) {
    Column(Modifier.padding(top = 14.dp)) {
        Text(
            label.uppercase(),
            fontSize = 10.sp,
            letterSpacing = 0.8.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            value,
            fontSize = 15.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 2.dp),
        )
    }
}

private fun formatShortDay(millis: Long): String =
    java.time.Instant.ofEpochMilli(millis).atZone(java.time.ZoneId.systemDefault())
        .format(java.time.format.DateTimeFormatter.ofPattern("d MMMM", Locale.getDefault()))
