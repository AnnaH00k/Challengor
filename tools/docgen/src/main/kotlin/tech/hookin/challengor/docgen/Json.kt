package tech.hookin.challengor.docgen

/** Minimal JSON writing (the generator uses only the Kotlin standard library). */
sealed interface Json {
    fun write(sb: StringBuilder)

    data class Str(val value: String) : Json {
        override fun write(sb: StringBuilder) {
            sb.append('"')
            value.forEach { c ->
                when {
                    c == '"' -> sb.append("\\\"")
                    c == '\\' -> sb.append("\\\\")
                    c == '\n' -> sb.append("\\n")
                    c == '\r' -> sb.append("\\r")
                    c == '\t' -> sb.append("\\t")
                    c < ' ' || c == ' ' || c == ' ' -> sb.append(String.format("\\u%04x", c.code))
                    // Keeps "</script>" from ever appearing literally.
                    c == '<' -> sb.append("\\u003c")
                    else -> sb.append(c)
                }
            }
            sb.append('"')
        }
    }

    data class Num(val value: Number) : Json {
        override fun write(sb: StringBuilder) { sb.append(value) }
    }

    data class Arr(val items: List<Json>) : Json {
        override fun write(sb: StringBuilder) {
            sb.append('[')
            items.forEachIndexed { i, j -> if (i > 0) sb.append(','); j.write(sb) }
            sb.append(']')
        }
    }

    data class Obj(val fields: List<Pair<String, Json?>>) : Json {
        override fun write(sb: StringBuilder) {
            sb.append('{')
            var first = true
            fields.forEach { (k, v) ->
                if (v == null) return@forEach
                if (!first) sb.append(',')
                first = false
                Str(k).write(sb); sb.append(':'); v.write(sb)
            }
            sb.append('}')
        }
    }

    fun render(): String = StringBuilder().also { write(it) }.toString()
}

fun obj(vararg fields: Pair<String, Json?>) = Json.Obj(fields.toList())
fun arr(items: List<Json>) = Json.Arr(items)
val String.json get() = Json.Str(this)
val Int.json get() = Json.Num(this)
