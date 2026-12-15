package com.mdj.minibrowser.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mdj.minibrowser.R
import com.mdj.minibrowser.data.local.BookmarkEntity
import com.mdj.minibrowser.domain.BrowserUrlUtils
import com.mdj.minibrowser.domain.ShortcutActionType
import com.mdj.minibrowser.domain.ThemeMode
import com.mdj.minibrowser.domain.WebsiteShortcut
import com.mdj.minibrowser.ui.components.DomainAvatarBadge
import com.mdj.minibrowser.ui.components.GlassIconButton
import com.mdj.minibrowser.ui.components.GlassSurface
import com.mdj.minibrowser.ui.components.GlossyEmblemFrame
import com.mdj.minibrowser.ui.components.GlossyFeatureBadge
import com.mdj.minibrowser.ui.components.GlossyShortcutBadge
import com.mdj.minibrowser.ui.components.MdjGlossyIcon
import com.mdj.minibrowser.ui.theme.LocalMdjGlassColors

@Composable
fun BrowserHomeScreen(
    bookmarks: List<BookmarkEntity>,
    shortcuts: List<WebsiteShortcut>,
    isSecurityConfigured: Boolean,
    isVaultUnlocked: Boolean,
    themeMode: ThemeMode,
    searchFocusNonce: Int = 0,
    onSearchOrUrlSubmit: (String) -> Unit,
    onOpenShortcut: (WebsiteShortcut) -> Unit,
    onAddShortcut: (title: String, url: String, badge: String, accentHex: Long, actionType: ShortcutActionType) -> Unit,
    onUpdateShortcut: (id: String, title: String, url: String, badge: String, accentHex: Long, actionType: ShortcutActionType) -> Unit,
    onRemoveShortcut: (String) -> Unit,
    onMoveShortcut: (String, Int) -> Unit,
    onOpenShortcutSettings: () -> Unit,
    onOpenBookmark: (String) -> Unit,
    onShareBookmark: (String, String) -> Unit,
    onViewAllBookmarks: () -> Unit,
    onToggleTheme: () -> Unit,
    onVoiceSearchClick: () -> Unit = {},
    onSearchInputChange: (String) -> Unit = {},
    onSearchFocusChange: (Boolean) -> Unit = {},
    onBookmarkHoverOrFocusChange: (url: String, title: String, isLocked: Boolean, active: Boolean) -> Unit = { _, _, _, _ -> },
    onBottomToolbarVisibilityChange: (Boolean) -> Unit = {},
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier
) {
    val glass = LocalMdjGlassColors.current
    val focusManager = LocalFocusManager.current
    val searchFocusRequester = remember { FocusRequester() }
    var searchQuery by remember { mutableStateOf("") }
    var isEditingShortcuts by remember { mutableStateOf(false) }
    var showAddShortcutDialog by remember { mutableStateOf(false) }
    var editingShortcut by remember { mutableStateOf<WebsiteShortcut?>(null) }

    LaunchedEffect(searchFocusNonce) {
        if (searchFocusNonce > 0) {
            runCatching { searchFocusRequester.requestFocus() }
        }
    }

    val visibleBookmarks = remember(bookmarks, isSecurityConfigured, isVaultUnlocked) {
        bookmarks.filter { !(it.isProtected && isSecurityConfigured && !isVaultUnlocked) }
    }
    val listState = rememberLazyListState()
    val scrollAccumulator = remember { floatArrayOf(0f) }
    val nestedScrollConnection = remember(onBottomToolbarVisibilityChange) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source != NestedScrollSource.UserInput) return Offset.Zero
                val dy = available.y
                val dx = available.x
                if (dy == 0f && dx == 0f) return Offset.Zero
                scrollAccumulator[0] += kotlin.math.abs(dy) + kotlin.math.abs(dx)
                if (scrollAccumulator[0] >= 6f) {
                    scrollAccumulator[0] = 0f
                    onBottomToolbarVisibilityChange(true)
                }
                return Offset.Zero
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .nestedScroll(nestedScrollConnection),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 620.dp)
                .imePadding()
                .testTag("home_scroll_list"),
            contentPadding = PaddingValues(
                start = 20.dp,
                end = 20.dp,
                top = contentPadding.calculateTopPadding() + 16.dp,
                bottom = contentPadding.calculateBottomPadding() + 24.dp
            ),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            // Brand Hero Card with MDJ Logo
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        GlossyEmblemFrame(
                            size = 68.dp,
                            accentColor = glass.accent
                        ) {
                            Image(
                                painter = painterResource(
                                    id = R.drawable.ic_mdj_wolf_glossy_1797236004789
                                ),
                                contentDescription = "MDJ Mini Browser Logo",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clip(CircleShape)
                            )
                        }
                        Spacer(modifier = Modifier.width(14.dp))
                        Column {
                            Text(
                                text = "MDJ Mini",
                                style = MaterialTheme.typography.displaySmall,
                                color = glass.textPrimary
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                MdjGlossyIcon(
                                    imageVector = Icons.Rounded.Shield,
                                    contentDescription = "Protected browsing",
                                    tint = glass.secureBadge,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = "Private • Lightweight • Fast",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = glass.textSecondary
                                )
                            }
                        }
                    }

                    GlassSurface(
                        shape = CircleShape,
                        elevation = 4.dp
                    ) {
                        GlassIconButton(
                            onClick = onToggleTheme,
                            testTag = "home_theme_toggle"
                        ) {
                            MdjGlossyIcon(
                                imageVector = if (glass.isDark) {
                                    Icons.Rounded.LightMode
                                } else {
                                    Icons.Rounded.DarkMode
                                },
                                contentDescription = if (themeMode == ThemeMode.DARK) {
                                    "Switch to light theme"
                                } else {
                                    "Switch to dark theme"
                                },
                                tint = glass.accent
                            )
                        }
                    }
                }
            }

            // Glassmorphic Google Search Box
            item {
                GlassSurface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(26.dp),
                    strong = true,
                    elevation = 12.dp
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        GlossyFeatureBadge(
                            icon = Icons.Rounded.Search,
                            accentColor = glass.accent,
                            contentDescription = "Google search",
                            size = 34.dp,
                            iconSize = 19.dp,
                            shape = CircleShape
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Box(modifier = Modifier.weight(1f)) {
                            if (searchQuery.isEmpty()) {
                                Text(
                                    text = "Search Google or type URL",
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = glass.textSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            BasicTextField(
                                value = searchQuery,
                                onValueChange = {
                                    searchQuery = it
                                    onSearchInputChange(it)
                                },
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodyLarge.copy(
                                    color = glass.textPrimary
                                ),
                                cursorBrush = SolidColor(glass.accent),
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                keyboardActions = KeyboardActions(
                                    onSearch = {
                                        val submitted = searchQuery
                                        if (submitted.isNotBlank()) {
                                            onSearchOrUrlSubmit(submitted)
                                            focusManager.clearFocus()
                                            searchQuery = ""
                                        }
                                    }
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .focusRequester(searchFocusRequester)
                                    .onFocusChanged { state -> onSearchFocusChange(state.isFocused) }
                                    .testTag("home_search_input")
                            )
                        }
                        if (searchQuery.isEmpty()) {
                            GlassIconButton(
                                onClick = onVoiceSearchClick,
                                testTag = "home_voice_search_button"
                            ) {
                                MdjGlossyIcon(
                                    imageVector = Icons.Rounded.Mic,
                                    contentDescription = "Google voice input",
                                    tint = glass.accent,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        } else {
                            GlassIconButton(
                                onClick = {
                                    searchQuery = ""
                                    onSearchInputChange("")
                                },
                                testTag = "home_search_clear"
                            ) {
                                MdjGlossyIcon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Clear search",
                                    tint = glass.textSecondary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            GlassIconButton(
                                onClick = {
                                    val submitted = searchQuery
                                    onSearchOrUrlSubmit(submitted)
                                    focusManager.clearFocus()
                                    searchQuery = ""
                                },
                                testTag = "home_search_submit"
                            ) {
                                MdjGlossyIcon(
                                    imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                                    contentDescription = "Go",
                                    tint = glass.accent,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }
            }

            // Editable Quick Website & Action Shortcuts Grid
            item {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Quick Shortcuts",
                            style = MaterialTheme.typography.titleMedium,
                            color = glass.textPrimary
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { isEditingShortcuts = !isEditingShortcuts }
                                    .padding(horizontal = 8.dp, vertical = 6.dp)
                                    .testTag("home_shortcuts_edit_toggle")
                            ) {
                                MdjGlossyIcon(
                                    imageVector = if (isEditingShortcuts) Icons.Rounded.Check else Icons.Rounded.Edit,
                                    contentDescription = if (isEditingShortcuts) "Finish editing shortcuts" else "Edit shortcuts",
                                    tint = glass.accent,
                                    modifier = Modifier.size(15.dp)
                                )
                                Text(
                                    text = if (isEditingShortcuts) "Done" else "Edit",
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontWeight = FontWeight.SemiBold
                                    ),
                                    color = glass.accent
                                )
                            }
                            Text(
                                text = "Manage",
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = FontWeight.SemiBold
                                ),
                                color = glass.textSecondary,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable(onClick = onOpenShortcutSettings)
                                    .padding(horizontal = 8.dp, vertical = 6.dp)
                                    .testTag("home_shortcuts_manage")
                            )
                        }
                    }

                    GlassSurface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(24.dp)
                    ) {
                        if (isEditingShortcuts) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                if (shortcuts.isEmpty()) {
                                    Text(
                                        text = "No shortcuts configured. Tap below to add a website or browser shortcut.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = glass.textSecondary
                                    )
                                } else {
                                    shortcuts.forEachIndexed { index, shortcut ->
                                        val accentColor = Color(shortcut.accentHex)
                                        Surface(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(16.dp))
                                                .clickable { editingShortcut = shortcut }
                                                .testTag("home_edit_shortcut_${shortcut.id}"),
                                            shape = RoundedCornerShape(16.dp),
                                            color = glass.glassSurface.copy(alpha = 0.45f),
                                            border = BorderStroke(1.dp, glass.glassBorder)
                                        ) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                GlossyShortcutBadge(
                                                    badgeText = shortcut.badgeText,
                                                    accentColor = accentColor,
                                                    actionType = shortcut.actionType,
                                                    size = 36.dp,
                                                    cornerRadius = 11.dp,
                                                    labelStyle = MaterialTheme.typography.labelMedium
                                                )
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        text = shortcut.title,
                                                        style = MaterialTheme.typography.titleSmall,
                                                        color = glass.textPrimary,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                    Text(
                                                        text = if (shortcut.actionType == ShortcutActionType.OPEN_URL) {
                                                            BrowserUrlUtils.extractHost(shortcut.url)
                                                        } else {
                                                            shortcut.actionType.label
                                                        },
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = glass.textSecondary,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                                GlassIconButton(
                                                    onClick = { onMoveShortcut(shortcut.id, -1) },
                                                    enabled = index > 0,
                                                    testTag = "home_shortcut_up_${shortcut.id}"
                                                ) {
                                                    MdjGlossyIcon(
                                                        imageVector = Icons.Rounded.KeyboardArrowUp,
                                                        contentDescription = "Move ${shortcut.title} up",
                                                        tint = if (index > 0) glass.textPrimary else glass.textSecondary.copy(alpha = 0.3f)
                                                    )
                                                }
                                                GlassIconButton(
                                                    onClick = { onMoveShortcut(shortcut.id, 1) },
                                                    enabled = index < shortcuts.lastIndex,
                                                    testTag = "home_shortcut_down_${shortcut.id}"
                                                ) {
                                                    MdjGlossyIcon(
                                                        imageVector = Icons.Rounded.KeyboardArrowDown,
                                                        contentDescription = "Move ${shortcut.title} down",
                                                        tint = if (index < shortcuts.lastIndex) glass.textPrimary else glass.textSecondary.copy(alpha = 0.3f)
                                                    )
                                                }
                                                GlassIconButton(
                                                    onClick = { onRemoveShortcut(shortcut.id) },
                                                    testTag = "home_shortcut_delete_${shortcut.id}"
                                                ) {
                                                    MdjGlossyIcon(
                                                        imageVector = Icons.Rounded.DeleteOutline,
                                                        contentDescription = "Remove ${shortcut.title}",
                                                        tint = glass.danger,
                                                        modifier = Modifier.size(19.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }

                                OutlinedButton(
                                    onClick = { showAddShortcutDialog = true },
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .minimumInteractiveComponentSize()
                                        .testTag("home_shortcut_add_button")
                                ) {
                                    MdjGlossyIcon(
                                        imageVector = Icons.Rounded.Add,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Add Shortcut")
                                }
                            }
                        } else {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 16.dp),
                                verticalArrangement = Arrangement.spacedBy(16.dp)
                            ) {
                                if (shortcuts.isEmpty()) {
                                    OutlinedButton(
                                        onClick = { showAddShortcutDialog = true },
                                        shape = RoundedCornerShape(14.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .minimumInteractiveComponentSize()
                                            .testTag("home_shortcut_add_button")
                                    ) {
                                        MdjGlossyIcon(
                                            imageVector = Icons.Rounded.Add,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Add Quick Shortcut")
                                    }
                                } else {
                                    shortcuts.chunked(4).forEach { rowItems ->
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceEvenly
                                        ) {
                                            rowItems.forEach { shortcut ->
                                                ShortcutTile(
                                                    shortcut = shortcut,
                                                    onClick = { onOpenShortcut(shortcut) },
                                                    modifier = Modifier.weight(1f)
                                                )
                                            }
                                            repeat(4 - rowItems.size) {
                                                Spacer(modifier = Modifier.weight(1f))
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Saved Bookmarks Quick Access
            item {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Pinned Bookmarks",
                            style = MaterialTheme.typography.titleMedium,
                            color = glass.textPrimary
                        )
                        if (bookmarks.isNotEmpty()) {
                            Text(
                                text = "See all (${bookmarks.size})",
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = FontWeight.SemiBold
                                ),
                                color = glass.accent,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable(onClick = onViewAllBookmarks)
                                    .padding(horizontal = 8.dp, vertical = 6.dp)
                                    .testTag("home_see_all_bookmarks")
                            )
                        }
                    }

                    if (bookmarks.isEmpty()) {
                        GlassSurface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(20.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                GlossyFeatureBadge(
                                    icon = Icons.Rounded.BookmarkBorder,
                                    accentColor = glass.accent,
                                    contentDescription = "No bookmarks yet",
                                    size = 40.dp,
                                    iconSize = 20.dp
                                )
                                Column {
                                    Text(
                                        text = "No bookmarks yet",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = glass.textPrimary
                                    )
                                    Text(
                                        text = "Tap the star icon in the address bar on any site to save it here.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = glass.textSecondary
                                    )
                                }
                            }
                        }
                    } else if (visibleBookmarks.isEmpty()) {
                        GlassSurface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(20.dp))
                                .clickable(onClick = onViewAllBookmarks)
                                .testTag("home_locked_bookmarks_card"),
                            shape = RoundedCornerShape(20.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                GlossyFeatureBadge(
                                    icon = Icons.Rounded.Lock,
                                    accentColor = glass.accent,
                                    contentDescription = "Protected bookmarks locked",
                                    size = 40.dp,
                                    iconSize = 20.dp
                                )
                                Column {
                                    Text(
                                        text = "Protected bookmarks are locked",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = glass.textPrimary
                                    )
                                    Text(
                                        text = "Open Bookmarks to unlock with biometrics or password.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = glass.textSecondary
                                    )
                                }
                            }
                        }
                    } else {
                        GlassSurface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(22.dp)
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 6.dp)
                            ) {
                                visibleBookmarks.take(5).forEachIndexed { idx, bookmark ->
                                    val preRenderTrigger = rememberBookmarkPreRenderModifier(
                                        url = bookmark.url,
                                        title = bookmark.title,
                                        isLocked = false,
                                        onTrigger = onBookmarkHoverOrFocusChange
                                    )
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .then(preRenderTrigger)
                                            .minimumInteractiveComponentSize()
                                            .clickable { onOpenBookmark(bookmark.url) }
                                            .padding(horizontal = 16.dp, vertical = 10.dp)
                                            .testTag("home_bookmark_${bookmark.id}"),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        DomainAvatarBadge(
                                            title = bookmark.title,
                                            accentColor = glass.accent,
                                            size = 38.dp
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = bookmark.title,
                                                style = MaterialTheme.typography.titleSmall,
                                                color = glass.textPrimary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = BrowserUrlUtils.extractHost(bookmark.url),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = glass.textSecondary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        GlassIconButton(
                                            onClick = { onShareBookmark(bookmark.url, bookmark.title) },
                                            testTag = "home_bookmark_share_${bookmark.id}"
                                        ) {
                                            MdjGlossyIcon(
                                                imageVector = Icons.Rounded.Share,
                                                contentDescription = "Share ${bookmark.title}",
                                                tint = glass.textSecondary,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                        MdjGlossyIcon(
                                            imageVector = Icons.Rounded.Bookmark,
                                            contentDescription = "Bookmarked",
                                            tint = glass.accent,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                    if (idx < visibleBookmarks.take(5).lastIndex) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 16.dp)
                                                .height(1.dp)
                                                .background(glass.glassBorder.copy(alpha = 0.5f))
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        if (showAddShortcutDialog) {
            ShortcutEditorDialog(
                initialShortcut = null,
                onSave = { title, url, badge, accentHex, actionType ->
                    showAddShortcutDialog = false
                    onAddShortcut(title, url, badge, accentHex, actionType)
                },
                onDismiss = { showAddShortcutDialog = false }
            )
        }

        editingShortcut?.let { current ->
            ShortcutEditorDialog(
                initialShortcut = current,
                onSave = { title, url, badge, accentHex, actionType ->
                    editingShortcut = null
                    onUpdateShortcut(current.id, title, url, badge, accentHex, actionType)
                },
                onDismiss = { editingShortcut = null }
            )
        }
    }
}

@Composable
private fun ShortcutTile(
    shortcut: WebsiteShortcut,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val glass = LocalMdjGlassColors.current
    val accentColor = Color(shortcut.accentHex)

    Column(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 6.dp, horizontal = 4.dp)
            .testTag("shortcut_${shortcut.id}"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        GlossyShortcutBadge(
            badgeText = shortcut.badgeText,
            accentColor = accentColor,
            actionType = shortcut.actionType,
            size = 48.dp,
            cornerRadius = 16.dp,
            labelStyle = MaterialTheme.typography.titleSmall
        )
        Text(
            text = shortcut.title,
            style = MaterialTheme.typography.labelSmall,
            color = glass.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
internal fun rememberBookmarkPreRenderModifier(
    url: String,
    title: String,
    isLocked: Boolean,
    onTrigger: (url: String, title: String, isLocked: Boolean, active: Boolean) -> Unit
): Modifier {
    val currentUrl by rememberUpdatedState(url)
    val currentTitle by rememberUpdatedState(title)
    val currentLocked by rememberUpdatedState(isLocked)
    val currentOnTrigger by rememberUpdatedState(onTrigger)
    var isHovered by remember { mutableStateOf(false) }
    var isFocused by remember { mutableStateOf(false) }

    DisposableEffect(url, isLocked) {
        onDispose {
            if (isHovered || isFocused) {
                currentOnTrigger(currentUrl, currentTitle, currentLocked, false)
            }
        }
    }

    return Modifier
        .onFocusChanged { focusState ->
            val focusedNow = focusState.isFocused || focusState.hasFocus
            if (isFocused != focusedNow) {
                isFocused = focusedNow
                currentOnTrigger(
                    currentUrl,
                    currentTitle,
                    currentLocked,
                    isHovered || isFocused
                )
            }
        }
        .pointerInput(url, isLocked) {
            awaitPointerEventScope {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    when (event.type) {
                        PointerEventType.Enter -> {
                            if (!isHovered) {
                                isHovered = true
                                currentOnTrigger(
                                    currentUrl,
                                    currentTitle,
                                    currentLocked,
                                    isHovered || isFocused
                                )
                            }
                        }
                        PointerEventType.Exit -> {
                            if (isHovered) {
                                isHovered = false
                                currentOnTrigger(
                                    currentUrl,
                                    currentTitle,
                                    currentLocked,
                                    isHovered || isFocused
                                )
                            }
                        }
                    }
                }
            }
        }
}
