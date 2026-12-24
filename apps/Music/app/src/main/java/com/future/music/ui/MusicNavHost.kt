package com.future.music.ui

import com.future.sharednav.i18n.tr

import com.future.sharednav.icons.FutureIcons
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import com.future.music.data.AlbumGroup
import com.future.music.data.ArtistGroup
import com.future.music.data.PlaylistStore
import com.future.music.data.SongRepository
import com.future.music.playback.PlayerController
import com.future.music.ui.components.ConfirmDialog
import com.future.music.ui.components.NameInputDialog
import androidx.compose.runtime.DisposableEffect
import com.future.music.ui.screens.AlbumsScreen
import com.future.music.ui.screens.ArtistsScreen
import com.future.music.ui.screens.HomeScreen
import com.future.music.ui.screens.NowPlayingScreen
import com.future.music.ui.screens.PlaylistsScreen
import com.future.music.ui.screens.QueueScreen
import com.future.music.ui.screens.SearchScreen
import com.future.music.ui.screens.SongListScreen
import com.future.music.ui.screens.EqualizerScreen
import com.future.music.ui.screens.AudioDevicesScreen
import com.future.music.ui.screens.PlaylistAddSongsScreen
import com.future.sharednav.theme.FutureTheme
import kotlinx.coroutines.delay

@Composable
fun MusicNavHost(
    repository: SongRepository,
    playlistStore: PlaylistStore,
    playerController: PlayerController,
    theme: FutureTheme,
) {
    val backStack = rememberSaveable(saver = backStackSaver) { mutableStateListOf<Route>(Route.NowPlaying) }
    val current = backStack.last()
    var dataVersion by remember { mutableIntStateOf(0) }
    var restoredLastQueue by remember { mutableStateOf(false) }
    // הפריט (לפי digit) שנפתח לאחרונה מתפריט הבית - כשחוזרים "אחורה", הפוקוס
    // צריך לשוב אליו בדיוק, לא תמיד לפריט הראשון בתפריט.
    var lastOpenedHomeItemId by rememberSaveable { mutableStateOf<String?>(null) }

    BackHandler(enabled = backStack.size > 1) { backStack.removeAt(backStack.lastIndex) }
    fun push(route: Route) = backStack.add(route)
    fun pop() { if (backStack.size > 1) backStack.removeAt(backStack.lastIndex) }

    // גרסת הספרייה - עולה כשמשהו משתנה ב-MediaStore (שיר שהורד, הקלטה חדשה,
    // קובץ שנמחק) או כשחוזרים לאפליקציה, והרשימות נטענות מחדש לבד.
    var libraryVersion by remember { mutableIntStateOf(0) }
    val context = androidx.compose.ui.platform.LocalContext.current
    DisposableEffect(Unit) {
        val handler = android.os.Handler(android.os.Looper.getMainLooper())
        val bump = Runnable { libraryVersion++ }
        val observer = object : android.database.ContentObserver(handler) {
            override fun onChange(selfChange: Boolean) {
                // שינויים מגיעים בצרורות (סריקה של תיקייה) - טעינה אחת בסוף.
                handler.removeCallbacks(bump)
                handler.postDelayed(bump, 800)
            }
        }
        context.contentResolver.registerContentObserver(android.provider.MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, true, observer)
        onDispose {
            handler.removeCallbacks(bump)
            context.contentResolver.unregisterContentObserver(observer)
        }
    }
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        // סריקה אינקרמנטלית בכל חזרה (רק קבצים חדשים/שהשתנו). לא מעלים כאן את
        // libraryVersion: קובץ שנכנס ל-MediaStore מגיע ל-observer שלמעלה, והטעינה
        // הראשונה כבר רצה ב-LaunchedEffect(libraryVersion).
        val obs = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                kotlin.concurrent.thread { runCatching { repository.scanMediaFolders() } }
            }
        }
        lifecycleOwner.lifecycle.addObserver(obs)
        onDispose { lifecycleOwner.lifecycle.removeObserver(obs) }
    }
    // הרשימה הקודמת נשארת עד שהחדשה מוכנה - בלי הבהוב ובלי לאבד את הפוקוס.
    var allSongs by remember { mutableStateOf(emptyList<com.future.music.data.Song>()) }
    LaunchedEffect(libraryVersion) {
        val fresh = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { repository.getAllSongs() }
        if (fresh != allSongs) allSongs = fresh
    }
    var renamingArtist by rememberSaveable { mutableStateOf<String?>(null) }
    val playerState = playerController.state

    // M-18/M-47: מיון שמות לפי Collator עברי, לא לפי קוד יוניקוד
    val nameCollator = remember {
        java.text.Collator.getInstance(java.util.Locale("he")).apply { strength = java.text.Collator.PRIMARY }
    }
    val artists = remember(allSongs) {
        allSongs.groupBy { it.artist }
            .map { (name, songs) -> ArtistGroup(name, songs.size) }
            .sortedWith { a, b -> nameCollator.compare(a.name, b.name) }
    }
    val albums = remember(allSongs) {
        allSongs.groupBy { it.albumId }
            .map { (id, songs) -> AlbumGroup(id, songs.first().album, songs.first().artist, songs.size) }
            .sortedWith { a, b -> nameCollator.compare(a.name, b.name) }
    }
    val favoriteIds = remember(dataVersion) { playlistStore.getFavoriteIds() }
    val favorites = remember(allSongs, favoriteIds) { allSongs.filter { it.id in favoriteIds } }
    // M-16: הספירה לא כוללת שירים שנמחקו מהמכשיר (בזמן שהספרייה עוד לא נטענה - בלי סינון)
    val playlists = remember(dataVersion, allSongs) {
        val all = playlistStore.getPlaylists()
        if (allSongs.isEmpty()) all else {
            val existing = allSongs.mapTo(HashSet()) { it.id }
            all.map { p -> p.copy(songIds = p.songIds.filter { it in existing }) }
        }
    }

    // שחזור התור מהפעם הקודמת - רק פעם אחת, ורק אם עדיין אין ניגון פעיל
    // (למשל אם ה-service כבר רץ מריצה קודמת של התהליך).
    LaunchedEffect(allSongs, playerState.isConnected) {
        if (playerState.isConnected) playerController.adoptLibrary(allSongs)
        if (!restoredLastQueue && allSongs.isNotEmpty() && playerState.isConnected && playerState.currentSong == null) {
            restoredLastQueue = true
            val last = playlistStore.getLastQueue()
            if (last != null) {
                val byId = allSongs.associateBy { it.id }
                val songs = last.songIds.mapNotNull { byId[it] }
                if (songs.isNotEmpty()) {
                    // האינדקס השמור הוא של התור המקורי: מחפשים את השיר הנוכחי לפי מזהה.
                    // אם הוא נמחק, מתחילים מהשיר הראשון מההתחלה.
                    val savedId = last.songIds.getOrNull(last.index)
                    val index = songs.indexOfFirst { it.id == savedId }
                    if (index >= 0) playerController.restoreQueue(songs, index, last.positionMs)
                    else playerController.restoreQueue(songs, 0, 0L)
                }
            }
        }
    }

    // שמירת מיקום/תור תקופתית כדי לתמוך בהמשך-מהיכן-שהפסקת בפתיחה הבאה.
    LaunchedEffect(playerState.currentSong?.id, playerState.queue.size) {
        val s = playerController.state
        if (s.queue.isNotEmpty()) playlistStore.saveLastQueue(s.queue.map { it.id }, s.currentIndex, s.positionMs)
    }
    LaunchedEffect(playerState.isPlaying) {
        while (playerController.state.isPlaying) {
            delay(5000)
            playerController.tick()
            val s = playerController.state
            if (s.queue.isNotEmpty()) playlistStore.saveLastPosition(s.currentIndex, s.positionMs)
        }
    }

    fun toggleFavorite(songId: Long) {
        playlistStore.toggleFavorite(songId)
        dataVersion++
    }

    fun togglePlaylistMembership(playlistId: Long, songId: Long) {
        val playlist = playlistStore.getPlaylists().find { it.id == playlistId }
        if (playlist != null && songId in playlist.songIds) {
            playlistStore.removeFromPlaylist(playlistId, songId)
        } else {
            playlistStore.addToPlaylist(playlistId, songId)
        }
        dataVersion++
    }

    // מקש Options פותח מכל מקום באפליקציה את התפריט הראשי (כל השירים/אמנים/
    // אלבומים/פלייליסטים/מועדפים/חיפוש) - עולה למעלה כי המסכים עצמם לא
    // מטפלים ב-Key.Menu, אז האירוע מבעבע לכאן מהילד הממוקד בפועל.
    fun openMainMenu() {
        if (current !is Route.Home) push(Route.Home)
    }

    // מקש Options הפיזי תמיד נחסם ברמת המערכת (FutureUI's StatusBarAccessibilityService
    // צורך אותו ללחיצה ארוכה ל"אפליקציות אחרונות") ומשודר כשידור גלובלי.
    // הרכיב המשותף onOptionsKeyPress הוא הדרך שכל שאר האפליקציות מאזינות לו;
    // כאן היה במקומו BroadcastReceiver ידני - אותה לוגיקה, בעותק נפרד.
    com.future.sharednav.nav.onOptionsKeyPress { openMainMenu() }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onKeyEvent { event ->
                if (event.type == KeyEventType.KeyDown && event.key == Key.Menu) {
                    openMainMenu()
                    true
                } else {
                    false
                }
            }
    ) {
    // כל push/pop מחליק בכיוון הניווט (ר' AnimatedBackStackHost).
    com.future.sharednav.components.AnimatedBackStackHost(backStack) { route ->
    when (route) {
        is Route.Home -> HomeScreen(
            theme = theme,
            playerState = playerState,
            onOpenAllSongs = { lastOpenedHomeItemId = "1"; push(Route.AllSongs) },
            onOpenArtists = { lastOpenedHomeItemId = "2"; push(Route.Artists) },
            onOpenAlbums = { lastOpenedHomeItemId = "3"; push(Route.Albums) },
            onOpenPlaylists = { lastOpenedHomeItemId = "4"; push(Route.Playlists) },
            onOpenFavorites = { lastOpenedHomeItemId = "5"; push(Route.Favorites) },
            onOpenSearch = { lastOpenedHomeItemId = "6"; push(Route.Search) },
            onOpenEqualizer = { lastOpenedHomeItemId = "7"; push(Route.Sound) },
            onOpenDevices = { lastOpenedHomeItemId = "8"; push(Route.Devices) },
            onOpenQueue = { lastOpenedHomeItemId = "9"; push(Route.Queue) },
            onOpenNowPlaying = { push(Route.NowPlaying) },
            onTogglePlay = playerController::togglePlayPause,
            lastOpenedItemId = lastOpenedHomeItemId,
        )

        is Route.AllSongs -> SongListScreen(
            title = tr("כל השירים"),
            songs = allSongs,
            theme = theme,
            playerState = playerState,
            onBack = ::pop,
            onPlaySong = { index -> playerController.playQueue(allSongs, index) },
            onOpenNowPlaying = { push(Route.NowPlaying) },
            onTogglePlay = playerController::togglePlayPause,
            emptyMessage = tr("לא נמצאה מוזיקה בטלפון"),
            // M-40: ברשימה ריקה - שורה בפוקוס לסריקה מחדש
            headerActionLabel = if (allSongs.isEmpty()) "סרוק מחדש" else null,
            onHeaderAction = if (allSongs.isEmpty()) {
                {
                    kotlin.concurrent.thread { runCatching { repository.scanMediaFolders(force = true) } }
                    libraryVersion++
                }
            } else null,
        )

        is Route.Artists -> ArtistsScreen(
            artists = artists,
            theme = theme,
            onBack = ::pop,
            onOpenArtist = { name -> push(Route.ArtistSongs(name)) },
        )

        is Route.ArtistSongs -> {
            val songs = remember(allSongs, route.artist) { allSongs.filter { it.artist == route.artist } }
            SongListScreen(
                title = route.artist,
                songs = songs,
                theme = theme,
                playerState = playerState,
                onBack = ::pop,
                onPlaySong = { index -> playerController.playQueue(songs, index) },
                onOpenNowPlaying = { push(Route.NowPlaying) },
                onTogglePlay = playerController::togglePlayPause,
                topBarTrailingIcon = FutureIcons.Edit,
                topBarTrailingDescription = tr("שינוי שם האמן"),
                onTopBarTrailingClick = { renamingArtist = route.artist },
            )
            renamingArtist?.let { artist ->
                NameInputDialog(
                    title = tr("שינוי שם האמן"),
                    theme = theme,
                    initialValue = artist,
                    confirmLabel = tr("שמור"),
                    onDismiss = { renamingArtist = null },
                    onConfirm = { newName ->
                        renamingArtist = null
                        if (newName.isNotBlank() && newName != artist) {
                            repository.renameArtist(artist, newName)
                            backStack[backStack.lastIndex] = Route.ArtistSongs(newName.trim())
                            libraryVersion++
                        }
                    },
                )
            }
        }

        is Route.Albums -> AlbumsScreen(
            albums = albums,
            theme = theme,
            onBack = ::pop,
            onOpenAlbum = { id, name -> push(Route.AlbumSongs(id, name)) },
        )

        is Route.AlbumSongs -> {
            val songs = remember(allSongs, route.albumId) { allSongs.filter { it.albumId == route.albumId } }
            SongListScreen(
                title = route.name,
                songs = songs,
                theme = theme,
                playerState = playerState,
                onBack = ::pop,
                onPlaySong = { index -> playerController.playQueue(songs, index) },
                onOpenNowPlaying = { push(Route.NowPlaying) },
                onTogglePlay = playerController::togglePlayPause,
            )
        }

        is Route.Playlists -> PlaylistsScreen(
            playlists = playlists,
            theme = theme,
            onBack = ::pop,
            onOpenPlaylist = { push(Route.PlaylistSongs(it.id, it.name)) },
            onCreatePlaylist = { name ->
                playlistStore.createPlaylist(name)
                dataVersion++
            },
        )

        is Route.PlaylistSongs -> {
            var showDeleteConfirm by remember(route.playlistId) { mutableStateOf(false) }
            val playlist = playlists.find { it.id == route.playlistId }
            val songs = remember(allSongs, playlist) {
                val byId = allSongs.associateBy { it.id }
                playlist?.songIds?.mapNotNull { byId[it] } ?: emptyList()
            }
            SongListScreen(
                title = route.name,
                songs = songs,
                theme = theme,
                playerState = playerState,
                onBack = ::pop,
                onPlaySong = { index -> playerController.playQueue(songs, index) },
                onOpenNowPlaying = { push(Route.NowPlaying) },
                onTogglePlay = playerController::togglePlayPause,
                emptyMessage = tr("אין שירים בפלייליסט הזה עדיין"),
                headerActionLabel = tr("הוספת שירים"),
                onHeaderAction = { push(Route.PlaylistAdd(route.playlistId, route.name)) },
                topBarTrailingIcon = FutureIcons.Delete,
                topBarTrailingDescription = tr("מחק פלייליסט"),
                onTopBarTrailingClick = { showDeleteConfirm = true },
            )
            if (showDeleteConfirm) {
                ConfirmDialog(
                    title = tr("מחיקת פלייליסט"),
                    message = tr("למחוק את \"{0}\"? הפעולה לא ניתנת לביטול.", route.name),
                    theme = theme,
                    onDismiss = { showDeleteConfirm = false },
                    onConfirm = {
                        playlistStore.deletePlaylist(route.playlistId)
                        dataVersion++
                        showDeleteConfirm = false
                        pop()
                    },
                )
            }
        }

        is Route.PlaylistAdd -> {
            val playlist = playlists.find { it.id == route.playlistId }
            PlaylistAddSongsScreen(
                playlistName = route.name,
                allSongs = allSongs,
                memberIds = playlist?.songIds ?: emptyList(),
                theme = theme,
                onToggle = { songId -> togglePlaylistMembership(route.playlistId, songId) },
                onBack = ::pop,
            )
        }

        is Route.Favorites -> SongListScreen(
            title = tr("מועדפים"),
            songs = favorites,
            theme = theme,
            playerState = playerState,
            onBack = ::pop,
            onPlaySong = { index -> playerController.playQueue(favorites, index) },
            onOpenNowPlaying = { push(Route.NowPlaying) },
            onTogglePlay = playerController::togglePlayPause,
            emptyMessage = tr("אין עדיין שירים מועדפים"),
            // M-51: במסך ריק - שורה בפוקוס שמובילה לכל השירים
            headerActionLabel = if (favorites.isEmpty()) "לכל השירים" else null,
            onHeaderAction = if (favorites.isEmpty()) ({ backStack[backStack.lastIndex] = Route.AllSongs }) else null,
        )

        is Route.Search -> SearchScreen(
            allSongs = allSongs,
            theme = theme,
            playerState = playerState,
            onBack = ::pop,
            onPlayResults = { songs, index -> playerController.playQueue(songs, index) },
            onOpenNowPlaying = { push(Route.NowPlaying) },
            onTogglePlay = playerController::togglePlayPause,
        )

        is Route.NowPlaying -> {
            val currentSongId = playerState.currentSong?.id
            NowPlayingScreen(
                theme = theme,
                playerState = playerState,
                isFavorite = currentSongId != null && currentSongId in favoriteIds,
                playlists = playlists,
                onBack = if (backStack.size > 1) ::pop else null,
                onTick = playerController::tick,
                onTogglePlay = playerController::togglePlayPause,
                onNext = playerController::skipToNext,
                onPrevious = playerController::skipToPrevious,
                onSeekRelative = playerController::seekRelative,
                onToggleShuffle = playerController::toggleShuffle,
                onCycleRepeat = playerController::cycleRepeatMode,
                onToggleFavorite = { currentSongId?.let(::toggleFavorite) },
                onTogglePlaylistMembership = { playlistId -> currentSongId?.let { togglePlaylistMembership(playlistId, it) } },
                onOpenDevices = { push(Route.Devices) },
                onOpenSound = { push(Route.Sound) },
                onOpenMenu = ::openMainMenu,
            )
        }

        is Route.Queue -> QueueScreen(
            playerState = playerState,
            theme = theme,
            onBack = ::pop,
            onPlayAt = playerController::playAtQueueIndex,
        )

        is Route.Sound -> EqualizerScreen(theme = theme, onBack = ::pop)

        is Route.Devices -> AudioDevicesScreen(
            theme = theme,
            onBack = ::pop,
            onOpenEqualizer = { push(Route.Sound) },
        )
    }
    }
    }
}

/** מחסנית הניווט נשמרת כרשימת מחרוזות (מסלול אחד בכל שורה) - שורדת מזעור ושחזור. */
private val backStackSaver = listSaver<SnapshotStateList<Route>, String>(
    save = { stack -> stack.map { it.encodeRoute() } },
    restore = { encoded ->
        val routes = encoded.mapNotNull { decodeRoute(it) }
        mutableStateListOf<Route>().apply { addAll(routes.ifEmpty { listOf(Route.NowPlaying) }) }
    },
)
