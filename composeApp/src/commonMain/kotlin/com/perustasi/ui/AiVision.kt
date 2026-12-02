package com.perustasi.ui

import com.perustasi.core.AiParse
import com.perustasi.core.AiTile
import com.perustasi.core.MiniJson
import com.perustasi.core.Rules
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

enum class Engine(val label: String) {
    PHONE("Telefon"),
    GEMINI("Gemini"),
    CLAUDE("Claude"),
    OPENAI("ChatGPT")
}

data class AiSettings(
    val engine: Engine = Engine.PHONE,
    val geminiKey: String = "",
    val geminiModel: String = DEFAULT_GEMINI,
    val claudeKey: String = "",
    val claudeModel: String = DEFAULT_CLAUDE,
    val openaiKey: String = "",
    val openaiModel: String = DEFAULT_OPENAI
) {
    fun keyFor(e: Engine) = when (e) {
        Engine.PHONE -> ""
        Engine.GEMINI -> geminiKey
        Engine.CLAUDE -> claudeKey
        Engine.OPENAI -> openaiKey
    }

    /** Seçili yapay zekanın anahtarı girilmişse true. */
    val aiReady: Boolean get() = engine != Engine.PHONE && keyFor(engine).isNotBlank()

    companion object {
        const val DEFAULT_GEMINI = "gemini-3.8-flash"
        const val DEFAULT_CLAUDE = "claude-sonnet-5-5"
        const val DEFAULT_OPENAI = "gpt-6-astra"
    }
}

object SettingsStore {
    fun loadAi(): AiSettings {
        val d = AiSettings()
        return AiSettings(
            engine = Engine.entries.firstOrNull { it.name == Prefs.get("engine") } ?: Engine.PHONE,
            geminiKey = Prefs.get("gemini_key") ?: "",
            geminiModel = Prefs.get("gemini_model")?.takeIf { it.isNotBlank() } ?: d.geminiModel,
            claudeKey = Prefs.get("claude_key") ?: "",
            claudeModel = Prefs.get("claude_model")?.takeIf { it.isNotBlank() } ?: d.claudeModel,
            openaiKey = Prefs.get("openai_key") ?: "",
            openaiModel = Prefs.get("openai_model")?.takeIf { it.isNotBlank() } ?: d.openaiModel
        )
    }

    fun saveAi(s: AiSettings) {
        Prefs.put("engine", s.engine.name)
        Prefs.put("gemini_key", s.geminiKey.trim())
        Prefs.put("gemini_model", s.geminiModel.trim())
        Prefs.put("claude_key", s.claudeKey.trim())
        Prefs.put("claude_model", s.claudeModel.trim())
        Prefs.put("openai_key", s.openaiKey.trim())
        Prefs.put("openai_model", s.openaiModel.trim())
    }

    fun loadRules(): Rules {
        val d = Rules()
        fun i(k: String, def: Int) = Prefs.get(k)?.toIntOrNull() ?: def
        return Rules(i("joker_penalty", d.jokerPenalty), i("open_points", d.openPoints), i("open_pairs", d.openPairs), i("pair_mult", d.pairMultiplier))
    }

    fun saveRules(r: Rules) {
        Prefs.put("joker_penalty", r.jokerPenalty.toString())
        Prefs.put("open_points", r.openPoints.toString())
        Prefs.put("open_pairs", r.openPairs.toString())
        Prefs.put("pair_mult", r.pairMultiplier.toString())
    }
}

class AiException(msg: String) : Exception(msg)

object AiVision {
    @OptIn(ExperimentalEncodingApi::class)
    suspend fun detect(s: AiSettings, jpeg: ByteArray): List<AiTile> {
        val b64 = Base64.encode(jpeg)
        val key = s.keyFor(s.engine).trim()
        if (key.isEmpty()) throw AiException("${s.engine.label} API anahtarı girilmemiş (Ayarlar).")
        val q = MiniJson::quote
        val prompt = AiParse.PROMPT
        val text: String = when (s.engine) {
            Engine.PHONE -> throw AiException("Yapay zeka seçili değil")
            Engine.GEMINI -> {
                val body = "{\"contents\":[{\"role\":\"user\",\"parts\":[{\"text\":${q(prompt)}}," +
                    "{\"inline_data\":{\"mime_type\":\"image/jpeg\",\"data\":\"$b64\"}}]}]," +
                    "\"generationConfig\":{\"responseMimeType\":\"application/json\"}}"
                val r = httpPost(
                    "https://generativelanguage.googleapis.com/v1beta/models/${s.geminiModel.trim()}:generateContent",
                    mapOf("x-goog-api-key" to key, "Content-Type" to "application/json"), body
                )
                val root = check(r)
                val cands = (root as? Map<*, *>)?.get("candidates") as? List<*>
                val parts = ((cands?.firstOrNull() as? Map<*, *>)?.get("content") as? Map<*, *>)?.get("parts") as? List<*>
                parts?.mapNotNull { (it as? Map<*, *>)?.get("text") as? String }?.joinToString("")
                    ?: throw AiException("Gemini boş cevap döndü")
            }
            Engine.CLAUDE -> {
                val body = "{\"model\":${q(s.claudeModel.trim())},\"max_tokens\":4096,\"messages\":[{\"role\":\"user\",\"content\":[" +
                    "{\"type\":\"image\",\"source\":{\"type\":\"base64\",\"media_type\":\"image/jpeg\",\"data\":\"$b64\"}}," +
                    "{\"type\":\"text\",\"text\":${q(prompt)}}]}]}"
                val r = httpPost(
                    "https://api.anthropic.com/v1/messages",
                    mapOf("x-api-key" to key, "anthropic-version" to "2023-06-01", "Content-Type" to "application/json"), body
                )
                val root = check(r)
                val content = (root as? Map<*, *>)?.get("content") as? List<*>
                content?.mapNotNull { c -> (c as? Map<*, *>)?.takeIf { it["type"] == "text" }?.get("text") as? String }?.joinToString("")
                    ?: throw AiException("Claude boş cevap döndü")
            }
            Engine.OPENAI -> {
                val body = "{\"model\":${q(s.openaiModel.trim())},\"messages\":[{\"role\":\"user\",\"content\":[" +
                    "{\"type\":\"text\",\"text\":${q(prompt)}}," +
                    "{\"type\":\"image_url\",\"image_url\":{\"url\":\"data:image/jpeg;base64,$b64\"}}]}]}"
                val r = httpPost(
                    "https://api.openai.com/v1/chat/completions",
                    mapOf("Authorization" to "Bearer $key", "Content-Type" to "application/json"), body
                )
                val root = check(r)
                val choices = (root as? Map<*, *>)?.get("choices") as? List<*>
                ((choices?.firstOrNull() as? Map<*, *>)?.get("message") as? Map<*, *>)?.get("content") as? String
                    ?: throw AiException("ChatGPT boş cevap döndü")
            }
        }
        return try {
            AiParse.parseTiles(text)
        } catch (e: Exception) {
            throw AiException("Cevap okunamadı: ${e.message}")
        }
    }

    private fun check(r: HttpResult): Any? {
        val root = try { MiniJson.parse(r.body) } catch (e: Exception) { null }
        if (r.code !in 200..299) {
            val err = (root as? Map<*, *>)?.get("error")
            val msg = (err as? Map<*, *>)?.get("message") as? String ?: (err as? String) ?: r.body.take(200)
            throw AiException("HTTP ${r.code}: $msg")
        }
        return root ?: throw AiException("Geçersiz cevap")
    }
}
