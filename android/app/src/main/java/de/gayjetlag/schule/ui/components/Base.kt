package de.gayjetlag.schule.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import de.gayjetlag.schule.ui.theme.LocalContentColor
import de.gayjetlag.schule.ui.theme.LocalTextStyle

/**
 * True inside a Card or ListGroup. IconButton then uses radius 6 instead of 10 (app.css:313).
 */
val LocalInContainer = staticCompositionLocalOf { false }

/** Text with the theme defaults: style from LocalTextStyle, colour from LocalContentColor. */
@Composable
fun Text(
    text: String,
    modifier: Modifier = Modifier,
    style: TextStyle = LocalTextStyle.current,
    color: Color = Color.Unspecified,
    textAlign: TextAlign? = null,
    textDecoration: TextDecoration? = null,
    maxLines: Int = Int.MAX_VALUE,
    overflow: TextOverflow = TextOverflow.Clip,
    softWrap: Boolean = true,
    onTextLayout: ((TextLayoutResult) -> Unit)? = null,
) {
    BasicText(
        text = text,
        modifier = modifier,
        style = merged(style, color, textAlign, textDecoration),
        onTextLayout = onTextLayout,
        overflow = overflow,
        softWrap = softWrap,
        maxLines = maxLines,
    )
}

@Composable
fun Text(
    text: AnnotatedString,
    modifier: Modifier = Modifier,
    style: TextStyle = LocalTextStyle.current,
    color: Color = Color.Unspecified,
    textAlign: TextAlign? = null,
    textDecoration: TextDecoration? = null,
    maxLines: Int = Int.MAX_VALUE,
    overflow: TextOverflow = TextOverflow.Clip,
    softWrap: Boolean = true,
    onTextLayout: ((TextLayoutResult) -> Unit)? = null,
) {
    BasicText(
        text = text,
        modifier = modifier,
        style = merged(style, color, textAlign, textDecoration),
        onTextLayout = onTextLayout,
        overflow = overflow,
        softWrap = softWrap,
        maxLines = maxLines,
    )
}

@Composable
private fun merged(style: TextStyle, color: Color, align: TextAlign?, decoration: TextDecoration?): TextStyle {
    val c = color.takeOrElse { style.color.takeOrElse { LocalContentColor.current } }
    return style.merge(
        TextStyle(
            color = c,
            textAlign = align ?: TextAlign.Unspecified,
            textDecoration = decoration,
        )
    )
}

/** Icon sizes of app.css: .sm 16, default 20, .lg 24. */
object IconSize {
    val Sm: Dp = 16.dp
    val Md: Dp = 20.dp
    val Lg: Dp = 24.dp
}

/**
 * Icon from the web sprite by its web name, for example Icon("bell-simple").
 * The tint defaults to the current content colour (like fill: currentColor).
 */
@Composable
fun Icon(
    name: String,
    modifier: Modifier = Modifier,
    size: Dp = IconSize.Md,
    tint: Color = Color.Unspecified,
    contentDescription: String? = null,
) {
    val res = IconRes[name]
    val color = tint.takeOrElse { LocalContentColor.current }
    if (res == null) {
        Spacer(modifier.size(size))
        return
    }
    Image(
        painter = painterResource(res),
        contentDescription = null,
        modifier = modifier
            .size(size)
            .then(if (contentDescription != null) Modifier.semantics { this.contentDescription = contentDescription } else Modifier),
        colorFilter = ColorFilter.tint(color),
    )
}
