package com.app.market.data.platform

actual fun writeDebugLog(tag: String, message: String) {
    println("$tag: $message")
}

actual fun writeEventLog(tag: String, message: String) {
    println("$tag $message")
}

actual fun readEventLog(maxLines: Int): String = ""

actual fun clearEventLog() = Unit
