package tech.hookin.challengor.data

// On Kotlin/JS a ByteArray is an Int8Array already.

internal actual fun ByteArray.toJsBytes(): JsBytes = unsafeCast<JsBytes>()

internal actual fun JsBytes.toKotlinBytes(): ByteArray = unsafeCast<ByteArray>()
