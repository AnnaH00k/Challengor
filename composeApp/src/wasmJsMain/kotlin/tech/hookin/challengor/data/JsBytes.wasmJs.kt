@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package tech.hookin.challengor.data

import org.khronos.webgl.Int8Array
import org.khronos.webgl.toByteArray
import org.khronos.webgl.toInt8Array

// Wasm memory isn't JavaScript memory, so the bytes are copied.

internal actual fun ByteArray.toJsBytes(): JsBytes = toInt8Array().unsafeCast<JsBytes>()

internal actual fun JsBytes.toKotlinBytes(): ByteArray = unsafeCast<Int8Array>().toByteArray()
