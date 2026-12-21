package com.roxiun.mellow.hud

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.roxiun.mellow.util.ChatUtils
import org.polyfrost.compose.composables.*
import org.polyfrost.compose.layout.PolyInsets
import org.polyfrost.compose.render.PolyColor
import org.polyfrost.compose.render.PolyFont
import org.polyfrost.oneconfig.api.hud.v1.Font
import org.polyfrost.oneconfig.api.hud.v1.TextHud

/** TextHud with real multiline layout for both fonts and separately coloured section headings. */
abstract class MellowTextHud(id: String, title: String, prefix: String) :
    TextHud(id, title, Category.INFO, prefix, "") {

    private var lastRendered: String? = null
    private var lines by mutableStateOf(listOf(""))
    private var sectionColor by mutableStateOf<PolyColor?>(null)

    init {
        showBackground = false
        showShadow = true
        padLeft = 0f
        padRight = 0f
        padTop = 0f
        padBottom = 0f
    }

    override fun showByDefault() = false

    protected open fun headingColor(): PolyColor? = null
    protected open fun isHeading(line: String): Boolean = false

    override fun multipleInstancesAllowed() = false

    override val alwaysRedraw: Boolean
        get() = super.alwaysRedraw || sectionColor?.chroma == true

    override fun update(): Boolean {
        var changed = false
        val rendered = decorate(concat(prefix, getText(), suffix))
        if (rendered != lastRendered) {
            lastRendered = rendered
            lines = rendered.lines()
            changed = true
        }
        val nextHeading = headingColor()
        val prevHeading = sectionColor
        val headingChanged = (nextHeading == null) != (prevHeading == null) ||
            (nextHeading != null && prevHeading != null && (
                nextHeading.rawArgb != prevHeading.rawArgb ||
                nextHeading.chroma != prevHeading.chroma ||
                nextHeading.chromaSpeed != prevHeading.chromaSpeed
            ))
        if (headingChanged) {
            sectionColor = nextHeading?.let { PolyColor(it.rawArgb, it.chroma, it.chromaSpeed) }
            changed = true
        }
        return changed
    }

    @Composable
    override fun Content() {
        val fixed = staticWidth && staticW > 0f && staticH > 0f
        val padding = PolyInsets(padLeft, padTop, padRight, padBottom)
        val background = hudBackground()
        val outer = if (fixed) background.size(staticW, staticH).padding(padding) else background.padding(padding)
        val foreground = PolyColor(textColor, textChroma, textChromaSpeed)
        PolyBox(modifier = outer) {
            PolyColumn(modifier = if (fixed) PolyModifier.align(alignment) else PolyModifier) {
                for (raw in lines) {
                    val heading = isHeading(raw)
                    val value = when (caseType) {
                        1 -> raw.uppercase()
                        2 -> raw.lowercase()
                        else -> raw
                    }
                    val color = if (heading) sectionColor ?: foreground else foreground
                    if (font == Font.Minecraft) {
                        val formatted = buildString {
                            if (textBold || heading) append("§l")
                            if (textItalic) append("§o")
                            if (textUnderline) append("§n")
                            append(value)
                        }
                        PolyMcText(text = formatted, color = color, shadow = showShadow, scale = textScale)
                    } else {
                        PoppinsLine(value, color, heading)
                    }
                }
            }
        }
    }

    @Composable
    private fun PoppinsLine(value: String, color: PolyColor, heading: Boolean) {
        // Poppins does not interpret Minecraft formatting codes; prefixes may still contain them.
        val plain = ChatUtils.stripFormatting(value)
        val fontName = if (heading) {
            if (textItalic) "poppins-bold-italic" else "poppins-bold"
        } else getPoppinsFontName()
        val fontSize = 8f * textScale
        val font = PolyFont(fontName, fontSize)
        val metrics = font.metrics
        val width = font.measureTextWidth(plain)
        val height = metrics.descent - metrics.ascent + metrics.leading
        val shadow = PolyColor(shadowColor, shadowChroma, shadowChromaSpeed)
        PolyCanvas(modifier = PolyModifier.size(width, height)) { x, y, _, _ ->
            val baseline = y - metrics.ascent
            if (showShadow) text(plain, x + shadowOffsetX, baseline + shadowOffsetY, shadow, font)
            text(plain, x, baseline, color, font)
            if (textUnderline) {
                val underlineY = baseline + metrics.underlinePosition
                val thickness = metrics.underlineThickness
                if (showShadow) line(
                    x + shadowOffsetX, underlineY + shadowOffsetY,
                    x + width + shadowOffsetX, underlineY + shadowOffsetY, shadow, thickness
                )
                line(x, underlineY, x + width, underlineY, color, thickness)
            }
        }
    }
}
