package com.personal.freellm.data

import org.json.JSONObject

/**
 * One OpenAI-compatible provider. [modelsCsv] can hold several model ids
 * separated by commas; the router tries them in that order.
 */
data class Provider(
    val id: String,
    val name: String,
    val baseUrl: String,
    val modelsCsv: String,
    val encKey: String = "",
    val enabled: Boolean = true,
    val builtIn: Boolean = false,
    val signupUrl: String = "",
) {
    val hasKey: Boolean get() = encKey.isNotEmpty()

    val models: List<String>
        get() = modelsCsv.split(',').map { it.trim() }.filter { it.isNotEmpty() }

    fun toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("name", name)
        .put("baseUrl", baseUrl)
        .put("models", modelsCsv)
        .put("key", encKey)
        .put("enabled", enabled)
        .put("builtIn", builtIn)
        .put("signupUrl", signupUrl)

    companion object {
        fun fromJson(o: JSONObject) = Provider(
            id = o.getString("id"),
            name = o.optString("name"),
            baseUrl = o.optString("baseUrl"),
            modelsCsv = o.optString("models"),
            encKey = o.optString("key"),
            enabled = o.optBoolean("enabled", true),
            builtIn = o.optBoolean("builtIn", false),
            signupUrl = o.optString("signupUrl"),
        )

        /**
         * Free-tier providers with OpenAI-compatible endpoints. Model ids change
         * often, so every one of them can be edited in the app.
         */
        /** Ids added in defaults version 2; existing installs get them once, automatically. */
        val V2_IDS = setOf("sambanova", "huggingface", "github", "cohere", "zhipu", "siliconflow")

        fun defaults(): List<Provider> = listOf(
            Provider(
                id = "groq", name = "Groq",
                baseUrl = "https://api.groq.com/openai/v1",
                modelsCsv = "llama-3.3-70b-versatile, llama-3.1-8b-instant",
                builtIn = true, signupUrl = "https://console.groq.com/keys",
            ),
            Provider(
                id = "gemini", name = "Google Gemini",
                baseUrl = "https://generativelanguage.googleapis.com/v1beta/openai",
                modelsCsv = "gemini-3.5-flash-lite, gemini-3.6-flash",
                builtIn = true, signupUrl = "https://aistudio.google.com/apikey",
            ),
            Provider(
                id = "cerebras", name = "Cerebras",
                baseUrl = "https://api.cerebras.ai/v1",
                modelsCsv = "gpt-oss-120b, llama3.1-8b",
                builtIn = true, signupUrl = "https://cloud.cerebras.ai",
            ),
            Provider(
                id = "openrouter", name = "OpenRouter",
                baseUrl = "https://openrouter.ai/api/v1",
                modelsCsv = "openrouter/free",
                builtIn = true, signupUrl = "https://openrouter.ai/keys",
            ),
            Provider(
                id = "mistral", name = "Mistral",
                baseUrl = "https://api.mistral.ai/v1",
                modelsCsv = "mistral-small-latest",
                builtIn = true, signupUrl = "https://console.mistral.ai/api-keys",
            ),
            Provider(
                id = "nvidia", name = "NVIDIA NIM",
                baseUrl = "https://integrate.api.nvidia.com/v1",
                modelsCsv = "meta/llama-3.3-70b-instruct",
                builtIn = true, signupUrl = "https://build.nvidia.com",
            ),
            Provider(
                id = "sambanova", name = "SambaNova",
                baseUrl = "https://api.sambanova.ai/v1",
                modelsCsv = "Meta-Llama-3.3-70B-Instruct",
                builtIn = true, signupUrl = "https://cloud.sambanova.ai/apis",
            ),
            Provider(
                id = "huggingface", name = "Hugging Face",
                baseUrl = "https://router.huggingface.co/v1",
                modelsCsv = "meta-llama/Llama-3.3-70B-Instruct",
                builtIn = true, signupUrl = "https://huggingface.co/settings/tokens",
            ),
            Provider(
                id = "github", name = "GitHub Models",
                baseUrl = "https://models.github.ai/inference",
                modelsCsv = "openai/gpt-4.1-mini",
                builtIn = true, signupUrl = "https://github.com/settings/tokens",
            ),
            Provider(
                id = "cohere", name = "Cohere",
                baseUrl = "https://api.cohere.ai/compatibility/v1",
                modelsCsv = "command-a-03-2025",
                builtIn = true, signupUrl = "https://dashboard.cohere.com/api-keys",
            ),
            Provider(
                id = "zhipu", name = "Zhipu GLM",
                baseUrl = "https://open.bigmodel.cn/api/paas/v4",
                modelsCsv = "glm-4-flash",
                builtIn = true, signupUrl = "https://open.bigmodel.cn/usercenter/apikeys",
            ),
            Provider(
                id = "siliconflow", name = "SiliconFlow",
                baseUrl = "https://api.siliconflow.cn/v1",
                modelsCsv = "Qwen/Qwen3-8B",
                builtIn = true, signupUrl = "https://cloud.siliconflow.cn/account/ak",
            ),
        )
    }
}
