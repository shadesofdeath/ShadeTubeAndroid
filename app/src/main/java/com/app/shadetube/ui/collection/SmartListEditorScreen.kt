package com.app.shadetube.ui.collection

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.app.shadetube.AppGraph
import com.app.shadetube.R
import com.app.shadetube.stats.CustomList
import com.app.shadetube.stats.CustomLists
import com.app.shadetube.stats.ListRule
import com.app.shadetube.stats.ListSort
import com.app.shadetube.ui.components.SegmentedPill
import com.app.shadetube.ui.components.ShadeDialog
import com.app.shadetube.ui.components.ShadeFilterChip
import com.app.shadetube.ui.components.ShadeIconButton
import com.app.shadetube.ui.components.ShadeTextButton
import com.app.shadetube.ui.components.ShadeTextField
import com.app.shadetube.ui.nav.LocalNavigator
import com.app.shadetube.ui.nav.Screen
import com.app.shadetube.ui.settings.SettingsCard
import com.app.shadetube.ui.settings.SettingsChoiceDialog
import com.app.shadetube.ui.settings.SettingsGroupHeader
import com.app.shadetube.ui.settings.SettingsNote
import com.app.shadetube.ui.settings.SettingsRow
import com.app.shadetube.ui.settings.SettingsScaffold
import com.app.shadetube.ui.theme.ShadeTheme
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** The kinds of rule the editor offers (the three text fields are kinds of their own here). */
internal enum class RuleKind { Plays, LastPlayed, FirstPlayed, Liked, Title, Artist, Album, Length }

private fun kindOf(r: ListRule): RuleKind = when (r) {
    is ListRule.Plays -> RuleKind.Plays
    is ListRule.LastPlayed -> RuleKind.LastPlayed
    is ListRule.FirstPlayed -> RuleKind.FirstPlayed
    is ListRule.Liked -> RuleKind.Liked
    is ListRule.Text -> when (r.field) {
        ListRule.TextField.Title -> RuleKind.Title
        ListRule.TextField.Artist -> RuleKind.Artist
        ListRule.TextField.Album -> RuleKind.Album
    }
    is ListRule.Length -> RuleKind.Length
}

private fun defaultRule(k: RuleKind): ListRule = when (k) {
    RuleKind.Plays -> ListRule.Plays()
    RuleKind.LastPlayed -> ListRule.LastPlayed()
    RuleKind.FirstPlayed -> ListRule.FirstPlayed()
    RuleKind.Liked -> ListRule.Liked()
    RuleKind.Title -> ListRule.Text(ListRule.TextField.Title)
    RuleKind.Artist -> ListRule.Text(ListRule.TextField.Artist)
    RuleKind.Album -> ListRule.Text(ListRule.TextField.Album)
    RuleKind.Length -> ListRule.Length()
}

/** Ready-made starting points for a new list. */
private enum class Template(val label: Int, val list: CustomList) {
    Month(
        R.string.custom_tpl_month,
        CustomList("", "", rules = listOf(ListRule.Plays(true, 3, 30)), sort = ListSort.MostPlayed),
    ),
    Forgotten(
        R.string.custom_tpl_forgotten,
        CustomList("", "", rules = listOf(ListRule.Liked(true), ListRule.LastPlayed(false, 90)), sort = ListSort.Random),
    ),
    Unplayed(
        R.string.custom_tpl_unplayed,
        CustomList("", "", rules = listOf(ListRule.Liked(true), ListRule.Plays(false, 0)), sort = ListSort.Random),
    ),
}

private val PLAY_COUNTS = listOf(0, 1, 2, 3, 5, 10, 20, 50, 100)
private val MINUTES = listOf(1, 2, 3, 4, 5, 6, 8, 10, 15, 20)

@OptIn(FlowPreview::class)
class SmartListEditorViewModel(private val editId: String) : ViewModel() {
    private val service = AppGraph.customLists
    private val _draft = MutableStateFlow(CustomList("", ""))
    val draft: StateFlow<CustomList> = _draft.asStateFlow()
    /** Songs matching the rules (before the limit); null while counting. */
    private val _matches = MutableStateFlow<Int?>(null)
    val matches: StateFlow<Int?> = _matches.asStateFlow()
    private val _loaded = MutableStateFlow(editId.isEmpty())
    val loaded: StateFlow<Boolean> = _loaded.asStateFlow()
    val isNew get() = editId.isEmpty()

    init {
        service.ensure()
        AppGraph.smartLists.ensure() // the liked songs come with its build
        if (editId.isNotEmpty()) {
            viewModelScope.launch {
                service.loaded.first { it }
                service.def(editId)?.let { _draft.value = it }
                _loaded.value = true
            }
        }
        viewModelScope.launch {
            _draft.debounce(300).collectLatest { d ->
                _matches.value = null
                _matches.value = service.preview(d.copy(limit = Int.MAX_VALUE)).tracks.size
            }
        }
    }

    fun update(change: (CustomList) -> CustomList) {
        _draft.value = change(_draft.value)
    }

    fun setRule(i: Int, r: ListRule) = update { d -> d.copy(rules = d.rules.toMutableList().also { it[i] = r }) }
    fun removeRule(i: Int) = update { d -> d.copy(rules = d.rules.filterIndexed { k, _ -> k != i }) }
    internal fun addRule(k: RuleKind) = update { d -> if (d.rules.size >= CustomLists.MAX_RULES) d else d.copy(rules = d.rules + defaultRule(k)) }

    /** Saves the draft (a blank name becomes [defaultName]); returns its smart list id. */
    fun save(defaultName: String): String {
        val d = _draft.value
        val saved = service.save(d.copy(name = d.name.trim().ifEmpty { defaultName }))
        return CustomLists.smartId(saved.id)
    }

    fun delete() {
        if (editId.isNotEmpty()) service.delete(editId)
    }
}

/** New ([id] empty) or existing custom smart playlist: name, rules, order, limit, live match count. */
@Composable
fun SmartListEditorScreen(contentPadding: PaddingValues, id: String) {
    val vm: SmartListEditorViewModel = viewModel(key = "smart-edit:$id") { SmartListEditorViewModel(id) }
    val nav = LocalNavigator.current
    val draft by vm.draft.collectAsStateWithLifecycle()
    val matches by vm.matches.collectAsStateWithLifecycle()
    val loaded by vm.loaded.collectAsStateWithLifecycle()
    val x = ShadeTheme.extras
    val defaultName = stringResource(R.string.custom_list_default_name)
    var askDelete by remember { mutableStateOf(false) }
    var addRule by remember { mutableStateOf(false) }
    var sortDialog by remember { mutableStateOf(false) }
    var limitDialog by remember { mutableStateOf(false) }
    var template by rememberSaveable { mutableStateOf<Int?>(null) }

    fun save() {
        val smartId = vm.save(defaultName)
        nav.back()
        if (vm.isNew) nav.navigate(Screen.SmartList(smartId))
    }

    SettingsScaffold(
        stringResource(if (vm.isNew) R.string.custom_list_new else R.string.custom_list_edit),
        contentPadding,
        actions = {
            ShadeTextButton(stringResource(R.string.custom_list_save), ::save, enabled = loaded, color = ShadeTheme.accent.accent)
        },
    ) {
        item(key = "name") {
            ShadeTextField(
                draft.name, { v -> vm.update { it.copy(name = v.take(100)) } },
                Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                hint = defaultName, label = stringResource(R.string.custom_list_name_hint),
            )
        }
        if (vm.isNew) {
            item(key = "tpl-h") { SettingsGroupHeader(stringResource(R.string.custom_templates)) }
            item(key = "tpl") {
                val tplNames = templateNames
                LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(Template.entries, key = { it.name }) { t ->
                        val label = stringResource(t.label)
                        ShadeFilterChip(label, template == t.ordinal, {
                            template = t.ordinal
                            vm.update { d ->
                                // Take the template's name unless the user typed one of their own.
                                val keepName = d.name.isNotBlank() && d.name !in tplNames
                                t.list.copy(name = if (keepName) d.name else label, limit = d.limit)
                            }
                        })
                    }
                }
            }
        }
        item(key = "rules-h") { SettingsGroupHeader(stringResource(R.string.custom_list_rules)) }
        if (draft.rules.size >= 2) {
            item(key = "match") {
                SegmentedPill(
                    listOf(stringResource(R.string.custom_list_match_all), stringResource(R.string.custom_list_match_any)),
                    if (draft.matchAll) 0 else 1,
                    { i -> vm.update { it.copy(matchAll = i == 0) } },
                    Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                )
            }
        }
        if (draft.rules.isEmpty()) {
            item(key = "no-rules") { SettingsNote(stringResource(R.string.custom_list_no_rules), Modifier.padding(vertical = 4.dp)) }
        }
        itemsIndexed(draft.rules, key = { i, _ -> "rule$i" }) { i, r ->
            RuleCard(r, onChange = { vm.setRule(i, it) }, onRemove = { vm.removeRule(i) }, Modifier.padding(vertical = 6.dp))
        }
        if (draft.rules.size < CustomLists.MAX_RULES) {
            item(key = "add") {
                SettingsRow(stringResource(R.string.custom_list_add_rule), icon = R.drawable.ic_plus, onClick = { addRule = true })
            }
        }
        item(key = "order-h") { SettingsGroupHeader(stringResource(R.string.custom_list_order)) }
        item(key = "sort") {
            SettingsRow(stringResource(R.string.custom_list_sort), value = sortName(draft.sort), onClick = { sortDialog = true })
        }
        item(key = "limit") {
            SettingsRow(
                stringResource(R.string.custom_list_limit),
                value = pluralStringResource(R.plurals.home_songs_count, draft.limit, draft.limit),
                onClick = { limitDialog = true },
            )
        }
        item(key = "matches") {
            val m = matches
            Text(
                if (m == null) stringResource(R.string.custom_list_counting) else pluralStringResource(R.plurals.custom_list_matches, m, m),
                Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp),
                style = MaterialTheme.typography.bodyMedium, color = x.text2,
            )
        }
        if (!vm.isNew) {
            item(key = "delete") {
                SettingsRow(stringResource(R.string.custom_list_delete), icon = R.drawable.ic_trash, destructive = true, onClick = { askDelete = true })
            }
        }
        item(key = "end") { Spacer(Modifier.height(24.dp)) }
    }

    if (addRule) {
        val kinds = RuleKind.entries
        SettingsChoiceDialog(
            stringResource(R.string.custom_list_add_rule), kinds.map { kindName(it) }, -1,
            onSelect = { vm.addRule(kinds[it]) }, onDismiss = { addRule = false },
        )
    }
    if (sortDialog) {
        val sorts = ListSort.entries
        SettingsChoiceDialog(
            stringResource(R.string.custom_list_sort), sorts.map { sortName(it) }, sorts.indexOf(draft.sort),
            onSelect = { i -> vm.update { it.copy(sort = sorts[i]) } }, onDismiss = { sortDialog = false },
        )
    }
    if (limitDialog) {
        val limits = CustomLists.LIMITS
        SettingsChoiceDialog(
            stringResource(R.string.custom_list_limit), limits.map { pluralStringResource(R.plurals.home_songs_count, it, it) },
            limits.indexOf(draft.limit),
            onSelect = { i -> vm.update { it.copy(limit = limits[i]) } }, onDismiss = { limitDialog = false },
        )
    }
    if (askDelete) {
        val name = draft.name.ifBlank { defaultName }
        ShadeDialog(
            onDismissRequest = { askDelete = false },
            title = stringResource(R.string.custom_list_delete),
            text = stringResource(R.string.custom_list_delete_body, name),
            confirmLabel = stringResource(R.string.action_delete),
            onConfirm = {
                askDelete = false
                vm.delete()
                nav.back() // the editor
                nav.back() // the deleted list's page
            },
            destructive = true,
        )
    }
}

/** Names of the templates, to tell a template's name from one the user typed. */
private val templateNames: Set<String>
    @Composable get() = Template.entries.map { stringResource(it.label) }.toSet()

@Composable
private fun kindName(k: RuleKind): String = stringResource(
    when (k) {
        RuleKind.Plays -> R.string.custom_rule_plays
        RuleKind.LastPlayed -> R.string.custom_rule_last_played
        RuleKind.FirstPlayed -> R.string.custom_rule_first_played
        RuleKind.Liked -> R.string.custom_rule_liked
        RuleKind.Title -> R.string.custom_rule_title
        RuleKind.Artist -> R.string.custom_rule_artist
        RuleKind.Album -> R.string.custom_rule_album
        RuleKind.Length -> R.string.custom_rule_length
    },
)

@Composable
internal fun sortName(s: ListSort): String = stringResource(
    when (s) {
        ListSort.MostPlayed -> R.string.custom_sort_most
        ListSort.LeastPlayed -> R.string.custom_sort_least
        ListSort.RecentlyPlayed -> R.string.custom_sort_recent
        ListSort.LongestAgo -> R.string.custom_sort_longest
        ListSort.Random -> R.string.custom_sort_random
        ListSort.Title -> R.string.custom_sort_title
        ListSort.Artist -> R.string.custom_sort_artist
    },
)

@Composable
private fun daysText(days: Int): String = pluralStringResource(R.plurals.custom_days, days, days)

/** One rule: its kind (tap to change), its values as chips (tap to pick), a text field for text rules, remove. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RuleCard(rule: ListRule, onChange: (ListRule) -> Unit, onRemove: () -> Unit, modifier: Modifier = Modifier) {
    val x = ShadeTheme.extras
    SettingsCard(modifier, padding = 12.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            val kinds = RuleKind.entries
            OptionChip(kindName(kindOf(rule)), stringResource(R.string.custom_list_rule), kinds.map { kindName(it) }, kinds.indexOf(kindOf(rule))) {
                if (kinds[it] != kindOf(rule)) onChange(defaultRule(kinds[it]))
            }
            Spacer(Modifier.weight(1f))
            ShadeIconButton(R.drawable.ic_close, stringResource(R.string.custom_list_remove_rule_cd), onRemove, tint = x.text2)
        }
        Spacer(Modifier.height(8.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            when (rule) {
                is ListRule.Plays -> {
                    val ops = listOf(true, false)
                    val opNames = listOf(stringResource(R.string.custom_op_at_least), stringResource(R.string.custom_op_at_most))
                    OptionChip(opNames[ops.indexOf(rule.atLeast)], kindName(RuleKind.Plays), opNames, ops.indexOf(rule.atLeast)) {
                        onChange(rule.copy(atLeast = ops[it]))
                    }
                    val counts = (PLAY_COUNTS + rule.count).distinct().sorted()
                    val countNames = counts.map { pluralStringResource(R.plurals.custom_plays, it, it) }
                    OptionChip(countNames[counts.indexOf(rule.count)], kindName(RuleKind.Plays), countNames, counts.indexOf(rule.count)) {
                        onChange(rule.copy(count = counts[it]))
                    }
                    val periods = (listOf(0) + CustomLists.DAY_OPTIONS + rule.days).distinct().sorted()
                    val periodNames = periods.map {
                        if (it == 0) stringResource(R.string.custom_all_time) else pluralStringResource(R.plurals.custom_last_days, it, it)
                    }
                    OptionChip(periodNames[periods.indexOf(rule.days)], kindName(RuleKind.Plays), periodNames, periods.indexOf(rule.days)) {
                        onChange(rule.copy(days = periods[it]))
                    }
                }
                is ListRule.LastPlayed -> {
                    val ops = listOf(true, false)
                    val opNames = listOf(stringResource(R.string.custom_op_within), stringResource(R.string.custom_op_not_within))
                    OptionChip(opNames[ops.indexOf(rule.within)], kindName(RuleKind.LastPlayed), opNames, ops.indexOf(rule.within)) {
                        onChange(rule.copy(within = ops[it]))
                    }
                    DaysChip(rule.days, kindName(RuleKind.LastPlayed)) { onChange(rule.copy(days = it)) }
                }
                is ListRule.FirstPlayed -> {
                    Text(stringResource(R.string.custom_op_within), Modifier.align(Alignment.CenterVertically), color = x.text2)
                    DaysChip(rule.days, kindName(RuleKind.FirstPlayed)) { onChange(rule.copy(days = it)) }
                }
                is ListRule.Liked -> {
                    val ops = listOf(true, false)
                    val opNames = listOf(stringResource(R.string.custom_op_liked), stringResource(R.string.custom_op_not_liked))
                    OptionChip(opNames[ops.indexOf(rule.liked)], kindName(RuleKind.Liked), opNames, ops.indexOf(rule.liked)) {
                        onChange(rule.copy(liked = ops[it]))
                    }
                }
                is ListRule.Text -> {
                    val ops = listOf(true, false)
                    val opNames = listOf(stringResource(R.string.custom_op_contains), stringResource(R.string.custom_op_not_contains))
                    OptionChip(opNames[ops.indexOf(rule.contains)], kindName(kindOf(rule)), opNames, ops.indexOf(rule.contains)) {
                        onChange(rule.copy(contains = ops[it]))
                    }
                }
                is ListRule.Length -> {
                    val ops = listOf(true, false)
                    val opNames = listOf(stringResource(R.string.custom_op_at_least), stringResource(R.string.custom_op_under))
                    OptionChip(opNames[ops.indexOf(rule.longer)], kindName(RuleKind.Length), opNames, ops.indexOf(rule.longer)) {
                        onChange(rule.copy(longer = ops[it]))
                    }
                    val mins = (MINUTES + rule.minutes).distinct().sorted()
                    val minNames = mins.map { stringResource(R.string.custom_minutes, it) }
                    OptionChip(minNames[mins.indexOf(rule.minutes)], kindName(RuleKind.Length), minNames, mins.indexOf(rule.minutes)) {
                        onChange(rule.copy(minutes = mins[it]))
                    }
                }
            }
        }
        if (rule is ListRule.Text) {
            Spacer(Modifier.height(8.dp))
            ShadeTextField(
                rule.value, { onChange(rule.copy(value = it.take(200))) },
                hint = stringResource(R.string.custom_text_hint), label = kindName(kindOf(rule)),
            )
        }
    }
}

@Composable
private fun DaysChip(days: Int, title: String, onPick: (Int) -> Unit) {
    val options = (CustomLists.DAY_OPTIONS + days).distinct().sorted()
    val names = options.map { daysText(it) }
    OptionChip(names[options.indexOf(days)], title, names, options.indexOf(days)) { onPick(options[it]) }
}

/** A chip showing the current value; a tap opens a single-choice dialog. */
@Composable
private fun OptionChip(label: String, title: String, options: List<String>, selected: Int, onPick: (Int) -> Unit) {
    var open by remember { mutableStateOf(false) }
    ShadeFilterChip(label, false, { open = true }, trailingIcon = R.drawable.ic_chevron_down)
    if (open) SettingsChoiceDialog(title, options, selected, onSelect = onPick, onDismiss = { open = false })
}
