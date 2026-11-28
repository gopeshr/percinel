package gopesh.percinel.ui

import gopesh.percinel.data.Entry
import gopesh.percinel.data.Insights
import gopesh.percinel.data.Meta
import gopesh.percinel.data.Tmdb
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.Instant
import java.time.ZoneId
import java.util.Locale

/** The list a stat card drills into. */
enum class StatFilter { ALL, BY_RATING, MOVIES, SERIES, THIS_YEAR, RATED_9, UNRATED }

private fun currentYear() = Instant.now().atZone(ZoneId.systemDefault()).year

fun statTitle(f: StatFilter): String = when (f) {
    StatFilter.ALL -> "All watches"
    StatFilter.BY_RATING -> "Best to worst"
    StatFilter.MOVIES -> "Movies"
    StatFilter.SERIES -> "Series"
    StatFilter.THIS_YEAR -> "Watched in ${currentYear()}"
    StatFilter.RATED_9 -> "Rated 9 and up"
    StatFilter.UNRATED -> "Not rated yet"
}

/** Collapse viewings to one row per film (latest watch), so rewatches don't double-count in stats. */
fun latestPerFilm(entries: List<Entry>): List<Entry> =
    entries
        .groupBy { e -> if (e.tmdbId != 0L) "t:${e.mediaType}:${e.tmdbId}" else "m:${e.id}" }
        .mapNotNull { (_, viewings) -> viewings.maxByOrNull { it.watchedAt } }

fun statEntries(f: StatFilter, all: List<Entry>): List<Entry> {
    val zone = ZoneId.systemDefault()
    return when (f) {
        StatFilter.ALL -> all.sortedByDescending { it.watchedAt }
        StatFilter.BY_RATING -> all.sortedByDescending { it.rating }
        StatFilter.MOVIES -> all.filter { it.mediaType == "movie" }.sortedByDescending { it.watchedAt }
        StatFilter.SERIES -> all.filter { it.mediaType == "tv" }.sortedByDescending { it.watchedAt }
        StatFilter.THIS_YEAR ->
            all.filter { Instant.ofEpochMilli(it.watchedAt).atZone(zone).year == currentYear() }
                .sortedByDescending { it.watchedAt }
        StatFilter.RATED_9 -> all.filter { (it.rating ?: 0.0) >= 9.0 }.sortedByDescending { it.rating }
        StatFilter.UNRATED -> all.filter { it.rating == null }.sortedByDescending { it.watchedAt }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StatsScreen(
    entries: List<Entry>?,
    onMenu: () -> Unit,
    onOpenList: (StatFilter) -> Unit,
    onOpenEntry: (Long) -> Unit,
    /** Every viewing (not collapsed per film) — the heatmap counts sittings, not titles. */
    viewings: List<Entry> = emptyList(),
    meta: Map<String, Meta> = emptyMap(),
    pendingEnrich: Int = 0,
    enrichProgress: Pair<Int, Int>? = null,
    onEnrich: () -> Unit = {},
    onFilmYear: () -> Unit = {},
    onPosterWall: () -> Unit = {},
) {
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text("Stats", fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onMenu) {
                        Icon(Icons.Default.Menu, contentDescription = "Menu")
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
        val list = entries
        if (list == null) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                Text("Loading…", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            return@Scaffold
        }
        if (list.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                Text("Watch something first", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            return@Scaffold
        }

        val movies = list.count { it.mediaType == "movie" }
        val series = list.count { it.mediaType == "tv" }
        val rated = list.filter { it.rating != null }
        val unrated = list.size - rated.size
        val avg = rated.mapNotNull { it.rating }.takeIf { it.isNotEmpty() }?.average()
        val thisYear = currentYear()
        val zone = ZoneId.systemDefault()
        val thisYearCount = list.count { Instant.ofEpochMilli(it.watchedAt).atZone(zone).year == thisYear }
        val highest = rated.maxByOrNull { it.rating!! }
        val lowest = rated.minByOrNull { it.rating!! }

        Column(
            Modifier.fillMaxSize().padding(padding).then(rememberBouncy()).verticalScroll(rememberScrollState()).padding(20.dp),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Metric("Total", list.size.toString(), Modifier.weight(1f)) { onOpenList(StatFilter.ALL) }
                Metric("Average", avg?.let { String.format(Locale.US, "%.2f", it) } ?: "—", Modifier.weight(1f)) { onOpenList(StatFilter.BY_RATING) }
            }
            Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Metric("Movies", movies.toString(), Modifier.weight(1f)) { onOpenList(StatFilter.MOVIES) }
                Metric("Series", series.toString(), Modifier.weight(1f)) { onOpenList(StatFilter.SERIES) }
            }
            Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Metric("In $thisYear", thisYearCount.toString(), Modifier.weight(1f)) { onOpenList(StatFilter.THIS_YEAR) }
                Metric("Rated 9+", list.count { (it.rating ?: 0.0) >= 9.0 }.toString(), Modifier.weight(1f)) { onOpenList(StatFilter.RATED_9) }
            }
            if (unrated > 0) {
                Row(Modifier.padding(top = 12.dp)) {
                    Metric("Not rated yet", unrated.toString(), Modifier.weight(1f)) { onOpenList(StatFilter.UNRATED) }
                }
            }

            highest?.let { Highlight("Highest rated", it) { onOpenEntry(it.id) } }
            lowest?.takeIf { it.id != highest?.id }?.let { Highlight("Lowest rated", it) { onOpenEntry(it.id) } }

            // ---- Deeper insights -------------------------------------------------
            Row(Modifier.padding(top = 28.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                NavCard("Your film year", "Your year, card by card", Modifier.weight(1f), onFilmYear)
                NavCard("Poster wall", "Everything at once", Modifier.weight(1f), onPosterWall)
            }

            if (enrichProgress != null) {
                val (done, total) = enrichProgress
                InsightLabel("Analysing your library")
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        "Looking up runtimes, genres and people… $done of $total",
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(14.dp),
                    )
                }
            } else if (pendingEnrich > 0) {
                InsightLabel("Unlock deeper stats")
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().semantics { onClick(label = "Analyse", action = null) }
                        .clickable(onClickLabel = "Analyse my library", onClick = onEnrich),
                ) {
                    Column(Modifier.padding(14.dp)) {
                        Text("Analyse my library", fontSize = 15.sp, fontWeight = FontWeight.Medium)
                        Text(
                            "Look up runtimes, genres, directors and cast for $pendingEnrich " +
                                (if (pendingEnrich == 1) "title" else "titles") +
                                " — then hours watched, top genres and taste-based picks all light up.",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }
                }
            }

            // These walk the whole library, so compute once per data change — never per frame.
            val heat = remember(viewings, thisYear) { Insights.heatmap(thisYear, viewings) }
            val histogram = remember(list) { Insights.ratingHistogram(list) }
            val genres = remember(list, meta) { Insights.topGenres(list, meta) }
            val directors = remember(list, meta) { Insights.topDirectors(list, meta) }
            val actors = remember(list, meta) { Insights.topActors(list, meta) }
            val decades = remember(list) { Insights.byDecade(list) }

            if (heat.isNotEmpty()) {
                InsightLabel("When you watch")
                HeatmapCard(thisYear, heat)
            }

            InsightLabel("How you rate")
            HistogramCard(histogram)

            if (genres.isNotEmpty()) {
                InsightLabel("Your genres")
                TopListCard(genres)
            }
            if (directors.isNotEmpty()) {
                InsightLabel("Directors you return to")
                TopListCard(directors)
            }
            if (actors.isNotEmpty()) {
                InsightLabel("On screen most")
                TopListCard(actors)
            }
            if (decades.size > 1) {
                InsightLabel("Decades you live in")
                DecadesCard(decades)
            }
            Spacer(Modifier.height(32.dp))
        }
    }
}

/** A tappable tile that leads to one of the richer insight screens. */
@Composable
private fun NavCard(title: String, subtitle: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(12.dp),
        modifier = modifier.clickable(onClickLabel = "Open", onClick = onClick),
    ) {
        Column(Modifier.padding(16.dp)) {
            Text(title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Text(
                subtitle,
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 3.dp),
            )
            Text(
                "›",
                fontSize = 18.sp,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StatListScreen(title: String, items: List<Entry>, onBack: () -> Unit, onOpen: (Long) -> Unit) {
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text(title, fontWeight = FontWeight.Bold) },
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
        if (items.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                Text("Nothing here yet", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            return@Scaffold
        }
        LazyColumn(Modifier.fillMaxSize().padding(padding).then(rememberBouncy()), contentPadding = PaddingValues(vertical = 8.dp)) {
            items(items, key = { it.id }) { entry ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable { onOpen(entry.id) }
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    PosterImage(
                        posterUrl = Tmdb.posterUrl(entry.posterPath, "w185"),
                        mediaType = entry.mediaType,
                        modifier = Modifier.size(width = 48.dp, height = 72.dp),
                    )
                    Column(Modifier.weight(1f)) {
                        Text(
                            buildString {
                                append(entry.title)
                                if (entry.year != null) append("  ·  ${entry.year}")
                            },
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            formatListDate(entry.watchedAt),
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }
                    RatingPill(entry.rating)
                }
            }
        }
    }
}

@Composable
private fun Metric(label: String, value: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        modifier = modifier.semantics { onClick(label = "See the list", action = null) },
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(12.dp),
    ) {
        Column(Modifier.padding(16.dp)) {
            Text(label, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, fontSize = 28.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 4.dp))
        }
    }
}

@Composable
private fun Highlight(label: String, entry: Entry, onClick: () -> Unit) {
    Text(
        label.uppercase(),
        fontSize = 12.sp,
        letterSpacing = 0.8.sp,
        fontWeight = FontWeight.Medium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 28.dp, bottom = 10.dp),
    )
    Row(
        Modifier.fillMaxWidth().clickable(onClickLabel = "Open", onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        PosterImage(
            posterUrl = Tmdb.posterUrl(entry.posterPath, "w185"),
            mediaType = entry.mediaType,
            modifier = Modifier.size(width = 48.dp, height = 72.dp),
        )
        Column(Modifier.weight(1f)) {
            Text(
                buildString {
                    append(entry.title)
                    if (entry.year != null) append("  ·  ${entry.year}")
                },
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        RatingPill(entry.rating)
    }
}
