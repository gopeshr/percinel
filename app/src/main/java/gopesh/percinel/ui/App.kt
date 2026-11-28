package gopesh.percinel.ui

import gopesh.percinel.data.Entry
import gopesh.percinel.data.WatchFilter
import gopesh.percinel.data.Meta
import gopesh.percinel.data.Insights
import gopesh.percinel.data.Enrich
import gopesh.percinel.data.Repo
import gopesh.percinel.data.Tmdb
import gopesh.percinel.data.UpdateChecker
import gopesh.percinel.data.UpdateInfo
import gopesh.percinel.data.Updater
import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Badge
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationDrawerItemDefaults
import androidx.compose.material3.rememberDrawerState
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private sealed interface Screen {
    data object Home : Screen
    data class Add(val query: String = "") : Screen
    data class Entry(val id: Long) : Screen
    data class About(val id: Long) : Screen
    data class Edit(val id: Long) : Screen
    data class Match(val id: Long) : Screen
    data class AddViewing(val id: Long) : Screen
}

/** A film in the Watches list: its viewings collapsed into one card (latest shown, all kept). */
private data class FilmGroup(val key: String, val latest: Entry, val viewings: List<Entry>)

private enum class SortMode(val label: String) { RECENT("Recent"), RATING("Rating"), TITLE("Title") }
private enum class TypeFilter(val label: String, val mediaType: String?) {
    ALL("All", null), MOVIES("Movies", "movie"), SERIES("Series", "tv")
}
private enum class Section(val label: String) {
    WATCHES("Watches"), WATCHLIST("Watchlist"), FORYOU("For you"), STATS("Stats"), PROFILE("You"), SETTINGS("Settings")
}

private sealed interface WlScreen {
    data object List : WlScreen
    data object Add : WlScreen
    data class About(val id: Long) : WlScreen
    data class MarkWatched(val id: Long) : WlScreen
}

private sealed interface StScreen {
    data object Home : StScreen
    data object FilmYear : StScreen
    data object PosterWall : StScreen
    data class Listing(val filter: StatFilter) : StScreen
    data class Entry(val id: Long) : StScreen
    data class About(val id: Long) : StScreen
    data class Edit(val id: Long) : StScreen
    data class Match(val id: Long) : StScreen
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun App(sharedQuery: String? = null) {
    val context = LocalContext.current
    val repo = remember { Repo(context) }
    val scope = rememberCoroutineScope()
    val prefs = remember { context.getSharedPreferences("percinel", android.content.Context.MODE_PRIVATE) }

    // First-run onboarding: show until completed. Existing users (name already set) skip it.
    var onboarded by remember {
        mutableStateOf(prefs.getBoolean("onboarded", false) || !prefs.getString("name", "").isNullOrBlank())
    }
    if (!onboarded) {
        OnboardingScreen(repo = repo, onDone = { onboarded = true })
        return
    }

    var section by remember { mutableStateOf(Section.WATCHES) }
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    fun openDrawer() { scope.launch { drawerState.open() } }

    var screen by remember { mutableStateOf<Screen>(Screen.Home) }
    var entries by remember { mutableStateOf<List<Entry>>(emptyList()) }

    // Browse state lives here, above navigation, so a search or filter survives opening a film
    // and coming back (HomeScreen itself is disposed while another screen is showing).
    var meta by remember { mutableStateOf<Map<String, Meta>>(emptyMap()) }
    var browse by remember { mutableStateOf(WatchFilter()) }
    var sortMode by remember { mutableStateOf(SortMode.RECENT) }
    var descending by remember { mutableStateOf(true) }

    LaunchedEffect(screen, section) {
        if (section == Section.WATCHES && screen is Screen.Home) {
            entries = withContext(Dispatchers.IO) { repo.list() }
            meta = withContext(Dispatchers.IO) { repo.allMeta() }
        }
    }

    // Shared-in title (from another app's share sheet) → jump straight to Add, pre-searched.
    LaunchedEffect(sharedQuery) {
        if (!sharedQuery.isNullOrBlank()) {
            section = Section.WATCHES
            screen = Screen.Add(sharedQuery)
        }
    }

    // Year in review season: all of December for the year ending, and January for the one just
    // gone. Offered once per year on the Watches list, and only if that year has watches.
    var openRecapYear by remember { mutableStateOf<Int?>(null) }
    val recapYear = remember(entries) {
        val today = java.time.LocalDate.now()
        val y = when (today.monthValue) { 12 -> today.year; 1 -> today.year - 1; else -> null }
        y?.takeIf { yr ->
            prefs.getInt("recap_seen", 0) != yr && entries.any { Insights.yearOf(it.watchedAt) == yr }
        }
    }
    var recapDismissed by remember { mutableStateOf(false) }

    // Check GitHub for a newer release once per launch; a dismissible banner shows on the home list.
    var update by remember { mutableStateOf<UpdateInfo?>(null) }
    LaunchedEffect(Unit) {
        val force = prefs.getBoolean("dev_force_update", false)
        val u = UpdateChecker.check(force)
        if (u != null && (force || u.version != prefs.getString("update_dismissed", ""))) update = u
    }

    // Automatic background sync: pull on foreground, push on background — silent, best-effort.
    val lifecycleOwner = androidx.compose.ui.platform.LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_STOP) {
                // Keep any placed home-screen widget in step with the diary.
                gopesh.percinel.WatchWidget.refresh(context)
            }
            if (event == androidx.lifecycle.Lifecycle.Event.ON_START ||
                event == androidx.lifecycle.Lifecycle.Event.ON_STOP
            ) {
                scope.launch {
                    val result = autoSync(context, repo)
                    if (result != null) {
                        entries = withContext(Dispatchers.IO) { repo.list() }
                    }
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    BackHandler(enabled = section != Section.WATCHES) { section = Section.WATCHES }
    BackHandler(enabled = section == Section.WATCHES && screen !is Screen.Home) { screen = Screen.Home }

    val atTopLevel = section != Section.WATCHES || screen is Screen.Home

    ModalNavigationDrawer(
        drawerState = drawerState,
        gesturesEnabled = atTopLevel,
        drawerContent = {
            DrawerSheet(current = section, onSelect = {
                section = it
                screen = Screen.Home
                scope.launch { drawerState.close() }
            })
        },
    ) {
        FadeThrough(section, label = "section") { sec ->
            when (sec) {
            Section.FORYOU -> ForYouScreen(repo = repo, onMenu = { openDrawer() })
            Section.STATS -> StatsFlow(
                repo = repo,
                scope = scope,
                onMenu = { openDrawer() },
                openYear = openRecapYear,
                onOpened = { openRecapYear = null },
            )
            Section.PROFILE -> ProfileScreen(repo = repo, onMenu = { openDrawer() })
            Section.SETTINGS -> SettingsScreen(repo = repo, onMenu = { openDrawer() })
            Section.WATCHLIST -> WatchlistFlow(repo = repo, scope = scope, onMenu = { openDrawer() })
            Section.WATCHES -> WatchesFlow(
                repo = repo,
                scope = scope,
                screen = screen,
                entries = entries,
                meta = meta,
                filter = browse,
                onFilter = { browse = it },
                sortMode = sortMode,
                descending = descending,
                onSort = { m, d -> sortMode = m; descending = d },
                onScreen = { screen = it },
                onEntries = { entries = it },
                onMenu = { openDrawer() },
                update = update,
                onDismissUpdate = {
                    prefs.edit().putString("update_dismissed", update?.version).apply()
                    update = null
                },
                recapYear = recapYear.takeIf { !recapDismissed },
                onRecap = { open ->
                    recapYear?.let { y ->
                        prefs.edit().putInt("recap_seen", y).apply()
                        recapDismissed = true
                        if (open) {
                            openRecapYear = y
                            section = Section.STATS
                        }
                    }
                },
            )
            }
        }
    }
}

private fun sectionIcon(s: Section): androidx.compose.ui.graphics.vector.ImageVector = when (s) {
    Section.WATCHES -> Icons.Filled.Movie
    Section.WATCHLIST -> Icons.Filled.BookmarkBorder
    Section.FORYOU -> Icons.Filled.AutoAwesome
    Section.STATS -> Icons.Filled.BarChart
    Section.PROFILE -> Icons.Filled.Person
    Section.SETTINGS -> Icons.Filled.Settings
}

@Composable
private fun DrawerSheet(current: Section, onSelect: (Section) -> Unit) {
    ModalDrawerSheet(drawerContainerColor = MaterialTheme.colorScheme.surface) {
        Row(
            Modifier.fillMaxWidth().padding(start = 24.dp, top = 32.dp, end = 24.dp, bottom = 22.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier.size(48.dp).clip(RoundedCornerShape(14.dp)),
            ) {
                Image(
                    painter = painterResource(gopesh.percinel.R.drawable.ic_launcher_background),
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                )
                Image(
                    painter = painterResource(gopesh.percinel.R.drawable.ic_launcher_foreground),
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            Column(Modifier.padding(start = 14.dp)) {
                Wordmark()
                Text(
                    "your movie diary",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outline, modifier = Modifier.padding(horizontal = 20.dp))
        Spacer(Modifier.height(10.dp))
        Section.entries.forEach { s ->
            NavigationDrawerItem(
                icon = { Icon(sectionIcon(s), contentDescription = null) },
                label = { Text(s.label, fontSize = 15.sp) },
                selected = s == current,
                onClick = { onSelect(s) },
                colors = NavigationDrawerItemDefaults.colors(
                    selectedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                    unselectedContainerColor = androidx.compose.ui.graphics.Color.Transparent,
                    selectedIconColor = MaterialTheme.colorScheme.primary,
                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    selectedTextColor = MaterialTheme.colorScheme.primary,
                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                ),
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp),
            )
        }
    }
}

@Composable
private fun WatchesFlow(
    repo: Repo,
    scope: kotlinx.coroutines.CoroutineScope,
    screen: Screen,
    entries: List<Entry>,
    meta: Map<String, Meta>,
    filter: WatchFilter,
    onFilter: (WatchFilter) -> Unit,
    sortMode: SortMode,
    descending: Boolean,
    onSort: (SortMode, Boolean) -> Unit,
    onScreen: (Screen) -> Unit,
    onEntries: (List<Entry>) -> Unit,
    onMenu: () -> Unit,
    update: UpdateInfo? = null,
    onDismissUpdate: () -> Unit = {},
    recapYear: Int? = null,
    onRecap: (open: Boolean) -> Unit = {},
) {
    FadeThrough(screen, label = "watches") { scr ->
    when (val s = scr) {
        Screen.Home -> HomeScreen(
            entries = entries,
            meta = meta,
            filter = filter,
            onFilter = onFilter,
            sortMode = sortMode,
            descending = descending,
            onSort = onSort,
            onMenu = onMenu,
            update = update,
            onDismissUpdate = onDismissUpdate,
            recapYear = recapYear,
            onRecap = onRecap,
            onAdd = { onScreen(Screen.Add()) },
            onOpen = { onScreen(Screen.Entry(it)) },
            onDelete = { list ->
                val ids = list.map { it.id }.toSet()
                onEntries(entries.filterNot { it.id in ids })
                scope.launch { withContext(Dispatchers.IO) { list.forEach { repo.delete(it.id) } } }
            },
            onUndo = { list ->
                scope.launch {
                    withContext(Dispatchers.IO) { repo.restore(list.map { it.id }) }
                    onEntries(withContext(Dispatchers.IO) { repo.list() })
                }
            },
        )
        is Screen.Add -> AddScreen(
            initialQuery = s.query,
            onCancel = { onScreen(Screen.Home) },
            onSave = { newEntry ->
                scope.launch {
                    withContext(Dispatchers.IO) { repo.insert(newEntry) }
                    onScreen(Screen.Home)
                }
            },
        )
        is Screen.Entry -> EntryScreen(
            repo = repo,
            id = s.id,
            onBack = { onScreen(Screen.Home) },
            onEdit = { onScreen(Screen.Edit(s.id)) },
            onAbout = { onScreen(Screen.About(s.id)) },
            onFindTmdb = { onScreen(Screen.Match(s.id)) },
            onLogAnother = { onScreen(Screen.AddViewing(s.id)) },
            onOpenViewing = { onScreen(Screen.Entry(it)) },
        )
        is Screen.AddViewing -> AddViewingScreen(
            repo = repo,
            id = s.id,
            onDone = { onScreen(Screen.Home) },
        )
        is Screen.About -> AboutScreen(
            repo = repo,
            id = s.id,
            onBack = { onScreen(Screen.Entry(s.id)) },
        )
        is Screen.Match -> MatchScreen(
            repo = repo,
            id = s.id,
            onDone = { onScreen(Screen.Entry(s.id)) },
        )
        is Screen.Edit -> EditScreen(
            repo = repo,
            id = s.id,
            onDone = { onScreen(Screen.Home) },
        )
    }
    }
}

@Composable
private fun WatchlistFlow(
    repo: Repo,
    scope: kotlinx.coroutines.CoroutineScope,
    onMenu: () -> Unit,
) {
    var wscreen by remember { mutableStateOf<WlScreen>(WlScreen.List) }
    var items by remember { mutableStateOf<List<Entry>>(emptyList()) }
    // Taste-ranked suggestions from this watchlist; the index lets "show me another" walk down.
    var ranked by remember { mutableStateOf<List<Insights.Pick>>(emptyList()) }
    var pickIndex by remember { mutableStateOf(0) }

    LaunchedEffect(wscreen) {
        if (wscreen is WlScreen.List) {
            items = withContext(Dispatchers.IO) { repo.watchlist() }
            ranked = withContext(Dispatchers.IO) {
                val meta = repo.allMeta()
                Insights.rankWatchlist(repo.watchlist(), Insights.taste(repo.list(), meta), meta)
            }
            pickIndex = 0
        }
    }
    BackHandler(enabled = wscreen !is WlScreen.List) { wscreen = WlScreen.List }

    FadeThrough(wscreen, label = "watchlist") { wscr ->
    when (val w = wscr) {
        WlScreen.List -> WatchlistScreen(
            items = items,
            onMenu = onMenu,
            onAdd = { wscreen = WlScreen.Add },
            onOpen = { wscreen = WlScreen.About(it) },
            onMarkWatched = { wscreen = WlScreen.MarkWatched(it) },
            onRemove = { list ->
                val ids = list.map { it.id }.toSet()
                items = items.filterNot { it.id in ids }
                scope.launch { withContext(Dispatchers.IO) { list.forEach { repo.delete(it.id) } } }
            },
            onUndo = { list ->
                scope.launch {
                    withContext(Dispatchers.IO) { repo.restore(list.map { it.id }) }
                    items = withContext(Dispatchers.IO) { repo.watchlist() }
                }
            },
            // Only suggest while there's a real choice to make.
            pick = ranked.getOrNull(pickIndex)?.takeIf { items.size > 1 },
            onAnotherPick = { if (ranked.isNotEmpty()) pickIndex = (pickIndex + 1) % ranked.size },
        )
        is WlScreen.About -> AboutScreen(
            repo = repo,
            id = w.id,
            onBack = { wscreen = WlScreen.List },
            onMarkWatched = { wscreen = WlScreen.MarkWatched(w.id) },
        )
        WlScreen.Add -> AddScreen(
            watchlist = true,
            onCancel = { wscreen = WlScreen.List },
            onSave = { newItem ->
                scope.launch {
                    withContext(Dispatchers.IO) { repo.insert(newItem) }
                    wscreen = WlScreen.List
                }
            },
        )
        is WlScreen.MarkWatched -> MarkWatchedScreen(
            repo = repo,
            id = w.id,
            onDone = { wscreen = WlScreen.List },
        )
    }
    }
}

@Composable
private fun StatsFlow(
    repo: Repo,
    scope: kotlinx.coroutines.CoroutineScope,
    onMenu: () -> Unit,
    /** Open straight onto this year's review (from the Watches banner). */
    openYear: Int? = null,
    onOpened: () -> Unit = {},
) {
    val context = LocalContext.current
    var st by remember { mutableStateOf<StScreen>(if (openYear != null) StScreen.FilmYear else StScreen.Home) }
    val recapYear = remember { openYear }
    LaunchedEffect(Unit) { if (openYear != null) onOpened() }
    var all by remember { mutableStateOf<List<Entry>?>(null) }
    var meta by remember { mutableStateOf<Map<String, gopesh.percinel.data.Meta>>(emptyMap()) }
    var pendingEnrich by remember { mutableStateOf(0) }
    var enrichProgress by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    // Where an opened entry should return to (a listing, or the stats home for highlights).
    var entryReturn by remember { mutableStateOf<StScreen>(StScreen.Home) }

    LaunchedEffect(st) {
        if (st is StScreen.Home || st is StScreen.Listing || st is StScreen.FilmYear || st is StScreen.PosterWall) {
            // Metadata first: screens that wait for the diary then have everything at once.
            meta = withContext(Dispatchers.IO) { repo.allMeta() }
            all = withContext(Dispatchers.IO) { repo.list() }
            pendingEnrich = withContext(Dispatchers.IO) { Enrich.pending(repo) }
        }
    }

    fun runEnrich() {
        if (enrichProgress != null) return
        scope.launch {
            enrichProgress = 0 to pendingEnrich
            Enrich.run(repo) { done, total -> enrichProgress = done to total }
            meta = withContext(Dispatchers.IO) { repo.allMeta() }
            pendingEnrich = withContext(Dispatchers.IO) { Enrich.pending(repo) }
            enrichProgress = null
            Toast.makeText(context, "Library analysed", Toast.LENGTH_SHORT).show()
        }
    }

    BackHandler(enabled = st !is StScreen.Home) {
        st = when (val s = st) {
            is StScreen.Listing -> StScreen.Home
            StScreen.FilmYear -> StScreen.Home
            StScreen.PosterWall -> StScreen.Home
            is StScreen.Entry -> entryReturn
            is StScreen.About -> StScreen.Entry(s.id)
            is StScreen.Edit -> StScreen.Entry(s.id)
            is StScreen.Match -> StScreen.Entry(s.id)
            StScreen.Home -> StScreen.Home
        }
    }

    FadeThrough(st, label = "stats") { stscr ->
    when (val s = stscr) {
        StScreen.Home -> StatsScreen(
            entries = remember(all) { all?.let { latestPerFilm(it) } },
            onMenu = onMenu,
            onOpenList = { st = StScreen.Listing(it) },
            onOpenEntry = { entryReturn = StScreen.Home; st = StScreen.Entry(it) },
            viewings = all ?: emptyList(),
            meta = meta,
            pendingEnrich = pendingEnrich,
            enrichProgress = enrichProgress,
            onEnrich = { runEnrich() },
            onFilmYear = { st = StScreen.FilmYear },
            onPosterWall = { st = StScreen.PosterWall },
        )
        StScreen.FilmYear -> {
            // The year, and every card in it, is worked out once on open — so wait for the
            // diary to load rather than build the story from nothing.
            val viewings = all ?: return@FadeThrough
            val years = Insights.yearsWithWatches(viewings)
                .ifEmpty { listOf(Insights.yearOf(System.currentTimeMillis())) }
            FilmYearScreen(
                years = years,
                // A new lambda whenever the data changes, so the story rebuilds after analysing.
                yearOf = remember(viewings, meta) { { y: Int -> Insights.filmYear(y, viewings, meta) } },
                name = remember {
                    context.getSharedPreferences("percinel", android.content.Context.MODE_PRIVATE)
                        .getString("name", "") ?: ""
                },
                needsEnrich = pendingEnrich > 0,
                onEnrich = { runEnrich() },
                onBack = { st = StScreen.Home },
                initialYear = recapYear,
            )
        }
        StScreen.PosterWall -> PosterWallScreen(
            entries = all ?: emptyList(),
            onBack = { st = StScreen.Home },
            onOpen = { entryReturn = StScreen.PosterWall; st = StScreen.Entry(it) },
        )
        is StScreen.Listing -> StatListScreen(
            title = statTitle(s.filter),
            items = remember(all, s.filter) { statEntries(s.filter, latestPerFilm(all ?: emptyList())) },
            onBack = { st = StScreen.Home },
            onOpen = { entryReturn = s; st = StScreen.Entry(it) },
        )
        is StScreen.Entry -> EntryScreen(
            repo = repo,
            id = s.id,
            onBack = { st = entryReturn },
            onEdit = { st = StScreen.Edit(s.id) },
            onAbout = { st = StScreen.About(s.id) },
            onFindTmdb = { st = StScreen.Match(s.id) },
            onOpenViewing = { st = StScreen.Entry(it) },
        )
        is StScreen.About -> AboutScreen(
            repo = repo,
            id = s.id,
            onBack = { st = StScreen.Entry(s.id) },
        )
        is StScreen.Match -> MatchScreen(
            repo = repo,
            id = s.id,
            onDone = { st = StScreen.Entry(s.id) },
        )
        is StScreen.Edit -> EditScreen(
            repo = repo,
            id = s.id,
            onDone = { st = StScreen.Entry(s.id) },
        )
    }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
private fun HomeScreen(
    entries: List<Entry>,
    meta: Map<String, Meta>,
    filter: WatchFilter,
    onFilter: (WatchFilter) -> Unit,
    sortMode: SortMode,
    descending: Boolean,
    onSort: (SortMode, Boolean) -> Unit,
    onMenu: () -> Unit,
    onAdd: () -> Unit,
    onOpen: (Long) -> Unit,
    onDelete: (List<Entry>) -> Unit,
    onUndo: (List<Entry>) -> Unit,
    update: UpdateInfo? = null,
    onDismissUpdate: () -> Unit = {},
    recapYear: Int? = null,
    onRecap: (open: Boolean) -> Unit = {},
) {
    var showFilters by remember { mutableStateOf(false) }
    val snackbarState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    var selectionMode by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf(setOf<String>()) }

    fun exitSelection() { selectionMode = false; selected = emptySet() }
    fun toggle(key: String) {
        selected = if (key in selected) selected - key else selected + key
        if (selected.isEmpty()) selectionMode = false
    }

    fun removeWithUndo(items: List<Entry>) {
        if (items.isEmpty()) return
        onDelete(items)
        scope.launch {
            val message = if (items.size == 1) "Removed “${items[0].title}”" else "Removed ${items.size} watches"
            val result = snackbarState.showSnackbar(
                message = message,
                actionLabel = "Undo",
                duration = SnackbarDuration.Short,
            )
            if (result == SnackbarResult.ActionPerformed) onUndo(items)
        }
    }

    BackHandler(enabled = selectionMode) { exitSelection() }

    // Options are drawn from the whole library, not the filtered list, so picking one filter
    // never makes the others' choices vanish.
    val decadeOptions = remember(entries) { Insights.byDecade(Insights.perFilm(entries)) }
    val genreOptions = remember(entries, meta) { Insights.topGenres(Insights.perFilm(entries), meta, Int.MAX_VALUE) }
    val unanalysed = remember(entries, meta) { Insights.perFilm(entries).count { Insights.metaFor(it, meta) == null } }
    val unrated = remember(entries) { Insights.perFilm(entries).count { it.rating == null } }

    // One card per film: group viewings by TMDb id (manual entries stay standalone). Grouping
    // happens before filtering so a film is judged on the card shown, with its full rewatch count.
    val allFilms = remember(entries) {
        entries
            .groupBy { e -> if (e.tmdbId != 0L) "t:${e.mediaType}:${e.tmdbId}" else "m:${e.id}" }
            .map { (key, viewings) ->
                val ordered = viewings.sortedByDescending { it.watchedAt }
                FilmGroup(key = key, latest = ordered.first(), viewings = ordered)
            }
    }
    val displayed = remember(allFilms, meta, filter, sortMode, descending) {
        val films = allFilms.filter { filter.matches(it.viewings, Insights.metaFor(it.latest, meta)) }
        val ascending = when (sortMode) {
            SortMode.RECENT -> films.sortedBy { it.latest.watchedAt }
            SortMode.RATING -> films.sortedBy { it.latest.rating }
            SortMode.TITLE -> films.sortedBy { it.latest.title.lowercase() }
        }
        val ordered = if (descending) ascending.reversed() else ascending
        // Unrated films have nothing to rank by, so they sit after the rated ones either way.
        if (sortMode == SortMode.RATING) ordered.sortedBy { it.latest.rating == null } else ordered
    }

    if (showFilters) {
        FilterSheet(
            filter = filter,
            onFilter = onFilter,
            decades = decadeOptions,
            genres = genreOptions,
            unanalysed = unanalysed,
            unrated = unrated,
            resultCount = displayed.size,
            onDismiss = { showFilters = false },
        )
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarState) },
        topBar = {
            if (selectionMode) {
                TopAppBar(
                    title = { Text("${selected.size} selected", fontWeight = FontWeight.Bold) },
                    navigationIcon = {
                        IconButton(onClick = { exitSelection() }) {
                            Icon(Icons.Default.Close, contentDescription = "Cancel")
                        }
                    },
                    actions = {
                        val allKeys = displayed.map { it.key }.toSet()
                        val allSelected = allKeys.isNotEmpty() && selected.containsAll(allKeys)
                        TextButton(onClick = { selected = if (allSelected) emptySet() else allKeys }) {
                            Text(
                                if (allSelected) "Clear" else "All",
                                color = MaterialTheme.colorScheme.onBackground,
                                fontWeight = FontWeight.Medium,
                            )
                        }
                        TextButton(onClick = {
                            val items = displayed.filter { it.key in selected }.flatMap { it.viewings }
                            exitSelection()
                            removeWithUndo(items)
                        }) {
                            Text("Delete", color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Medium)
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background,
                        titleContentColor = MaterialTheme.colorScheme.onBackground,
                        navigationIconContentColor = MaterialTheme.colorScheme.onBackground,
                    ),
                )
            } else {
                CenterAlignedTopAppBar(
                    title = { Wordmark() },
                    navigationIcon = {
                        IconButton(onClick = onMenu) {
                            Icon(Icons.Default.Menu, contentDescription = "Menu")
                        }
                    },
                    colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background,
                        titleContentColor = MaterialTheme.colorScheme.onBackground,
                        navigationIconContentColor = MaterialTheme.colorScheme.onBackground,
                    ),
                )
            }
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = onAdd,
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
            ) { Icon(Icons.Default.Add, contentDescription = "Add a watch") }
        },
    ) { padding ->
        if (entries.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Nothing here yet", fontSize = 18.sp, fontWeight = FontWeight.Medium)
                    Text(
                        "Add the last thing you watched",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }
            }
            return@Scaffold
        }

        Column(Modifier.padding(padding).fillMaxSize()) {
            if (update != null) {
                UpdateBanner(update = update, onDismiss = onDismissUpdate)
            }
            if (recapYear != null) {
                RecapBanner(year = recapYear, onOpen = { onRecap(true) }, onDismiss = { onRecap(false) })
            }
            OutlinedTextField(
                value = filter.query,
                onValueChange = { onFilter(filter.copy(query = it)) },
                placeholder = { Text("Search titles, people, notes") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                trailingIcon = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (filter.query.isNotEmpty()) {
                            IconButton(onClick = { onFilter(filter.copy(query = "")) }) {
                                Icon(Icons.Default.Close, contentDescription = "Clear search")
                            }
                        }
                        IconButton(onClick = { showFilters = true }) {
                            BadgedBox(
                                badge = {
                                    if (filter.activeCount > 0) {
                                        Badge(
                                            containerColor = MaterialTheme.colorScheme.primary,
                                            contentColor = MaterialTheme.colorScheme.onPrimary,
                                        ) { Text(filter.activeCount.toString()) }
                                    }
                                },
                            ) {
                                Icon(
                                    Icons.Default.Tune,
                                    contentDescription = if (filter.activeCount > 0) {
                                        "Filters, ${filter.activeCount} active"
                                    } else {
                                        "Filters"
                                    },
                                    tint = if (filter.activeCount > 0) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                )
                            }
                        }
                    }
                },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            )

            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                TypeFilter.entries.forEach { f ->
                    FilterChip(
                        selected = filter.mediaType == f.mediaType,
                        onClick = { onFilter(filter.copy(mediaType = f.mediaType)) },
                        label = { Text(f.label) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primary,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                        ),
                    )
                }
                Box(Modifier.weight(1f))
                SortControl(
                    current = sortMode,
                    descending = descending,
                    onSelect = { onSort(it, it != SortMode.TITLE) },
                    onToggleDir = { onSort(sortMode, !descending) },
                )
            }

            // What's narrowing the list right now, and a one-tap way out.
            if (filter.activeCount > 0) {
                Row(
                    Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        filterSummary(filter),
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f).clickable(onClickLabel = "Edit filters") { showFilters = true },
                    )
                    TextButton(onClick = { onFilter(filter.clearedOfSheet()) }) {
                        Text("Clear", color = MaterialTheme.colorScheme.primary)
                    }
                }
            }

            if (displayed.isEmpty()) {
                Box(
                    Modifier.fillMaxSize().then(rememberBouncy()).verticalScroll(rememberScrollState()),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        Modifier.padding(top = 200.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text("Nothing here matches that", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (filter != WatchFilter()) {
                            TextButton(onClick = { onFilter(WatchFilter()) }) {
                                Text("Clear search and filters", color = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                }
            } else {
                // A keyed list holds on to the item that was at the top, so a watch just added
                // above it would land out of sight. If we were at the top, stay at the top.
                val listState = rememberLazyListState()
                val topKey = displayed.firstOrNull()?.key
                LaunchedEffect(topKey) {
                    if (listState.firstVisibleItemIndex <= 1) listState.scrollToItem(0)
                }
                LazyColumn(
                    Modifier.fillMaxSize().then(rememberBouncy()),
                    state = listState,
                    contentPadding = PaddingValues(vertical = 8.dp),
                ) {
                    items(displayed, key = { it.key }) { film ->
                        Box(Modifier.animateItem()) {
                        val isSelected = film.key in selected
                        // Delete is intentionally only via long-press → select → Delete,
                        // never swipe — swipe caused accidental deletions.
                        EntryRow(
                            entry = film.latest,
                            viewings = film.viewings,
                            selected = isSelected,
                            selectionMode = selectionMode,
                            onClick = {
                                if (selectionMode) toggle(film.key) else onOpen(film.latest.id)
                            },
                            onLongClick = {
                                if (!selectionMode) { selectionMode = true; selected = setOf(film.key) }
                            },
                        )
                        }
                    }
                }
            }
        }
    }
}

/** The once-a-year nudge towards the year in review. */
@Composable
private fun RecapBanner(year: Int, onOpen: () -> Unit, onDismiss: () -> Unit) {
    Surface(
        onClick = onOpen,
        color = MaterialTheme.colorScheme.primary,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Row(Modifier.padding(start = 14.dp, top = 12.dp, bottom = 12.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(
                Icons.Filled.AutoAwesome,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.size(20.dp),
            )
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text(
                    "Your $year in film is ready",
                    color = MaterialTheme.colorScheme.onPrimary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                )
                Text(
                    "A look back, card by card — tap to see it",
                    color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.75f),
                    fontSize = 12.sp,
                    modifier = Modifier.padding(top = 1.dp),
                )
            }
            IconButton(onClick = onDismiss) {
                Icon(
                    Icons.Default.Close,
                    contentDescription = "Dismiss",
                    tint = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.75f),
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
private fun UpdateBanner(update: UpdateInfo, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var downloading by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf(-1) } // -1 = size unknown
    var failed by remember { mutableStateOf(false) }

    fun getUpdate() {
        if (!Updater.canInstall(context)) {
            Toast.makeText(context, "Allow percinel to install updates, then tap again", Toast.LENGTH_LONG).show()
            Updater.openInstallPermissionSettings(context)
            return
        }
        downloading = true
        progress = -1
        scope.launch {
            try {
                val apk = Updater.download(context, update.downloadUrl) { progress = it }
                failed = false
                Updater.install(context, apk)
            } catch (e: Exception) {
                failed = true
                Toast.makeText(context, "Couldn't download the update. Try again.", Toast.LENGTH_SHORT).show()
            } finally {
                downloading = false
            }
        }
    }

    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                Box(
                    Modifier
                        .size(34.dp)
                        .background(MaterialTheme.colorScheme.background, RoundedCornerShape(10.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Filled.Download,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp),
                    )
                }
                Column(Modifier.weight(1f).padding(start = 11.dp)) {
                    Text("Update available", fontWeight = FontWeight.Medium, fontSize = 14.sp)
                    Text(
                        "Version ${update.version}",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(top = 1.dp),
                    )
                }
                Icon(
                    Icons.Default.Close,
                    contentDescription = "Dismiss",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp).clickable(onClick = onDismiss),
                )
            }

            Text(
                update.notes.ifBlank { "A new version is ready to install." },
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 12.sp,
                lineHeight = 16.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 9.dp, bottom = 12.dp, start = 2.dp, end = 2.dp),
            )

            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.End,
            ) {
                if (failed && !downloading) {
                    // In-app download couldn't get through (some phones block or stall it) —
                    // the browser takes a different network path and always works.
                    Text(
                        "Get it in your browser",
                        color = MaterialTheme.colorScheme.primary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier
                            .weight(1f)
                            .clickable {
                                context.startActivity(
                                    Intent(Intent.ACTION_VIEW, android.net.Uri.parse(update.downloadUrl)),
                                )
                            }
                            .padding(vertical = 8.dp, horizontal = 2.dp),
                    )
                }
                Button(
                    onClick = { if (!downloading) getUpdate() },
                    shape = RoundedCornerShape(50),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                    ),
                ) {
                    if (downloading) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary,
                        )
                        Text(
                            if (progress in 0..100) "  $progress%" else "  Downloading…",
                            fontWeight = FontWeight.Medium,
                        )
                    } else {
                        Text(if (failed) "Try again" else "Update now", fontWeight = FontWeight.Medium)
                    }
                }
            }
        }
    }
}

@Composable
internal fun Wordmark(fontSize: androidx.compose.ui.unit.TextUnit = 22.sp) {
    val muted = Color(0xFF6F6B63)
    Text(
        buildAnnotatedString {
            withStyle(SpanStyle(color = muted, fontWeight = FontWeight.Normal)) { append("per") }
            withStyle(SpanStyle(color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)) { append("CINE") }
            withStyle(SpanStyle(color = muted, fontWeight = FontWeight.Normal)) { append("l") }
        },
        fontSize = fontSize,
        letterSpacing = 0.5.sp,
        // The stylised casing would be read letter-by-letter otherwise.
        modifier = Modifier.clearAndSetSemantics { contentDescription = "percinel" },
    )
}

@Composable
private fun SortControl(
    current: SortMode,
    descending: Boolean,
    onSelect: (SortMode) -> Unit,
    onToggleDir: () -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        TextButton(onClick = { expanded = true }, contentPadding = PaddingValues(horizontal = 8.dp)) {
            Text("Sort: ${current.label}", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            SortMode.entries.forEach { mode ->
                val selected = mode == current
                DropdownMenuItem(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    text = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                mode.label,
                                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
                            )
                            if (selected) {
                                Text(
                                    if (descending) "↓" else "↑",
                                    color = MaterialTheme.colorScheme.primary,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(start = 8.dp),
                                )
                            }
                        }
                    },
                    onClick = {
                        if (selected) onToggleDir() else { onSelect(mode); expanded = false }
                    },
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun EntryRow(
    entry: Entry,
    selected: Boolean,
    selectionMode: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    viewings: List<Entry> = listOf(entry),
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(
                onClick = onClick,
                onClickLabel = if (selectionMode) (if (selected) "Deselect" else "Select") else "Open",
                onLongClick = onLongClick,
                onLongClickLabel = "Select",
            )
            .semantics { if (selectionMode) this.selected = selected }
            .background(if (selected) MaterialTheme.colorScheme.surfaceVariant else Color.Transparent)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (selectionMode) {
            Box(
                Modifier.size(22.dp).clip(CircleShape).background(
                    if (selected) MaterialTheme.colorScheme.primary else Color.Transparent
                ).clearAndSetSemantics {},
                contentAlignment = Alignment.Center,
            ) {
                if (selected) {
                    Text("✓", color = MaterialTheme.colorScheme.onPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                } else {
                    Box(Modifier.size(20.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant))
                }
            }
        }
        PosterImage(
            posterUrl = Tmdb.posterUrl(entry.posterPath, "w185"),
            mediaType = entry.mediaType,
            modifier = Modifier.size(width = 56.dp, height = 84.dp),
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
            val isTv = entry.mediaType == "tv"
            val seasons = viewings.mapNotNull { it.season }.distinct()
            val total = viewings.size
            Text(
                buildAnnotatedString {
                    val muted = SpanStyle(color = MaterialTheme.colorScheme.onSurfaceVariant)
                    val accent = SpanStyle(color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Medium)
                    withStyle(muted) {
                        // Only prefix a single season; when several are logged the "N seasons" badge says it.
                        if (isTv && seasons.size == 1) append("Season ${seasons.first()}  ·  ")
                        append(formatListDate(entry.watchedAt))
                    }
                    when {
                        isTv && seasons.size >= 2 -> {
                            withStyle(muted) { append("  ·  ") }
                            withStyle(accent) { append("${seasons.size} seasons") }
                            // More viewings than seasons → at least one was watched again.
                            if (total > seasons.size) withStyle(accent) { append(" · rewatched") }
                        }
                        total > 1 -> {
                            withStyle(muted) { append("  ·  ") }
                            withStyle(accent) { append("watched ${total}×") }
                        }
                    }
                },
                fontSize = 13.sp,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
        RatingPill(entry.rating)
    }
}
