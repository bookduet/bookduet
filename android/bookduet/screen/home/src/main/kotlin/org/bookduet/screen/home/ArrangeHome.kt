package org.bookduet.screen.home

import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import kotlin.math.roundToInt
import org.bookduet.ui.Card
import org.bookduet.ui.Heading
import org.bookduet.ui.IconAction
import org.bookduet.ui.LinkText
import org.bookduet.ui.Note
import org.bookduet.ui.Page
import org.bookduet.ui.PlainRow
import org.bookduet.ui.R as UiR
import org.bookduet.ui.Side

/** B15: the parts of Home in the reader's order, and those that could be there too. Everything counts at once. */
@Composable
fun ArrangeHomeScreen(
    chosen: List<HomePart>,
    onArrange: (List<HomePart>) -> Unit,
    onReset: () -> Unit,
    onBack: () -> Unit
) = Page("B15", stringResource(R.string.arrange_home), onBack, actions = {
    LinkText(stringResource(R.string.arrange_done), onBack)
}) {
    item(key = "chosen") {
        Note(stringResource(R.string.arrange_how))
        ChosenParts(chosen, onArrange)
    }
    val others = HomePart.entries - chosen.toSet()
    if (others.isNotEmpty()) item(key = "more") { Heading(stringResource(R.string.arrange_add)) }
    items(others, key = { it }) { part ->
        PartCard(part) {
            val name = stringResource(part.title)
            IconAction(UiR.drawable.ic_add, stringResource(R.string.arrange_put, name), { onArrange(chosen + part) })
        }
    }
    item(key = "reset") {
        Column(Modifier.fillParentMaxWidth().padding(top = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            LinkText(stringResource(R.string.arrange_reset), onReset)
        }
    }
}

/** While a part is dragged, the others make place for it. The new order counts when it is let go. */
@Composable
private fun ChosenParts(chosen: List<HomePart>, onArrange: (List<HomePart>) -> Unit) {
    var order by remember(chosen) { mutableStateOf(chosen) }
    var dragged by remember { mutableStateOf<HomePart?>(null) }
    var shift by remember { mutableFloatStateOf(0f) }
    var height by remember { mutableIntStateOf(1) }

    fun drag(part: HomePart, by: Float) {
        shift += by
        val at = order.indexOf(part)
        val steps = (shift / height).roundToInt().coerceIn(-at, order.lastIndex - at)
        if (steps != 0) {
            order = order.moved(part, steps)
            shift -= steps * height
        }
    }

    // A finger stays on the same card while the parts around it change: it must reach what is here now.
    val dragNow by rememberUpdatedState { part: HomePart, by: Float -> drag(part, by) }
    val arrangeNow by rememberUpdatedState { onArrange(order) }
    Column {
        order.forEach { part ->
            key(part) {
                val name = stringResource(part.title)
                val isDragged = part == dragged
                PartCard(
                    part,
                    Modifier.zIndex(if (isDragged) 1f else 0f)
                        .offset { IntOffset(0, if (isDragged) shift.roundToInt() else 0) }
                        .onSizeChanged { height = it.height },
                    start = {
                        Grip(
                            part,
                            onMove = { onArrange(order.moved(part, it)) },
                            Modifier.pointerInput(part) {
                                detectVerticalDragGestures(
                                    onDragStart = {
                                        dragged = part
                                        shift = 0f
                                    },
                                    onDragEnd = {
                                        dragged = null
                                        arrangeNow()
                                    },
                                    onDragCancel = { dragged = null }
                                ) { change, by ->
                                    change.consume()
                                    dragNow(part, by)
                                }
                            }
                        )
                    }
                ) {
                    IconAction(
                        UiR.drawable.ic_close,
                        stringResource(R.string.arrange_take, name),
                        { onArrange(chosen - part) }
                    )
                }
            }
        }
    }
}

/** What to drag a part by. Who can't drag moves it a step with the actions of a screen reader. */
@Composable
private fun Grip(part: HomePart, onMove: (steps: Int) -> Unit, modifier: Modifier) {
    val says = stringResource(R.string.arrange_drag, stringResource(part.title))
    val up = stringResource(R.string.arrange_up)
    val down = stringResource(R.string.arrange_down)
    Icon(
        painterResource(UiR.drawable.ic_drag),
        null,
        modifier.semantics {
            contentDescription = says
            customActions = listOf(up to -1, down to 1).map { (label, step) ->
                CustomAccessibilityAction(label) {
                    onMove(step)
                    true
                }
            }
        }.padding(vertical = 12.dp, horizontal = 8.dp),
        tint = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

@Composable
private fun PartCard(
    part: HomePart,
    modifier: Modifier = Modifier,
    start: (@Composable () -> Unit)? = null,
    end: @Composable () -> Unit
) = Card(modifier.padding(horizontal = Side, vertical = 4.dp)) {
    PlainRow(
        stringResource(part.title),
        text = part.about?.let { stringResource(it) },
        icon = part.icon,
        start = start
    ) { end() }
}

/** [part] so many steps further down, or up when [steps] is below 0. */
internal fun List<HomePart>.moved(part: HomePart, steps: Int): List<HomePart> {
    val to = (indexOf(part) + steps).coerceIn(indices)
    return (this - part).toMutableList().apply { add(to, part) }
}
