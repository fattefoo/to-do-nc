package de.todonc.ui.screen

import android.annotation.SuppressLint
import android.content.Context
import android.print.PrintManager
import android.text.TextUtils
import android.webkit.WebView
import android.webkit.WebViewClient
import de.todonc.domain.model.Task
import de.todonc.domain.model.TaskList

object ListPrinter {
    @SuppressLint("SetJavaScriptEnabled")
    fun print(context: Context, list: TaskList?, tasks: List<Task>) {
        val title = list?.name ?: "Aufgaben"
        val rows = tasks.joinToString("") { task ->
            val status = if (task.isCompleted) "✓" else "☐"
            val due = task.due?.toString().orEmpty()
            "<tr><td>$status</td><td>${TextUtils.htmlEncode(task.title)}</td><td>${TextUtils.htmlEncode(due)}</td></tr>"
        }
        val html = """
            <!doctype html><html><head><meta charset="utf-8">
            <style>
            body { font-family: sans-serif; color: #111; }
            h1 { font-size: 20px; } table { width: 100%; border-collapse: collapse; }
            td, th { border-bottom: 1px solid #ccc; padding: 8px 4px; text-align: left; }
            </style></head><body>
            <h1>${TextUtils.htmlEncode(title)}</h1>
            <table><thead><tr><th></th><th>Aufgabe</th><th>Fälligkeit</th></tr></thead>
            <tbody>$rows</tbody></table></body></html>
        """.trimIndent()
        val webView = WebView(context)
        webView.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView, url: String?) {
                val manager = context.getSystemService(Context.PRINT_SERVICE) as? PrintManager ?: return
                manager.print(title, view.createPrintDocumentAdapter(title), null)
            }
        }
        webView.loadDataWithBaseURL(null, html, "text/html", "UTF-8", null)
    }
}
