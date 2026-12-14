package com.omnihealth.app

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.clip
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL

/** Small optional OpenAI-compatible /models picker; the editable model field remains the source of truth. */
@Composable
internal fun AiModelListPicker(
    base: String,
    apiKey: String,
    onSelect: (String) -> Unit,
    enabled: Boolean
) {
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    var models by remember { mutableStateOf(emptyList<String>()) }
    var expanded by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
        FormButton(secondary=true,
            enabled = enabled && !loading,
            onClick = {
                val root = base.trim().trimEnd('/')
                val normalized = if (runCatching { URI(root).path.isNullOrEmpty() }.getOrDefault(false)) "$root/v1" else root
                val endpoint = runCatching { baseAddress(normalized) }.getOrNull()
                if (endpoint == null) {
                    error = "请先填写有效的 API 基础地址"
                } else {
                    expanded = false
                    models = emptyList()
                    loading = true
                    error = ""
                    scope.launch {
                        try {
                            val result = withContext(Dispatchers.IO) { fetchOpenAiModels(endpoint, apiKey) }
                            models = result
                            if (result.isEmpty()) error = "服务未返回可用模型，仍可手动填写"
                            else expanded = true
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (e: Exception) {
                            error = when (e) {
                                is AiIssue -> e.hint
                                else -> aiHint(e)
                            } + "；仍可手动填写"
                        } finally {
                            loading = false
                        }
                    }
                }
            }
        ) { Text(if (loading) "正在获取…" else "获取可用模型") }

        if (models.isNotEmpty()) {
            FormLink(onClick = { expanded = !expanded }, enabled = enabled && !loading) {
                Text(if(expanded) "收起" else "选择模型")
            }
        }
    }
    if(expanded && models.isNotEmpty()) {
        val c=MaterialTheme.colorScheme
        LazyColumn(Modifier.fillMaxWidth().heightIn(max=224.dp).clip(continuousShape(18.dp))
            .background(if(LocalMi.current) c.onSurface.copy(.055f) else c.surfaceContainerHigh)) {
            items(models,key={it}) { model ->
                Text(model,Modifier.fillMaxWidth().clickable(enabled=enabled && !loading) {
                    onSelect(model)
                    expanded=false
                }.padding(horizontal=16.dp,vertical=14.dp),color=c.primary)
            }
        }
    }
    if (error.isNotBlank()) Text(error, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)

}

internal fun fetchOpenAiModels(base: String, apiKey: String): List<String> {
    val connection = (URL(base.trimEnd('/') + "/models").openConnection() as HttpURLConnection).apply {
        instanceFollowRedirects = false
        requestMethod = "GET"
        connectTimeout = 10_000
        readTimeout = 15_000
        setRequestProperty("Accept", "application/json")
        if (apiKey.isNotBlank()) setRequestProperty("Authorization", "Bearer ${apiKey.trim()}")
    }
    try {
        val status = connection.responseCode
        if (status !in 200..299) {
            throw AiIssue(when (status) {
                401, 403 -> "获取模型失败：密钥无效或无权查看模型"
                404 -> "获取模型失败：服务未提供兼容的 /models 接口"
                else -> "获取模型失败（HTTP $status），请检查地址和服务设置"
            })
        }
        val data = readAiResponse(connection.inputStream, 2 * 1024 * 1024).optJSONArray("data")
            ?: throw AiIssue("服务返回格式不兼容")
        return buildSet {
            for (index in 0 until data.length()) {
                val id = (data.optJSONObject(index)?.opt("id") as? String)?.trim() ?: continue
                if (id.isNotEmpty() && id.none { it.isISOControl() }) add(id)
            }
        }.toList()
    } finally {
        connection.disconnect()
    }
}
