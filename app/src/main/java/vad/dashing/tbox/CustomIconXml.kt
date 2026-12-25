package vad.dashing.tbox

import org.w3c.dom.Element
import org.w3c.dom.Node
import org.xml.sax.InputSource
import java.io.StringReader
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Restricted Android drawable XML accepted as a custom icon.
 *
 * Parsing never uses [android.graphics.drawable.Drawable.createFromXml] or
 * [android.content.res.Resources.obtainAttributes]: those APIs expect compiled
 * binary XML and crash on a text file from storage.
 */
internal object CustomIconXml {

    const val MAX_ELEMENTS = 256
    const val MAX_DEPTH = 16
    const val MAX_PATHS = 128
    const val MAX_PATH_DATA_CHARS = 32_768
    const val MAX_VIEWPORT = 4096f
    const val ANDROID_NS = "http://schemas.android.com/apk/res/android"

    private val HEX_COLOR = Regex("^#(?:[0-9A-Fa-f]{6}|[0-9A-Fa-f]{8})$")
    private val UNSIGNED_NUMBER = "(?:[0-9]+(?:\\.[0-9]+)?|\\.[0-9]+)"
    private val DIMENSION = Regex("^($UNSIGNED_NUMBER)(dp|dip|px|sp)?$")
    private val SIGNED_DIMENSION = Regex("^(-?$UNSIGNED_NUMBER)(dp|dip|px|sp)?$")
    private val NUMBER = Regex("^-?(?:[0-9]+(?:\\.[0-9]+)?|\\.[0-9]+)$")
    private val PATH_DATA = Regex("^[MmZzLlHhVvCcSsQqTtAaEe0-9+,\\.\\-\\s]*$")

    private val REJECTED_ROOTS = setOf(
        "animated-vector",
        "animation-list",
        "selector",
        "nine-patch",
        "bitmap",
        "animated-selector",
        "ripple",
        "inset",
        "clip",
        "scale",
        "rotate",
        "transition",
        "level-list",
        "adaptive-icon",
    )

    sealed class Result {
        data class Ok(val drawable: Drawable) : Result()
        data class Rejected(val reason: String) : Result()
    }

    sealed class Drawable {
        abstract val widthPx: Float?
        abstract val heightPx: Float?

        data class Vector(
            override val widthPx: Float?,
            override val heightPx: Float?,
            val viewportWidth: Float,
            val viewportHeight: Float,
            val alpha: Float,
            val children: List<VectorNode>,
        ) : Drawable()

        data class Shape(
            override val widthPx: Float?,
            override val heightPx: Float?,
            val kind: ShapeKind,
            val fillColor: Int?,
            val strokeColor: Int?,
            val strokeWidthPx: Float,
            val cornerRadiusPx: Float,
            val cornerRadiiPx: FloatArray?,
        ) : Drawable()

        data class LayerList(
            override val widthPx: Float?,
            override val heightPx: Float?,
            val items: List<LayerItem>,
        ) : Drawable()
    }

    enum class ShapeKind { Rectangle, Oval }

    sealed class VectorNode {
        data class Group(
            val translateX: Float,
            val translateY: Float,
            val rotation: Float,
            val pivotX: Float,
            val pivotY: Float,
            val scaleX: Float,
            val scaleY: Float,
            val children: List<VectorNode>,
        ) : VectorNode()

        data class Path(
            val pathData: String,
            val fillColor: Int?,
            val fillAlpha: Float,
            val strokeColor: Int?,
            val strokeAlpha: Float,
            val strokeWidth: Float,
            val strokeLineCap: Cap,
            val strokeLineJoin: Join,
            val strokeMiterLimit: Float,
            val evenOdd: Boolean,
            val trimStart: Float,
            val trimEnd: Float,
            val trimOffset: Float,
        ) : VectorNode()

        data class ClipPath(
            val pathData: String,
            val evenOdd: Boolean,
        ) : VectorNode()
    }

    enum class Cap { Butt, Round, Square }
    enum class Join { Miter, Round, Bevel }

    data class LayerItem(
        val leftPx: Float,
        val topPx: Float,
        val rightPx: Float,
        val bottomPx: Float,
        val widthPx: Float?,
        val heightPx: Float?,
        val drawable: Drawable,
    )

    fun looksLikeXml(bytes: ByteArray): Boolean {
        var i = 0
        if (bytes.size >= 3 &&
            bytes[0] == 0xEF.toByte() &&
            bytes[1] == 0xBB.toByte() &&
            bytes[2] == 0xBF.toByte()
        ) {
            i = 3
        }
        while (i < bytes.size) {
            val c = bytes[i].toInt() and 0xFF
            if (c == ' '.code || c == '\t'.code || c == '\n'.code || c == '\r'.code) {
                i++
                continue
            }
            return c == '<'.code
        }
        return false
    }

    fun validate(bytes: ByteArray): Result {
        if (bytes.isEmpty()) return Result.Rejected("empty")
        if (bytes.size > UiIconPaths.MAX_BYTES) return Result.Rejected("too_large")
        val text = decodeXmlText(bytes) ?: return Result.Rejected("encoding")
        return validate(text)
    }

    fun validate(text: String): Result {
        val trimmed = text.trimStart('\uFEFF')
        if (trimmed.isEmpty()) return Result.Rejected("empty")
        if (containsDoctype(trimmed)) return Result.Rejected("doctype")
        val document = parseDocument(trimmed) ?: return Result.Rejected("parse")
        val root = document.documentElement ?: return Result.Rejected("parse")
        val rootName = localName(root)
        if (rootName in REJECTED_ROOTS) return Result.Rejected("root:$rootName")
        val counter = Counter()
        val drawable = parseDrawable(root, depth = 1, counter) ?: return Result.Rejected(
            counter.reason ?: "invalid",
        )
        if (counter.reason != null) return Result.Rejected(counter.reason!!)
        if (counter.elements > MAX_ELEMENTS) return Result.Rejected("too_many_elements")
        if (counter.paths > MAX_PATHS) return Result.Rejected("too_many_paths")
        return Result.Ok(drawable)
    }

    private class Counter {
        var elements: Int = 0
        var paths: Int = 0
        var reason: String? = null

        fun fail(reason: String): Nothing? {
            if (this.reason == null) this.reason = reason
            return null
        }
    }

    private fun parseDrawable(element: Element, depth: Int, counter: Counter): Drawable? {
        if (depth > MAX_DEPTH) return counter.fail("too_deep")
        counter.elements++
        if (counter.elements > MAX_ELEMENTS) return counter.fail("too_many_elements")
        if (!rejectForbiddenAttributes(element, counter)) return null
        return when (localName(element)) {
            "vector" -> parseVector(element, depth, counter)
            "shape" -> parseShape(element, counter)
            "layer-list" -> parseLayerList(element, depth, counter)
            else -> counter.fail("element:${localName(element)}")
        }
    }

    private fun parseVector(element: Element, depth: Int, counter: Counter): Drawable.Vector? {
        if (!allowAttributes(
                element,
                setOf(
                    "width",
                    "height",
                    "viewportWidth",
                    "viewportHeight",
                    "alpha",
                    "name",
                    "tint",
                    "tintMode",
                    "autoMirrored",
                ),
                counter,
            )
        ) {
            return null
        }
        if (!ignoreOptionalExportAttrs(element, counter)) return null
        val width = optionalDimension(element, "width", counter)
        if (hasAttr(element, "width") && width == null) return null
        val height = optionalDimension(element, "height", counter)
        if (hasAttr(element, "height") && height == null) return null
        val viewportWidth = requiredFloat(element, "viewportWidth", counter) ?: return null
        val viewportHeight = requiredFloat(element, "viewportHeight", counter) ?: return null
        if (viewportWidth <= 0f || viewportHeight <= 0f) return counter.fail("viewport")
        if (viewportWidth > MAX_VIEWPORT || viewportHeight > MAX_VIEWPORT) {
            return counter.fail("viewport_too_large")
        }
        val alpha = floatOrDefault(element, "alpha", 1f, counter) ?: return null
        if (alpha < 0f || alpha > 1f) return counter.fail("alpha")
        val children = parseVectorChildren(element, depth, counter) ?: return null
        if (children.none { it is VectorNode.Path || it is VectorNode.Group }) {
            return counter.fail("empty_vector")
        }
        return Drawable.Vector(
            widthPx = width,
            heightPx = height,
            viewportWidth = viewportWidth,
            viewportHeight = viewportHeight,
            alpha = alpha,
            children = children,
        )
    }

    private fun parseVectorChildren(
        parent: Element,
        depth: Int,
        counter: Counter,
    ): List<VectorNode>? {
        val children = mutableListOf<VectorNode>()
        val childElements = elementChildren(parent) ?: return counter.fail("text")
        for (child in childElements) {
            counter.elements++
            if (counter.elements > MAX_ELEMENTS) return counter.fail("too_many_elements")
            if (depth + 1 > MAX_DEPTH) return counter.fail("too_deep")
            if (!rejectForbiddenAttributes(child, counter)) return null
            when (localName(child)) {
                "group" -> children += parseGroup(child, depth + 1, counter) ?: return null
                "path" -> children += parsePath(child, clip = false, counter) ?: return null
                "clip-path" -> children += parsePath(child, clip = true, counter) ?: return null
                else -> return counter.fail("element:${localName(child)}")
            }
        }
        return children
    }

    private fun parseGroup(element: Element, depth: Int, counter: Counter): VectorNode.Group? {
        if (!allowAttributes(
                element,
                setOf(
                    "name",
                    "rotation",
                    "pivotX",
                    "pivotY",
                    "scaleX",
                    "scaleY",
                    "translateX",
                    "translateY",
                ),
                counter,
            )
        ) {
            return null
        }
        val children = parseVectorChildren(element, depth, counter) ?: return null
        return VectorNode.Group(
            translateX = floatOrDefault(element, "translateX", 0f, counter) ?: return null,
            translateY = floatOrDefault(element, "translateY", 0f, counter) ?: return null,
            rotation = floatOrDefault(element, "rotation", 0f, counter) ?: return null,
            pivotX = floatOrDefault(element, "pivotX", 0f, counter) ?: return null,
            pivotY = floatOrDefault(element, "pivotY", 0f, counter) ?: return null,
            scaleX = floatOrDefault(element, "scaleX", 1f, counter) ?: return null,
            scaleY = floatOrDefault(element, "scaleY", 1f, counter) ?: return null,
            children = children,
        )
    }

    private fun parsePath(element: Element, clip: Boolean, counter: Counter): VectorNode? {
        val allowed = if (clip) {
            setOf("name", "pathData", "fillType")
        } else {
            setOf(
                "name",
                "pathData",
                "fillColor",
                "fillAlpha",
                "strokeColor",
                "strokeAlpha",
                "strokeWidth",
                "strokeLineCap",
                "strokeLineJoin",
                "strokeMiterLimit",
                "fillType",
                "trimPathStart",
                "trimPathEnd",
                "trimPathOffset",
            )
        }
        if (!allowAttributes(element, allowed, counter)) return null
        val pathChildren = elementChildren(element) ?: return counter.fail("text")
        if (pathChildren.isNotEmpty()) return counter.fail("path_children")
        val pathData = attr(element, "pathData")?.trim().orEmpty()
        if (pathData.isEmpty()) return counter.fail("pathData")
        if (pathData.length > MAX_PATH_DATA_CHARS) return counter.fail("pathData_too_long")
        if (!PATH_DATA.matches(pathData)) return counter.fail("pathData_chars")
        if (!isCompletePathData(pathData)) return counter.fail("pathData")
        counter.paths++
        if (counter.paths > MAX_PATHS) return counter.fail("too_many_paths")
        val evenOdd = when (attr(element, "fillType")?.trim()?.lowercase()) {
            null, "", "nonzero" -> false
            "evenodd" -> true
            else -> return counter.fail("fillType")
        }
        if (clip) {
            return VectorNode.ClipPath(pathData = pathData, evenOdd = evenOdd)
        }
        val fillColor = optionalColor(element, "fillColor", counter)
        if (hasAttr(element, "fillColor") && fillColor == null) return null
        val strokeColor = optionalColor(element, "strokeColor", counter)
        if (hasAttr(element, "strokeColor") && strokeColor == null) return null
        if (fillColor == null && strokeColor == null) return counter.fail("path_color")
        val fillAlpha = floatOrDefault(element, "fillAlpha", 1f, counter) ?: return null
        val strokeAlpha = floatOrDefault(element, "strokeAlpha", 1f, counter) ?: return null
        if (fillAlpha !in 0f..1f || strokeAlpha !in 0f..1f) return counter.fail("alpha")
        val strokeWidth = floatOrDefault(element, "strokeWidth", 0f, counter) ?: return null
        if (strokeWidth < 0f) return counter.fail("strokeWidth")
        val cap = when (attr(element, "strokeLineCap")?.trim()?.lowercase()) {
            null, "", "butt" -> Cap.Butt
            "round" -> Cap.Round
            "square" -> Cap.Square
            else -> return counter.fail("strokeLineCap")
        }
        val join = when (attr(element, "strokeLineJoin")?.trim()?.lowercase()) {
            null, "", "miter" -> Join.Miter
            "round" -> Join.Round
            "bevel" -> Join.Bevel
            else -> return counter.fail("strokeLineJoin")
        }
        val miter = floatOrDefault(element, "strokeMiterLimit", 4f, counter) ?: return null
        val trimStart = floatOrDefault(element, "trimPathStart", 0f, counter) ?: return null
        val trimEnd = floatOrDefault(element, "trimPathEnd", 1f, counter) ?: return null
        val trimOffset = floatOrDefault(element, "trimPathOffset", 0f, counter) ?: return null
        return VectorNode.Path(
            pathData = pathData,
            fillColor = fillColor,
            fillAlpha = fillAlpha,
            strokeColor = strokeColor,
            strokeAlpha = strokeAlpha,
            strokeWidth = strokeWidth,
            strokeLineCap = cap,
            strokeLineJoin = join,
            strokeMiterLimit = miter,
            evenOdd = evenOdd,
            trimStart = trimStart,
            trimEnd = trimEnd,
            trimOffset = trimOffset,
        )
    }

    private fun parseShape(element: Element, counter: Counter): Drawable.Shape? {
        if (!allowAttributes(element, setOf("shape"), counter)) return null
        val kind = when (attr(element, "shape")?.trim()?.lowercase()) {
            null, "", "rectangle" -> ShapeKind.Rectangle
            "oval" -> ShapeKind.Oval
            else -> return counter.fail("shape_kind")
        }
        var fillColor: Int? = null
        var strokeColor: Int? = null
        var strokeWidth = 0f
        var cornerRadius = 0f
        var cornerRadii: FloatArray? = null
        var widthPx: Float? = null
        var heightPx: Float? = null
        val shapeChildren = elementChildren(element) ?: return counter.fail("text")
        for (child in shapeChildren) {
            counter.elements++
            if (counter.elements > MAX_ELEMENTS) return counter.fail("too_many_elements")
            if (!rejectForbiddenAttributes(child, counter)) return null
            val nested = elementChildren(child) ?: return counter.fail("text")
            if (nested.isNotEmpty()) return counter.fail("shape_child_children")
            when (localName(child)) {
                "solid" -> {
                    if (!allowAttributes(child, setOf("color"), counter)) return null
                    fillColor = optionalColor(child, "color", counter) ?: return counter.fail("solid_color")
                }
                "stroke" -> {
                    if (!allowAttributes(child, setOf("width", "color"), counter)) return null
                    val parsedStrokeWidth = optionalDimension(child, "width", counter)
                    if (hasAttr(child, "width") && parsedStrokeWidth == null) return null
                    strokeWidth = parsedStrokeWidth ?: 0f
                    strokeColor = optionalColor(child, "color", counter)
                    if (hasAttr(child, "color") && strokeColor == null) return null
                }
                "corners" -> {
                    if (!allowAttributes(
                            child,
                            setOf(
                                "radius",
                                "topLeftRadius",
                                "topRightRadius",
                                "bottomLeftRadius",
                                "bottomRightRadius",
                            ),
                            counter,
                        )
                    ) {
                        return null
                    }
                    val parsedRadius = optionalDimension(child, "radius", counter)
                    if (hasAttr(child, "radius") && parsedRadius == null) return null
                    cornerRadius = parsedRadius ?: 0f
                    val tl = optionalDimension(child, "topLeftRadius", counter)
                    val tr = optionalDimension(child, "topRightRadius", counter)
                    val bl = optionalDimension(child, "bottomLeftRadius", counter)
                    val br = optionalDimension(child, "bottomRightRadius", counter)
                    if (listOf("topLeftRadius", "topRightRadius", "bottomLeftRadius", "bottomRightRadius")
                            .any { hasAttr(child, it) && optionalDimension(child, it, counter) == null }
                    ) {
                        return null
                    }
                    if (tl != null || tr != null || bl != null || br != null) {
                        cornerRadii = floatArrayOf(
                            tl ?: cornerRadius,
                            tl ?: cornerRadius,
                            tr ?: cornerRadius,
                            tr ?: cornerRadius,
                            br ?: cornerRadius,
                            br ?: cornerRadius,
                            bl ?: cornerRadius,
                            bl ?: cornerRadius,
                        )
                    }
                }
                "size" -> {
                    if (!allowAttributes(child, setOf("width", "height"), counter)) return null
                    widthPx = optionalDimension(child, "width", counter)
                    heightPx = optionalDimension(child, "height", counter)
                    if (hasAttr(child, "width") && widthPx == null) return null
                    if (hasAttr(child, "height") && heightPx == null) return null
                }
                else -> return counter.fail("element:${localName(child)}")
            }
        }
        if (fillColor == null && strokeColor == null) return counter.fail("shape_color")
        return Drawable.Shape(
            widthPx = widthPx,
            heightPx = heightPx,
            kind = kind,
            fillColor = fillColor,
            strokeColor = strokeColor,
            strokeWidthPx = strokeWidth,
            cornerRadiusPx = cornerRadius,
            cornerRadiiPx = cornerRadii,
        )
    }

    private fun parseLayerList(element: Element, depth: Int, counter: Counter): Drawable.LayerList? {
        if (!allowAttributes(element, emptySet(), counter)) return null
        val items = mutableListOf<LayerItem>()
        var widthPx: Float? = null
        var heightPx: Float? = null
        val layerChildren = elementChildren(element) ?: return counter.fail("text")
        for (child in layerChildren) {
            counter.elements++
            if (counter.elements > MAX_ELEMENTS) return counter.fail("too_many_elements")
            if (!rejectForbiddenAttributes(child, counter)) return null
            if (localName(child) != "item") return counter.fail("element:${localName(child)}")
            if (!allowAttributes(
                    child,
                    setOf("left", "top", "right", "bottom", "width", "height"),
                    counter,
                )
            ) {
                return null
            }
            val nested = elementChildren(child) ?: return counter.fail("text")
            if (nested.size != 1) return counter.fail("layer_item")
            val drawable = parseDrawable(nested[0], depth + 1, counter) ?: return null
            val itemWidth = optionalDimension(child, "width", counter)
            if (hasAttr(child, "width") && itemWidth == null) return null
            val itemHeight = optionalDimension(child, "height", counter)
            if (hasAttr(child, "height") && itemHeight == null) return null
            items += LayerItem(
                leftPx = signedDimensionOrDefault(child, "left", 0f, counter) ?: return null,
                topPx = signedDimensionOrDefault(child, "top", 0f, counter) ?: return null,
                rightPx = signedDimensionOrDefault(child, "right", 0f, counter) ?: return null,
                bottomPx = signedDimensionOrDefault(child, "bottom", 0f, counter) ?: return null,
                widthPx = itemWidth,
                heightPx = itemHeight,
                drawable = drawable,
            )
            if (widthPx == null) widthPx = drawable.widthPx
            if (heightPx == null) heightPx = drawable.heightPx
        }
        if (items.isEmpty()) return counter.fail("empty_layer_list")
        return Drawable.LayerList(widthPx = widthPx, heightPx = heightPx, items = items)
    }

    private fun parseDocument(text: String) = runCatching {
        val factory = DocumentBuilderFactory.newInstance()
        factory.isNamespaceAware = true
        factory.isExpandEntityReferences = false
        runCatching {
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
        }
        runCatching {
            factory.setFeature("http://xml.org/sax/features/external-general-entities", false)
        }
        runCatching {
            factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false)
        }
        runCatching {
            factory.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false)
        }
        val builder = factory.newDocumentBuilder()
        builder.setEntityResolver { _, _ -> InputSource(StringReader("")) }
        builder.parse(InputSource(StringReader(text)))
    }.getOrNull()

    private fun decodeXmlText(bytes: ByteArray): String? {
        val utf8 = bytes.toString(Charsets.UTF_8)
        if (utf8.contains('\uFFFD') && bytes.any { it < 0 }) {
            return runCatching { bytes.toString(Charsets.ISO_8859_1) }.getOrNull()
        }
        return utf8
    }

    private fun containsDoctype(text: String): Boolean {
        val upper = text.uppercase()
        return "<!DOCTYPE" in upper || "<!ENTITY" in upper
    }

    private fun rejectForbiddenAttributes(element: Element, counter: Counter): Boolean {
        val attrs = element.attributes ?: return true
        for (i in 0 until attrs.length) {
            val node = attrs.item(i) ?: continue
            val value = node.nodeValue.orEmpty()
            if ('@' in value || '?' in value) {
                counter.fail("reference")
                return false
            }
            val name = node.nodeName.orEmpty()
            if (name.startsWith("xmlns")) continue
        }
        return true
    }

    private fun allowAttributes(element: Element, allowed: Set<String>, counter: Counter): Boolean {
        val attrs = element.attributes ?: return true
        for (i in 0 until attrs.length) {
            val node = attrs.item(i) ?: continue
            val name = node.nodeName.orEmpty()
            if (name.startsWith("xmlns")) continue
            val local = node.localName ?: name.substringAfter(':')
            if (local !in allowed) {
                counter.fail("attr:$local")
                return false
            }
        }
        return true
    }

    private fun optionalColor(element: Element, name: String, counter: Counter): Int? {
        val raw = attr(element, name)?.trim() ?: return null
        if (!HEX_COLOR.matches(raw)) {
            counter.fail("color")
            return null
        }
        return parseHexColor(raw)
    }

    private fun parseHexColor(raw: String): Int {
        val hex = raw.substring(1)
        val value = hex.toLong(16)
        return if (hex.length == 6) {
            (0xFF000000L or value).toInt()
        } else {
            value.toInt()
        }
    }

    private fun optionalDimension(element: Element, name: String, counter: Counter): Float? {
        return parseDimension(element, name, counter, DIMENSION, allowNegative = false)
    }

    private fun signedDimensionOrDefault(
        element: Element,
        name: String,
        default: Float,
        counter: Counter,
    ): Float? {
        if (!hasAttr(element, name)) return default
        return parseDimension(element, name, counter, SIGNED_DIMENSION, allowNegative = true)
    }

    private fun parseDimension(
        element: Element,
        name: String,
        counter: Counter,
        pattern: Regex,
        allowNegative: Boolean,
    ): Float? {
        val raw = attr(element, name)?.trim() ?: return null
        val match = pattern.matchEntire(raw) ?: run {
            counter.fail("dimension")
            return null
        }
        val number = match.groupValues[1].toFloat()
        if ((!allowNegative && number < 0f) || number > 4096f || number < -4096f) {
            counter.fail("dimension")
            return null
        }
        return number
    }

    private fun optionalFloat(element: Element, name: String, counter: Counter): Float? {
        val raw = attr(element, name)?.trim() ?: return null
        if (!NUMBER.matches(raw)) {
            counter.fail("number")
            return null
        }
        return raw.toFloat()
    }

    private fun requiredFloat(element: Element, name: String, counter: Counter): Float? {
        if (!hasAttr(element, name)) {
            counter.fail("number")
            return null
        }
        return optionalFloat(element, name, counter)
    }

    private fun floatOrDefault(
        element: Element,
        name: String,
        default: Float,
        counter: Counter,
    ): Float? {
        if (!hasAttr(element, name)) return default
        return optionalFloat(element, name, counter)
    }

    /**
     * Android Studio exports often include [tint], [tintMode] and [autoMirrored].
     * Hex tint is ignored because UI icons are tinted later; resource tints are
     * already rejected as references. [autoMirrored] has no effect on a static PNG.
     */
    private fun ignoreOptionalExportAttrs(element: Element, counter: Counter): Boolean {
        val tint = attr(element, "tint")?.trim()
        if (tint != null && tint.isNotEmpty() && !HEX_COLOR.matches(tint)) {
            counter.fail("tint")
            return false
        }
        val tintMode = attr(element, "tintMode")?.trim()?.lowercase()
        if (tintMode != null && tintMode.isNotEmpty() && tintMode !in TINT_MODES) {
            counter.fail("tintMode")
            return false
        }
        val mirrored = attr(element, "autoMirrored")?.trim()?.lowercase()
        if (mirrored != null && mirrored.isNotEmpty() && mirrored != "true" && mirrored != "false") {
            counter.fail("autoMirrored")
            return false
        }
        return true
    }

    private val TINT_MODES = setOf(
        "src_over",
        "src_in",
        "src_atop",
        "multiply",
        "screen",
        "add",
    )

    /**
     * Rejects truncated path data such as `M0,0 L5`, which the character whitelist
     * still accepts and which would otherwise rasterize to a blank icon.
     */
    internal fun isCompletePathData(pathData: String): Boolean {
        val s = pathData
        var i = 0
        var sawCommand = false
        fun skipSep() {
            while (i < s.length) {
                val c = s[i]
                if (c == ' ' || c == '\t' || c == '\n' || c == '\r' || c == ',') i++ else break
            }
        }
        fun readNumber(): Boolean {
            skipSep()
            if (i >= s.length) return false
            val start = i
            if (s[i] == '+' || s[i] == '-') i++
            var digits = 0
            while (i < s.length && s[i].isDigit()) {
                i++
                digits++
            }
            if (i < s.length && s[i] == '.') {
                i++
                while (i < s.length && s[i].isDigit()) {
                    i++
                    digits++
                }
            }
            if (digits == 0) {
                i = start
                return false
            }
            if (i < s.length && (s[i] == 'e' || s[i] == 'E')) {
                i++
                if (i < s.length && (s[i] == '+' || s[i] == '-')) i++
                var expDigits = 0
                while (i < s.length && s[i].isDigit()) {
                    i++
                    expDigits++
                }
                if (expDigits == 0) {
                    i = start
                    return false
                }
            }
            return true
        }
        fun argCount(command: Char): Int = when (command.uppercaseChar()) {
            'M', 'L', 'T' -> 2
            'H', 'V' -> 1
            'C' -> 6
            'S', 'Q' -> 4
            'A' -> 7
            'Z' -> 0
            else -> -1
        }
        skipSep()
        while (i < s.length) {
            skipSep()
            if (i >= s.length) break
            val c = s[i]
            if (!c.isLetter()) return false
            val needed = argCount(c)
            if (needed < 0) return false
            sawCommand = true
            i++
            if (needed == 0) continue
            repeat(needed) { if (!readNumber()) return false }
            while (true) {
                skipSep()
                if (i >= s.length || s[i].isLetter()) break
                val implicit = when (c) {
                    'M' -> 'L'
                    'm' -> 'l'
                    else -> c
                }
                repeat(argCount(implicit)) { if (!readNumber()) return false }
            }
        }
        return sawCommand
    }

    private fun hasAttr(element: Element, name: String): Boolean = attr(element, name) != null

    private fun attr(element: Element, name: String): String? {
        if (element.hasAttributeNS(ANDROID_NS, name)) {
            return element.getAttributeNS(ANDROID_NS, name)
        }
        if (element.hasAttribute(name)) return element.getAttribute(name)
        val prefixed = "android:$name"
        if (element.hasAttribute(prefixed)) return element.getAttribute(prefixed)
        return null
    }

    private fun localName(element: Element): String =
        (element.localName ?: element.tagName.substringAfter(':')).lowercase()

    private fun elementChildren(element: Element): List<Element>? {
        val out = mutableListOf<Element>()
        val nodes = element.childNodes
        for (i in 0 until nodes.length) {
            val node = nodes.item(i) ?: continue
            when (node.nodeType) {
                Node.ELEMENT_NODE -> out += node as Element
                Node.TEXT_NODE, Node.CDATA_SECTION_NODE -> {
                    if (node.nodeValue.orEmpty().isNotBlank()) return null
                }
            }
        }
        return out
    }
}
