@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package tech.hookin.challengor.data

/** A JavaScript `Int8Array`. Kotlin/JS and Kotlin/Wasm turn byte arrays into one differently. */
internal external interface JsBytes : JsAny

/** These bytes as an `Int8Array` (the same memory on js, a copy on wasmJs). */
internal expect fun ByteArray.toJsBytes(): JsBytes

/** An `Int8Array` as Kotlin bytes (the same memory on js, a copy on wasmJs). */
internal expect fun JsBytes.toKotlinBytes(): ByteArray
