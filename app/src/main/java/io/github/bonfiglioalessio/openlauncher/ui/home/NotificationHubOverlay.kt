package io.github.bonfiglioalessio.openlauncher.ui.home

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import io.github.bonfiglioalessio.openlauncher.R
import io.github.bonfiglioalessio.openlauncher.data.model.AppInfo
import io.github.bonfiglioalessio.openlauncher.data.notification.HubNotificationItem
import io.github.bonfiglioalessio.openlauncher.data.notification.NotificationActionInfo
import io.github.bonfiglioalessio.openlauncher.service.MediaNotificationListener
import io.github.bonfiglioalessio.openlauncher.ui.components.AppIcon
import io.github.bonfiglioalessio.openlauncher.ui.components.NotificationActionChipsRow
import io.github.bonfiglioalessio.openlauncher.ui.components.formatRelativeNotificationTime
import io.github.bonfiglioalessio.openlauncher.ui.theme.HomeTextColor
import io.github.bonfiglioalessio.openlauncher.ui.theme.HomeTextColorDim
import io.github.bonfiglioalessio.openlauncher.ui.theme.WallpaperTextShadow
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs

@Immutable
internal data class HubAppGroup(
    val appKey: String,
    val packageName: String,
    val userSerialNumber: Long,
    val appLabel: String,
    val items: List<HubNotificationItem>,
)

/**
 * Groups notifications by profile-scoped [HubNotificationItem.appKey], keeping first-seen
 * group order (newest notification first) and original item order within each group.
 */
internal fun groupHubNotifications(
    notifications: List<HubNotificationItem>,
): List<HubAppGroup> {
    if (notifications.isEmpty()) return emptyList()
    val grouped = LinkedHashMap<String, MutableList<HubNotificationItem>>()
    for (item in notifications) {
        grouped.getOrPut(item.appKey) { mutableListOf() }.add(item)
    }
    return grouped.map { (appKey, items) ->
        val first = items.first()
        HubAppGroup(
            appKey = appKey,
            packageName = first.packageName,
            userSerialNumber = first.userSerialNumber,
            appLabel = first.appLabel,
            items = items,
        )
    }
}

@Composable
fun NotificationHubOverlay(
    notifications: List<HubNotificationItem>,
    mutedPackages: Set<String>,
    allApps: List<AppInfo>,
    onOpenNotificationApp: (HubNotificationItem) -> Unit,
    onDismissNotification: (String) -> Unit,
    onClearAll: () -> Unit,
    onMutePackage: (packageName: String, appLabel: String) -> Unit,
    onUnmutePackage: (String) -> Unit,
    onClose: () -> Unit,
    onInvokeAction: (HubNotificationItem, NotificationActionInfo) -> Unit = { _, _ -> },
    onStartReply: (HubNotificationItem, NotificationActionInfo) -> Unit = { _, _ -> },
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onClose)

    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var isAccessEnabled by remember { mutableStateOf(MediaNotificationListener.isEnabled(context)) }
    var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }

    DisposableEffect(lifecycleOwner) {
        isAccessEnabled = MediaNotificationListener.isEnabled(context)
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                isAccessEnabled = MediaNotificationListener.isEnabled(context)
                nowMillis = System.currentTimeMillis()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(Unit) {
        while (true) {
            delay(30_000L)
            nowMillis = System.currentTimeMillis()
        }
    }

    val appsByKey = remember(allApps) { allApps.associateBy { it.appKey } }
    val appsByPackage = remember(allApps) { allApps.associateBy { it.packageName } }
    val groups = remember(notifications) { groupHubNotifications(notifications) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.76f))
            .windowInsetsPadding(WindowInsets.statusBars.union(WindowInsets.displayCutout))
            .navigationBarsPadding()
            .padding(horizontal = 24.dp),
    ) {
        Spacer(modifier = Modifier.height(8.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(role = Role.Button, onClick = onClose),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_arrow_back),
                    contentDescription = stringResource(R.string.action_back),
                    tint = HomeTextColor,
                    modifier = Modifier.size(22.dp),
                )
            }

            if (notifications.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(role = Role.Button, onClick = onClearAll)
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_close),
                        contentDescription = null,
                        tint = HomeTextColorDim,
                        modifier = Modifier.size(14.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.hub_clear_all),
                        style = MaterialTheme.typography.labelMedium,
                        color = HomeTextColor,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.hub_title),
                style = MaterialTheme.typography.headlineSmall.copy(shadow = WallpaperTextShadow),
                color = HomeTextColor,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            if (notifications.isNotEmpty()) {
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = "· ${notifications.size}",
                    style = MaterialTheme.typography.titleMedium,
                    color = HomeTextColorDim.copy(alpha = 0.72f),
                    maxLines = 1,
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))
        HorizontalDivider(
            color = Color.White.copy(alpha = 0.08f),
            thickness = 0.5.dp,
        )

        if (!isAccessEnabled) {
            Spacer(modifier = Modifier.height(14.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color.White.copy(alpha = 0.06f))
                    .padding(16.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_notifications),
                        contentDescription = null,
                        tint = HomeTextColor,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = stringResource(R.string.hub_permission_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = HomeTextColor,
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = stringResource(R.string.hub_permission_desc),
                    style = MaterialTheme.typography.bodyMedium,
                    color = HomeTextColorDim,
                )
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = stringResource(R.string.hub_open_settings),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = HomeTextColor,
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color.White.copy(alpha = 0.12f))
                        .clickable { MediaNotificationListener.openSettings(context) }
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                )
            }
        }

        LazyColumn(
            contentPadding = PaddingValues(top = 14.dp, bottom = 24.dp),
            modifier = Modifier.weight(1f),
        ) {
            if (isAccessEnabled && groups.isEmpty()) {
                item(key = "hub_empty") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 40.dp, horizontal = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_notifications),
                            contentDescription = null,
                            tint = HomeTextColorDim.copy(alpha = 0.5f),
                            modifier = Modifier.size(32.dp),
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = stringResource(R.string.hub_empty_title),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = HomeTextColor,
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = stringResource(R.string.hub_empty_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = HomeTextColorDim,
                        )
                    }
                }
            } else {
                itemsIndexed(
                    items = groups,
                    key = { _, group -> group.appKey },
                ) { groupIndex, group ->
                    if (groupIndex > 0) {
                        HorizontalDivider(
                            color = Color.White.copy(alpha = 0.08f),
                            thickness = 0.5.dp,
                            modifier = Modifier.padding(vertical = 14.dp),
                        )
                    }
                    val matchedApp = appsByKey[group.appKey] ?: appsByPackage[group.packageName]
                    val muteLabel = stringResource(R.string.hub_mute_app, group.appLabel)

                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (matchedApp != null) {
                                AppIcon(app = matchedApp, size = 28.dp)
                            } else {
                                Box(
                                    modifier = Modifier.size(28.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_notifications),
                                        contentDescription = null,
                                        tint = HomeTextColorDim.copy(alpha = 0.72f),
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = group.appLabel,
                                    style = MaterialTheme.typography.titleSmall.copy(
                                        shadow = WallpaperTextShadow,
                                    ),
                                    fontWeight = FontWeight.SemiBold,
                                    color = HomeTextColor,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false),
                                )
                                if (group.items.size > 1) {
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = "· ${group.items.size}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = HomeTextColorDim.copy(alpha = 0.65f),
                                        maxLines = 1,
                                    )
                                }
                            }
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable(
                                        role = Role.Button,
                                        onClick = { onMutePackage(group.packageName, group.appLabel) },
                                    )
                                    .semantics { contentDescription = muteLabel },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_notifications_off),
                                    contentDescription = null,
                                    tint = HomeTextColorDim.copy(alpha = 0.52f),
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        }

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 36.dp, top = 4.dp),
                        ) {
                            group.items.forEachIndexed { itemIndex, item ->
                                if (itemIndex > 0) {
                                    HorizontalDivider(
                                        color = Color.White.copy(alpha = 0.06f),
                                        thickness = 0.5.dp,
                                        modifier = Modifier.padding(
                                            start = 4.dp,
                                            end = 6.dp,
                                            top = 8.dp,
                                            bottom = 10.dp,
                                        ),
                                    )
                                }
                                HubNotificationRow(
                                    item = item,
                                    nowMillis = nowMillis,
                                    onOpen = { onOpenNotificationApp(item) },
                                    onDismiss = { onDismissNotification(item.key) },
                                    onMute = { onMutePackage(item.packageName, item.appLabel) },
                                    onInvokeAction = { action -> onInvokeAction(item, action) },
                                    onStartReply = { action -> onStartReply(item, action) },
                                )
                            }
                        }
                    }
                }
            }
        }

        if (mutedPackages.isNotEmpty()) {
            HorizontalDivider(
                color = Color.White.copy(alpha = 0.08f),
                thickness = 0.5.dp,
            )
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = stringResource(R.string.hub_muted_apps),
                style = MaterialTheme.typography.labelSmall,
                color = HomeTextColorDim.copy(alpha = 0.65f),
            )
            Spacer(modifier = Modifier.height(4.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(bottom = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                mutedPackages.sorted().forEach { pkg ->
                    val label = appsByPackage[pkg]?.appLabel ?: pkg
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(role = Role.Button) { onUnmutePackage(pkg) }
                            .padding(horizontal = 4.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_notifications_off),
                            contentDescription = null,
                            tint = HomeTextColorDim,
                            modifier = Modifier.size(13.dp),
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelMedium,
                            color = HomeTextColorDim,
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun HubNotificationRow(
    item: HubNotificationItem,
    nowMillis: Long,
    onOpen: () -> Unit,
    onDismiss: () -> Unit,
    onMute: () -> Unit,
    onInvokeAction: (NotificationActionInfo) -> Unit = {},
    onStartReply: (NotificationActionInfo) -> Unit = {},
) {
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val touchSlop = LocalViewConfiguration.current.touchSlop
    val dismissThresholdPx = with(density) { 96.dp.toPx() }
    val scope = rememberCoroutineScope()
    val offsetX = remember(item.key) { Animatable(0f) }

    val heading = item.title.ifEmpty { item.text }
    val body = if (item.title.isEmpty()) "" else item.text
    val relTime = formatRelativeNotificationTime(item.postTime, nowMillis)
    val dismissLabel = stringResource(R.string.inline_notif_dismiss)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                translationX = offsetX.value
                alpha = (1f - (offsetX.value / (dismissThresholdPx * 1.4f))).coerceIn(0.25f, 1f)
            }
            .pointerInput(item.key, dismissThresholdPx) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    var totalDx = 0f
                    var totalDy = 0f
                    var locked = false
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id }
                            ?: event.changes.firstOrNull()
                            ?: break
                        if (!change.pressed || change.isConsumed) break
                        val d = change.positionChange()
                        totalDx += d.x
                        totalDy += d.y
                        if (!locked) {
                            val absX = abs(totalDx)
                            val absY = abs(totalDy)
                            if (maxOf(absX, absY) >= touchSlop) {
                                if (absY >= absX || totalDx <= 0f) break
                                if (absX > absY * 1.3f) locked = true
                            }
                        }
                        if (locked) {
                            change.consume()
                            val clamped = totalDx.coerceAtLeast(0f)
                            scope.launch { offsetX.snapTo(clamped) }
                        }
                    }
                    if (locked) {
                        if (offsetX.value >= dismissThresholdPx) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onDismiss()
                        } else {
                            scope.launch { offsetX.animateTo(0f, tween(180)) }
                        }
                    }
                }
            },
        verticalAlignment = Alignment.Top,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .combinedClickable(
                        onClick = onOpen,
                        onLongClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onMute()
                        },
                    )
                    .padding(start = 4.dp, top = 2.dp, bottom = 2.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = heading,
                        style = MaterialTheme.typography.bodyMedium.copy(
                            shadow = WallpaperTextShadow,
                        ),
                        fontWeight = FontWeight.SemiBold,
                        color = HomeTextColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = relTime,
                        style = MaterialTheme.typography.labelSmall,
                        color = HomeTextColorDim.copy(alpha = 0.72f),
                        maxLines = 1,
                    )
                }
                if (body.isNotEmpty()) {
                    Text(
                        text = body,
                        style = MaterialTheme.typography.bodySmall.copy(
                            shadow = WallpaperTextShadow,
                        ),
                        color = HomeTextColorDim,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (item.actions.isNotEmpty()) {
                NotificationActionChipsRow(
                    actions = item.actions,
                    contentColor = HomeTextColor,
                    onActionClick = { action ->
                        if (action.isReply) {
                            onStartReply(action)
                        } else {
                            onInvokeAction(action)
                        }
                    },
                    textShadow = WallpaperTextShadow,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(10.dp))
                .clickable(
                    role = Role.Button,
                    onClick = onDismiss,
                )
                .semantics { contentDescription = dismissLabel },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_close),
                contentDescription = null,
                tint = HomeTextColorDim.copy(alpha = 0.65f),
                modifier = Modifier.size(15.dp),
            )
        }
    }
}
