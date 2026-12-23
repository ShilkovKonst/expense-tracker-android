package com.spendobserver.ui.record

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import com.spendobserver.ui.common.AppTopBar
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.spendobserver.R
import com.spendobserver.domain.model.RecordType
import com.spendobserver.domain.model.Tag
import com.spendobserver.data.repository.RecordRepository
import com.spendobserver.data.repository.TagRepository
import com.spendobserver.domain.calculator.CalculatorMode
import com.spendobserver.domain.calculator.amountCentsFrom
import com.spendobserver.domain.record.PartInput
import com.spendobserver.domain.record.PartsError
import com.spendobserver.domain.record.PartsEvaluation
import com.spendobserver.domain.summary.formatCents
import com.spendobserver.domain.text.MAX_DESCRIPTION_LENGTH
import com.spendobserver.domain.text.sortedForLocale
import com.spendobserver.ui.common.AddChip
import com.spendobserver.ui.common.AlwaysLabeledTextField
import com.spendobserver.ui.common.BackButton
import com.spendobserver.ui.common.FormActionButtons
import com.spendobserver.ui.common.FormActionsBottomPadding
import com.spendobserver.ui.common.LabeledOutlinedBox
import com.spendobserver.ui.common.SplitByContentColumn
import com.spendobserver.ui.common.TagNameDialog
import com.spendobserver.ui.common.amountText
import com.spendobserver.ui.common.dateText
import com.spendobserver.ui.common.fadingBottomEdge
import com.spendobserver.ui.common.rememberFormatLocale
import com.spendobserver.ui.navigation.RecordChange
import com.spendobserver.ui.common.tagNameText
import com.spendobserver.ui.common.DeleteIconButton
import com.spendobserver.ui.common.DeleteTextButton
import com.spendobserver.ui.common.WriteFailedDialog
import com.spendobserver.ui.common.verticalScrollbar
import kotlinx.datetime.LocalDate
import kotlinx.datetime.number

/** Where a tag created from the "+" chip goes: the record (global) or one part (local). */
private data class NewTagTarget(val isGlobal: Boolean, val partId: Int? = null)

/** Nothing is saved for `null`; otherwise whether it's global (1 or 0), then the part's id if any. */
private val NewTagTargetSaver = Saver<NewTagTarget?, ArrayList<Int>>(
    save = { target -> target?.let { arrayListOf(if (it.isGlobal) 1 else 0).apply { it.partId?.let(::add) } } },
    restore = { saved -> NewTagTarget(isGlobal = saved[0] == 1, partId = saved.getOrNull(1)) },
)

/** Below this, the fixed fields leave the two tag sections too little height to be worth splitting. */
private val MinHeightForOneScreenForm = 680.dp

/** A tag section's limit where the whole form scrolls: a long tag list mustn't push the fields below far away. */
private val MaxTagSectionHeight = 200.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecordFormScreen(
    trackerId: Long,
    recordId: Long?,
    recordRepository: RecordRepository,
    tagRepository: TagRepository,
    onSaved: (RecordChange) -> Unit,
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val viewModel: RecordFormViewModel = viewModel(
        factory = remember(trackerId, recordId, recordRepository, tagRepository) {
            viewModelFactory {
                initializer { RecordFormViewModel(trackerId, recordId, recordRepository, tagRepository, createSavedStateHandle()) }
            }
        },
    )

    val type by viewModel.type.collectAsStateWithLifecycle()
    val date by viewModel.date.collectAsStateWithLifecycle()
    val description by viewModel.description.collectAsStateWithLifecycle()
    val parts by viewModel.parts.collectAsStateWithLifecycle()
    val evaluation by viewModel.evaluation.collectAsStateWithLifecycle()
    val showErrors by viewModel.showErrors.collectAsStateWithLifecycle()
    val globalTagIds by viewModel.globalTagIds.collectAsStateWithLifecycle()
    val tags by viewModel.tags.collectAsStateWithLifecycle()
    val tagNameError by viewModel.tagNameError.collectAsStateWithLifecycle()
    val locale = rememberFormatLocale()
    // Kept across recompositions (every keystroke here): fresh lists would redraw every tag row.
    val (globalTags, localTags) = remember(tags, locale) { tags.sortedForLocale(locale).partition { it.isGlobal } }
    val errors = if (showErrors) evaluation.errors else emptyList()

    var showDatePicker by rememberSaveable { mutableStateOf(false) }
    var newTagTarget by rememberSaveable(stateSaver = NewTagTargetSaver) { mutableStateOf<NewTagTarget?>(null) }
    var showDeleteRecordDialog by rememberSaveable { mutableStateOf(false) }
    var showUnsplitDialog by rememberSaveable { mutableStateOf(false) }

    Scaffold(
        modifier = modifier,
        // With the keyboard in the insets, Scaffold lifts the floating Отмена/Сохранить
        // above it instead of leaving them hidden underneath.
        contentWindowInsets = ScaffoldDefaults.contentWindowInsets.union(WindowInsets.ime),
        topBar = {
            AppTopBar(
                title = { Text(stringResource(if (viewModel.isEditing) R.string.record_edit_title else R.string.record_new_title)) },
                navigationIcon = {
                    BackButton(onClick = onBackClick)
                },
                actions = {
                    if (viewModel.isEditing) {
                        DeleteIconButton(
                            onClick = { showDeleteRecordDialog = true },
                            modifier = Modifier.testTag("deleteRecordButton"),
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(),
            )
        },
        floatingActionButton = {
            FormActionButtons(
                onCancel = onBackClick,
                onSave = { viewModel.save(onSaved) },
                saveTestTag = "saveButton",
            )
        },
    ) { innerPadding ->
        // innerPadding now includes the keyboard: it takes height away, so the form
        // falls back to scrolling and the field being typed in can move above it.
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding),
        ) {
            // A split record grows past the screen anyway; so does a form too short to split usefully.
            val fitOnOneScreen = !parts.isSplit && maxHeight >= MinHeightForOneScreenForm
            val formScrollState = rememberScrollState()
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .then(if (fitOnOneScreen) Modifier else Modifier.verticalScroll(formScrollState))
                    .padding(start = 16.dp, top = 16.dp, end = 16.dp, bottom = FormActionsBottomPadding),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    SegmentedButton(
                        selected = type == RecordType.COST,
                        onClick = { viewModel.setType(RecordType.COST) },
                        shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                    ) { Text(stringResource(R.string.record_type_cost)) }
                    SegmentedButton(
                        selected = type == RecordType.INCOME,
                        onClick = { viewModel.setType(RecordType.INCOME) },
                        shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                    ) { Text(stringResource(R.string.record_type_income)) }
                }

                OutlinedTextField(
                    value = dateText(date),
                    onValueChange = {},
                    // enabled = false, not readOnly = true: a read-only field
                    // still runs its own tap-to-focus/cursor gesture handling,
                    // which wins over a plain Modifier.clickable wrapped around
                    // it — so the dialog below never opened and the date stayed
                    // stuck on today. Disabling the field entirely stops it
                    // from touching input at all, leaving our clickable as the
                    // only handler; the disabled-state colors are overridden
                    // below so it still looks like a normal field, not greyed
                    // out.
                    enabled = false,
                    label = { Text(stringResource(R.string.record_date_label)) },
                    colors = OutlinedTextFieldDefaults.colors(
                        disabledTextColor = MaterialTheme.colorScheme.onSurface,
                        disabledBorderColor = MaterialTheme.colorScheme.outline,
                        disabledLabelColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showDatePicker = true }
                        .testTag("dateInput"),
                )

                val globalSection = @Composable { sectionModifier: Modifier ->
                    TagChipsSection(
                        title = stringResource(R.string.tags_global_title),
                        hint = stringResource(R.string.tags_global_hint),
                        tags = globalTags,
                        selectedIds = globalTagIds,
                        fillHeight = fitOnOneScreen,
                        onToggle = viewModel::toggleGlobalTag,
                        onNewTag = { newTagTarget = NewTagTarget(isGlobal = true) },
                        newTagChipTestTag = "newGlobalTagChip",
                        modifier = sectionModifier,
                    )
                }
                if (parts.isSplit) {
                    // A split record's local tags belong to each part, inside its card.
                    globalSection(Modifier.heightIn(max = MaxTagSectionHeight))
                    ReceiptTotalSection(
                        expression = parts.receiptTotalExpression,
                        errors = errors,
                        mode = viewModel.calculatorMode,
                        onChange = viewModel::setReceiptTotal,
                        onAdd = { viewModel.setReceiptTotal("") },
                        onClear = viewModel::clearReceiptTotal,
                        onUnsplit = {
                            if (parts.hasPartData) showUnsplitDialog = true else viewModel.unsplit()
                        },
                    )
                } else {
                    // One layout whether the form fits or scrolls: the keyboard switches between
                    // the two, and an amount field recreated by that would lose its focus.
                    val only = parts.parts.single()
                    SplitByContentColumn(
                        first = { globalSection(Modifier) },
                        between = {
                            Column {
                                AmountField(
                                    value = only.amountExpression,
                                    onValueChange = { viewModel.setPartAmount(only.id, it) },
                                    label = stringResource(R.string.amount_label),
                                    error = errors.amountErrorFor(only.id),
                                    mode = viewModel.calculatorMode,
                                    modifier = Modifier.testTag("amountInput"),
                                )
                                TextButton(
                                    onClick = viewModel::split,
                                    modifier = Modifier.testTag("splitButton"),
                                ) { Text(stringResource(R.string.record_split)) }
                            }
                        },
                        second = {
                            TagChipsSection(
                                title = stringResource(R.string.tags_local_title),
                                hint = stringResource(R.string.tags_local_hint),
                                tags = localTags,
                                selectedIds = only.tagIds,
                                fillHeight = fitOnOneScreen,
                                onToggle = { viewModel.togglePartTag(only.id, it) },
                                onNewTag = { newTagTarget = NewTagTarget(isGlobal = false, partId = only.id) },
                                newTagChipTestTag = "newTagChip",
                            )
                        },
                        spacing = 16.dp,
                        maxSectionHeightWhenScrolling = MaxTagSectionHeight,
                        modifier = if (fitOnOneScreen) Modifier.weight(1f) else Modifier,
                    )
                }

                if (parts.isSplit) {
                    val addPartButton = @Composable {
                        TextButton(
                            onClick = viewModel::addPart,
                            modifier = Modifier.testTag("addPartButton"),
                        ) { Text(stringResource(R.string.part_add)) }
                    }
                    parts.parts.forEachIndexed { index, part ->
                        // New parts are inserted before the remainder, so the
                        // button that adds them sits right above it too.
                        if (part.id == parts.remainderPartId) addPartButton()
                        PartCard(
                            index = index,
                            part = part,
                            isRemainder = part.id == parts.remainderPartId,
                            canRemove = parts.parts.size > 1 && part.id != parts.remainderPartId,
                            evaluation = evaluation,
                            errors = errors,
                            mode = viewModel.calculatorMode,
                            localTags = localTags,
                            onAmountChange = { viewModel.setPartAmount(part.id, it) },
                            onToggleTag = { viewModel.togglePartTag(part.id, it) },
                            onNewTag = { newTagTarget = NewTagTarget(isGlobal = false, partId = part.id) },
                            onRemove = { viewModel.removePart(part.id) },
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (parts.remainderPartId == null) addPartButton()
                        Spacer(modifier = Modifier.weight(1f))
                        Text(
                            text = stringResource(R.string.record_total, evaluation.totalCents?.let { amountText(it) } ?: "—"),
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.testTag("recordTotal"),
                        )
                    }
                }

                AlwaysLabeledTextField(
                    value = description,
                    onValueChange = viewModel::setDescription,
                    label = stringResource(R.string.description_label),
                    placeholder = stringResource(R.string.description_placeholder),
                    maxLength = MAX_DESCRIPTION_LENGTH,
                    modifier = Modifier.testTag("descriptionInput"),
                )
            }
        }
    }

    if (showDatePicker) {
        val datePickerState = rememberDatePickerState(initialSelectedDateMillis = date.toUtcMillis())
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    datePickerState.selectedDateMillis?.let { viewModel.setDate(it.toLocalDateFromUtcMillis()) }
                    showDatePicker = false
                }) { Text(stringResource(R.string.action_ok)) }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) { Text(stringResource(R.string.action_cancel)) }
            },
        ) { DatePicker(state = datePickerState) }
    }

    newTagTarget?.let { target ->
        TagNameDialog(
            title = stringResource(if (target.isGlobal) R.string.tag_new_global else R.string.tag_new),
            initialName = "",
            confirmLabel = stringResource(R.string.action_create),
            onConfirm = { name ->
                viewModel.createTag(name, isGlobal = target.isGlobal, forPartId = target.partId) { newTagTarget = null }
            },
            onDismiss = {
                newTagTarget = null
                viewModel.clearTagNameError()
            },
            error = tagNameError?.tagNameText(),
            onTextChange = viewModel::clearTagNameError,
        )
    }

    if (showUnsplitDialog) {
        AlertDialog(
            onDismissRequest = { showUnsplitDialog = false },
            title = { Text(stringResource(R.string.record_unsplit_title)) },
            text = { Text(stringResource(R.string.record_unsplit_text)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showUnsplitDialog = false
                        viewModel.unsplit()
                    },
                    modifier = Modifier.testTag("confirmUnsplitButton"),
                ) { Text(stringResource(R.string.record_unsplit)) }
            },
            dismissButton = {
                TextButton(
                    onClick = { showUnsplitDialog = false },
                    modifier = Modifier.testTag("cancelUnsplitButton"),
                ) { Text(stringResource(R.string.action_cancel)) }
            },
        )
    }

    val writeFailed by viewModel.writeFailed.collectAsStateWithLifecycle()
    if (writeFailed) WriteFailedDialog(onDismiss = viewModel::clearWriteFailed)

    if (showDeleteRecordDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteRecordDialog = false },
            title = { Text(stringResource(R.string.record_delete_title)) },
            text = { Text(stringResource(R.string.record_delete_text)) },
            confirmButton = {
                DeleteTextButton(onClick = {
                    showDeleteRecordDialog = false
                    viewModel.delete(onSaved)
                })
            },
            dismissButton = {
                TextButton(onClick = { showDeleteRecordDialog = false }) { Text(stringResource(R.string.action_cancel)) }
            },
        )
    }
}

/** A calculator-backed amount field with the evaluated "= 150.00" preview underneath. */
@Composable
private fun AmountField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    error: String?,
    mode: CalculatorMode,
    modifier: Modifier = Modifier,
) {
    Column {
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            label = { Text(label) },
            placeholder = { Text(stringResource(R.string.amount_placeholder)) },
            // The phone pad: digits plus * + ( ) / - . — the only standard keyboard
            // with all the calculator's signs; Number/Decimal pads have no operators.
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
            isError = error != null,
            modifier = modifier.fillMaxWidth(),
        )
        // Only re-parsed when the field's text changes, not on every recomposition of the form.
        val preview = remember(value, mode) { amountCentsFrom(value, mode) }
        // Compared in the field's own plain form; shown in the locale's.
        if (preview != null && value != formatCents(preview)) {
            Text("= ${amountText(preview)}", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (error != null) {
            Text(error, color = MaterialTheme.colorScheme.error)
        }
    }
}

@Composable
private fun ReceiptTotalSection(
    expression: String?,
    errors: List<PartsError>,
    mode: CalculatorMode,
    onChange: (String) -> Unit,
    onAdd: () -> Unit,
    onClear: () -> Unit,
    onUnsplit: () -> Unit,
) {
    Column {
        if (expression != null) {
            AmountField(
                value = expression,
                onValueChange = onChange,
                label = stringResource(R.string.receipt_total_label),
                error = when {
                    PartsError.InvalidReceiptTotal in errors -> stringResource(R.string.error_receipt_total)
                    PartsError.PartsExceedReceiptTotal in errors -> stringResource(R.string.error_parts_exceed_total)
                    else -> null
                },
                mode = mode,
                modifier = Modifier.testTag("receiptTotalInput"),
            )
        }
        FlowRow {
            if (expression != null) {
                TextButton(
                    onClick = onClear,
                    modifier = Modifier.testTag("clearReceiptTotalButton"),
                ) { Text(stringResource(R.string.receipt_total_clear)) }
            } else {
                TextButton(
                    onClick = onAdd,
                    modifier = Modifier.testTag("addReceiptTotalButton"),
                ) { Text(stringResource(R.string.receipt_total_add)) }
            }
            TextButton(
                onClick = onUnsplit,
                modifier = Modifier.testTag("unsplitButton"),
            ) { Text(stringResource(R.string.record_unsplit)) }
        }
    }
}

/**
 * One part in split mode. The remainder part (last, when there's a
 * receipt total) shows its computed amount instead of an input.
 */
@Composable
private fun PartCard(
    index: Int,
    part: PartInput,
    isRemainder: Boolean,
    canRemove: Boolean,
    evaluation: PartsEvaluation,
    errors: List<PartsError>,
    mode: CalculatorMode,
    localTags: List<Tag>,
    onAmountChange: (String) -> Unit,
    onToggleTag: (Long) -> Unit,
    onNewTag: () -> Unit,
    onRemove: () -> Unit,
) {
    LabeledOutlinedBox(
        label = if (isRemainder) stringResource(R.string.part_remainder) else stringResource(R.string.part_number, index + 1),
        modifier = Modifier.testTag("partCard-$index"),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (isRemainder) {
                Text(
                    text = evaluation.partCents[part.id]?.let { amountText(it) } ?: "—",
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.testTag("remainderAmount"),
                )
            } else {
                Row(verticalAlignment = Alignment.Top) {
                    Box(modifier = Modifier.weight(1f)) {
                        AmountField(
                            value = part.amountExpression,
                            onValueChange = onAmountChange,
                            label = stringResource(R.string.amount_label),
                            error = errors.amountErrorFor(part.id),
                            mode = mode,
                            modifier = Modifier.testTag("partAmountInput-$index"),
                        )
                    }
                    if (canRemove) {
                        IconButton(
                            onClick = onRemove,
                            modifier = Modifier.padding(top = 4.dp).testTag("removePartButton-$index"),
                        ) { Icon(painterResource(R.drawable.ic_close), stringResource(R.string.action_delete)) }
                    }
                }
            }
            // Its own box, so "+" on that border reads as "new tag", not "add a part".
            TagChipsSection(
                title = stringResource(R.string.tags_local_title),
                hint = stringResource(R.string.tags_local_hint),
                tags = localTags,
                selectedIds = part.tagIds,
                fillHeight = false,
                onToggle = onToggleTag,
                onNewTag = onNewTag,
                newTagChipTestTag = "newTagChip-$index",
                modifier = Modifier.heightIn(max = MaxTagSectionHeight),
            )
            if (errors.any { it is PartsError.DuplicateTags && part.id in it.partIds }) {
                Text(stringResource(R.string.error_duplicate_part_tags), color = MaterialTheme.colorScheme.error)
            }
        }
    }
}

@Composable
private fun TagChipsSection(
    title: String,
    hint: String,
    tags: List<Tag>,
    selectedIds: Set<Long>,
    fillHeight: Boolean,
    onToggle: (Long) -> Unit,
    onNewTag: () -> Unit,
    newTagChipTestTag: String,
    modifier: Modifier = Modifier,
) {
    // Same border-cut label as the date, amount, and description fields;
    // "+" cuts into the border at the other end, in view however far the chips scroll.
    LabeledOutlinedBox(
        label = "$title — $hint",
        fillHeight = fillHeight,
        modifier = modifier,
        action = {
            AddChip(onClick = onNewTag, description = stringResource(R.string.tag_new), modifier = Modifier.testTag(newTagChipTestTag))
        },
    ) {
        val scrollState = rememberScrollState()
        TagChips(
            tags = tags,
            selectedIds = selectedIds,
            onToggle = onToggle,
            modifier = Modifier
                .verticalScrollbar(scrollState, MaterialTheme.colorScheme.onSurfaceVariant)
                .fadingBottomEdge(scrollState)
                .verticalScroll(scrollState)
                // Keeps the last chip in a row clear of the scrollbar.
                .padding(end = 8.dp),
        )
    }
}

/**
 * A tag level's chips, wrapping across the width given, or a placeholder when there are none yet.
 */
@Composable
private fun TagChips(
    tags: List<Tag>,
    selectedIds: Set<Long>,
    onToggle: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(modifier = modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        if (tags.isEmpty()) {
            // Centered within a chip's 48dp touch-target height, the same
            // band the "+" chip centers its visible 32dp in.
            Box(
                contentAlignment = Alignment.CenterStart,
                modifier = Modifier.weight(1f).heightIn(min = 48.dp),
            ) {
                Text(
                    text = stringResource(R.string.tags_none),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f),
            ) {
                // Selection only — no per-chip menu: a compact FilterChip's own
                // touch target and a nested IconButton's (48dp-minimum) touch
                // target overlap too closely to hit reliably, so rename/delete
                // live in the full-width rows of the "Управление тегами" dialog
                // instead (same layout TrackerListScreen's tracker rows already
                // use safely, since there the icon sits far from the label).
                // Without the 48dp minimum touch target: its invisible margin above and
                // below each 32dp chip made the gap between rows wider than between chips.
                CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
                    for (tag in tags) {
                        FilterChip(
                            selected = tag.id in selectedIds,
                            onClick = { onToggle(tag.id) },
                            label = { Text(tag.name) },
                            // primary, not the default secondaryContainer: in the dark theme that
                            // was barely lighter than the background and the "+" chip beside it.
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primary,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                            ),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun List<PartsError>.amountErrorFor(partId: Int): String? =
    if (PartsError.InvalidAmount(partId) in this) stringResource(R.string.error_amount) else null

private const val MILLIS_PER_DAY = 86_400_000L

private fun LocalDate.toUtcMillis(): Long = toEpochDays() * MILLIS_PER_DAY

private fun Long.toLocalDateFromUtcMillis(): LocalDate = LocalDate.fromEpochDays((this / MILLIS_PER_DAY).toInt())
