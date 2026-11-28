package tech.hookin.challengor.demo

import kotlinx.cinterop.ExperimentalForeignApi
import platform.posix.fflush
import platform.posix.stdout

@OptIn(ExperimentalForeignApi::class)
internal actual fun announceDemo(line: String) {
    println(line)
    // stdout is block buffered when it isn't a terminal.
    fflush(stdout)
}
