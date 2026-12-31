package com.example.data.security

import java.io.File

/**
 * Security guards against Zip Slip, Zip Bombs, and malicious embedded scripts in e-books.
 * Mirrors Rust `security-core` invariants.
 */
object ArchiveSanitizer {
  const val MAX_SINGLE_ENTRY_BYTES = 20L * 1024L * 1024L // 20 MB
  const val MAX_TOTAL_UNCOMPRESSED_BYTES = 120L * 1024L * 1024L // 120 MB
  const val MAX_ENTRY_COUNT = 4_000

  fun safeDestination(sandboxRoot: File, entryName: String): File {
    require(!entryName.contains('\u0000')) { "Null byte rejected in archive path" }
    require(!entryName.startsWith("/") && !entryName.startsWith("\\")) {
      "Absolute path rejected: $entryName"
    }
    val rootCanonical = sandboxRoot.canonicalFile
    val target = File(rootCanonical, entryName).canonicalFile
    val rootPath = rootCanonical.path + File.separator
    require(target.path.startsWith(rootPath) || target == rootCanonical) {
      "Zip Slip path traversal rejected: $entryName"
    }
    return target
  }

  private val scriptTagRegex = Regex("(?is)<script\\b[^>]*>.*?</script>|<script\\b[^>]*/>")
  private val iframeTagRegex = Regex("(?is)<iframe\\b[^>]*>.*?</iframe>|<iframe\\b[^>]*/>")
  private val objectTagRegex = Regex("(?is)<(object|embed)\\b[^>]*>.*?</\\1>|<(object|embed)\\b[^>]*/>")
  private val metaBaseTagRegex = Regex("(?is)<(meta|base)\\b[^>]*>")
  private val eventHandlerRegex = Regex("(?i)\\s+on[a-z0-9_-]+\\s*=\\s*(\"[^\"]*\"|'[^']*'|[^\\s>]+)")
  private val unsafeUrlRegex = Regex(
    "(?i)\\b(href|src|action|formaction)\\s*=\\s*(?:\"\\s*(?:javascript|vbscript|data:text/html):[^\"]*\"|'\\s*(?:javascript|vbscript|data:text/html):[^']*'|\\s*(?:javascript|vbscript|data:text/html):[^\\s>]+)"
  )
  private val styleTagRegex = Regex("(?is)<style\\b[^>]*>.*?</style>")
  private val headTagRegex = Regex("(?is)<head\\b[^>]*>.*?</head>")
  private val xmlDeclRegex = Regex("(?is)<\\?xml[^>]*\\?>")
  private val htmlTagStripRegex = Regex("(?is)<[^>]+>")
  private val whitespaceRegex = Regex("[ \\t\\x0B\\f\\r]+")
  private val newlineCollapseRegex = Regex("\\n{3,}")

  /** Strips active scripts, embedded frames, event handlers, and unsafe URIs before WebView rendering. */
  fun sanitizeHtml(raw: String): String {
    var s = raw
      .replace(xmlDeclRegex, "")
      .replace(headTagRegex, "")
      .replace(scriptTagRegex, "")
      .replace(iframeTagRegex, "")
      .replace(objectTagRegex, "")
      .replace(metaBaseTagRegex, "")
      .replace(styleTagRegex, "")
      .replace(eventHandlerRegex, "")
      .replace(unsafeUrlRegex, "$1=\"#\"")

    val bodyMatch = Regex("(?is)<body[^>]*>(.*)</body>").find(s)
    if (bodyMatch != null) {
      s = bodyMatch.groupValues[1]
    }
    return s.trim()
  }

  /** Converts HTML/XHTML fragment into clean plain text for search, TTS, and RAG indexing. */
  fun htmlToPlainText(raw: String): String {
    val prepared = sanitizeHtml(raw)
      .replace(Regex("(?i)</(p|div|h[1-6]|li|blockquote|br|tr)>"), "\n")
      .replace(Regex("(?i)<br\\s*/?>"), "\n")
    val stripped = prepared.replace(htmlTagStripRegex, "")
    return decodeBasicEntities(stripped)
      .replace(whitespaceRegex, " ")
      .replace(Regex(" *\\n *"), "\n")
      .replace(newlineCollapseRegex, "\n\n")
      .trim()
  }

  fun escapeHtml(text: String): String =
    text
      .replace("&", "&amp;")
      .replace("<", "&lt;")
      .replace(">", "&gt;")
      .replace("\"", "&quot;")

  private fun decodeBasicEntities(text: String): String =
    text
      .replace("&nbsp;", " ")
      .replace("&amp;", "&")
      .replace("&lt;", "<")
      .replace("&gt;", ">")
      .replace("&quot;", "\"")
      .replace("&#39;", "'")
      .replace("&apos;", "'")
      .replace("&#160;", " ")
      .replace("&mdash;", "—")
      .replace("&ndash;", "–")
      .replace("&hellip;", "…")
      .replace("&ldquo;", "“")
      .replace("&rdquo;", "”")
      .replace("&lsquo;", "‘")
      .replace("&rsquo;", "’")
}
