package com.netpulse.router.data.ai

import com.netpulse.router.data.server.RouterToolExecutor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

data class AgentReply(
    val text: String,
    val toolsCalled: List<String>
)

/**
 * Built-in Gemini AI assistant using official Gemini REST generateContent with
 * native Function Calling wired directly to [RouterToolExecutor].
 * Allows users to say "النت بطيء شوف المشكلة وسرعه" in Egyptian Arabic and have
 * the AI inspect DSL/WiFi/DNS/devices and execute fixes automatically.
 */
class GeminiRouterAgent(
    private val toolExecutor: RouterToolExecutor
) {
    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .build()

    private val json = Json { ignoreUnknownKeys = true }

    private val systemInstruction = """
        أنت مهندس شبكات ذكي مدمج داخل تطبيق NetPulse Router للتحكم في الراوتر (خصوصاً WE Huawei HG531 V1 والراوترات القديمة والجديدة).
        تكلم مع المستخدم باللهجة المصرية البسيطة والواضحة وباحترافية.
        عندك أدوات حقيقية (Tools) تقدر تنفذها فوراً على الراوتر:
        - فحص الحالة والـ TLS
        - قراءة بيانات خط الـ DSL (SNR, Attenuation, CRC, Sync Speed)
        - عمل فحص شامل للسرعة وDNS وقنوات الواي فاي
        - تسريع وتظبيط الراوتر تلقائياً
        - تعديل الواي فاي والـ DNS وQoS وحظر الأجهزة وتغيير باسورد الأدمن وإعادة التشغيل.
        لما المستخدم يشتكي من بطء النت: استخدم الأدوات لفحص الراوتر والـ DSL والواي فاي والأجهزة الأول، وبعدين اشرح له السبب الحقيقي بوضوح واقترح أو نفّذ التحسينات الآمنة.
        قبل إعادة تشغيل الراوتر (reboot) أو تغيير باسورد الأدمن، استأذن لو المستخدم مطلبش كده صراحةً.
    """.trimIndent()

    suspend fun chat(
        apiKey: String,
        model: String,
        userPrompt: String
    ): AgentReply = withContext(Dispatchers.IO) {
        if (apiKey.isBlank()) {
            // Smart offline assistant fallback using real local tools!
            return@withContext runLocalSmartAssistant(userPrompt)
        }

        val toolsCalled = mutableListOf<String>()
        val contents = mutableListOf<JsonObject>(
            buildJsonObject {
                put("role", "user")
                putJsonArray("parts") {
                    add(buildJsonObject { put("text", userPrompt) })
                }
            }
        )

        val functionDeclarations = buildJsonArray {
            for (t in toolExecutor.toolDefinitions()) {
                add(buildJsonObject {
                    put("name", t.name)
                    put("description", t.description)
                    put("parameters", t.parametersSchema)
                })
            }
        }

        val endpoint = "https://generativelanguage.googleapis.com/v1beta/models/${model.ifBlank { "gemini-2.5-flash" }}:generateContent?key=$apiKey"

        try {
            repeat(5) {
                val requestJson = buildJsonObject {
                    putJsonObject("systemInstruction") {
                        putJsonArray("parts") {
                            add(buildJsonObject { put("text", systemInstruction) })
                        }
                    }
                    put("contents", JsonArray(contents))
                    putJsonArray("tools") {
                        add(buildJsonObject { put("functionDeclarations", functionDeclarations) })
                    }
                }.toString()

                val req = Request.Builder()
                    .url(endpoint)
                    .post(requestJson.toRequestBody("application/json; charset=utf-8".toMediaType()))
                    .build()

                val body = client.newCall(req).execute().use { resp ->
                    val b = resp.body?.string() ?: ""
                    if (!resp.isSuccessful) {
                        return@withContext AgentReply(
                            text = "خطأ من Gemini API (${resp.code}):\n${b.take(300)}\nتأكد من صحة الـ API Key أو جرب بدون مفتاح باستخدام المساعد المحلي الذكي.",
                            toolsCalled = toolsCalled
                        )
                    }
                    b
                }

                val root = json.parseToJsonElement(body).jsonObject
                val candidate = root["candidates"]?.jsonArray?.firstOrNull()?.jsonObject
                    ?: return@withContext AgentReply("مفيش رد من Gemini حالياً.", toolsCalled)
                val modelContent = candidate["content"]?.jsonObject
                    ?: return@withContext AgentReply("رد فارغ من النموذج.", toolsCalled)
                val parts = modelContent["parts"]?.jsonArray ?: return@withContext AgentReply("رد فارغ.", toolsCalled)

                val functionCallParts = parts.mapNotNull { it.jsonObject["functionCall"]?.jsonObject }
                if (functionCallParts.isEmpty()) {
                    val replyText = parts.mapNotNull { it.jsonObject["text"]?.jsonPrimitive?.content }.joinToString("\n")
                    return@withContext AgentReply(replyText.ifBlank { "تم تنفيذ الطلب." }, toolsCalled)
                }

                // Append model's tool call turn
                contents.add(modelContent)

                // Execute each requested tool and return structured responses
                val responseParts = buildJsonArray {
                    for (fc in functionCallParts) {
                        val fnName = fc["name"]?.jsonPrimitive?.content ?: continue
                        val fnArgs = fc["args"]?.jsonObject ?: JsonObject(emptyMap())
                        toolsCalled.add(fnName)
                        val toolResult = toolExecutor.execute(fnName, fnArgs)
                        add(buildJsonObject {
                            putJsonObject("functionResponse") {
                                put("name", fnName)
                                putJsonObject("response") {
                                    put("result", toolResult)
                                }
                            }
                        })
                    }
                }
                contents.add(buildJsonObject {
                    put("role", "user")
                    put("parts", responseParts)
                })
            }
            AgentReply("نفذت الأدوات المطلوبة! شوف النتيجة في لوحة التحكم.", toolsCalled)
        } catch (e: Throwable) {
            AgentReply("تعذر الاتصال بـ Gemini: ${e.message}", toolsCalled)
        }
    }

    /**
     * Works even before the user pastes a Gemini API key: parses Arabic/English intent
     * and invokes real local router tools directly!
     */
    private suspend fun runLocalSmartAssistant(prompt: String): AgentReply {
        val lower = prompt.lowercase()
        val tools = mutableListOf<String>()
        return when {
            lower.contains("سرع") || lower.contains("optimize") || lower.contains("تسريع") || lower.contains("ظبط") -> {
                tools.add("router_auto_optimize")
                val res = toolExecutor.execute("router_auto_optimize", JsonObject(emptyMap()))
                AgentReply("تم تشغيل التسريع الذكي المحلي بدون الحاجة لمفتاح API!\n\n$res\n\n💡 للمحادثة الحرة مع Gemini أضف الـ API Key بالأعلى.", tools)
            }
            lower.contains("بطي") || lower.contains("فحص") || lower.contains("شيك") || lower.contains("diagnos") || lower.contains("slow") -> {
                tools.add("router_diagnose_speed")
                tools.add("router_get_dsl_stats")
                val diag = toolExecutor.execute("router_diagnose_speed", JsonObject(emptyMap()))
                val dsl = toolExecutor.execute("router_get_dsl_stats", JsonObject(emptyMap()))
                AgentReply("شيكت لك على الراوتر والـ DSL!\n\n📊 تقرير السرعة:\n$diag\n\n📡 حالة الخط:\n$dsl", tools)
            }
            lower.contains("جهاز") || lower.contains("أجهز") || lower.contains("متصل") || lower.contains("device") -> {
                tools.add("router_list_devices")
                val res = toolExecutor.execute("router_list_devices", JsonObject(emptyMap()))
                AgentReply("دي الأجهزة المتصلة حالياً على الراوتر:\n$res", tools)
            }
            lower.contains("ريستارت") || lower.contains("اعادة") || lower.contains("إعادة") || lower.contains("reboot") -> {
                AgentReply("تحب فعلاً أعمل إعادة تشغيل للراوتر؟ تقدر تضغط زر «إعادة تشغيل» من تبويب النظام أو تضيف Gemini API Key لتأكيد الأوامر بالمحادثة.", tools)
            }
            else -> {
                tools.add("router_get_status")
                val st = toolExecutor.execute("router_get_status", JsonObject(emptyMap()))
                AgentReply(
                    "أنا المساعد المحلي جاهز! جرب تقول لي:\n• «النت بطيء شيك على الراوتر»\n• «سرّع وظبّط الواي فاي»\n• «وريني الأجهزة المتصلة»\n\nأو أضف مفتاح Gemini API Key لتفعيل الذكاء الكامل.\n\nحالة الراوتر الحالية:\n$st",
                    tools
                )
            }
        }
    }
}
