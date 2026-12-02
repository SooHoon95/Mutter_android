package com.efreedom.mutter.feature.compose

import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.efreedom.mutter.domain.SoundCloudTrackPage
import com.efreedom.mutter.uicomponent.R as DsR
import com.efreedom.mutter.uicomponent.component.MutterButton
import com.efreedom.mutter.uicomponent.component.MutterIcon
import com.efreedom.mutter.uicomponent.theme.Gold
import com.efreedom.mutter.uicomponent.theme.Hairline
import com.efreedom.mutter.uicomponent.theme.Ink
import com.efreedom.mutter.uicomponent.theme.InkFaint
import com.efreedom.mutter.uicomponent.theme.Ivory
import com.efreedom.mutter.uicomponent.theme.MutterText

/** discover는 플레이리스트 위주라 곡을 바로 고르기 어렵다 — 검색 화면에서 시작한다. */
private const val START_URL = "https://m.soundcloud.com/search"

/**
 * 앱 안에서 soundcloud.com을 둘러보다가 트랙 페이지에서 "이 곡 넣기"로 바로 고르는 전체 화면 시트.
 * iOS SoundCloudPickerSheet 이식.
 *
 * 정책 준수(Google Play 웹뷰·지식재산권 정책, SoundCloud 약관 스크래핑·고지 변경 금지):
 * 페이지에 JS/CSS를 주입하지 않고 DOM을 읽지 않으며, 오디오를 가로채거나 내려받지 않는다.
 * 지금 보고 있는 URL 하나만 읽는다. 제목·작성자는 기존 oEmbed 검증이 채운다.
 *
 * ModalBottomSheet 대신 편지 쓰기 화면 위를 덮는 전체 화면 오버레이 — 시트의 드래그 제스처가 WebView 세로
 * 스크롤과 겹치기 때문이다. Dialog 창도 쓰지 않는다: API 35+에서 Dialog 창은 시스템 바를 뺀 높이인데 Compose는
 * 화면 전체 높이로 재서 하단 "이 곡 넣기" 패널이 창 밖으로 밀렸다. 호출부 화면 루트(Box)의 마지막 자식으로 둔다.
 * 뒤로가기는 아래 BackHandler가 WebView 히스토리 → 닫기 순으로 받는다(나중에 합성된 BackHandler가 먼저 받는다).
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
internal fun SoundCloudPickerSheet(
    onPick: (String) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var trackUrl by remember { mutableStateOf<String?>(null) }
    var isLoading by remember { mutableStateOf(false) }

    val webView = remember {
        WebView(context).apply {
            // SoundCloud 모바일은 SPA라 JS·DOM 저장소가 없으면 화면이 뜨지 않는다. 페이지 자체 JS만 실행한다.
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            webViewClient = object : WebViewClient() {
                // 곡 클릭은 history.pushState라 shouldOverrideUrlLoading/onPageStarted가 오지 않는다.
                // doUpdateVisitedHistory는 같은 문서 내 이동(pushState)까지 커밋될 때마다 불린다 — iOS URL KVO 대응.
                override fun doUpdateVisitedHistory(view: WebView, url: String?, isReload: Boolean) {
                    trackUrl = SoundCloudTrackPage.trackUrl(url)
                }

                override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
                    isLoading = true
                }

                override fun onPageFinished(view: WebView, url: String?) {
                    isLoading = false
                    trackUrl = SoundCloudTrackPage.trackUrl(url)
                }

                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                    if (!request.isForMainFrame) return false
                    return when (navigationPolicy(request.url)) {
                        NavigationPolicy.ALLOW -> false
                        NavigationPolicy.CANCEL -> true
                        NavigationPolicy.OPEN_EXTERNALLY -> {
                            try {
                                view.context.startActivity(Intent(Intent.ACTION_VIEW, request.url))
                            } catch (_: ActivityNotFoundException) {
                                // 열 앱이 없으면 조용히 무시 — 시트는 그대로 둔다.
                            }
                            true
                        }
                    }
                }
            }
            loadUrl(START_URL)
        }
    }

    // 시트가 닫히면 WebView를 파기해 SoundCloud 페이지 안에서 재생 중이던 오디오까지 멈춘다.
    DisposableEffect(webView) {
        onDispose {
            flushCookies()
            webView.stopLoading()
            (webView.parent as? ViewGroup)?.removeView(webView)
            webView.destroy()
        }
    }

    // 시트를 연 채 앱이 뒤로 가면(홈·앱 전환) 그대로 프로세스가 정리될 수 있으니 그때도 쿠키를 써 둔다.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) flushCookies()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    BackHandler {
        if (webView.canGoBack()) webView.goBack() else onClose()
    }

    // 덮인 편지 쓰기 화면의 입력란에 포커스가 남아 있으면 키보드 입력이 그리로 간다 — 열 때 한 번 푼다.
    val focusManager = LocalFocusManager.current
    LaunchedEffect(Unit) { focusManager.clearFocus() }

    // 배경은 시스템 바 뒤까지 칠하고 내용만 시스템 바 안쪽에 들인다(ComposeScreen과 같은 방식).
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Ivory)
            // 빈 영역(헤더·안내 문구) 터치가 아래 편지 쓰기 화면으로 새지 않게 이 레이어에서 받는다.
            .pointerInput(Unit) {},
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .systemBarsPadding(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onClose) {
                    MutterIcon(id = DsR.drawable.ic_close, contentDescription = "닫기", tint = Ink)
                }
                Text(
                    text = stringResource(R.string.compose_soundcloud_picker_title),
                    style = MutterText.bodyMediumBold,
                    color = Ink,
                )
            }
            HorizontalDivider(color = Hairline)

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            ) {
                AndroidView(factory = { webView }, modifier = Modifier.fillMaxSize())
                if (isLoading) {
                    CircularProgressIndicator(
                        color = Gold,
                        strokeWidth = 2.dp,
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = 12.dp)
                            .size(24.dp),
                    )
                }
            }

            HorizontalDivider(color = Hairline)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = stringResource(
                        if (trackUrl == null) R.string.compose_soundcloud_picker_hint
                        else R.string.compose_soundcloud_picker_ready,
                    ),
                    style = MutterText.caption,
                    color = InkFaint,
                )
                MutterButton(
                    text = stringResource(R.string.compose_soundcloud_pick),
                    onClick = { trackUrl?.let(onPick) },
                    enabled = trackUrl != null,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

/**
 * 쿠키(동의 배너 선택 포함)를 지금 디스크에 쓴다. Chromium은 약 30초 주기로만 쓰고 WebView.destroy()나
 * 백그라운드 전환은 쓰기를 일으키지 않아, 그 사이 프로세스가 죽으면 동의가 사라져 배너가 다시 뜬다.
 * 쿠키 정책은 건드리지 않고 저장 시점만 당긴다.
 */
private fun flushCookies() {
    // 메인 스레드에서 동기로 부른다 — 에뮬레이터 실측 0.5~7ms, 닫기·ON_STOP 때 한 번뿐이라 프레임에 영향이 없고,
    // 동기라야 직후 프로세스가 정리돼도 쓰기가 끝나 있다.
    CookieManager.getInstance().flush()
}

private enum class NavigationPolicy { ALLOW, CANCEL, OPEN_EXTERNALLY }

/**
 * SoundCloud 안에서는 자유롭게 탐색하고, 바깥 웹 링크는 외부 브라우저로 넘긴다.
 * 앱 스킴·스토어 유도(soundcloud://, intent://, market:// 등)는 시트를 벗어나지 않도록 막는다.
 */
private fun navigationPolicy(url: Uri): NavigationPolicy {
    val scheme = url.scheme?.lowercase()
    if (scheme != "https" && scheme != "http") {
        return if (scheme == "about") NavigationPolicy.ALLOW else NavigationPolicy.CANCEL
    }
    val host = url.host?.lowercase().orEmpty()
    val isSoundCloud = host == "soundcloud.com" || host.endsWith(".soundcloud.com") ||
        host.endsWith(".sndcdn.com")
    return if (isSoundCloud) NavigationPolicy.ALLOW else NavigationPolicy.OPEN_EXTERNALLY
}
