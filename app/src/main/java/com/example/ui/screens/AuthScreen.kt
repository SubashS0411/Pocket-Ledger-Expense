package com.example.ui.screens

import androidx.annotation.DrawableRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.credentials.CredentialManager
import com.example.R
import com.example.auth.GoogleSignInButton
import com.example.auth.attemptAutoSignIn
import com.example.ui.components.ForestTealAtmosphereBackground
import com.example.ui.components.GlassSurfaceCard
import com.example.ui.components.HeaderThemeToggleSwitch
import com.example.ui.components.HeroDrawableImage
import com.example.ui.theme.LocalLedgerColors
import kotlinx.coroutines.launch
import kotlin.math.absoluteValue

private data class OnboardingSlide(
    @DrawableRes val imageRes: Int,
    val badge: String,
    val title: String,
    val subtitle: String
)

private val ONBOARDING_SLIDES = listOf(
    OnboardingSlide(
        imageRes = R.drawable.img_auth_wallet_hero_1798373828691,
        badge = "SMART INR LEDGER",
        title = "Master Your College Budget",
        subtitle = "Track mess fees, canteen snacks, travel, and printing in one calm, forest-teal dashboard."
    ),
    OnboardingSlide(
        imageRes = R.drawable.img_auth_quick_log_1798373827928,
        badge = "ONE-TAP PRESETS",
        title = "Log Daily Costs in a Tap",
        subtitle = "Save recurring hostel expenses instantly with Undo—or hold any chip to customize the amount."
    ),
    OnboardingSlide(
        imageRes = R.drawable.img_auth_analytics_1798373828608,
        badge = "VISUAL INSIGHTS",
        title = "See Every Rupee Clearly",
        subtitle = "Live donut breakdowns, budget limit markers, and private Google-synced backups anywhere."
    )
)

@Composable
fun AuthScreen(
    onAuthSuccess: () -> Unit,
    isDarkTheme: Boolean = LocalLedgerColors.current.isDark,
    onToggleTheme: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    val pagerState = rememberPagerState(pageCount = { ONBOARDING_SLIDES.size })

    LaunchedEffect(Unit) {
        attemptAutoSignIn(
            context = context,
            credentialManager = credentialManager,
            onAuthSuccess = onAuthSuccess,
            onUnauthenticated = { /* Keep interactive Google Sign-In button visible */ },
            scope = scope
        )
    }

    ForestTealAtmosphereBackground(
        isDark = isDarkTheme,
        modifier = modifier
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Top Brand Bar + Theme Toggle + Skip
            Row(
                modifier = Modifier
                    .widthIn(max = 460.dp)
                    .fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    GlassSurfaceCard(
                        shape = RoundedCornerShape(14.dp),
                        topAlpha = 0.24f,
                        bottomAlpha = 0.12f,
                        borderAlpha = 0.34f,
                        modifier = Modifier.size(40.dp)
                    ) {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.AccountBalanceWallet,
                                contentDescription = "Pocket Ledger",
                                tint = Color(0xFFA7F3D0),
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                    Column {
                        Text(
                            text = "Pocket Ledger",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = Color.White
                        )
                        Text(
                            text = "Hostel & Campus Finance",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFFB7E5D9)
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    if (pagerState.currentPage < ONBOARDING_SLIDES.lastIndex) {
                        TextButton(
                            onClick = {
                                scope.launch {
                                    pagerState.animateScrollToPage(ONBOARDING_SLIDES.lastIndex)
                                }
                            },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("auth_skip_button")
                        ) {
                            Text(
                                text = "Skip",
                                style = MaterialTheme.typography.labelLarge,
                                color = Color(0xFFD6F5EC)
                            )
                        }
                    }
                    HeaderThemeToggleSwitch(
                        isDark = isDarkTheme,
                        onToggle = onToggleTheme,
                        testTag = "auth_theme_toggle"
                    )
                }
            }

            Spacer(Modifier.height(14.dp))

            // 3-Slide Swipeable Intro Carousel
            Column(
                modifier = Modifier
                    .widthIn(max = 460.dp)
                    .fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                HorizontalPager(
                    state = pagerState,
                    contentPadding = PaddingValues(horizontal = 4.dp),
                    pageSpacing = 14.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("auth_intro_pager")
                ) { page ->
                    val slide = ONBOARDING_SLIDES[page]
                    val pageOffset = ((pagerState.currentPage - page) + pagerState.currentPageOffsetFraction).absoluteValue
                    val scale = lerp(0.94.dp, 1.dp, (1f - pageOffset).coerceIn(0f, 1f)).value
                    val alpha = (0.55f + (1f - pageOffset.coerceIn(0f, 1f)) * 0.45f)

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .graphicsLayer {
                                scaleX = scale
                                scaleY = scale
                                this.alpha = alpha
                            },
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(18.dp)
                    ) {
                        // Glass-Framed Hero Illustration
                        GlassSurfaceCard(
                            shape = RoundedCornerShape(28.dp),
                            topAlpha = 0.22f,
                            bottomAlpha = 0.08f,
                            borderAlpha = 0.36f,
                            shadowElevation = 18.dp,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Box(modifier = Modifier.padding(8.dp)) {
                                HeroDrawableImage(
                                    drawableRes = slide.imageRes,
                                    contentDescription = slide.title,
                                    aspectRatio = 4f / 3f,
                                    shape = RoundedCornerShape(22.dp)
                                )
                            }
                        }

                        // Badge + Copy
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(horizontal = 8.dp)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(20.dp),
                                color = Color(0xFF1CC5A3).copy(alpha = 0.18f),
                                border = BorderStroke(1.dp, Color(0xFF6EE7C8).copy(alpha = 0.38f))
                            ) {
                                Text(
                                    text = slide.badge,
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = Color(0xFFA7F3D0),
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                                )
                            }
                            Text(
                                text = slide.title,
                                style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                                color = Color.White,
                                textAlign = TextAlign.Center
                            )
                            Text(
                                text = slide.subtitle,
                                style = MaterialTheme.typography.bodyMedium,
                                color = Color(0xFFD2ECE5),
                                textAlign = TextAlign.Center,
                                maxLines = 3
                            )
                        }
                    }
                }

                // Animated Pill Indicators
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    repeat(ONBOARDING_SLIDES.size) { idx ->
                        val isSelected = pagerState.currentPage == idx
                        val pillWidth by animateDpAsState(
                            targetValue = if (isSelected) 28.dp else 8.dp,
                            animationSpec = tween(240),
                            label = "auth_dot_w"
                        )
                        val pillColor by animateColorAsState(
                            targetValue = if (isSelected) Color(0xFF5EEAD4) else Color.White.copy(alpha = 0.32f),
                            animationSpec = tween(240),
                            label = "auth_dot_color"
                        )
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clickable {
                                    scope.launch { pagerState.animateScrollToPage(idx) }
                                }
                                .testTag("auth_slide_dot_$idx"),
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(pillWidth)
                                    .height(7.dp)
                                    .clip(CircleShape)
                                    .background(pillColor)
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(14.dp))

            // Persistent Bottom Glass Auth Dock
            GlassSurfaceCard(
                shape = RoundedCornerShape(26.dp),
                topAlpha = 0.18f,
                bottomAlpha = 0.10f,
                borderAlpha = 0.30f,
                modifier = Modifier
                    .widthIn(max = 460.dp)
                    .fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    errorMessage?.let { msg ->
                        Surface(
                            color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.92f),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("auth_error_banner")
                        ) {
                            Text(
                                text = msg,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.padding(12.dp),
                                textAlign = TextAlign.Center
                            )
                        }
                    }

                    GoogleSignInButton(
                        onAuthSuccess = {
                            errorMessage = null
                            onAuthSuccess()
                        },
                        onAuthError = { msg -> errorMessage = msg }
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Lock,
                                contentDescription = null,
                                tint = Color(0xFFA7F3D0),
                                modifier = Modifier.size(13.dp)
                            )
                            Text(
                                text = "Private to your Google account",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color(0xFFCDE9E1)
                            )
                        }
                        if (pagerState.currentPage < ONBOARDING_SLIDES.lastIndex) {
                            TextButton(
                                onClick = {
                                    scope.launch {
                                        pagerState.animateScrollToPage(pagerState.currentPage + 1)
                                    }
                                },
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("auth_next_button")
                            ) {
                                Text(
                                    text = "Next",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = Color(0xFF7CF3DC)
                                )
                                Spacer(Modifier.width(4.dp))
                                Icon(
                                    imageVector = Icons.AutoMirrored.Outlined.ArrowForward,
                                    contentDescription = null,
                                    tint = Color(0xFF7CF3DC),
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
