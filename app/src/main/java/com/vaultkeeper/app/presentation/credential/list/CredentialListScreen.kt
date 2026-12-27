package com.vaultkeeper.app.presentation.credential.list

import android.text.format.DateUtils
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxDefaults
import androidx.compose.material3.SwipeToDismissBoxState
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vaultkeeper.app.R
import com.vaultkeeper.app.autofill.AutofillSetup
import com.vaultkeeper.app.domain.backup.BackupReminder
import com.vaultkeeper.app.domain.model.CredentialGroup
import com.vaultkeeper.app.domain.model.CredentialSummary
import com.vaultkeeper.app.presentation.components.LoadingCards
import com.vaultkeeper.app.presentation.components.StayAtTop
import com.vaultkeeper.app.presentation.update.UpdatePrompt
import com.vaultkeeper.app.ui.theme.VaultKeeperTheme
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// LEARN: The vault's front door once unlocked. Everything it renders comes from one StateFlow the
// ViewModel derives with combine(), so this file contains no refresh logic at all -- adding,
// editing or deleting anywhere in the app redraws this list as a side effect of the database
// changing. The only state kept locally is which row is currently revealed, because that is pure
// view state that should not survive the screen and must never reach a ViewModel field.
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CredentialListScreen(
    onAddCredential: () -> Unit,
    onOpenCredential: (Long) -> Unit,
    onOpenBackup: () -> Unit,
    onOpenGroups: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenAutofill: () -> Unit,
    onCheckPasswords: () -> Unit,
    onImportCsv: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: CredentialListViewModel = hiltViewModel(),
) {
    val credentials by viewModel.credentials.collectAsStateWithLifecycle()
    val loaded by viewModel.loaded.collectAsStateWithLifecycle()
    val sections by viewModel.sections.collectAsStateWithLifecycle()
    val collapsedSections by viewModel.collapsedSections.collectAsStateWithLifecycle()
    val groups by viewModel.groups.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val options by viewModel.options.collectAsStateWithLifecycle()
    val pendingDeletion by viewModel.pendingDeletion.collectAsStateWithLifecycle()
    val backupReminder by viewModel.backupReminder.collectAsStateWithLifecycle()

    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var searching by remember { mutableStateOf(false) }
    var sortMenuOpen by remember { mutableStateOf(false) }
    var overflowOpen by remember { mutableStateOf(false) }

    // Hoisted for one reason: to start again at the top when somebody asks for a different list. Being
    // left in the middle of the new one hides what they asked for, such as the latest entry.
    val listState = rememberLazyListState()
    val showFromTop: () -> Unit = { listState.requestScrollToItem(0) }

    // One row at a time may be revealed, and only for as long as the timer below allows.
    var revealedId by remember { mutableStateOf<Long?>(null) }

    // The password that goes with it, once it has been decrypted. Kept with the id it belongs to
    // rather than as a bare string: revealing B while A is showing changes revealedId a frame before
    // this catches up, and a bare string would spend that frame showing the password of A on row B.
    var revealed by remember { mutableStateOf<RevealedPassword?>(null) }

    // LEARN: "Updated 3 minutes ago" is derived from the current time, but a Compose row only
    // recomposes when its inputs change -- and a stored credential does not change just because
    // time passed. Reading the clock inside the row therefore froze each label at whatever
    // "now" happened to be when that row first composed, which showed up on device as a list
    // where a newer entry claimed to be older than an older one. Hoisting the clock into state
    // and passing it down makes time an explicit input, so every row re-renders when it ticks.
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(RELATIVE_TIME_TICK_MILLIS)
            now = System.currentTimeMillis()
        }
    }

    // LEARN: Reveal and auto-hide. This is the only place on this screen a password is decrypted,
    // and it is one row, because someone asked for that row. LaunchedEffect is keyed on the
    // revealed id, so the coroutine is cancelled and restarted whenever a different row is revealed
    // -- revealing B while A is showing gives B a fresh 10 seconds instead of inheriting the
    // remainder of the time A had. Leaving the screen cancels it too, which is why the reveal
    // cannot outlive the composable.
    LaunchedEffect(revealedId) {
        revealed = null
        val id = revealedId ?: return@LaunchedEffect
        val password = viewModel.readPassword(id)
        if (password == null) {
            revealedId = null
            // Launched outside this effect, because clearing revealedId restarts it and would take a
            // snackbar shown from in here down with it.
            scope.launch { snackbarHostState.showSnackbar("This password could not be read.") }
            return@LaunchedEffect
        }
        revealed = RevealedPassword(id, password)
        delay(REVEAL_DURATION_MILLIS)
        revealedId = null
    }

    LaunchedEffect(pendingDeletion) {
        val credential = pendingDeletion ?: return@LaunchedEffect
        val result = snackbarHostState.showSnackbar(
            message = "Deleted ${credential.displayName}",
            actionLabel = "Undo",
            // Short is ~4s, matching the ViewModel's undo window; the commit is driven by the
            // ViewModel's own timer, never by this snackbar, so the two cannot disagree.
            duration = SnackbarDuration.Short,
        )
        if (result == SnackbarResult.ActionPerformed) viewModel.undoDelete()
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    if (searching) {
                        SearchField(
                            query = searchQuery,
                            onQueryChange = {
                                viewModel.onSearchQueryChange(it)
                                showFromTop()
                            },
                        )
                    } else {
                        Text("Vault")
                    }
                },
                actions = {
                    IconButton(
                        onClick = {
                            if (searching) {
                                viewModel.onSearchQueryChange("")
                                showFromTop()
                            }
                            searching = !searching
                        },
                    ) {
                        Icon(
                            painter = painterResource(
                                if (searching) R.drawable.ic_close else R.drawable.ic_search,
                            ),
                            contentDescription = if (searching) "Close search" else "Search",
                        )
                    }
                    Box {
                        IconButton(onClick = { sortMenuOpen = true }) {
                            Icon(
                                painter = painterResource(R.drawable.ic_sort),
                                contentDescription = "Sort",
                            )
                        }
                        DropdownMenu(
                            expanded = sortMenuOpen,
                            onDismissRequest = { sortMenuOpen = false },
                        ) {
                            SortOrder.entries.forEach { order ->
                                DropdownMenuItem(
                                    text = { Text(order.label) },
                                    onClick = {
                                        viewModel.onSortOrderChange(order)
                                        showFromTop()
                                        sortMenuOpen = false
                                    },
                                    trailingIcon = {
                                        if (order == options.sortOrder) Text("✓")
                                    },
                                )
                            }
                            // Grouping shares the sort menu rather than claiming a fourth icon in
                            // a bar that is already full: both answer "how is this list arranged".
                            HorizontalDivider()
                            DropdownMenuItem(
                                text = { Text("Show groups") },
                                onClick = {
                                    viewModel.onGroupedChange(!options.grouped)
                                    showFromTop()
                                    sortMenuOpen = false
                                },
                                trailingIcon = {
                                    if (options.grouped) Text("✓")
                                },
                            )
                        }
                    }
                    // LEARN: An overflow rather than a fourth icon. The bar already carries search
                    // and sort, and destinations that are visited occasionally -- managing groups,
                    // taking a backup -- read better as named menu entries than as two more glyphs
                    // competing for a guess at what they mean.
                    Box {
                        IconButton(onClick = { overflowOpen = true }) {
                            Icon(
                                painter = painterResource(R.drawable.ic_more_vert),
                                contentDescription = "More",
                            )
                        }
                        DropdownMenu(
                            expanded = overflowOpen,
                            onDismissRequest = { overflowOpen = false },
                        ) {
                            DropdownMenuItem(
                                text = { Text("Manage groups") },
                                onClick = {
                                    overflowOpen = false
                                    onOpenGroups()
                                },
                                leadingIcon = {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_folder),
                                        contentDescription = null,
                                    )
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("Backup and restore") },
                                onClick = {
                                    overflowOpen = false
                                    onOpenBackup()
                                },
                                leadingIcon = {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_backup),
                                        contentDescription = null,
                                    )
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("Check passwords") },
                                onClick = {
                                    overflowOpen = false
                                    onCheckPasswords()
                                },
                                leadingIcon = {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_shield),
                                        contentDescription = null,
                                    )
                                },
                            )
                            // Hidden outright where the platform has no autofill rather than
                            // shown disabled: an entry that can never do anything reads as a bug
                            // in this app rather than as a fact about the device.
                            if (AutofillSetup.isSupported(context)) {
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            if (AutofillSetup.isEnabled(context)) {
                                                "Autofill"
                                            } else {
                                                "Set up autofill"
                                            },
                                        )
                                    },
                                    onClick = {
                                        overflowOpen = false
                                        onOpenAutofill()
                                    },
                                    leadingIcon = {
                                        Icon(
                                            painter = painterResource(R.drawable.ic_autofill),
                                            contentDescription = null,
                                        )
                                    },
                                )
                            }
                            DropdownMenuItem(
                                text = { Text("Settings") },
                                onClick = {
                                    overflowOpen = false
                                    onOpenSettings()
                                },
                                leadingIcon = {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_settings),
                                        contentDescription = null,
                                    )
                                },
                            )
                        }
                    }
                },
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = onAddCredential) {
                Icon(
                    painter = painterResource(R.drawable.ic_add),
                    contentDescription = "Add credential",
                )
            }
        },
    ) { innerPadding ->
        Column(modifier = Modifier.padding(top = innerPadding.calculateTopPadding())) {
            // Not over a search, for the same reason as the backup reminder further down.
            if (!searching) UpdatePrompt(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))

            // Only once the vault actually holds a group: a chip row reading "All" and nothing else
            // is a control that cannot do anything, taking height from the list to say so.
            if (loaded && groups.isNotEmpty()) {
                GroupFilterRow(
                    groups = groups,
                    selected = options.filter,
                    onSelect = {
                        viewModel.onGroupFilterChange(it)
                        showFromTop()
                    },
                )
            }

            if (!loaded) {
                LoadingCards(lines = CARD_LINES, header = options.grouped)
            } else if (credentials.isEmpty()) {
                EmptyState(
                    filtered = searchQuery.isNotBlank() || options.filter != GroupFilter.All,
                    onImportCsv = onImportCsv,
                )
            } else {
                // Not over a search or a filtered list. Somebody looking for one login has a reason
                // to be here already.
                val reminder = backupReminder?.takeIf { !searching && options.filter == GroupFilter.All }
                // Read here and not inside the list. See StayAtTop.
                val rows = credentials
                val groupedRows = sections.takeIf { options.grouped }
                StayAtTop(listState, contents = Pair(groupedRows ?: rows, reminder != null))
                LazyColumn(
                    state = listState,
                    contentPadding = PaddingValues(
                        top = 8.dp,
                        bottom = innerPadding.calculateBottomPadding() + 88.dp,
                        start = 16.dp,
                        end = 16.dp,
                    ),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    reminder?.let {
                        item(key = "backup") {
                            BackupReminderCard(
                                reminder = it,
                                onBackUp = onOpenBackup,
                                onDismiss = viewModel::onReminderDismissed,
                            )
                        }
                    }

                    val row: @Composable (CredentialSummary) -> Unit = { credential ->
                        SwipeableCredentialRow(
                            credential = credential,
                            now = now,
                            // The badge is redundant under a header that already says the group,
                            // so it appears only in the flat list.
                            showGroup = groupedRows == null,
                            revealed = revealedId == credential.id,
                            password = revealed?.takeIf { it.credentialId == credential.id }?.value,
                            onToggleReveal = {
                                revealedId = if (revealedId == credential.id) null else credential.id
                            },
                            onOpen = { onOpenCredential(credential.id) },
                            onDelete = { viewModel.requestDelete(credential) },
                        )
                    }

                    if (groupedRows != null) {
                        groupedRows.forEach { section ->
                            groupSection(
                                section = section,
                                expanded = section.key !in collapsedSections,
                                onToggle = { viewModel.onToggleSection(section.key) },
                                row = row,
                            )
                        }
                    } else {
                        items(rows, key = { it.id }) { credential -> row(credential) }
                    }
                }
            }
        }
    }
}

/** Says that there are logins with no copy anywhere, in the same words however many there are. */
@Composable
private fun BackupReminderCard(
    reminder: BackupReminder,
    onBackUp: () -> Unit,
    onDismiss: () -> Unit,
) {
    val logins = if (reminder.unsaved == 1) "1 login is" else "${reminder.unsaved} logins are"
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.secondaryContainer,
            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(start = 16.dp, top = 12.dp, end = 16.dp, bottom = 4.dp)) {
            Text(
                text = if (reminder.lastBackupAt == null) {
                    "$logins only on this phone. If it breaks or gets lost, so do they."
                } else {
                    "$logins not in your last backup."
                },
                style = MaterialTheme.typography.bodyMedium,
            )
            Row(modifier = Modifier.align(Alignment.End)) {
                TextButton(onClick = onDismiss) { Text("Not now") }
                TextButton(onClick = onBackUp) { Text("Back up") }
            }
        }
    }
}

/**
 * One group header plus its rows.
 *
 * LEARN: An extension on LazyListScope rather than a @Composable, because a LazyColumn's children
 * are not composables -- they are entries added to a scope, and only the ones near the viewport are
 * ever composed. Wrapping a section in a Column composable would defeat that: every row in every
 * group would compose at once to draw the ten that are visible.
 *
 * LEARN: The lambda takes an index it ignores, and that `_ ->` is load-bearing. The stickyHeader
 * overload whose content takes no argument is deprecated in Compose foundation 1.12.0 ("Please use
 * the overload with indexing capabilities"), so writing the obvious `stickyHeader { ... }` compiles
 * with a warning -- and this project treats a new build warning as a regression.
 *
 * Keys are prefixed rather than passed through raw. Lazy list keys must be unique across the whole
 * list, and a group id is a number that a credential id could equally be, so the header for group
 * 7 must not collide with the row for credential 7. "g:" and "u:" make that structural.
 */
private fun LazyListScope.groupSection(
    section: CredentialSection,
    expanded: Boolean,
    onToggle: () -> Unit,
    row: @Composable (CredentialSummary) -> Unit,
) {
    stickyHeader(key = section.key) { _ ->
        GroupHeader(
            title = section.group?.name ?: "Ungrouped",
            count = section.credentials.size,
            expanded = expanded,
            onToggle = onToggle,
        )
    }
    // Collapsing removes the rows from the lazy list entirely rather than hiding them, so a
    // collapsed group costs nothing to compose.
    if (expanded) {
        items(section.credentials, key = { it.id }) { credential -> row(credential) }
    }
}

/**
 * A group header: a chevron, the name, and how many are in it.
 *
 * LEARN: A sticky header has rows scrolling *underneath* it, so it must paint something opaque or
 * it turns into unreadable overlapping text at exactly the moment it is working. What it paints has
 * to be the list's own backdrop, which is the Scaffold's containerColor -- `background`, not
 * `surface`. Those two are the same value in many schemes and are emphatically not here: Samsung's
 * dynamic dark scheme on the test device resolves background to #010102 and surface to #17171A, so
 * a header backed with `surface` drew a visible grey band across an otherwise black list.
 *
 * LEARN: There used to be a second, inner surfaceVariant fill on top of that, to make the header
 * read as a divider between groups rather than as another row. It did the opposite: the rows below
 * are Cards, themselves a raised neutral, so a filled bar among them read as one more card. The
 * separation now comes from colour and weight -- the chevron and the name in the primary tint that
 * nothing else in the list uses -- which distinguishes the header from the cards instead of
 * competing with them.
 */
@Composable
private fun GroupHeader(
    title: String,
    count: Int,
    expanded: Boolean,
    onToggle: () -> Unit,
) {
    val rotation by animateFloatAsState(
        targetValue = if (expanded) 0f else -90f,
        label = "group chevron",
    )

    // LEARN: The header is one control to TalkBack, not three things that happen to sit in a row.
    // Left alone it announced "Collapse Banking, Banking, 4" -- the chevron's own description, then
    // the title again, then a bare number with nothing saying what it counts. So the chevron goes
    // silent (it is decorative once the row itself is labelled), the row declares Role.Button with
    // an onClickLabel, and the state travels as stateDescription rather than being baked into the
    // icon's label. That last part is what lets TalkBack say "expanded" in the user's own language
    // and announce the change when it flips, which a contentDescription cannot do.
    Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .clickable(
                    onClickLabel = if (expanded) "Collapse group" else "Expand group",
                    role = Role.Button,
                    onClick = onToggle,
                )
                .semantics {
                    stateDescription = if (expanded) "Expanded" else "Collapsed"
                }
                .padding(start = 4.dp, end = 8.dp, top = 8.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_expand_more),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.rotate(rotation),
            )
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 4.dp),
            )
            // The count still has to be told apart from the name beside it, but with the bar gone
            // it no longer needs a container of its own to manage that: a muted label at the far
            // end reads as a count, and one fewer filled shape is the point of the change.
            Text(
                text = count.toString(),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                // Sighted readers get "what" from the column it sits in; a screen reader gets
                // "4" and nothing else, so the unit has to be said out loud.
                modifier = Modifier.clearAndSetSemantics {
                    contentDescription = if (count == 1) "1 credential" else "$count credentials"
                },
            )
        }
    }
}

/**
 * The chip row: All, one chip per group, then Ungrouped.
 *
 * A LazyRow because a vault with a dozen environments would otherwise push the later chips off the
 * screen with no way to reach them.
 */
@Composable
private fun GroupFilterRow(
    groups: List<CredentialGroup>,
    selected: GroupFilter,
    onSelect: (GroupFilter) -> Unit,
) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            FilterChip(
                selected = selected == GroupFilter.All,
                onClick = { onSelect(GroupFilter.All) },
                label = { Text("All") },
            )
        }
        items(groups, key = { it.id }) { group ->
            FilterChip(
                selected = selected == GroupFilter.InGroup(group.id),
                // Selecting the chip that is already selected clears the filter, so getting back
                // to the whole vault never depends on finding the All chip again.
                onClick = {
                    onSelect(
                        if (selected == GroupFilter.InGroup(group.id)) {
                            GroupFilter.All
                        } else {
                            GroupFilter.InGroup(group.id)
                        },
                    )
                },
                label = { Text(group.name) },
            )
        }
        item {
            FilterChip(
                selected = selected == GroupFilter.Ungrouped,
                onClick = {
                    onSelect(
                        if (selected == GroupFilter.Ungrouped) {
                            GroupFilter.All
                        } else {
                            GroupFilter.Ungrouped
                        },
                    )
                },
                label = { Text("Ungrouped") },
            )
        }
    }
}

@Composable
private fun SearchField(
    query: String,
    onQueryChange: (String) -> Unit,
) {
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) { focusRequester.requestFocus() }

    TextField(
        value = query,
        onValueChange = onQueryChange,
        singleLine = true,
        placeholder = { Text("Search") },
        modifier = Modifier
            .fillMaxWidth()
            .focusRequester(focusRequester),
        colors = TextFieldDefaults.colors(
            focusedContainerColor = androidx.compose.ui.graphics.Color.Transparent,
            unfocusedContainerColor = androidx.compose.ui.graphics.Color.Transparent,
        ),
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SwipeableCredentialRow(
    credential: CredentialSummary,
    now: Long,
    showGroup: Boolean,
    revealed: Boolean,
    password: String?,
    onToggleReveal: () -> Unit,
    onOpen: () -> Unit,
    onDelete: () -> Unit,
) {
    // Not rememberSwipeToDismissBoxState, which saves its state, and a list with keys gives a row that
    // comes back what it had saved. After an undo that is "swiped away", so the row reported a second
    // swipe at once and the entry was deleted after all.
    val threshold = SwipeToDismissBoxDefaults.positionalThreshold
    val dismissState = remember { SwipeToDismissBoxState(SwipeToDismissBoxValue.Settled, threshold) }

    SwipeToDismissBox(
        state = dismissState,
        onDismiss = { value -> if (value == SwipeToDismissBoxValue.EndToStart) onDelete() },
        enableDismissFromStartToEnd = false,
        backgroundContent = {
            // Clipped to the card's own shape: an unclipped rectangle leaves red triangles poking
            // out at each rounded corner of the card resting on top of it, on every row, at rest.
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(CardDefaults.shape)
                    .background(MaterialTheme.colorScheme.errorContainer)
                    .padding(horizontal = 20.dp),
                contentAlignment = Alignment.CenterEnd,
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_delete),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onErrorContainer,
                )
            }
        },
    ) {
        CredentialCard(
            credential = credential,
            now = now,
            showGroup = showGroup,
            revealed = revealed,
            password = password,
            onToggleReveal = onToggleReveal,
            onOpen = onOpen,
        )
    }
}

@Composable
private fun CredentialCard(
    credential: CredentialSummary,
    now: Long,
    showGroup: Boolean,
    revealed: Boolean,
    password: String?,
    onToggleReveal: () -> Unit,
    onOpen: () -> Unit,
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClickLabel = "Open credential", role = Role.Button, onClick = onOpen),
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = credential.displayName,
                        style = MaterialTheme.typography.titleMedium,
                    )
                    val group = credential.group
                    if (showGroup && group != null) {
                        GroupBadge(group = group.name)
                    }
                }
                Text(
                    text = credential.username,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = relativeUpdatedAt(credential.updatedAtEpochMillis, now),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    // A fixed-width mask rather than the real length: showing eight dots for an
                    // eight-character password leaks its length to anyone glancing at the screen.
                    text = password ?: "••••••••••",
                    style = MaterialTheme.typography.bodyMedium,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier
                        .padding(top = 4.dp)
                        // Masked, this is announced as ten bullet characters: not a leak, since
                        // the mask is fixed width and says nothing about the real password, but
                        // noise that never resolves into a field name. Revealed, the password is
                        // read aloud, and that is deliberate rather than an oversight -- the user
                        // tapped to reveal it, and speech is the only way a screen-reader user can
                        // read their own password at all.
                        .clearAndSetSemantics {
                            contentDescription =
                                if (password != null) "Password, $password" else "Password hidden"
                        },
                )
            }
            IconButton(onClick = onToggleReveal) {
                Icon(
                    painter = painterResource(
                        if (revealed) R.drawable.ic_visibility_off else R.drawable.ic_visibility,
                    ),
                    contentDescription = if (revealed) "Hide password" else "Reveal password",
                )
            }
        }
    }
}

@Composable
private fun GroupBadge(group: String) {
    Surface(
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        shape = MaterialTheme.shapes.small,
        modifier = Modifier.padding(start = 8.dp),
    ) {
        Text(
            text = group,
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
        )
    }
}

/** Heights of the four lines in a CredentialCard, so its placeholder is the same size. */
private val CARD_LINES = listOf(24.dp, 20.dp, 16.dp, 24.dp)

@Composable
private fun EmptyState(
    filtered: Boolean,
    onImportCsv: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
    ) {
        Text(
            text = if (filtered) "No matches" else "No credentials yet.\nTap + to add one.",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        // Offered here because an empty vault is where somebody arriving from another password
        // manager stands, and typing in a hundred logins is where they would give up.
        if (!filtered) {
            TextButton(onClick = onImportCsv) { Text("Import from another app") }
        }
    }
}

/**
 * "Updated 3 days ago", via the platform formatter so it is localised and pluralised for free.
 *
 * MINUTE_IN_MILLIS as the minimum resolution means anything under a minute reads "0 minutes ago"
 * rather than counting seconds, which would re-render constantly for no useful information.
 */
private fun relativeUpdatedAt(epochMillis: Long, now: Long): String = "Updated " + DateUtils
    .getRelativeTimeSpanString(epochMillis, now, DateUtils.MINUTE_IN_MILLIS)

/** A decrypted password and the row it was decrypted for. */
private class RevealedPassword(val credentialId: Long, val value: String)

private const val REVEAL_DURATION_MILLIS = 10_000L

/** Coarse enough that it costs nothing, fine enough that "N minutes ago" is never far wrong. */
private const val RELATIVE_TIME_TICK_MILLIS = 30_000L

@Preview(showBackground = true)
@Composable
private fun CredentialCardPreview() {
    VaultKeeperTheme {
        CredentialCard(
            now = System.currentTimeMillis(),
            credential = CredentialSummary(
                id = 1,
                siteName = "GitHub",
                siteUrl = "https://github.com",
                username = "vinay@example.com",
                group = CredentialGroup(id = 1, name = "Production"),
                updatedAtEpochMillis = System.currentTimeMillis() - 3 * DateUtils.DAY_IN_MILLIS,
            ),
            showGroup = true,
            revealed = false,
            password = null,
            onToggleReveal = {},
            onOpen = {},
        )
    }
}
