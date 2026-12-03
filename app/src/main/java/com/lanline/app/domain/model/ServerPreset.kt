package com.lanline.app.domain.model

/**
 * One-tap starter templates for adding common self-hosted and OpenAI-compatible cloud gateways
 * in LANline without any extra desktop companion software.
 */
data class ServerPreset(
    val id: String,
    val label: String,
    val defaultName: String,
    val suggestedTailscaleUrl: String = "",
    val suggestedWifiUrl: String = "",
    val defaultRoutingMode: RoutingMode = RoutingMode.AUTO,
    val isCloudGateway: Boolean = false,
    val helperHint: String,
)

object ServerPresets {
    val all: List<ServerPreset> = listOf(
        ServerPreset(
            id = "lm_studio",
            label = "LM Studio",
            defaultName = "LM Studio PC",
            suggestedWifiUrl = "192.168.1.50:1234",
            defaultRoutingMode = RoutingMode.AUTO,
            helperHint = "Replace the IP with your PC's address (port 1234).",
        ),
        ServerPreset(
            id = "hermes",
            label = "Hermes Agent",
            defaultName = "Hermes Agent",
            suggestedWifiUrl = "192.168.1.60:8642",
            defaultRoutingMode = RoutingMode.AUTO,
            helperHint = "Hermes uses port 8642 and requires your Bearer API key on LAN.",
        ),
        ServerPreset(
            id = "ollama",
            label = "Ollama",
            defaultName = "Ollama Server",
            suggestedWifiUrl = "192.168.1.50:11434",
            defaultRoutingMode = RoutingMode.AUTO,
            helperHint = "Ollama exposes OpenAI-compatible /v1 on port 11434.",
        ),
        ServerPreset(
            id = "litellm",
            label = "LiteLLM Proxy",
            defaultName = "LiteLLM Gateway",
            suggestedWifiUrl = "192.168.1.50:4000",
            defaultRoutingMode = RoutingMode.AUTO,
            helperHint = "Great for routing local + cloud models through one self-hosted proxy.",
        ),
        ServerPreset(
            id = "openrouter",
            label = "OpenRouter",
            defaultName = "OpenRouter",
            suggestedWifiUrl = "https://openrouter.ai/api/v1",
            defaultRoutingMode = RoutingMode.DIRECT_LAN,
            isCloudGateway = true,
            helperHint = "Paste your own OpenRouter API key below to switch to cloud models mid-chat.",
        ),
        ServerPreset(
            id = "openai",
            label = "OpenAI API",
            defaultName = "OpenAI",
            suggestedWifiUrl = "https://api.openai.com/v1",
            defaultRoutingMode = RoutingMode.DIRECT_LAN,
            isCloudGateway = true,
            helperHint = "Paste your own OpenAI API key below to mix cloud & local models.",
        ),
    )
}
