package com.spendobserver.ui.stats

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import com.spendobserver.ui.common.AppTopBar
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import com.spendobserver.R
import com.spendobserver.domain.model.RecordType
import com.spendobserver.data.repository.RecordRepository
import com.spendobserver.data.repository.TagRepository
import com.spendobserver.domain.format.formatAmount
import com.spendobserver.domain.format.monthName
import com.spendobserver.domain.stats.PeriodStats
import com.spendobserver.domain.stats.StatsPeriod
import com.spendobserver.domain.stats.StatsSubject
import com.spendobserver.domain.stats.TagStats
import com.spendobserver.domain.stats.TagTops
import com.spendobserver.domain.text.sortedByNameForLocale
import com.spendobserver.ui.common.BackButton
import com.spendobserver.ui.common.amountText
import com.spendobserver.ui.common.rememberFormatLocale
import com.spendobserver.ui.common.twoLineTopBarHeight
import kotlinx.datetime.LocalDate

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StatsScreen(
    trackerId: Long,
    recordRepository: RecordRepository,
    tagRepository: TagRepository,
    /** Null when the screen is a column beside the record list: there's nowhere to go back to. */
    onBackClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    /** Overridable so a test's "all time" axis doesn't grow with the real calendar. */
    today: () -> LocalDate = ::systemToday,
    /**
     * Whose store holds the ViewModel. The full-screen statistics pass the tracker
     * screen's entry beneath them, so they and its stats column share one selection.
     */
    viewModelStoreOwner: ViewModelStoreOwner = checkNotNull(LocalViewModelStoreOwner.current),
) {
    val viewModel = remember(viewModelStoreOwner, trackerId, recordRepository, tagRepository) {
        statsViewModel(viewModelStoreOwner, trackerId, recordRepository, tagRepository, today)
    }
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val metric by viewModel.metric.collectAsStateWithLifecycle()
    var showSubjectPicker by remember { mutableStateOf(false) }

    Scaffold(
        modifier = modifier,
        topBar = {
            // As tall as the record list's two-line bar beside it, the one control in the
            // right corner. The way back up the periods sits above the chart instead.
            val current = state
            AppTopBar(
                title = {
                    Text(stringResource(R.string.stats_title), maxLines = 1)
                },
                navigationIcon = {
                    if (onBackClick != null) BackButton(onClick = onBackClick)
                },
                height = twoLineTopBarHeight(),
                actions = {
                    if (current != null) {
                        TypeToggle(
                            current.type,
                            current.availableTypes,
                            onSelect = viewModel::setType,
                            modifier = Modifier.padding(end = 8.dp),
                        )
                    }
                },
            )
        },
    ) { innerPadding ->
        val current = state
        if (current == null) {
            Box(Modifier.fillMaxSize().padding(innerPadding), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            return@Scaffold
        }
        Column(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
            // A plain scrolling Column: it's one block of content, nothing for a lazy list to skip.
            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .testTag("statsList"),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = when (val subject = current.subject) {
                            StatsSubject.Overview ->
                                stringResource(R.string.stats_subject_overview, inlineTypeLabel(current.type))
                            is StatsSubject.OfTag ->
                                stringResource(R.string.stats_subject_tag, subject.tag.name, inlineTypeLabel(current.type))
                        },
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.weight(1f).testTag("subjectTitle"),
                    )
                    SubjectField(
                        current.subject,
                        onClick = { showSubjectPicker = true },
                        modifier = Modifier.widthIn(max = 168.dp),
                    )
                }
                SummaryCard(current.type, current.subject, current.stats)
                MetricToggle(metric, onSelect = viewModel::setMetric)
                Breadcrumbs(current.period, onSelect = viewModel::setPeriod)
                StatsChart(
                    period = current.period,
                    buckets = current.buckets,
                    metric = metric,
                    type = current.type,
                    onDrillDown = viewModel::setPeriod,
                    modifier = Modifier.fillMaxWidth().testTag("statsChart"),
                )
            }
        }
        if (showSubjectPicker) {
            SubjectPickerDialog(
                tags = current.stats.tags,
                subject = current.subject,
                onSelect = { tagId ->
                    viewModel.selectTag(tagId)
                    showSubjectPicker = false
                },
                onDismiss = { showSubjectPicker = false },
            )
        }
    }
}

/**
 * "−" for costs, "+" for incomes — the signs amounts carry everywhere else
 * in the app; screen readers get the words. Compact (32dp, no check mark) so
 * it fits in the top bar's action slot. A type with no records in the tracker
 * at all can't be picked — there'd be nothing to show.
 */
@Composable
private fun TypeToggle(type: RecordType, available: Set<RecordType>, onSelect: (RecordType) -> Unit, modifier: Modifier = Modifier) {
    SingleChoiceSegmentedButtonRow(modifier = modifier.height(32.dp)) {
        for ((index, option) in listOf(RecordType.COST, RecordType.INCOME).withIndex()) {
            // Read here: the semantics block below isn't composable.
            val description = typeLabel(option)
            SegmentedButton(
                selected = type == option,
                onClick = { onSelect(option) },
                enabled = option in available,
                shape = SegmentedButtonDefaults.itemShape(index = index, count = 2),
                icon = {},
                contentPadding = PaddingValues(0.dp),
                // A fixed width overrides the 58dp Material minimum: a sign needs far less.
                modifier = Modifier
                    .width(48.dp)
                    .testTag(if (option == RecordType.COST) "costTypeButton" else "incomeTypeButton")
                    .semantics { contentDescription = description },
            ) {
                Text(if (option == RecordType.COST) "−" else "+", fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

private const val CRUMB_SEPARATOR = "›"

/**
 * `Всё время › 2026 › Октябрь`, right above the chart it steers: every level above
 * the current one is a tonal button back to it, so going up a level reads as an
 * action, not as a label; the current level is the same block without a background.
 * Wraps to a second line where the labels don't fit (a month in French or German at
 * a large font size).
 *
 * Nothing moves when a level turns into a button or back: every crumb is a button-sized
 * block with the button's padding and text style, only its colours change (animated).
 * Deeper levels slide in and out instead of popping up.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Breadcrumbs(period: StatsPeriod, onSelect: (StatsPeriod) -> Unit, modifier: Modifier = Modifier) {
    val locale = rememberFormatLocale()
    val year = when (period) {
        StatsPeriod.AllTime -> null
        is StatsPeriod.Year -> period.year
        is StatsPeriod.Month -> period.year
    }
    val month = (period as? StatsPeriod.Month)?.month
    // A level sliding out still shows what it was, not a blank.
    var lastYear by remember { mutableStateOf(year) }
    var lastMonth by remember { mutableStateOf(month) }
    if (year != null) lastYear = year
    if (month != null) lastMonth = month
    FlowRow(
        modifier = modifier.testTag("breadcrumbs"),
        itemVerticalAlignment = Alignment.CenterVertically,
        // Room for the touch targets' overhang between wrapped lines.
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Crumb(
            label = stringResource(R.string.stats_all_time),
            isCurrent = period == StatsPeriod.AllTime,
            onClick = { onSelect(StatsPeriod.AllTime) },
        )
        CrumbLevel(visible = year != null) {
            val shownYear = checkNotNull(year ?: lastYear)
            Crumb(
                label = shownYear.toString(),
                isCurrent = period is StatsPeriod.Year,
                onClick = { onSelect(StatsPeriod.Year(shownYear)) },
            )
        }
        CrumbLevel(visible = month != null) {
            Crumb(
                label = monthName(checkNotNull(month ?: lastMonth), locale),
                isCurrent = true,
                onClick = {},
            )
        }
    }
}

/** A level below "all time": the separator and its crumb, sliding in and out together. */
@Composable
private fun CrumbLevel(visible: Boolean, content: @Composable () -> Unit) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn() + expandHorizontally(expandFrom = Alignment.Start),
        exit = fadeOut() + shrinkHorizontally(shrinkTowards = Alignment.Start),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                CRUMB_SEPARATOR,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 2.dp),
            )
            content()
        }
    }
}

/** Shorter than a button's 40dp: a crumb is one line of a label, not a call to action. */
private val CrumbHeight = 32.dp

/**
 * Lays out a touch target that's taller than its visible [height] as if it were only
 * that tall, centred: the rest overhangs above and below without pushing anything
 * apart. Touches aren't clipped to the parent's bounds in Compose, so the overhang
 * still takes taps, and accessibility tools see the full-size node.
 */
private fun Modifier.touchTargetOverhang(height: Dp): Modifier = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints.copy(minHeight = 0))
    val reported = minOf(placeable.height, height.roundToPx())
    layout(placeable.width, reported) {
        placeable.place(0, (reported - placeable.height) / 2)
    }
}

@Composable
private fun Crumb(label: String, isCurrent: Boolean, onClick: () -> Unit) {
    val colors = ButtonDefaults.filledTonalButtonColors()
    // Only the background's opacity animates: tweening to Color.Transparent (transparent
    // black) would dim the tone on the way and flash dark at the start.
    val containerAlpha by animateFloatAsState(if (isCurrent) 0f else 1f, label = "crumbContainer")
    val container = colors.containerColor.copy(alpha = colors.containerColor.alpha * containerAlpha)
    val content by animateColorAsState(
        if (isCurrent) MaterialTheme.colorScheme.onSurface else colors.contentColor,
        label = "crumbContent",
    )
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .touchTargetOverhang(CrumbHeight)
            .minimumInteractiveComponentSize()
            .heightIn(min = CrumbHeight)
            .clip(ButtonDefaults.filledTonalShape)
            .background(container)
            .then(if (isCurrent) Modifier else Modifier.clickable(role = Role.Button, onClick = onClick))
            .padding(horizontal = 12.dp),
    ) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = content, maxLines = 1)
    }
}

@Composable
private fun SummaryCard(type: RecordType, subject: StatsSubject, stats: PeriodStats) {
    OutlinedCard(modifier = Modifier.fillMaxWidth().testTag("summaryCard")) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            when (subject) {
                StatsSubject.Overview -> {
                    val total = stats.costCount + stats.incomeCount
                    Text(
                        stringResource(
                            R.string.stats_counts,
                            pluralStringResource(R.plurals.records_count, total, total),
                            pluralStringResource(R.plurals.stats_costs_count, stats.costCount, stats.costCount),
                            pluralStringResource(R.plurals.stats_incomes_count, stats.incomeCount, stats.incomeCount),
                        ),
                    )
                    Text(typeAmount(type, stats.amountCents), fontWeight = FontWeight.SemiBold)
                    TopsBlock(stringResource(R.string.stats_level_global), stats.globalTops)
                    TopsBlock(stringResource(R.string.stats_level_local), stats.localTops)
                }
                is StatsSubject.OfTag -> {
                    val tagStats = stats.tags.first { it.tag.id == subject.tag.id }
                    val count = tagStats.recordCount
                    Text(pluralStringResource(R.plurals.stats_tag_found_in, count, count))
                    Text(typeAmount(type, tagStats.amountCents), fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
private fun typeLabel(type: RecordType) = stringResource(
    when (type) {
        RecordType.COST -> R.string.stats_costs
        RecordType.INCOME -> R.string.stats_incomes
    },
)

/** The type as it reads inside a title's parentheses: "(expenses)", "(расходы)". */
@Composable
private fun inlineTypeLabel(type: RecordType) = stringResource(
    when (type) {
        RecordType.COST -> R.string.stats_costs_inline
        RecordType.INCOME -> R.string.stats_incomes_inline
    },
)

/** "Expenses: 1,700.00" — a whole string per type, so each language places its own colon. */
@Composable
private fun typeAmount(type: RecordType, cents: Long) = stringResource(
    when (type) {
        RecordType.COST -> R.string.stats_costs_amount
        RecordType.INCOME -> R.string.stats_incomes_amount
    },
    amountText(cents),
)

/** Nothing at all when the level has no used tags — an empty "Где/с кем" would only be noise. */
@Composable
private fun TopsBlock(title: String, tops: TagTops) {
    if (tops.byCount.isEmpty()) return
    Text(
        title,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 8.dp),
    )
    val locale = rememberFormatLocale()
    TopLine(R.string.stats_most_often, tops.byCount.joinToString { "${it.tag.name} (${it.recordCount})" })
    TopLine(
        R.string.stats_most_amount,
        tops.byAmount.joinToString { "${it.tag.name} (${formatAmount(it.amountCents, locale)})" },
    )
}

/**
 * "**Most often:** Food (12), …": the caption — whatever the translation puts before the
 * list, colon included — in bold. Found by formatting with a marker rather than by
 * splitting at ':', which French writes after a space.
 */
@Composable
private fun TopLine(@StringRes template: Int, list: String) {
    val marked = stringResource(template, TOP_LIST_MARKER)
    val at = marked.indexOf(TOP_LIST_MARKER)
    val caption = marked.substring(0, at)
    val bold = caption.trimEnd()
    Text(
        buildAnnotatedString {
            withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(bold) }
            append(caption.substring(bold.length))
            append(list)
            append(marked.substring(at + TOP_LIST_MARKER.length))
        },
    )
}

private const val TOP_LIST_MARKER = "\u0000"

/** A compact pill showing the current choice; a tap opens the picker over the screen. */
@Composable
private fun SubjectField(subject: StatsSubject, onClick: () -> Unit, modifier: Modifier = Modifier) {
    OutlinedButton(
        onClick = onClick,
        contentPadding = PaddingValues(start = 12.dp, end = 8.dp),
        modifier = modifier.height(32.dp).testTag("subjectField"),
    ) {
        Text(
            text = when (subject) {
                StatsSubject.Overview -> stringResource(R.string.stats_overview)
                is StatsSubject.OfTag -> subject.tag.name
            },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        Icon(
            painterResource(R.drawable.ic_expand_more),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp),
        )
    }
}

/**
 * "Общая" first, then the tags grouped by level with their count and sum
 * for the current period; the selected row is highlighted, unused tags are
 * dimmed. [onSelect] gets null for the overview.
 */
@Composable
private fun SubjectPickerDialog(
    tags: List<TagStats>,
    subject: StatsSubject,
    onSelect: (Long?) -> Unit,
    onDismiss: () -> Unit,
) {
    val selectedId = (subject as? StatsSubject.OfTag)?.tag?.id
    val locale = rememberFormatLocale()
    val sortedTags = remember(tags, locale) { tags.sortedByNameForLocale(locale) { it.tag.name } }
    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = MaterialTheme.shapes.extraLarge, tonalElevation = 6.dp) {
            Column(modifier = Modifier.padding(vertical = 16.dp)) {
                Text(
                    stringResource(R.string.stats_title),
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
                )
                // Read here: the LazyColumn builder below isn't composable.
                val levels = listOf(
                    stringResource(R.string.stats_level_global) to true,
                    stringResource(R.string.stats_level_local) to false,
                )
                LazyColumn(modifier = Modifier.weight(1f, fill = false).testTag("subjectList")) {
                    item(key = "overview") {
                        SelectableRow(
                            title = stringResource(R.string.stats_overview),
                            trailing = null,
                            selected = selectedId == null,
                            dimmed = false,
                            onClick = { onSelect(null) },
                            modifier = Modifier.testTag("overviewRow"),
                        )
                    }
                    for ((title, level) in levels) {
                        val levelTags = sortedTags.filter { it.tag.isGlobal == level }
                        if (levelTags.isEmpty()) continue
                        item(key = "header-$level") { SectionHeader(title) }
                        items(levelTags, key = { "tag-${it.tag.id}" }) { stats ->
                            SelectableRow(
                                title = stats.tag.name,
                                trailing = "${stats.recordCount} · ${amountText(stats.amountCents)}",
                                selected = stats.tag.id == selectedId,
                                dimmed = stats.recordCount == 0,
                                onClick = { onSelect(stats.tag.id) },
                                modifier = Modifier.testTag("tagRow-${stats.tag.name}"),
                            )
                        }
                    }
                }
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.align(Alignment.End).padding(end = 16.dp),
                ) { Text(stringResource(R.string.action_cancel)) }
            }
        }
    }
}

@Composable
private fun SelectableRow(
    title: String,
    trailing: String?,
    selected: Boolean,
    dimmed: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val textColor = if (dimmed) MaterialTheme.colorScheme.outline else MaterialTheme.colorScheme.onSurface
    ListItem(
        modifier = modifier.clickable(onClick = onClick),
        headlineContent = {
            Text(title, color = textColor, fontWeight = if (selected) FontWeight.SemiBold else null)
        },
        trailingContent = trailing?.let { { Text(it, color = textColor) } },
        colors = ListItemDefaults.colors(
            containerColor = if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface,
        ),
    )
}

@Composable
private fun SectionHeader(title: String) {
    Column {
        HorizontalDivider()
        Text(
            title,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(start = 16.dp, top = 12.dp, bottom = 4.dp),
        )
    }
}

@Composable
private fun MetricToggle(metric: ChartMetric, onSelect: (ChartMetric) -> Unit) {
    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
        SegmentedButton(
            selected = metric == ChartMetric.AMOUNT,
            onClick = { onSelect(ChartMetric.AMOUNT) },
            shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
        ) { Text(stringResource(R.string.stats_metric_amount)) }
        SegmentedButton(
            selected = metric == ChartMetric.COUNT,
            onClick = { onSelect(ChartMetric.COUNT) },
            shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
        ) { Text(stringResource(R.string.stats_metric_records)) }
    }
}
