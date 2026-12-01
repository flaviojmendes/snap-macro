package com.snapmacro.domain.model

enum class AiProvider(
    val id: String,
    val displayName: String,
    val shortName: String,
    val badgeText: String?,
    val subtitle: String,
    val defaultModel: String,
    val modelPresets: List<String>,
    val modelPresetHint: String,
    val apiKeyLabel: String,
    val apiKeyPlaceholder: String,
    val apiKeyHelpUrl: String,
    val defaultBaseUrl: String,
    val supportsCustomBaseUrl: Boolean = false,
) {
    GEMINI(
        id = "gemini",
        displayName = "Google Gemini",
        shortName = "Gemini",
        badgeText = "Free tier",
        subtitle = "Fast vision with a generous free tier in Google AI Studio",
        defaultModel = "gemini-3.5-flash-lite",
        modelPresets = listOf("gemini-3.5-flash-lite", "gemini-3.8-flash", "gemini-4-neon"),
        modelPresetHint = "3.5-flash-lite: fast & free-tier friendly • 3.8-flash: balanced • 4-neon: highest accuracy",
        apiKeyLabel = "Gemini API Key",
        apiKeyPlaceholder = "AIza...",
        apiKeyHelpUrl = "https://aistudio.google.com/apikey",
        defaultBaseUrl = "https://generativelanguage.googleapis.com",
    ),
    OPENAI(
        id = "openai",
        displayName = "OpenAI",
        shortName = "OpenAI",
        badgeText = "Popular",
        subtitle = "GPT-6 visual reasoning & strict Structured Outputs",
        defaultModel = "gpt-6.1-terra",
        modelPresets = listOf("gpt-6.1-terra", "gpt-6-luna", "gpt-6.1-sol"),
        modelPresetHint = "terra: fast visual reasoning • luna: ultra-cheap • sol: highest accuracy",
        apiKeyLabel = "OpenAI API Key",
        apiKeyPlaceholder = "sk-...",
        apiKeyHelpUrl = "https://platform.openai.com/api-keys",
        defaultBaseUrl = "https://api.openai.com",
    ),
    ANTHROPIC(
        id = "anthropic",
        displayName = "Anthropic Claude",
        shortName = "Claude",
        badgeText = null,
        subtitle = "Strong visual portion estimation with Haiku & Sonnet",
        defaultModel = "claude-haiku-5-5",
        modelPresets = listOf("claude-haiku-5-5", "claude-sonnet-5-5", "claude-opus-5-5"),
        modelPresetHint = "haiku: fast & low cost • sonnet: balanced accuracy • opus: maximum reasoning",
        apiKeyLabel = "Anthropic API Key",
        apiKeyPlaceholder = "sk-ant-...",
        apiKeyHelpUrl = "https://console.anthropic.com/settings/keys",
        defaultBaseUrl = "https://api.anthropic.com",
    ),
    OPENAI_COMPATIBLE(
        id = "openai_compatible",
        displayName = "OpenRouter / Custom",
        shortName = "Custom",
        badgeText = "Flexible",
        subtitle = "OpenRouter, Groq, Together, Ollama, or any OpenAI-compatible API",
        defaultModel = "google/gemini-3.5-flash-lite",
        modelPresets = listOf(
            "google/gemini-3.5-flash-lite",
            "openai/gpt-6.1-terra",
            "anthropic/claude-haiku-5-5",
        ),
        modelPresetHint = "Use any vision-capable model ID supported by your endpoint",
        apiKeyLabel = "API Key",
        apiKeyPlaceholder = "sk-or-...",
        apiKeyHelpUrl = "https://openrouter.ai/keys",
        defaultBaseUrl = "https://openrouter.ai/api/v1",
        supportsCustomBaseUrl = true,
    );

    companion object {
        fun fromId(raw: String?): AiProvider {
            val normalized = raw?.trim()?.lowercase() ?: return OPENAI
            return entries.firstOrNull { it.id == normalized } ?: OPENAI
        }
    }
}
