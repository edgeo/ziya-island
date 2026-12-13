package com.example.ziya

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import android.os.SystemClock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date

/** Spoken target of a question: the character for listening and picture questions. */
private fun Question.speechTarget(): String = if (kind == "word") {
    word?.takeIf { it.isNotBlank() } ?: answer.words.firstOrNull { it.isNotBlank() } ?: answer.char
} else answer.char

private data class PlaySession(
    val id: Int,
    val entry: Entry? = null,
    val step: Int = 0,
    val questions: List<Question> = emptyList(),
    val index: Int = 0,
    val wrong: Set<String> = emptySet(),
    val solved: Boolean = false,
    val writingComplete: Boolean = false,
    val newFriend: Boolean = false,
    val wasLearned: Boolean = false,
    val stationEnd: Int? = null,
    val opened: Boolean = false,
    val newFlower: Boolean = false,
    val missed: Set<String> = emptySet()
)

private enum class GameRoute {
    Today, KidCards, Lesson, Reward, Review, Treasure, Explore, Practice, Cards, Garden
}

private class GameUiState {
    val session = mutableStateOf<PlaySession?>(null)
    var serial = 0
}

private val GameRoute.isMainDestination: Boolean
    get() = this in setOf(GameRoute.Today, GameRoute.KidCards)

/** Parent-only screens stay reachable from the parent menu, never from the child home. */
private val GameRoute.isParentDestination: Boolean
    get() = this in setOf(GameRoute.Explore, GameRoute.Practice, GameRoute.Cards, GameRoute.Garden)

@Composable
fun GameApp() {
    val context = LocalContext.current
    val repository = remember { ContentRepository(context.applicationContext) }
    // Restore the cached route before decoding progress: saved positions may exceed APK content.
    val store by produceState<GameStore?>(null, repository) {
        value = withContext(Dispatchers.IO) {
            val initialContent = repository.load()
            GameStore(context.applicationContext, initialContent)
        }
    }
    val ready = store
    if (ready == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
    } else {
        LoadedGameApp(ready, repository)
    }
}

@Composable
private fun LoadedGameApp(store: GameStore, repository: ContentRepository) {
    val context = LocalContext.current
    val updatedAt = remember(store.content) {
        store.content.archive?.lastModified()?.takeIf { it > 0L }?.let {
            DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(it))
        }
    }
    val builtinChars = store.builtinChars
    val progress = store.progress
    val entries = store.entries
    val journey = store.journey()
    val learned = entries.filter { it.char in progress.known && it.char in progress.traced }
    // Shared by stories and collection rewards, without changing the progress schema.
    var reducedMotion by rememberSaveable { mutableStateOf(false) }
    val uiState = remember { GameUiState() }
    var page by rememberSaveable(stateSaver = androidx.compose.runtime.saveable.Saver<GameRoute, Boolean>(
        save = { it == GameRoute.KidCards },
        restore = { if (it) GameRoute.KidCards else GameRoute.Today },
    )) { mutableStateOf(GameRoute.Today) }
    var session by uiState.session
    var parentOpen by remember { mutableStateOf(false) }
    var memoryGameOpen by rememberSaveable { mutableStateOf(false) }
    var exitOpen by remember { mutableStateOf(false) }
    var foreground by remember { mutableStateOf(true) }
    var pauseRevision by remember { mutableIntStateOf(0) }
    val active = foreground && !parentOpen && !exitOpen
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var checking by remember { mutableStateOf(false) }
    var lastCheck by remember { mutableStateOf<Long?>(null) }
    var checkedAt by remember { mutableStateOf<String?>(null) }
    var pendingContent by remember { mutableStateOf<ContentSnapshot?>(null) }
    var updateStatus by remember { mutableStateOf(
        if (BuildConfig.CONTENT_MANIFEST_URL.isBlank()) "当前使用本地内容，暂未配置在线更新。"
        else "本地内容已就绪，可以离线游玩。"
    ) }
    fun checkContent(manual: Boolean) {
        // All callers run on Main; latch before launch so resume/start/taps share one request.
        if (checking) return
        val now = SystemClock.elapsedRealtime()
        if (!manual && lastCheck?.let { now - it < 10 * 60 * 1000L } == true) return
        lastCheck = now
        if (BuildConfig.CONTENT_MANIFEST_URL.isBlank()) {
            updateStatus = "当前使用本地内容，暂未配置在线更新。"
            return
        }
        checking = true
        updateStatus = "正在检查内容更新，仍可继续游玩。"
        scope.launch {
            try {
                val version = maxOf(store.content.version, pendingContent?.version ?: 0L)
                val snapshot = withContext(Dispatchers.IO) {
                    repository.refresh(BuildConfig.CONTENT_MANIFEST_URL, version, store::validateContent)
                }
                checkedAt = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date())
                if (snapshot != null && snapshot.version > version) pendingContent = snapshot
                updateStatus = if (pendingContent != null) "新内容已保存，离开当前课程后启用。"
                    else "已是最新内容，可以继续离线游玩。"
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                updateStatus = "暂时未能更新，可点击检查重试。已有内容和学习进度不受影响。"
            } finally {
                checking = false
            }
        }
    }
    LaunchedEffect(Unit) { checkContent(false) }
    // Never replace story/question inputs during a lesson, challenge, or its reward screen.
    // Any other page (child home, review, or a parent page) may apply the update.
    LaunchedEffect(pendingContent, page, foreground, memoryGameOpen) {
        val snapshot = pendingContent
        if (snapshot != null && foreground && !memoryGameOpen && page !in setOf(
                GameRoute.Lesson, GameRoute.Review, GameRoute.Reward, GameRoute.Treasure,
            )
        ) {
            try {
                store.applyContent(snapshot)
                pendingContent = null
                updateStatus = "内容已更新，可以继续离线游玩。"
            } catch (_: Exception) {
                pendingContent = null
                updateStatus = "新内容暂未启用，可点击检查重试。已有内容仍可使用。"
            }
        }
    }
    val voice = remember { AndroidVoice(context) { message ->
        scope.launch { snackbar.currentSnackbarData?.dismiss(); snackbar.showSnackbar(message) }
    } }
    val lifecycleOwner = context as LifecycleOwner
    DisposableEffect(lifecycleOwner, voice) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP || event == Lifecycle.Event.ON_PAUSE) {
                if (event == Lifecycle.Event.ON_PAUSE) pauseRevision++
                foreground = false
                voice.stop()
            } else if (event == Lifecycle.Event.ON_RESUME) {
                foreground = true
                checkContent(false)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer); voice.close() }
    }
    // Stop at mute/modal/navigation/lifecycle event sources, not in a broad effect that
    // could run after the next page has already started its narration.
    fun isActive() = foreground && !parentOpen && !exitOpen
    val writingInstruction = "从圆点出发，顺着箭头写。"
    val audioSession = session
    val audioPosition = if (page == GameRoute.Lesson) audioSession?.step else audioSession?.index
    // One spoken prompt per visible step. Resuming or closing a modal is deliberately not an
    // invitation to repeat a question the child has already seen.
    LaunchedEffect(page, audioSession?.id, audioPosition) {
        val s = audioSession
        val text = when {
            page == GameRoute.Lesson && s?.step == 3 -> writingInstruction
            page == GameRoute.Lesson && s != null && s.step in 1..2 ->
                s.questions.getOrNull(s.step - 1)?.let { if (it.kind == "picture") KidPrompts.Picture else it.speechTarget() }
            page == GameRoute.Review && s != null -> s.questions.getOrNull(s.index)?.let {
                if (it.kind == "picture") KidPrompts.Picture else it.speechTarget()
            }
            else -> null
        }
        if (text != null && isActive() && store.progress.sound) {
            voice.speak(text, true) { }
        }
    }

    fun save(value: Progress) { store.updateProgress(value) }
    fun speak(text: String) { if (isActive()) voice.speak(text, store.progress.sound) }
    fun home(destination: GameRoute = GameRoute.Today) {
        voice.stop()
        memoryGameOpen = false
        exitOpen = false
        session = null
        page = destination
    }
    fun openMemoryGame() {
        voice.stop()
        memoryGameOpen = true
    }
    fun requestExit() {
        voice.stop()
        if (page == GameRoute.Lesson || page == GameRoute.Review || page == GameRoute.Treasure && session?.opened == false) {
            exitOpen = true
        } else home()
    }
    fun beginLesson(entry: Entry) {
        if (!active) return
        if (store.awaitingContent) {
            updateStatus = "需要重新下载在线内容以恢复学习进度。"
            voice.stop()
            parentOpen = true
            return
        }
        val p = store.progress
        val j = store.journey()
        val canonical = store.entries.firstOrNull { it.char == entry.char } ?: return
        if (!(canonical.char in p.known && canonical.char in p.traced) && canonical.char != j.next?.char) return
        val recognize = store.round(listOf(canonical), "pinyin").firstOrNull() ?: return
        // A short lesson is listen + picture; a character without a scene falls back to a word.
        val second = store.round(listOf(canonical), "picture").firstOrNull()?.takeIf { it.kind == "picture" }
            ?: store.round(listOf(canonical), "word").firstOrNull() ?: return
        voice.stop()
        if (p.sound) voice.preloadCharacterComplete()
        session = PlaySession(id = ++uiState.serial, entry = canonical, questions = listOf(recognize, second),
            wasLearned = canonical.char in p.known && canonical.char in p.traced)
        save(p.copy(lastChar = canonical.char))
        page = GameRoute.Lesson
    }
    fun startRound(targets: List<Entry>, mode: String = "mixed", stationEnd: Int? = null) {
        if (!active) return
        if (store.awaitingContent) {
            updateStatus = "需要重新下载在线内容以恢复学习进度。"
            voice.stop()
            parentOpen = true
            return
        }
        val p = store.progress
        val available = store.entries.filter { it.char in p.known && it.char in p.traced }
        val requested = targets.map { it.char }.toSet()
        val safe = available.filter { it.char in requested }
        if (safe.isEmpty() || safe.size != requested.size) return
        // A station round must be either the current gate or an exact claimed station.
        // Free practice never receives a stationEnd, even when its targets happen to match.
        if (stationEnd != null) {
            val j = store.journey()
            val requestedChars = safe.map { it.char }.toSet()
            val current = j.readyForReview && stationEnd == j.end && requestedChars == j.batch.map { it.char }.toSet()
            var end = 0
            val claimed = p.stationBatches(store.entries).any { batch ->
                end += batch.size
                end == stationEnd && end <= p.reviewedThrough && requestedChars == batch.map { it.char }.toSet()
            }
            if (!current && !claimed) return
        }
        // Distractors come from the rest of the dictionary, never from the characters being
        // asked in this round: each question then has exactly one familiar character among
        // its choices, and a round always offers three options even for a first character.
        val questions = store.round(safe, mode, store.entries.filter { it.char !in requested })
        if (questions.isEmpty()) return
        voice.stop()
        session = PlaySession(id = ++uiState.serial, questions = questions, stationEnd = stationEnd)
        page = GameRoute.Review
    }
    fun replayStation(batch: List<Entry>) {
        val batches = store.progress.stationBatches(store.entries)
        var end = 0
        for (canonical in batches) {
            end += canonical.size
            if (canonical.map { it.char } == batch.map { it.char } && end <= store.progress.reviewedThrough) {
                startRound(canonical, stationEnd = end)
                return
            }
        }
    }
    fun continueJourney() {
        if (!active) return
        val j = store.journey()
        if (j.readyForReview) startRound(j.batch, stationEnd = j.end)
        else if (j.complete) replayStation(store.progress.stationBatches(store.entries).lastOrNull().orEmpty())
        else j.next?.let { beginLesson(it) }
    }
    /** One tap answers: correct collects, wrong marks and speaks a hint. Nothing is deducted. */
    fun answer(q: Question, s: PlaySession, picked: String) {
        if (!active || s.solved) return
        if (q.options.none { it.char == picked } || picked in s.wrong) return
        if (picked != q.answer.char) {
            // A wrong tap only marks the tile and speaks the hint; the child may retry freely.
            session = s.copy(wrong = s.wrong + picked, missed = s.missed + q.answer.char)
            voice.speak(KidPrompts.Retry, store.progress.sound)
            return
        }
        // Set the in-memory latch before persistence/audio: rapid taps cannot award twice.
        session = s.copy(solved = true)
        if (page == GameRoute.Review) {
            val p = store.progress
            save(p.copy(stars = p.stars + 1).recordPractice(q.answer.char))
        }
        voice.chime(store.progress.sound)
    }
    fun nextStep() {
        if (!active || page != GameRoute.Lesson) return
        val s = session ?: return
        if (s.step !in 0..2 || s.step != 0 && !s.solved) return
        voice.stop()
        session = s.copy(step = s.step + 1, wrong = emptySet(), solved = false)
    }
    fun finishLesson() {
        if (!active || page != GameRoute.Lesson) return
        val s = session ?: return
        val entry = s.entry ?: return
        if (s.step != 3 || !s.writingComplete) return
        val p = store.progress
        val first = !s.wasLearned
        page = GameRoute.Reward
        session = s.copy(newFriend = first)
        save(p.copy(known = p.known + entry.char, traced = p.traced + entry.char,
            stars = p.stars + if (entry.char !in p.known) 1 else 0).recordPractice(entry.char))
        // The page guard above consumes this collection before persistence/audio. This
        // event (not a composition effect) also celebrates intentional relearning once.
        voice.chime(p.sound, VoiceEffect.CharacterComplete)
    }
    fun nextQuestion() {
        if (!active || page != GameRoute.Review) return
        val s = session ?: return
        if (!s.solved) return
        voice.stop()
        if (s.index == s.questions.lastIndex) {
            session = s.copy(opened = s.stationEnd == null)
            page = GameRoute.Treasure
        } else session = s.copy(index = s.index + 1, wrong = emptySet(), solved = false)
    }
    fun openTreasure() {
        if (!active || page != GameRoute.Treasure) return
        val s = session ?: return
        val end = s.stationEnd ?: return
        if (s.opened) return
        val p = store.progress
        val j = store.journey()
        val answers = s.questions.map { it.answer.char }.toSet()
        // Claimable as the live gate, or as a station legitimately started earlier whose review was
        // already completed before appended characters grew journey.end (1–2 character tail stations).
        val currentStation = j.readyForReview && j.end == end && j.batch.map { it.char }.toSet() == answers
        val completedStart = end > p.reviewedThrough && end <= store.entries.size &&
            store.entries.subList(p.reviewedThrough, end).map { it.char }.toSet() == answers &&
            store.entries.subList(p.reviewedThrough, end).all { it.char in p.known && it.char in p.traced }
        val eligible = end > p.reviewedThrough && (currentStation || completedStart)
        session = s.copy(opened = true, newFlower = eligible)
        // This is deliberately the only write to reviewedThrough in the application shell. The claimed
        // boundary is frozen in the same save so a short station survives later dictionary growth.
        if (eligible) save(p.copy(reviewedThrough = end, stationEnds = p.claimedStationEnds() + end))
        voice.chime(store.progress.sound, VoiceEffect.Treasure)
    }

    BackHandler(enabled = parentOpen || exitOpen || page != GameRoute.Today) {
        when {
            parentOpen -> { voice.stop(); parentOpen = false }
            exitOpen -> exitOpen = false
            else -> requestExit()
        }
    }
    val kidHome = page.isMainDestination
    val parentMode = page.isParentDestination
    val narrow = LocalConfiguration.current.screenWidthDp < 600
    val systemReduced = systemAnimationsDisabled(context)
    Scaffold(
        modifier = Modifier.fillMaxSize(),
        contentWindowInsets = WindowInsets.safeDrawing,
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            val iconModifier = if (narrow) Modifier.size(52.dp) else Modifier
            val verticalPadding = if (narrow) 4.dp else 8.dp
            if (kidHome) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                        .padding(horizontal = 16.dp, vertical = verticalPadding),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    KidIconButton(
                        icon = if (page == GameRoute.Today) ZiyaGlyph.Settings else ZiyaGlyph.ArrowBack,
                        description = if (page == GameRoute.Today) "家长设置" else "回首页",
                        onClick = { if (page == GameRoute.Today) { voice.stop(); parentOpen = true } else home() },
                        modifier = iconModifier,
                        tag = if (page == GameRoute.Today) "kid-settings" else "kid-back",
                    )
                    Spacer(Modifier.weight(1f))
                    KidIconButton(
                        icon = if (progress.sound) ZiyaGlyph.Speaker else ZiyaGlyph.Muted,
                        description = if (progress.sound) "关闭声音" else "开启声音",
                        onClick = { voice.stop(); save(store.progress.copy(sound = !store.progress.sound)) },
                        modifier = iconModifier,
                        tag = "kid-sound",
                    )
                }
            } else if (parentMode) {
                Surface(color = MaterialTheme.colorScheme.background) {
                    Column(Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)).padding(horizontal = 12.dp)) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            TextButton(onClick = { home() }, modifier = Modifier.heightIn(min = 48.dp)) {
                                ZiyaIcon(ZiyaGlyph.ArrowBack)
                                Spacer(Modifier.width(4.dp))
                                Text("回首页")
                            }
                            Spacer(Modifier.weight(1f))
                            Text("★ ${progress.stars}", color = MaterialTheme.colorScheme.primary,
                                style = MaterialTheme.typography.titleMedium)
                            TextButton(onClick = { voice.stop(); parentOpen = true },
                                modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).semantics { contentDescription = "设置" },
                                contentPadding = PaddingValues(8.dp)) { ZiyaIcon(ZiyaGlyph.Settings) }
                        }
                        Row(
                            Modifier.fillMaxWidth().padding(bottom = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            listOf(
                                Triple(GameRoute.Explore, "探索", ZiyaGlyph.Island),
                                Triple(GameRoute.Practice, "练习", ZiyaGlyph.Ear),
                                Triple(GameRoute.Cards, "字卡", ZiyaGlyph.Cards),
                                Triple(GameRoute.Garden, "花园", ZiyaGlyph.Flower),
                            ).forEach { (destination, label, icon) ->
                                FilterChip(
                                    selected = page == destination,
                                    onClick = { home(destination) },
                                    label = { Text(label) },
                                    leadingIcon = { ZiyaIcon(icon, modifier = Modifier.size(18.dp)) },
                                    modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                                        .testTag("destination-${destination.name.lowercase()}"),
                                )
                            }
                        }
                    }
                }
            } else {
                Surface(color = KidCream) {
                    Column(Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)).padding(horizontal = 16.dp, vertical = verticalPadding)) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            KidIconButton(
                                icon = ZiyaGlyph.ArrowBack,
                                description = "返回",
                                onClick = { requestExit() },
                                modifier = iconModifier,
                                tag = "kid-back",
                            )
                            Spacer(Modifier.weight(1f))
                            val total = when (page) {
                                GameRoute.Lesson -> 4
                                GameRoute.Review -> session?.questions?.size ?: 1
                                else -> 1
                            }
                            val current = when (page) {
                                GameRoute.Lesson -> session?.step ?: 0
                                GameRoute.Review -> (session?.index ?: 0) + if (session?.solved == true) 1 else 0
                                else -> 1
                            }
                            if (page == GameRoute.Lesson || page == GameRoute.Review) {
                                KidProgressDots(total.coerceAtLeast(1), current.coerceIn(0, total.coerceAtLeast(1) - 1))
                            }
                        }
                    }
                }
            }
        },
        bottomBar = {
            if (page == GameRoute.Lesson || page == GameRoute.Review) {
                val s = session
                val buttonHeight = if (narrow) 68.dp else 88.dp
                KidFooter {
                    if (page == GameRoute.Lesson) {
                        KidBigButton(
                            label = when (s?.step) {
                                0 -> "我懂啦"
                                1, 2 -> "下一题"
                                else -> "收下字卡"
                            },
                            onClick = { if (s?.step == 3) finishLesson() else nextStep() },
                            height = buttonHeight,
                            enabled = active && s != null &&
                                (s.step == 0 || s.step in 1..2 && s.solved || s.step == 3 && s.writingComplete),
                            icon = if (s?.step == 3) ZiyaGlyph.Cards else ZiyaGlyph.ArrowForward,
                            tag = "lesson-next",
                        )
                    } else {
                        KidBigButton(
                            label = if (s?.index == s?.questions?.lastIndex) "收获" else "下一题",
                            onClick = { nextQuestion() },
                            height = buttonHeight,
                            enabled = active && s?.solved == true,
                            icon = if (s?.index == s?.questions?.lastIndex) ZiyaGlyph.Chest else ZiyaGlyph.ArrowForward,
                            tag = "review-next",
                        )
                    }
                }
            }
        }
    ) { insets ->
        CompositionLocalProvider(LocalKidReduced provides systemReduced) {
        Box(Modifier.fillMaxSize().padding(insets).consumeWindowInsets(insets)) {
            key(page) {
            Column(Modifier.fillMaxSize().kidEntrance()) {
                store.warning?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(12.dp)) }
                when (page) {
                    GameRoute.Today -> KidHomeScreen(
                        entries = entries, progress = progress, journey = journey,
                        onStart = { continueJourney() },
                        onReview = { home(GameRoute.KidCards) },
                        onSpeak = { speak(it) },
                        onPlayMemory = ::openMemoryGame,
                    )
                    GameRoute.KidCards -> KidReviewScreen(
                        learned = learned,
                        onSpeak = { speak(it) },
                        onStartReview = { startRound(learned.shuffled().take(5), "mixed") },
                        onHome = { home() },
                        onPlayMemory = ::openMemoryGame,
                    )
                    GameRoute.Explore -> AdventureScreen(entries, progress, journey, { continueJourney() }, { beginLesson(it) })
                    GameRoute.Practice -> PracticeScreen(learned,
                        onPractice = { mode -> startRound(learned.shuffled().take(5), mode) },
                        onContinue = { continueJourney() }, onLesson = { beginLesson(it) })
                    GameRoute.Cards -> LibraryScreen(entries, learned.map { it.char }.toSet(), { speak(it) }, { beginLesson(it) },
                        nextChar = journey.next?.char, customChars = entries.map { it.char }.toSet() - builtinChars,
                        onDetailOpened = { text ->
                            voice.stop()
                            if (isActive() && store.progress.sound) voice.speak(text, true) { }
                        }, onDetailClosed = { voice.stop() })
                    GameRoute.Garden -> GardenScreen(entries, progress) { batch -> replayStation(batch) }
                    GameRoute.Lesson -> session?.let { s -> s.entry?.let { entry ->
                        key(s.id, s.step) {
                            when (s.step) {
                                0 -> KidLearnScreen(
                                    entry = entry, active = active, content = store.content,
                                    soundEnabled = progress.sound,
                                    onSpeak = { speak(it) },
                                    onNarrate = { text, finished ->
                                        if (isActive() && page == GameRoute.Lesson && session?.id == s.id && session?.step == 0) {
                                            voice.speak(text, store.progress.sound, finished)
                                        } else finished(false)
                                    },
                                    onStopSpeech = { voice.stop() },
                                    pauseRevision = pauseRevision,
                                    modifier = Modifier.testTag("lesson-step-1"),
                                )
                                1, 2 -> s.questions.getOrNull(s.step - 1)?.let { q ->
                                    KidQuestionScreen(
                                        question = q, content = store.content,
                                        wrong = s.wrong, solved = s.solved,
                                        onSelect = { char ->
                                            val now = session
                                            if (active && now?.id == s.id && now.step == s.step) answer(q, now, char)
                                        },
                                        onSpeak = { speak(it) },
                                        modifier = Modifier.testTag("lesson-step-${s.step + 1}"),
                                        showStarReward = false,
                                    )
                                }
                                else -> BoxWithConstraints(
                                    Modifier.fillMaxSize().background(KidCream).testTag("lesson-step-4"),
                                ) {
                                    val wide = maxWidth > maxHeight
                                    val writingHeight = (maxHeight - 24.dp).coerceAtLeast(360.dp)
                                    val card = @Composable {
                                        if (narrow) {
                                            Row(
                                                Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                KidHanzi(entry.char, 56.sp)
                                                Text(entry.pinyin, color = KidGreen, fontSize = 24.sp,
                                                    fontWeight = FontWeight.Bold)
                                            }
                                        } else KidCard {
                                            Text(entry.pinyin, color = KidGreen, fontSize = 26.sp,
                                                fontWeight = FontWeight.Bold)
                                            KidHanzi(entry.char, if (wide) 120.sp else 150.sp)
                                        }
                                    }
                                    val canvas = @Composable {
                                        StrokePractice(entry, active, onComplete = {
                                            val now = session
                                            if (active && page == GameRoute.Lesson && now?.id == s.id && now.step == 3 && !now.writingComplete) {
                                                session = now.copy(writingComplete = true)
                                                val p = store.progress
                                                save(p.copy(traced = p.traced + entry.char))
                                            }
                                        }, modifier = Modifier.fillMaxWidth()
                                            .then(if (wide) Modifier.heightIn(max = writingHeight) else Modifier), onReset = {
                                            val now = session
                                            if (page == GameRoute.Lesson && now?.id == s.id && now.step == 3) {
                                                session = now.copy(writingComplete = false)
                                            }
                                        }, onSpeak = { speak(writingInstruction) })
                                    }
                                    Column(
                                        Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                                            .padding(horizontal = 20.dp, vertical = if (narrow) 4.dp else 12.dp),
                                        verticalArrangement = Arrangement.spacedBy(if (narrow) 4.dp else 16.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                    ) {
                                        if (wide) {
                                            Row(
                                                Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.spacedBy(24.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Box(Modifier.weight(1f)) { card() }
                                                Box(Modifier.weight(1f)) { canvas() }
                                            }
                                        } else {
                                            card()
                                            canvas()
                                        }
                                    }
                                }
                            }
                        }
                    } }
                    GameRoute.Reward -> session?.let { s -> s.entry?.let { entry ->
                        KidDoneScreen(entry, s.newFriend, { continueJourney() }, { home() }, reduceMotion = reducedMotion)
                    } }
                    GameRoute.Review -> session?.let { s -> s.questions.getOrNull(s.index)?.let { q ->
                        key(s.id, s.index) {
                            KidQuestionScreen(
                                question = q, content = store.content,
                                wrong = s.wrong, solved = s.solved,
                                onSelect = { char ->
                                    val now = session
                                    if (active && now?.id == s.id && now.index == s.index) answer(q, now, char)
                                },
                                onSpeak = { speak(it) },
                                modifier = Modifier.testTag("review-question"),
                            )
                        }
                    } }
                    GameRoute.Treasure -> session?.let { s ->
                        TreasureScreen(practice = s.stationEnd == null, opened = s.opened, newFlower = s.newFlower,
                            missedCount = s.missed.size, onOpen = { openTreasure() },
                            onHome = {
                                if (!s.opened) requestExit()
                                else if (s.stationEnd != null) home() else home(GameRoute.KidCards)
                            }, onRetry = {
                                if (s.opened) startRound(entries.filter { it.char in s.missed })
                            }, answers = s.questions.map { it.answer }.distinctBy { it.char }, onSpeak = { speak(it) })
                    }
                }
            }
            }
        }
        }
    }
    if (memoryGameOpen && kidHome) {
        KidMemoryGame(
            learned = if (page == GameRoute.Today && learned.size < 3) learned + journey.batch else learned,
            onSpeak = ::speak,
            onStopSpeech = { voice.stop() },
            onClose = {
                voice.stop()
                memoryGameOpen = false
            },
        )
    }
    if (exitOpen) AlertDialog(
        onDismissRequest = { exitOpen = false }, title = { Text(if (page == GameRoute.Treasure) "宝箱还没打开呢" else "想休息一下吗？") },
        text = { Text("星星和完整跟写记录会保留。未结课的字不会解锁下一字，未领宝箱的挑战下次重新开始。") },
        confirmButton = { TextButton(onClick = { exitOpen = false }, modifier = Modifier.heightIn(min = 48.dp)) {
            ZiyaIcon(ZiyaGlyph.Play); Spacer(Modifier.width(8.dp)); Text("继续")
        } },
        dismissButton = { TextButton(onClick = { home() }, modifier = Modifier.heightIn(min = 48.dp)) {
            ZiyaIcon(ZiyaGlyph.Island); Spacer(Modifier.width(8.dp)); Text("回首页")
        } }
    )
    if (parentOpen) ContentUpdatePanel(
        version = store.content.version,
        updatedAt = updatedAt,
        checkedAt = checkedAt,
        status = updateStatus,
        checking = checking,
        pendingVersion = pendingContent?.version,
        onCheck = { checkContent(true) },
        onDismiss = { voice.stop(); parentOpen = false },
        onOpenParentPages = { voice.stop(); parentOpen = false; home(GameRoute.Explore) },
    )
}
