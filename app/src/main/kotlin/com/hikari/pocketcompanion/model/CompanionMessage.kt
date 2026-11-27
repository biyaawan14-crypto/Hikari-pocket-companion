package com.hikari.pocketcompanion.model

enum class MessageSender {
    USER,
    HIKARI
}

data class CompanionMessage(
    val text: String,
    val sender: MessageSender,
    val timestampMs: Long = System.currentTimeMillis()
)
