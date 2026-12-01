package tech.hookin.challengor.data.pdf

/** A piece of text drawn on a page, at the start of its baseline in PDF units (origin bottom left). */
internal data class PdfTextItem(val page: Int, val x: Double, val y: Double, val fontSize: Double, val text: String)

/**
 * Pulls the positioned text out of a PDF, page by page. Small on purpose: enough for generated reports
 * such as Clockify's (plain or Flate-compressed objects, simple fonts and Type0 fonts with a ToUnicode
 * map). Object streams, encryption and other filters aren't supported and throw [IllegalArgumentException].
 */
internal fun pdfTextItems(bytes: ByteArray, maxPages: Int = 2000): List<PdfTextItem> {
    val doc = PdfDocument(bytes)
    val pages = doc.pages()
    require(pages.size <= maxPages) { "Too many pages" }
    return pages.flatMapIndexed { index, page -> doc.textOf(page, index) }
}

// ---- Objects -------------------------------------------------------------------------------------

private data class Ref(val num: Int)
private data class Name(val value: String)
private class PdfString(val bytes: ByteArray)
private class Stream(val dict: Map<String, Any?>, val data: ByteArray)
private data class Operator(val name: String)

private class PdfDocument(private val bytes: ByteArray) {
    private val objects = HashMap<Int, Any?>()

    init {
        require(bytes.size >= 5 && bytes.decodeToString(0, 5) == "%PDF-") { "Not a PDF" }
        require(!bytes.containsText("/Encrypt")) { "Encrypted PDF" }
        scanObjects()
    }

    /** Finds every "n g obj … endobj" in file order; later definitions (updates) win, like the xref would. */
    private fun scanObjects() {
        var i = 0
        while (i < bytes.size) {
            val at = bytes.indexOfText(" obj", i)
            if (at < 0) break
            // Walk back over "n g": digits, a space, digits.
            var p = at - 1
            while (p >= 0 && bytes[p].isDigit()) p--
            val genStart = p + 1
            if (genStart == at || p < 0 || bytes[p] != ' '.code.toByte()) { i = at + 4; continue }
            p--
            while (p >= 0 && bytes[p].isDigit()) p--
            val numStart = p + 1
            if (numStart == genStart - 1 || (p >= 0 && !bytes[p].isWhite())) { i = at + 4; continue }
            val num = bytes.decodeToString(numStart, genStart - 1).toIntOrNull()
            if (num == null) { i = at + 4; continue }
            val parser = Parser(bytes, at + 4, this::resolveLength)
            val value = runCatching { parser.readObjectBody() }.getOrNull()
            objects[num] = value
            i = maxOf(parser.pos, at + 4)
        }
    }

    private fun resolveLength(value: Any?): Int? = when (value) {
        is Number -> value.toInt()
        is Ref -> {
            // The length object may come after the stream; find it directly.
            val at = bytes.indexOfText("\n${value.num} 0 obj").takeIf { it >= 0 }
                ?: bytes.indexOfText("\r${value.num} 0 obj").takeIf { it >= 0 }
            at?.let { Parser(bytes, bytes.indexOfText("obj", it) + 3, { null }).readValue() as? Number }?.toInt()
        }
        else -> null
    }

    fun resolve(value: Any?): Any? = if (value is Ref) objects[value.num] else value

    @Suppress("UNCHECKED_CAST")
    fun dict(value: Any?): Map<String, Any?>? = when (val v = resolve(value)) {
        is Map<*, *> -> v as Map<String, Any?>
        is Stream -> v.dict
        else -> null
    }

    fun streamData(value: Any?): ByteArray? {
        val stream = resolve(value) as? Stream ?: return null
        val filters = when (val f = resolve(stream.dict["Filter"])) {
            null -> emptyList()
            is Name -> listOf(f.value)
            is List<*> -> f.map { (resolve(it) as? Name)?.value }
            else -> listOf(null)
        }
        return filters.fold(stream.data) { data, filter ->
            when (filter) {
                "FlateDecode", "Fl" -> inflate(data)
                else -> throw IllegalArgumentException("Unsupported filter $filter")
            }
        }
    }

    fun pages(): List<Map<String, Any?>> {
        val trailerRoot = objects.values.firstNotNullOfOrNull { (it as? Map<*, *>)?.takeIf { d -> (d["Type"] as? Name)?.value == "Catalog" } }
        @Suppress("UNCHECKED_CAST")
        val catalog = trailerRoot as? Map<String, Any?> ?: throw IllegalArgumentException("No catalog")
        val result = mutableListOf<Map<String, Any?>>()
        fun walk(node: Map<String, Any?>, inherited: Map<String, Any?>, depth: Int) {
            require(depth < 50) { "Page tree too deep" }
            val merged = inherited + node.filterKeys { it == "Resources" }
            when ((resolve(node["Type"]) as? Name)?.value) {
                "Pages" -> (resolve(node["Kids"]) as? List<*>).orEmpty().forEach { kid -> dict(kid)?.let { walk(it, merged, depth + 1) } }
                else -> result += node + merged.filterKeys { it !in node }
            }
        }
        walk(dict(catalog["Pages"]) ?: throw IllegalArgumentException("No pages"), emptyMap(), 0)
        return result
    }

    fun textOf(page: Map<String, Any?>, index: Int): List<PdfTextItem> {
        val contents = when (val c = resolve(page["Contents"])) {
            is List<*> -> c.mapNotNull { streamData(it) }
            null -> emptyList()
            else -> listOfNotNull(streamData(page["Contents"]))
        }
        val content = contents.fold(ByteArray(0)) { acc, b -> acc + b + byteArrayOf(' '.code.toByte()) }
        val fontDicts = dict(dict(page["Resources"])?.get("Font")).orEmpty()
        val fonts = HashMap<String, PdfFont>()
        fun font(name: String) = fonts.getOrPut(name) { PdfFont.of(this, dict(fontDicts[name])) }
        return TextRunner(content, index, ::font).run()
    }
}

// ---- Fonts ---------------------------------------------------------------------------------------

private class PdfFont(private val twoByte: Boolean, private val toUnicode: Map<Int, String>) {
    fun decode(bytes: ByteArray): String = buildString {
        if (twoByte) {
            var i = 0
            while (i + 1 < bytes.size) {
                val code = ((bytes[i].toInt() and 0xFF) shl 8) or (bytes[i + 1].toInt() and 0xFF)
                append(toUnicode[code] ?: "�")
                i += 2
            }
        } else {
            for (b in bytes) {
                val code = b.toInt() and 0xFF
                append(toUnicode[code] ?: winAnsi(code))
            }
        }
    }

    companion object {
        fun of(doc: PdfDocument, dict: Map<String, Any?>?): PdfFont {
            val subtype = (doc.resolve(dict?.get("Subtype")) as? Name)?.value
            val map = doc.streamData(dict?.get("ToUnicode"))?.let { parseCMap(it.decodeToString()) }.orEmpty()
            return PdfFont(twoByte = subtype == "Type0", toUnicode = map)
        }

        private val HEX = Regex("<([0-9A-Fa-f]+)>")

        /** bfchar and bfrange entries of a ToUnicode CMap, also the array form of bfrange. */
        fun parseCMap(text: String): Map<Int, String> {
            val map = HashMap<Int, String>()
            Regex("""beginbfchar(.*?)endbfchar""", RegexOption.DOT_MATCHES_ALL).findAll(text).forEach { block ->
                HEX.findAll(block.groupValues[1]).map { it.groupValues[1] }.chunked(2).forEach { pair ->
                    if (pair.size == 2) map[pair[0].toInt(16)] = utf16(pair[1])
                }
            }
            Regex("""beginbfrange(.*?)endbfrange""", RegexOption.DOT_MATCHES_ALL).findAll(text).forEach { block ->
                Regex("""<([0-9A-Fa-f]+)>\s*<([0-9A-Fa-f]+)>\s*(<[0-9A-Fa-f]+>|\[[^\]]*])""").findAll(block.groupValues[1]).forEach { m ->
                    val from = m.groupValues[1].toInt(16)
                    val to = m.groupValues[2].toInt(16)
                    if (to < from || to - from > 65_535) return@forEach
                    val target = m.groupValues[3]
                    if (target.startsWith("[")) {
                        HEX.findAll(target).forEachIndexed { i, hex -> if (from + i <= to) map[from + i] = utf16(hex.groupValues[1]) }
                    } else {
                        val hex = target.trim('<', '>')
                        val base = hex.toLong(16)
                        for (code in from..to) {
                            val value = base + (code - from)
                            map[code] = utf16(value.toString(16).padStart(hex.length, '0'))
                        }
                    }
                }
            }
            return map
        }

        private fun utf16(hex: String): String {
            val units = hex.chunked(4).mapNotNull { it.padEnd(4, '0').toIntOrNull(16)?.toChar() }
            return units.joinToString("")
        }

        /** WinAnsiEncoding: Latin-1 with the Windows-1252 extras in 0x80–0x9F. */
        private fun winAnsi(code: Int): String {
            if (code in 0x80..0x9F) return CP1252_HIGH[code - 0x80].toString()
            return code.toChar().toString()
        }

        private const val CP1252_HIGH =
            "€�‚ƒ„…†‡ˆ‰Š‹Œ�Ž�" +
                "�‘’“”•–—˜™š›œ�žŸ"
    }
}

// ---- Content streams -----------------------------------------------------------------------------

/** Runs the text operators of a page's content and records where each string is drawn. */
private class TextRunner(content: ByteArray, private val page: Int, private val fontOf: (String) -> PdfFont) {
    private val parser = Parser(content, 0) { null }
    private val items = mutableListOf<PdfTextItem>()
    private var font: PdfFont? = null
    private var fontSize = 0.0
    private var leading = 0.0
    // Text matrix and text line matrix: [a b c d e f].
    private var tm = doubleArrayOf(1.0, 0.0, 0.0, 1.0, 0.0, 0.0)
    private var tlm = tm.copyOf()

    fun run(): List<PdfTextItem> {
        val operands = mutableListOf<Any?>()
        while (true) {
            val token = parser.readValue(operatorsAllowed = true) ?: break
            if (token !is Operator) {
                operands += token
                if (operands.size > 64) operands.removeAt(0)
                continue
            }
            apply(token.name, operands)
            operands.clear()
        }
        return items
    }

    private fun num(operands: List<Any?>, i: Int): Double = (operands.getOrNull(i) as? Number)?.toDouble() ?: 0.0

    private fun apply(op: String, args: List<Any?>) {
        when (op) {
            "BT" -> { tm = doubleArrayOf(1.0, 0.0, 0.0, 1.0, 0.0, 0.0); tlm = tm.copyOf() }
            "Tf" -> { font = (args.getOrNull(0) as? Name)?.let { fontOf(it.value) }; fontSize = num(args, 1) }
            "TL" -> leading = num(args, 0)
            "Tm" -> { tm = DoubleArray(6) { num(args, it) }; tlm = tm.copyOf() }
            "Td" -> moveLine(num(args, 0), num(args, 1))
            "TD" -> { leading = -num(args, 1); moveLine(num(args, 0), num(args, 1)) }
            "T*" -> moveLine(0.0, -leading)
            "Tj" -> show(args.lastOrNull())
            "'" -> { moveLine(0.0, -leading); show(args.lastOrNull()) }
            "\"" -> { moveLine(0.0, -leading); show(args.lastOrNull()) }
            "TJ" -> {
                val parts = args.lastOrNull() as? List<*> ?: return
                val text = parts.filterIsInstance<PdfString>().joinToString("") { decode(it) }
                record(text)
            }
        }
    }

    private fun moveLine(tx: Double, ty: Double) {
        val e = tlm[4] + tx * tlm[0] + ty * tlm[2]
        val f = tlm[5] + tx * tlm[1] + ty * tlm[3]
        tlm = doubleArrayOf(tlm[0], tlm[1], tlm[2], tlm[3], e, f)
        tm = tlm.copyOf()
    }

    private fun decode(s: PdfString): String = font?.decode(s.bytes) ?: s.bytes.decodeToString()

    private fun show(value: Any?) {
        (value as? PdfString)?.let { record(decode(it)) }
    }

    private fun record(text: String) {
        if (text.isBlank()) return
        items += PdfTextItem(page, tm[4], tm[5], fontSize * maxOf(kotlin.math.abs(tm[3]), kotlin.math.abs(tm[0])), text)
    }
}

// ---- Lexer and parser ----------------------------------------------------------------------------

private class Parser(private val b: ByteArray, var pos: Int, private val length: (Any?) -> Int?) {
    /** After "n g obj": the value, plus its stream data if it is a stream. */
    fun readObjectBody(): Any? {
        val value = readValue()
        skipWhite()
        if (!startsWith("stream")) return value
        pos += 6
        if (pos < b.size && b[pos] == '\r'.code.toByte()) pos++
        if (pos < b.size && b[pos] == '\n'.code.toByte()) pos++
        @Suppress("UNCHECKED_CAST")
        val dict = value as? Map<String, Any?> ?: return null
        val declared = length(dict["Length"])?.takeIf { it >= 0 && pos + it <= b.size }
        val end = declared?.let { pos + it } ?: b.indexOfText("endstream", pos).takeIf { it >= 0 }
            ?: throw IllegalArgumentException("Stream without end")
        val data = b.copyOfRange(pos, end)
        pos = end
        val after = b.indexOfText("endstream", pos)
        if (after >= 0) pos = after + 9
        return Stream(dict, data)
    }

    fun readValue(operatorsAllowed: Boolean = false): Any? {
        skipWhite()
        if (pos >= b.size) return null
        val c = b[pos].toInt().toChar()
        return when {
            c == '/' -> Name(readName())
            c == '(' -> PdfString(readLiteral())
            c == '<' && peek(1) == '<' -> readDict(operatorsAllowed)
            c == '<' -> PdfString(readHex())
            c == '[' -> readArray(operatorsAllowed)
            c == ']' || c == '>' || c == ')' || c == '{' || c == '}' -> { pos++; readValue(operatorsAllowed) }
            c == '+' || c == '-' || c == '.' || c.isDigit() -> readNumberOrRef()
            else -> {
                val word = readWord()
                when (word) {
                    "true" -> true
                    "false" -> false
                    "null" -> if (operatorsAllowed) Operator("null") else null
                    "" -> { pos++; readValue(operatorsAllowed) }
                    "BI" -> { skipInlineImage(); readValue(operatorsAllowed) }
                    else -> if (operatorsAllowed) Operator(word) else word
                }
            }
        }
    }

    private fun skipInlineImage() {
        val end = b.indexOfText("EI", pos)
        pos = if (end < 0) b.size else end + 2
    }

    private fun readDict(operatorsAllowed: Boolean): Map<String, Any?> {
        pos += 2
        val map = LinkedHashMap<String, Any?>()
        while (true) {
            skipWhite()
            if (pos >= b.size) break
            if (startsWith(">>")) { pos += 2; break }
            val key = readValue(operatorsAllowed) as? Name ?: continue
            map[key.value] = readValue(operatorsAllowed)
        }
        return map
    }

    private fun readArray(operatorsAllowed: Boolean): List<Any?> {
        pos++
        val list = mutableListOf<Any?>()
        while (true) {
            skipWhite()
            if (pos >= b.size) break
            if (b[pos] == ']'.code.toByte()) { pos++; break }
            list += readValue(operatorsAllowed)
        }
        return list
    }

    private fun readNumberOrRef(): Any? {
        val first = readNumber()
        // "n g R" is a reference.
        val save = pos
        skipWhite()
        if (pos < b.size && b[pos].isDigit() && first is Int) {
            val gen = readNumber()
            skipWhite()
            if (gen is Int && pos < b.size && b[pos] == 'R'.code.toByte() && !(peek(1)?.let { it.isLetterOrDigit() } ?: false)) {
                pos++
                return Ref(first)
            }
        }
        pos = save
        return first
    }

    private fun readNumber(): Number {
        val start = pos
        while (pos < b.size && b[pos].toInt().toChar().let { it.isDigit() || it == '.' || it == '-' || it == '+' }) pos++
        val text = b.decodeToString(start, pos)
        return text.toIntOrNull() ?: text.toDoubleOrNull() ?: 0
    }

    private fun readName(): String {
        pos++
        val sb = StringBuilder()
        while (pos < b.size && !b[pos].isWhite() && !b[pos].isDelimiter()) {
            val c = b[pos].toInt().toChar()
            if (c == '#' && pos + 2 < b.size) {
                b.decodeToString(pos + 1, pos + 3).toIntOrNull(16)?.let { sb.append(it.toChar()); pos += 3; continue }
            }
            sb.append(c)
            pos++
        }
        return sb.toString()
    }

    private fun readWord(): String {
        val start = pos
        while (pos < b.size && !b[pos].isWhite() && !b[pos].isDelimiter()) pos++
        // Operators like ' and " are single delimiter-free characters.
        return b.decodeToString(start, pos)
    }

    private fun readLiteral(): ByteArray {
        pos++
        val out = ArrayList<Byte>()
        var depth = 1
        while (pos < b.size) {
            val c = b[pos].toInt() and 0xFF
            when (c) {
                '\\'.code -> {
                    pos++
                    if (pos >= b.size) break
                    val n = b[pos].toInt().toChar()
                    when {
                        n in '0'..'7' -> {
                            var v = 0
                            var k = 0
                            while (k < 3 && pos < b.size && b[pos].toInt().toChar() in '0'..'7') { v = v * 8 + (b[pos] - '0'.code.toByte()); pos++; k++ }
                            out += v.toByte()
                            continue
                        }
                        n == 'n' -> out += 10.toByte()
                        n == 'r' -> out += 13.toByte()
                        n == 't' -> out += 9.toByte()
                        n == 'b' -> out += 8.toByte()
                        n == 'f' -> out += 12.toByte()
                        n == '\r' -> { if (peek(1) == '\n') pos++ }
                        n == '\n' -> Unit
                        else -> out += b[pos]
                    }
                    pos++
                }
                '('.code -> { depth++; out += b[pos]; pos++ }
                ')'.code -> {
                    depth--
                    pos++
                    if (depth == 0) break
                    out += ')'.code.toByte()
                }
                else -> { out += b[pos]; pos++ }
            }
        }
        return out.toByteArray()
    }

    private fun readHex(): ByteArray {
        pos++
        val sb = StringBuilder()
        while (pos < b.size && b[pos] != '>'.code.toByte()) {
            val c = b[pos].toInt().toChar()
            if (c.isLetterOrDigit()) sb.append(c)
            pos++
        }
        pos++
        if (sb.length % 2 == 1) sb.append('0')
        return ByteArray(sb.length / 2) { sb.substring(it * 2, it * 2 + 2).toIntOrNull(16)?.toByte() ?: 0 }
    }

    private fun skipWhite() {
        while (pos < b.size) {
            when {
                b[pos].isWhite() -> pos++
                b[pos] == '%'.code.toByte() -> while (pos < b.size && b[pos] != '\n'.code.toByte() && b[pos] != '\r'.code.toByte()) pos++
                else -> return
            }
        }
    }

    private fun peek(offset: Int): Char? = b.getOrNull(pos + offset)?.toInt()?.toChar()

    private fun startsWith(text: String): Boolean =
        pos + text.length <= b.size && text.indices.all { b[pos + it] == text[it].code.toByte() }
}

private fun Byte.isWhite(): Boolean = this == 32.toByte() || this == 10.toByte() || this == 13.toByte() || this == 9.toByte() || this == 12.toByte() || this == 0.toByte()
private fun Byte.isDigit(): Boolean = this in '0'.code.toByte()..'9'.code.toByte()
private fun Byte.isDelimiter(): Boolean = (toInt() and 0xFF).toChar() in "()<>[]{}/%"

private fun ByteArray.indexOfText(text: String, from: Int = 0): Int {
    val pattern = text.encodeToByteArray()
    var i = maxOf(from, 0)
    val last = size - pattern.size
    outer@ while (i <= last) {
        for (k in pattern.indices) if (this[i + k] != pattern[k]) { i++; continue@outer }
        return i
    }
    return -1
}

private fun ByteArray.containsText(text: String): Boolean = indexOfText(text) >= 0
