package com.efreedom.mutter.feature.inbox

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.pullToRefresh
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.efreedom.mutter.uicomponent.R as DsR
import com.efreedom.mutter.uicomponent.component.LockedStatusLabel
import com.efreedom.mutter.uicomponent.component.MutterIcon
import com.efreedom.mutter.uicomponent.component.MutterImage
import com.efreedom.mutter.uicomponent.component.MutterSnackbarHost
import com.efreedom.mutter.uicomponent.component.showUndo
import com.efreedom.mutter.uicomponent.component.PullableFullSizeBox
import com.efreedom.mutter.uicomponent.theme.Danger
import com.efreedom.mutter.uicomponent.theme.Gold
import com.efreedom.mutter.uicomponent.theme.GoldDeep
import com.efreedom.mutter.uicomponent.theme.GoldSoft
import com.efreedom.mutter.uicomponent.theme.Ink
import com.efreedom.mutter.uicomponent.theme.InkFaint
import com.efreedom.mutter.uicomponent.theme.InkSoft
import com.efreedom.mutter.uicomponent.theme.Ivory
import com.efreedom.mutter.uicomponent.theme.MutterText
import com.efreedom.mutter.uicomponent.theme.Surface
import com.efreedom.mutter.uicomponent.theme.Warm100
import com.efreedom.mutter.domain.model.InboxItem
import com.efreedom.mutter.domain.model.LetterAccessLabel
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * 받은함 탭 화면. 보관한 편지 목록, 탭하면 수신 화면으로 열기.
 * 헤더 오른쪽 = 받은 편지 삭제함 + 편집(계약 §6.2 — iOS의 동작 없던 톱니바퀴 자리). 편집 모드에선 카드 탭이 선택 토글이고
 * 하단 바로 여러 통을 지운다. 삭제는 즉시 서버에 보내고(삭제함 30일 보관) "되돌리기" 스낵바를 안전망으로 둔다.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InboxScreen(
    onOpen: (token: String) -> Unit,
    onOpenTrash: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: InboxViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val pullRefreshState = rememberPullToRefreshState()
    val snackbarHostState = remember { SnackbarHostState() }
    val resources = LocalContext.current.resources
    val undoLabel = stringResource(DsR.string.common_undo)

    // 삭제함 등 다른 화면에서 돌아오면 이 컴포저블이 다시 들어오며 재실행된다 → 복구 결과가 목록에 반영된다.
    LaunchedEffect(Unit) {
        viewModel.load()
    }

    // 삭제마다 5초 "되돌리기" 스낵바. 연속 삭제면 키가 바뀌어 이전 스낵바는 취소(닫힘)되고 새로 뜬다.
    state.undo?.let { undo ->
        LaunchedEffect(undo.key) {
            val count = undo.letterIds.size
            val message = if (count == 1) {
                resources.getString(R.string.inbox_moved_to_trash)
            } else {
                resources.getString(R.string.inbox_moved_to_trash_many, count)
            }
            try {
                if (snackbarHostState.showUndo(message, actionLabel = undoLabel)) viewModel.undoDelete(undo)
            } finally {
                viewModel.undoDismissed(undo.key)
            }
        }
    }

    Box(modifier = modifier.fillMaxSize().background(Ivory)) {
        Column(modifier = Modifier.fillMaxSize()) {
            // 헤더
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 8.dp, top = 12.dp, bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.inbox_title),
                    style = MutterText.titleLarge,
                    color = Ink,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = onOpenTrash, enabled = !state.isEditing) {
                    MutterIcon(
                        id = DsR.drawable.trash,
                        contentDescription = stringResource(R.string.inbox_trash_title),
                        tint = if (state.isEditing) InkFaint else InkSoft,
                    )
                }
                TextButton(
                    onClick = viewModel::toggleEditing,
                    enabled = state.isEditing || state.items.isNotEmpty(),
                ) {
                    Text(
                        text = stringResource(if (state.isEditing) R.string.inbox_done else R.string.inbox_edit),
                        style = MutterText.bodyMediumBold,
                        color = if (state.isEditing || state.items.isNotEmpty()) Gold else InkFaint,
                    )
                }
            }

            state.error?.let {
                Text(
                    text = it,
                    style = MutterText.caption,
                    color = Danger,
                    modifier = Modifier.padding(start = 20.dp, end = 20.dp, bottom = 8.dp),
                )
            }

            // PullToRefreshBox엔 끄는 옵션이 없어 같은 구성(modifier + Indicator)을 풀어 쓰고 편집 모드에서 enabled=false로 끈다.
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .pullToRefresh(
                        isRefreshing = state.isLoading,
                        state = pullRefreshState,
                        enabled = !state.isEditing,
                        onRefresh = viewModel::load,
                    ),
            ) {
                if (state.items.isEmpty() && !state.isLoading) {
                    // 빈 상태 — 당겨서 새로고침이 되도록 스크롤 컨테이너로 감싼다.
                    PullableFullSizeBox {
                        InboxEmptyState()
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(
                            horizontal = 20.dp,
                            vertical = 8.dp,
                        ),
                    ) {
                        items(state.items, key = { it.id }) { item ->
                            SwipeToDeleteContainer(
                                enabled = !state.isEditing,
                                onDelete = { viewModel.delete(listOf(item)) },
                                modifier = Modifier.animateItem(),
                            ) {
                                LetterCard(
                                    item = item,
                                    accessLabel = state.accessLabels[item.letterId],
                                    selected = if (state.isEditing) item.letterId in state.selectedIds else null,
                                    onClick = {
                                        if (state.isEditing) viewModel.toggleSelection(item.letterId)
                                        else onOpen(item.token)
                                    },
                                )
                            }
                        }
                    }
                }
                PullToRefreshDefaults.Indicator(
                    state = pullRefreshState,
                    isRefreshing = state.isLoading,
                    modifier = Modifier.align(Alignment.TopCenter),
                )
            }

            if (state.isEditing) {
                EditBar(
                    isAllSelected = state.isAllSelected,
                    selectedCount = state.selectedIds.size,
                    onToggleSelectAll = viewModel::toggleSelectAll,
                    onDelete = viewModel::deleteSelected,
                )
            }
        }

        MutterSnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 16.dp),
        )
    }
}

// ─── 편집 하단 바 ─────────────────────────────────────────────────────────────

/** 편집 모드 하단 바 — 왼쪽 "전체 선택"/"선택 해제", 오른쪽 "삭제 (N)"(0이면 비활성). */
@Composable
private fun EditBar(
    isAllSelected: Boolean,
    selectedCount: Int,
    onToggleSelectAll: () -> Unit,
    onDelete: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(Surface)
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TextButton(onClick = onToggleSelectAll) {
            Text(text = stringResource(if (isAllSelected) R.string.inbox_deselect_all else R.string.inbox_select_all), style = MutterText.bodyMediumBold, color = Ink)
        }
        Spacer(modifier = Modifier.weight(1f))
        TextButton(onClick = onDelete, enabled = selectedCount > 0) {
            Text(
                text = stringResource(R.string.inbox_delete_selected, selectedCount),
                style = MutterText.bodyMediumBold,
                color = if (selectedCount > 0) Danger else InkFaint,
            )
        }
    }
}

// ─── 스와이프 삭제 ────────────────────────────────────────────────────────────

/** 끝→시작(오른쪽→왼쪽) 스와이프로 삭제. 배경은 카드와 같은 라운드의 Danger 면 + 휴지통 아이콘. [enabled]=false면 스와이프를 끈다(편집 모드). */
@Composable
private fun SwipeToDeleteContainer(
    enabled: Boolean,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val dismissState = rememberSwipeToDismissBoxState(
        confirmValueChange = { value ->
            if (value == SwipeToDismissBoxValue.EndToStart) {
                onDelete()
                true
            } else {
                false
            }
        },
    )
    SwipeToDismissBox(
        state = dismissState,
        modifier = modifier,
        enableDismissFromStartToEnd = false,
        gesturesEnabled = enabled,
        backgroundContent = {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Danger)
                    .padding(end = 20.dp),
                contentAlignment = Alignment.CenterEnd,
            ) {
                MutterIcon(
                    id = DsR.drawable.trash,
                    contentDescription = stringResource(R.string.inbox_delete),
                    tint = Color.White,
                    size = 20.dp,
                )
            }
        },
    ) {
        content()
    }
}

// ─── 편지 카드 ────────────────────────────────────────────────────────────────

/** [selected]가 null이 아니면 편집 모드 — 맨 앞에 선택 원을 붙인다. */
@Composable
private fun LetterCard(item: InboxItem, accessLabel: LetterAccessLabel?, selected: Boolean?, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 600.dp)
            .shadow(elevation = 1.dp, shape = RoundedCornerShape(12.dp))
            .clip(RoundedCornerShape(12.dp))
            .background(Surface)
            .clickable(onClick = onClick)
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (selected != null) {
            SelectionCircle(selected = selected)
            Spacer(modifier = Modifier.size(12.dp))
        }

        // 봉투 아이콘 — 골드 원형
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(GoldSoft),
            contentAlignment = Alignment.Center,
        ) {
            MutterIcon(id = DsR.drawable.envelope, contentDescription = null, tint = Gold, size = 20.dp)
        }

        Spacer(modifier = Modifier.size(12.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = item.title.ifEmpty { stringResource(R.string.inbox_untitled) },
                style = MutterText.bodyMediumBold,
                color = Ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(modifier = Modifier.height(4.dp))
            // `닉네임 · 날짜` — 닉네임이 길면 닉네임만 말줄임(weight fill=false라 남는 폭만 차지), 날짜는 항상 보인다.
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                item.senderNickname?.trim()?.takeIf { it.isNotEmpty() }?.let { nickname ->
                    Text(
                        text = nickname,
                        style = MutterText.caption,
                        color = InkSoft,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    Text(text = "·", style = MutterText.caption, color = InkSoft, maxLines = 1)
                }
                Text(
                    text = formatDate(item.savedAt),
                    style = MutterText.caption,
                    color = InkSoft,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }

        // 보관 상태 배지 — 제목 열(weight)이 남는 폭만 쓰므로 배지는 줄지 않고 제목이 먼저 말줄임된다.
        Spacer(modifier = Modifier.size(12.dp))
        AccessBadge(accessLabel, modifier = Modifier.padding(end = 12.dp))

        // 안 읽음 골드 점 — 읽은 카드는 같은 자리를 투명하게 비워 둬 레이아웃이 흔들리지 않게 한다.
        // 설명은 카드 clickable에 합쳐져 "제목 … 읽지 않음"으로 읽힌다.
        val unreadDescription = stringResource(R.string.inbox_unread)
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .then(
                    if (item.isRead) Modifier
                    else Modifier.background(Gold).semantics { contentDescription = unreadDescription },
                ),
        )
    }
}

/** 편집 모드 선택 원 — 선택되면 골드로 채우고 체크, 아니면 빈 테두리. */
@Composable
private fun SelectionCircle(selected: Boolean) {
    Box(
        modifier = Modifier
            .size(22.dp)
            .clip(CircleShape)
            .then(
                if (selected) Modifier.background(Gold)
                else Modifier.border(width = 1.5.dp, color = InkFaint, shape = CircleShape),
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (selected) {
            MutterIcon(id = DsR.drawable.ic_check, contentDescription = stringResource(R.string.inbox_selected), tint = Color.White, size = 14.dp)
        }
    }
}

// ─── 빈 상태 ─────────────────────────────────────────────────────────────────

@Composable
private fun InboxEmptyState() {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.padding(top = 60.dp),
    ) {
        MutterImage(id = DsR.drawable.empty_received, modifier = Modifier.size(120.dp))
        Text(
            text = stringResource(R.string.inbox_empty),
            style = MutterText.bodyLarge,
            color = InkSoft,
        )
    }
}

// ─── 날짜 포맷 ────────────────────────────────────────────────────────────────

private val sameYearFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("M월 d일", Locale.KOREAN)
private val otherYearFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy년 M월 d일", Locale.KOREAN)

/** 올해 편지는 `M월 d일`, 다른 해는 `yyyy년 M월 d일`(기기 시간대 기준 — iOS와 같은 표기). */
private fun formatDate(instant: Instant): String {
    val zone = ZoneId.systemDefault()
    val date = instant.atZone(zone).toLocalDate()
    val formatter = if (date.year == LocalDate.now(zone).year) sameYearFormatter else otherYearFormatter
    return formatter.format(date)
}

/**
 * 목록 상태 배지(iOS LetterAccessBadge 대응, 계약: `영구` / `{n}일 남음` / 자물쇠 + `{n}일 뒤 삭제` — 당일 `오늘 삭제`,
 * 삭제 시각을 모르면 `닫힘`). 열린 편지는 분홍 캡슐(GoldSoft 바탕 + GoldDeep 글자), 닫힌 편지는 베이지 캡슐(Warm100 + InkFaint).
 * 표시할 게 없으면 [modifier]의 간격까지 포함해 아무것도 그리지 않는다.
 */
@Composable
private fun AccessBadge(label: LetterAccessLabel?, modifier: Modifier = Modifier) {
    if (label == null || label == LetterAccessLabel.None) return
    val isLocked = label is LetterAccessLabel.Closed
    Box(
        modifier = modifier
            .clip(CircleShape)
            .background(if (isLocked) Warm100 else GoldSoft)
            .padding(horizontal = 8.dp, vertical = 4.dp),
    ) {
        when (label) {
            // 읽어 주기 문구("닫힘, {n}일 뒤 삭제")는 LockedStatusLabel이 정한다.
            is LetterAccessLabel.Closed ->
                LockedStatusLabel(daysUntilDelete = label.daysUntilDelete, style = MutterText.caption, color = InkFaint, iconSize = 11.dp)
            LetterAccessLabel.Permanent -> BadgeText(stringResource(R.string.inbox_access_permanent))
            is LetterAccessLabel.DaysLeft -> BadgeText(stringResource(R.string.inbox_access_days_left, label.days))
            LetterAccessLabel.None -> Unit
        }
    }
}

@Composable
private fun BadgeText(text: String) {
    Text(text = text, style = MutterText.caption, color = GoldDeep, maxLines = 1, softWrap = false)
}
