package com.kyrox.agent.ai

import okhttp3.OkHttpClient
import okhttp3.Request
import org.jsoup.Jsoup
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

data class SearchResult(val title:String,val url:String,val snippet:String)

class WebSearchClient {
    private val http=OkHttpClient.Builder()
        .connectTimeout(15,TimeUnit.SECONDS)
        .readTimeout(20,TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    fun search(query:String,limit:Int=6):String {
        require(query.isNotBlank()) { "Search query is empty" }
        require(query.length<=500) { "Search query is too long" }
        val encoded=URLEncoder.encode(query,"UTF-8")
        val request=Request.Builder()
            .url("https://html.duckduckgo.com/html/?q=$encoded")
            .header("User-Agent","Mozilla/5.0 (Linux; Android 12) AppleWebKit/537.36 Chrome/120 Mobile Safari/537.36")
            .header("Accept-Language","en-US,en;q=0.9")
            .get().build()
        http.newCall(request).execute().use { response ->
            if(!response.isSuccessful) throw IllegalStateException("Web search failed: HTTP ${response.code}")
            val html=response.body?.string().orEmpty()
            val doc=Jsoup.parse(html)
            val results=doc.select(".result").mapNotNull { node ->
                val anchor=node.selectFirst("a.result__a") ?: return@mapNotNull null
                val title=anchor.text().trim()
                val url=anchor.absUrl("href").ifBlank { anchor.attr("href") }
                val snippet=node.selectFirst(".result__snippet")?.text()?.trim().orEmpty()
                if(title.isBlank() || url.isBlank()) null else SearchResult(title,url,snippet)
            }.distinctBy { it.url }.take(limit.coerceIn(1,10))
            if(results.isEmpty()) return "No search results found. The search provider may have blocked this request."
            return buildString {
                appendLine("Web results for: $query")
                results.forEachIndexed { i,r ->
                    appendLine("${i+1}. ${r.title}")
                    appendLine(r.url)
                    if(r.snippet.isNotBlank()) appendLine(r.snippet)
                    appendLine()
                }
                append("Use the URLs as sources and do not invent details not present in the results.")
            }
        }
    }
}
