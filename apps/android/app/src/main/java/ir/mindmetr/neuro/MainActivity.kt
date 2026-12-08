package ir.mindmetr.neuro

import android.content.Intent
import android.content.res.Configuration
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import dagger.hilt.android.AndroidEntryPoint
import ir.mindmetr.neuro.database.CachedContent
import ir.mindmetr.neuro.design.NeuroTheme
import ir.mindmetr.neuro.design.SectionCard
import ir.mindmetr.neuro.feature.lessons.Illustration
import ir.mindmetr.neuro.feature.lessons.LessonVideo
import java.util.Locale
import java.util.UUID

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    private val vm: NeuroViewModel by viewModels()
    private var incoming by mutableStateOf<Pair<String, String>?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        incoming = intent.appLink()
        setContent { NeuroAppContent(vm, incoming) { incoming = null } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        incoming = intent.appLink()
    }
}

private fun Intent.appLink(): Pair<String, String>? {
    val uri = data ?: return null
    if (action != Intent.ACTION_VIEW || uri.scheme != "https" || uri.host != "neuro.mindmetr.ir") return null
    val parts = uri.pathSegments
    return if (parts.size == 2 && parts[0] in setOf("lesson", "module") &&
        parts[1].matches(Regex("[a-zA-Z0-9_-]{1,100}"))) parts[0] to parts[1] else null
}

private enum class Destination(val route: String, val label: Int, val icon: String) {
    HOME("home", R.string.home, "⌂"),
    LEARNING("education", R.string.education, "▤"),
    QUIZ("quizzes", R.string.quizzes, "✓"),
    PROGRESS("progress", R.string.progress, "◔"),
    PROFILE("profile", R.string.profile, "◉"),
}

internal val audiences = linkedMapOf(
    "family" to R.string.family, "nursing" to R.string.nursing, "intern" to R.string.intern,
    "resident" to R.string.resident, "psychiatrist" to R.string.psychiatrist,
)

@Composable
private fun NeuroAppContent(vm: NeuroViewModel, incoming: Pair<String, String>?, handled: () -> Unit) {
    val tag by vm.language.collectAsStateWithLifecycle()
    val theme by vm.theme.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val base = LocalConfiguration.current
    val locale = remember(tag) { Locale.forLanguageTag(tag) }
    val localized = remember(base, locale) {
        Configuration(base).apply { setLocale(locale); setLayoutDirection(locale) }
    }
    val localizedContext = remember(context, localized) { context.createConfigurationContext(localized) }
    CompositionLocalProvider(
        LocalContext provides localizedContext,
        LocalConfiguration provides localized,
        LocalLayoutDirection provides if (tag == "en") LayoutDirection.Ltr else LayoutDirection.Rtl,
    ) {
        NeuroTheme(dark = when (theme) {
            "dark" -> true
            "light" -> false
            else -> isSystemInDarkTheme()
        }) {
            NeuroNavigation(vm, tag == "en", incoming, handled)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NeuroNavigation(vm: NeuroViewModel, english: Boolean, incoming: Pair<String, String>?, handled: () -> Unit) {
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route
    val content by vm.catalog.collectAsStateWithLifecycle()
    val learning by vm.learning.collectAsStateWithLifecycle()
    val loading by vm.loading.collectAsStateWithLifecycle()
    val failed by vm.loadFailed.collectAsStateWithLifecycle()
    val online by vm.online.collectAsStateWithLifecycle()
    val profile by vm.profile.collectAsStateWithLifecycle()
    val snack = remember { SnackbarHostState() }
    val context = LocalContext.current
    LaunchedEffect(incoming) {
        incoming?.let {
            nav.navigate("content/${it.second}") { launchSingleTop = true }
            handled()
        }
    }
    LaunchedEffect(vm, context) {
        vm.messages.collect { notice ->
            snack.showSnackbar(context.getString(when (notice) {
                UiNotice.NETWORK -> R.string.notice_network
                UiNotice.AUTH -> R.string.notice_auth
                UiNotice.CONFLICT -> R.string.notice_conflict
                UiNotice.INVALID -> R.string.notice_invalid
                UiNotice.GENERIC -> R.string.notice_generic
                UiNotice.LOGIN_REQUIRED -> R.string.notice_login
                UiNotice.SAVED -> R.string.notice_saved
            }))
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.app_name)) },
                navigationIcon = {
                    if (route == "content/{id}") TextButton(onClick = { nav.popBackStack() }) {
                        Text(stringResource(R.string.back))
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snack) },
        bottomBar = {
            NavigationBar {
                Destination.entries.forEach { destination ->
                    NavigationBarItem(
                        selected = route == destination.route,
                        onClick = {
                            nav.navigate(destination.route) {
                                popUpTo(Destination.HOME.route) { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        icon = { Text(destination.icon, style = MaterialTheme.typography.titleLarge) },
                        label = { Text(stringResource(destination.label)) },
                    )
                }
            }
        },
    ) { insets ->
        Column(Modifier.fillMaxSize().padding(insets)) {
            if (!online) Surface(color = MaterialTheme.colorScheme.secondaryContainer) {
                Text(stringResource(R.string.offline), Modifier.fillMaxWidth().padding(12.dp))
            }
            PullToRefreshBox(isRefreshing = loading, onRefresh = vm::refresh, modifier = Modifier.weight(1f)) {
                NavHost(nav, Destination.HOME.route, modifier = Modifier.fillMaxSize()) {
                    composable(Destination.HOME.route) {
                        Screen {
                            Header(R.string.overview)
                            val audienceId = profile?.audience ?: "family"
                            SectionCard(stringResource(audiences.getValue(audienceId))) {
                                Button(onClick = { nav.navigate(Destination.LEARNING.route) }) {
                                    Text(stringResource(R.string.continue_learning))
                                }
                            }
                            val recommended = content.filter { audienceId in it.audiences.split(",") }
                            val dashboard = (recommended + content.filter {
                                it.kind == "module" && it.audiences.isBlank()
                            }).distinctBy { it.id }
                            ContentList(dashboard, english, loading, failed, nav, vm::refresh)
                        }
                    }
                    composable(Destination.LEARNING.route) {
                        Screen {
                            Header(R.string.library)
                            var query by rememberSaveable { mutableStateOf("") }
                            OutlinedTextField(
                                query, { query = it }, label = { Text(stringResource(R.string.search)) },
                                modifier = Modifier.fillMaxWidth(), singleLine = true,
                            )
                            val filtered = if (query.isBlank()) content.filter { it.kind == "module" } else content.filter {
                                it.title.contains(query.trim(), true) || it.titleEn.contains(query.trim(), true)
                            }
                            ContentList(filtered, english, loading, failed, nav, vm::refresh)
                        }
                    }
                    composable(Destination.QUIZ.route) {
                        Screen {
                            Header(R.string.quizzes)
                            ContentList(content.filter { it.kind in setOf("quiz", "assessment", "flashcard") }, english, loading, failed, nav, vm::refresh)
                        }
                    }
                    composable(Destination.PROGRESS.route) {
                        Screen {
                            Header(R.string.progress)
                            Text(stringResource(R.string.pending, learning.pending))
                            ContentList(content.filter { learning.values["progress" to it.id] == "complete" }, english, false, false, nav, vm::refresh)
                            Header(R.string.certificates)
                            val certificates = learning.values.filterKeys { it.first == "certificate" }
                            if (certificates.isEmpty()) Text(stringResource(R.string.empty))
                            certificates.forEach { (key, code) ->
                                val module = content.firstOrNull { it.id == key.second }
                                SectionCard(module?.label(english) ?: key.second) {
                                    SelectionContainer { Text(code) }
                                }
                            }
                            Header(R.string.bookmarks)
                            ContentList(content.filter { learning.values["bookmark" to it.id] == "true" }, english, false, false, nav, vm::refresh)
                            Header(R.string.downloads)
                            ContentList(content.filter { it.downloaded }, english, false, false, nav, vm::refresh)
                        }
                    }
                    composable(Destination.PROFILE.route) { ProfileScreen(vm, profile) }
                    composable("content/{id}") { backstack ->
                        val id = backstack.arguments?.getString("id")
                        val item = content.firstOrNull { it.id == id }
                        Screen {
                            if (item == null) {
                                if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
                                else {
                                    Text(stringResource(R.string.missing))
                                    TextButton(onClick = vm::refresh) { Text(stringResource(R.string.retry)) }
                                }
                            } else {
                                Text(item.label(english), Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineMedium)
                                ContentDetail(item, english, learning, vm)
                                val children = content.filter { it.parentId == item.id }
                                if (children.isNotEmpty()) ContentList(children, english, false, false, nav, vm::refresh)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun Screen(content: @Composable ColumnScope.() -> Unit) {
    Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier.widthIn(max = 720.dp).fillMaxWidth().padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            content = content,
        )
    }
}

@Composable
internal fun Header(text: Int) {
    Text(stringResource(text), Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
}

private fun CachedContent.label(english: Boolean) = if (english) titleEn.ifBlank { title } else title

@Composable
private fun ContentList(
    items: List<CachedContent>, english: Boolean, loading: Boolean, failed: Boolean,
    nav: NavHostController, refresh: () -> Unit,
) {
    if (items.isEmpty()) {
        when {
            loading -> repeat(3) {
                Surface(
                    Modifier.fillMaxWidth().height(64.dp),
                    shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceVariant,
                ) {}
            }
            failed -> {
                Text(stringResource(R.string.error))
                TextButton(onClick = refresh) { Text(stringResource(R.string.retry)) }
            }
            else -> Text(stringResource(R.string.empty))
        }
    } else {
        items.forEach { item ->
            Card(onClick = { nav.navigate("content/${item.id}") }, modifier = Modifier.fillMaxWidth()) {
                Text(item.label(english), Modifier.padding(18.dp), style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}

@Composable
private fun ContentDetail(item: CachedContent, english: Boolean, learning: LearningState, vm: NeuroViewModel) {
    val body = if (english) item.bodyEn.ifBlank { item.body } else item.body
    when (item.kind) {
        "quiz", "assessment" -> Quiz(item, body, learning, vm)
        "flashcard" -> {
            var revealed by rememberSaveable(item.id) { mutableStateOf(false) }
            if (revealed) Text(body)
            else Button(onClick = { revealed = true }) { Text(stringResource(R.string.reveal)) }
        }
        else -> {
            body.lineSequence().filter { it.isNotBlank() }.forEach { line ->
                when {
                    line.startsWith("image:https://") -> Illustration(line.removePrefix("image:"), item.title)
                    line.startsWith("video:https://") -> LessonVideo(line.removePrefix("video:"))
                    else -> SelectionContainer { Text(line) }
                }
            }
        }
    }
    if (item.kind == "lesson") {
        val bookmarked = learning.values["bookmark" to item.id] == "true"
        val completed = learning.values["progress" to item.id] == "complete"
        OutlinedButton(onClick = { vm.queue("bookmark", item.id, (!bookmarked).toString()) }) {
            Text(stringResource(if (bookmarked) R.string.unbookmark else R.string.bookmark))
        }
        OutlinedButton(onClick = { vm.download(item.id, !item.downloaded) }) {
            Text(stringResource(if (item.downloaded) R.string.remove_download else R.string.download))
        }
        Button(onClick = { vm.queue("progress", item.id, "complete") }, enabled = !completed) {
            Text(stringResource(if (completed) R.string.completed else R.string.complete))
        }
    }
}

@Composable
private fun Quiz(item: CachedContent, body: String, learning: LearningState, vm: NeuroViewModel) {
    val lines = body.lineSequence().filter { it.isNotBlank() }.toList()
    Text(lines.firstOrNull().orEmpty())
    var selected by rememberSaveable(item.id) { mutableIntStateOf(-1) }
    lines.drop(1).forEachIndexed { index, option ->
        Row(verticalAlignment = Alignment.CenterVertically) {
            RadioButton(selected == index, onClick = { selected = index })
            Text(option)
        }
    }
    val latestPrefix = "${item.id}:${item.version}:"
    val result = learning.values.entries
        .filter { it.key.first == "attempt" && it.value.startsWith(latestPrefix) }
        .map { it.value.removePrefix(latestPrefix) }
    if (result.isNotEmpty()) Text(stringResource(if ("pass" in result) R.string.assessment_pass else R.string.assessment_retry))
    Button(onClick = { vm.queue("attempt", UUID.randomUUID().toString(), "${item.id}:${item.version}:$selected"); selected = -1 }, enabled = selected >= 0) {
        Text(stringResource(R.string.quiz_submit))
    }
}
