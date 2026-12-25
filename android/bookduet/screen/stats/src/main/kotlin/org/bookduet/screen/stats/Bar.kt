package org.bookduet.screen.stats

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import org.bookduet.store.Spent
import org.bookduet.ui.Side
import org.bookduet.ui.SoftText
import org.bookduet.ui.TimeStyle
import org.bookduet.ui.timeText

/** One bar: [label] below it, [name] what it is called in full. */
internal data class Bar(val label: String, val name: String, val spent: Spent)

/**
 * Time read and heard, one on the other. A tap on a bar chooses it, or no longer. A screen reader hears [summary],
 * and then each bar. [line] is a height to reach, such as the daily goal.
 */
@Composable
internal fun Bars(bars: List<Bar>, summary: String, chosen: Int?, onChoose: (Int?) -> Unit, line: Long = 0) {
    val most = bars.maxOfOrNull { it.spent.millis }?.coerceAtLeast(line)?.coerceAtLeast(1) ?: return
    val lineColour = MaterialTheme.colorScheme.outline
    // More of them than fit are scrolled, the last ones in sight.
    val many = bars.size > MostInWidth
    val place = if (many) Modifier.horizontalScroll(rememberScrollState(Int.MAX_VALUE)) else Modifier
    Row(
        Modifier.semantics {
            contentDescription = summary
            isTraversalGroup = true
        }.widthIn(max = WidestChart).fillMaxWidth().then(place).padding(horizontal = Side, vertical = 8.dp)
            .drawBehind { if (line > 0) goalLine(line.toFloat() / most, lineColour) },
        verticalAlignment = Alignment.Bottom
    ) {
        bars.forEachIndexed { index, bar ->
            val width = if (many) Modifier.width(48.dp) else Modifier.weight(1f)
            OneBar(bar, most, index == chosen, width) { onChoose(if (index == chosen) null else index) }
        }
    }
}

private fun DrawScope.goalLine(height: Float, colour: Color) {
    val y = BarHeight.toPx() - TallestBar.toPx() * height
    drawLine(
        colour,
        Offset(0f, y),
        Offset(size.width, y),
        1.dp.toPx(),
        pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx()))
    )
}

@Composable
private fun OneBar(bar: Bar, most: Long, chosen: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val said = "${bar.name}, ${spentText(bar.spent)}"
    Column(
        modifier.clickable(onClick = onClick).semantics(mergeDescendants = true) {
            contentDescription = said
            selected = chosen
        },
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(
            Modifier.height(BarHeight).fillMaxWidth().padding(horizontal = 4.dp),
            Arrangement.spacedBy(2.dp, Alignment.Bottom)
        ) {
            Piece(bar.spent.heard, most, MaterialTheme.colorScheme.tertiary)
            Piece(bar.spent.read, most, MaterialTheme.colorScheme.primary)
        }
        Text(
            bar.label,
            Modifier.padding(vertical = 6.dp),
            color = if (chosen) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
            style = if (chosen) MaterialTheme.typography.labelLarge else MaterialTheme.typography.bodySmall,
            maxLines = 1
        )
    }
}

@Composable
private fun Piece(millis: Long, most: Long, colour: Color) {
    val height = TallestBar * (millis.toFloat() / most)
    if (millis > 0) {
        Box(Modifier.fillMaxWidth().height(height.coerceAtLeast(2.dp)).background(colour, RoundedCornerShape(4.dp)))
    }
}

/** Which colour is which, and how much of each when [spent] is given. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun Legend(spent: Spent?, modifier: Modifier = Modifier) {
    val read = stringResource(R.string.stats_read)
    val heard = stringResource(R.string.stats_listened)
    FlowRow(modifier.padding(horizontal = Side), Arrangement.spacedBy(20.dp), Arrangement.spacedBy(4.dp)) {
        Entry(spent?.let { "$read ${timeText(it.read, TimeStyle.Short)}" } ?: read, MaterialTheme.colorScheme.primary)
        Entry(
            spent?.let { "$heard ${timeText(it.heard, TimeStyle.Short)}" } ?: heard,
            MaterialTheme.colorScheme.tertiary
        )
    }
}

@Composable
private fun Entry(text: String, colour: Color) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(10.dp).background(colour, RoundedCornerShape(3.dp)))
        SoftText(text)
    }
}

/** "Read 15 min, listened 20 min", without the one there was none of. */
@Composable
internal fun spentText(spent: Spent): String {
    val read = timeText(spent.read, TimeStyle.Short)
    val heard = timeText(spent.heard, TimeStyle.Short)
    return when {
        spent.millis == 0L -> stringResource(R.string.stats_nothing)
        spent.heard == 0L -> stringResource(R.string.stats_read_time, read)
        spent.read == 0L -> stringResource(R.string.stats_listened_time, heard)
        else -> stringResource(R.string.stats_both_times, read, heard)
    }
}

private val BarHeight = 120.dp

/** The space between the two pieces of the tallest bar has to fit too. */
private val TallestBar = BarHeight - 2.dp
private val WidestChart = 560.dp
private const val MostInWidth = 7
