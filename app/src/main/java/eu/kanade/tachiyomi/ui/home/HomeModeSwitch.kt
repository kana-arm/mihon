package eu.kanade.tachiyomi.ui.home

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.CollectionsBookmark
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.stringResource
import kotlin.math.abs

private const val HIDE_DELAY = 1500L
private const val EXPANDED_HIDE_DELAY = 3000L
private const val KNOB_ANIMATION = 250L

val HomeIcon: ImageVector by lazy {
    ImageVector.Builder("Home", 24.dp, 24.dp, 24f, 24f)
        .addPath(
            pathData = addPathNodes("M10,20v-6h4v6h5v-8h3L12,3 2,12h3v8z"),
            fill = SolidColor(Color.Black),
        )
        .build()
}

/**
 * Shows [content] with a floating switch between home (left) and library (right).
 * The switch appears while swiping or scrolling and hides again when idle.
 */
@Composable
fun HomeModeSwitch(
    isHome: Boolean,
    onChange: (Boolean) -> Unit,
    content: @Composable () -> Unit,
) {
    val activity = remember { mutableIntStateOf(0) }
    var visible by remember { mutableStateOf(false) }
    var expanded by remember { mutableStateOf(false) }
    var knobHome by remember(isHome) { mutableStateOf(isHome) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        snapshotFlow { activity.intValue }.collectLatest { count ->
            // Nothing has been touched yet
            if (count == 0) return@collectLatest
            visible = true
            delay(if (expanded) EXPANDED_HIDE_DELAY else HIDE_DELAY)
            visible = false
            expanded = false
        }
    }

    // Keeps the switch visible while a fling is still moving the list
    val flingConnection = remember {
        object : NestedScrollConnection {
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (consumed.y != 0f) activity.intValue++
                return Offset.Zero
            }
        }
    }

    Box(
        modifier = Modifier
            .nestedScroll(flingConnection)
            // Watch swipes without consuming them, so it also works on pages too short to scroll
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    do {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val moved = event.changes.any { abs(it.position.y - down.position.y) > viewConfiguration.touchSlop }
                        if (moved) activity.intValue++
                    } while (event.changes.any { it.pressed })
                }
            },
    ) {
        content()

        AnimatedVisibility(
            visible = visible,
            enter = fadeIn() + scaleIn(),
            exit = fadeOut() + scaleOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 16.dp),
        ) {
            Surface(
                onClick = {
                    activity.intValue++
                    if (!expanded) {
                        expanded = true
                    } else {
                        val target = !knobHome
                        knobHome = target
                        scope.launch {
                            delay(KNOB_ANIMATION)
                            onChange(target)
                        }
                    }
                },
                shape = MaterialTheme.shapes.extraLarge,
                color = if (expanded) {
                    MaterialTheme.colorScheme.surfaceContainerHigh
                } else {
                    MaterialTheme.colorScheme.secondaryContainer
                },
                shadowElevation = 6.dp,
            ) {
                val knobOffset by animateDpAsState(if (!expanded || knobHome) 0.dp else 40.dp, label = "knob")
                Box(
                    modifier = Modifier
                        .animateContentSize()
                        .size(width = if (expanded) 104.dp else 64.dp, height = 48.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .padding(horizontal = if (expanded) 4.dp else 0.dp)
                            .offset(x = knobOffset)
                            .size(width = if (expanded) 56.dp else 64.dp, height = if (expanded) 40.dp else 48.dp)
                            .background(MaterialTheme.colorScheme.secondaryContainer, MaterialTheme.shapes.extraLarge),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = if (knobHome) HomeIcon else MaterialSymbols.Rounded.CollectionsBookmark,
                            contentDescription = stringResource(
                                if (knobHome) MR.strings.label_home else MR.strings.label_library,
                            ),
                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                        )
                    }
                }
            }
        }
    }
}
