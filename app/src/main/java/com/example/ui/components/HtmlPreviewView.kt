package com.example.ui.components

import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.util.HtmlMarkdownConverter

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun HtmlPreviewView(
    noteId: String,
    htmlContent: String,
    title: String,
    onContentChanged: (String) -> Unit,
    onWikiLinkClicked: (String) -> Unit,
    modifier: Modifier = Modifier,
    initialScrollRatio: Float = 0f,
    onScrollRatioChanged: (Float) -> Unit = {},
    targetHeaderToScroll: String? = null,
    searchQuery: String = "",
    searchMatchIndex: Int = 0,
    forceReloadKey: Int = 0,
    onCodeCopied: () -> Unit = {},
    isDarkTheme: Boolean = isSystemInDarkTheme()
) {
    val context = LocalContext.current
    val currentOnContentChanged by rememberUpdatedState(onContentChanged)
    val currentOnWikiLinkClicked by rememberUpdatedState(onWikiLinkClicked)
    val currentOnScrollRatioChanged by rememberUpdatedState(onScrollRatioChanged)
    val currentOnCodeCopied by rememberUpdatedState(onCodeCopied)
    val primaryColor = MaterialTheme.colorScheme.primary
    val primaryHex = String.format("#%06X", 0xFFFFFF and primaryColor.toArgb())
    val bgHex = if (isDarkTheme) "#0f172a" else "#ffffff"
    val textHex = if (isDarkTheme) "#f1f5f9" else "#1e293b"
    val secondaryTextHex = if (isDarkTheme) "#94a3b8" else "#64748b"
    val cardBgHex = if (isDarkTheme) "#1e293b" else "#f8f9fa"
    val borderHex = if (isDarkTheme) "#334155" else "#e2e8f0"

    val rawBody = remember(htmlContent, title) {
        val extracted = HtmlMarkdownConverter.extractBodyHtml(htmlContent)
        when {
            extracted.isBlank() -> ""
            HtmlMarkdownConverter.isHtml(extracted) -> extracted
            else -> HtmlMarkdownConverter.markdownToHtml(extracted, title)
        }
    }

    val renderedHtml = remember(rawBody, title, isDarkTheme, initialScrollRatio) {
        buildFullStyledHtml(
            bodyContent = rawBody,
            title = title,
            bgHex = bgHex,
            textHex = textHex,
            primaryHex = primaryHex,
            secondaryTextHex = secondaryTextHex,
            cardBgHex = cardBgHex,
            borderHex = borderHex,
            initialScrollRatio = initialScrollRatio
        )
    }

    var lastLoadedNoteId by remember { mutableStateOf(noteId) }
    var lastLoadedForceKey by remember { mutableStateOf(forceReloadKey) }

    if (htmlContent.isBlank() && rawBody.isBlank()) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "Nota vacía.\nEscribe directamente aquí en modo vista previa o toca \"Modo Markdown\" en la barra superior.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
            )
        }
    } else {
        AndroidView(
            modifier = modifier.fillMaxSize(),
            factory = { ctx ->
                WebView(ctx).apply {
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                    setBackgroundColor(if (isDarkTheme) 0xFF0F172A.toInt() else 0xFFFFFFFF.toInt())
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.loadWithOverviewMode = true
                    settings.useWideViewPort = true

                    addJavascriptInterface(object {
                        @JavascriptInterface
                        fun onContentChanged(updatedBody: String) {
                            post {
                                currentOnContentChanged(updatedBody)
                            }
                        }

                        @JavascriptInterface
                        fun onWikiLink(targetTitle: String) {
                            post {
                                currentOnWikiLinkClicked(targetTitle)
                            }
                        }

                        @JavascriptInterface
                        fun onScrollRatioChanged(ratio: Float) {
                            post {
                                currentOnScrollRatioChanged(ratio)
                            }
                        }

                        @JavascriptInterface
                        fun onCopyCode(codeText: String) {
                            post {
                                val clipboard = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                clipboard?.setPrimaryClip(ClipData.newPlainText("Código", codeText))
                                currentOnCodeCopied()
                            }
                        }
                    }, "AndroidBridge")

                    webViewClient = object : WebViewClient() {
                        override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                            val url = request?.url?.toString() ?: return false
                            if (url.startsWith("wikilink:")) {
                                val targetTitle = Uri.decode(url.removePrefix("wikilink:"))
                                currentOnWikiLinkClicked(targetTitle)
                                return true
                            }
                            if (url == "#!" || url.startsWith("javascript:")) {
                                return true
                            }
                            // Open external links in default browser
                            return try {
                                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
                                context.startActivity(intent)
                                true
                            } catch (e: Exception) {
                                false
                            }
                        }
                    }
                    loadDataWithBaseURL("http://localhost/", renderedHtml, "text/html", "UTF-8", null)
                }
            },
            update = { webView ->
                if (!targetHeaderToScroll.isNullOrBlank()) {
                    val safeHeader = targetHeaderToScroll.replace("'", "\\'")
                    webView.evaluateJavascript("if (window.scrollToHeader) window.scrollToHeader('$safeHeader');", null)
                }
                val safeSearch = searchQuery
                    .replace("\\", "\\\\")
                    .replace("'", "\\'")
                    .replace("\n", "")
                webView.evaluateJavascript("if (window.scrollToSearchMatch) window.scrollToSearchMatch('$safeSearch', $searchMatchIndex);", null)
                // Only reload WebView when a different note is opened or forceReloadKey changed (e.g. switching back from Markdown mode)
                // NEVER reload while the user is typing inside the active preview editor!
                if (noteId != lastLoadedNoteId || forceReloadKey != lastLoadedForceKey) {
                    lastLoadedNoteId = noteId
                    lastLoadedForceKey = forceReloadKey
                    webView.loadDataWithBaseURL("http://localhost/", renderedHtml, "text/html", "UTF-8", null)
                }
            }
        )
    }
}

private fun buildFullStyledHtml(
    bodyContent: String,
    title: String,
    bgHex: String,
    textHex: String,
    primaryHex: String,
    secondaryTextHex: String,
    cardBgHex: String,
    borderHex: String,
    initialScrollRatio: Float
): String {
    return """
<!DOCTYPE html>
<html lang="es">
<head>
<meta charset="UTF-8">
<meta name="viewport" content="width=device-width, initial-scale=1.0, user-scalable=yes">
<title>${title.replace("<", "&lt;").replace(">", "&gt;")}</title>
<style>
  * {
    box-sizing: border-box;
    -webkit-tap-highlight-color: transparent;
  }
  html, body {
    margin: 0;
    padding: 0;
    background-color: $bgHex;
    color: $textHex;
    font-family: system-ui, -apple-system, BlinkMacSystemFont, 'Segoe UI', Roboto, Helvetica, Arial, sans-serif;
    font-size: 16px;
    line-height: 1.6;
    min-height: 100%;
  }
  #note-editor-contenteditable {
    min-height: 90vh;
    padding: 16px 20px 120px;
    outline: none;
    word-wrap: break-word;
  }
  #note-editor-contenteditable:empty:before {
    content: "Escribe tu nota o ingresa '/' para comandos...";
    color: $secondaryTextHex;
    opacity: 0.6;
    pointer-events: none;
    display: block;
  }
  h1, h2, h3, h4, h5, h6 {
    color: $primaryHex;
    font-weight: 700;
    margin-top: 1.2em;
    margin-bottom: 0.4em;
    line-height: 1.3;
  }
  h1 { font-size: 1.75rem; border-bottom: 1px solid $borderHex; padding-bottom: 6px; }
  h2 { font-size: 1.45rem; }
  h3 { font-size: 1.25rem; }
  h4 { font-size: 1.1rem; }
  p { margin: 0 0 1em; }
  a {
    color: $primaryHex;
    text-decoration: underline;
  }
  a.internal-link {
    color: $primaryHex;
    background-color: rgba(99, 102, 241, 0.15);
    border-radius: 4px;
    padding: 1px 6px;
    text-decoration: none;
    font-weight: 600;
  }
  a.internal-link:active {
    background-color: rgba(99, 102, 241, 0.3);
  }
  ul, ol {
    padding-left: 24px;
    margin: 0 0 1em;
  }
  li {
    margin-bottom: 6px;
  }
  input[type="checkbox"] {
    width: 20px;
    height: 20px;
    margin-right: 8px;
    vertical-align: middle;
    cursor: pointer;
    accent-color: $primaryHex;
  }
  blockquote {
    margin: 1em 0;
    padding: 10px 16px;
    background-color: $cardBgHex;
    border-left: 4px solid $primaryHex;
    border-radius: 0 8px 8px 0;
    color: $secondaryTextHex;
    font-style: italic;
  }
  pre {
    position: relative;
    background-color: $cardBgHex;
    border: 1px solid $borderHex;
    border-radius: 8px;
    padding: 38px 14px 12px 14px;
    margin: 1em 0;
    overflow-x: auto;
    font-family: 'Courier New', Courier, monospace;
    font-size: 0.9rem;
    line-height: 1.4;
  }
  code {
    background-color: $cardBgHex;
    border: 1px solid $borderHex;
    border-radius: 4px;
    padding: 2px 6px;
    font-family: 'Courier New', Courier, monospace;
    font-size: 0.9em;
  }
  pre code {
    display: block;
    overflow-x: auto;
    white-space: pre;
    background: transparent;
    border: none;
    padding: 0;
  }
  .copy-code-btn {
    position: absolute;
    top: 6px;
    right: 8px;
    z-index: 2;
    background-color: $bgHex;
    color: $primaryHex;
    border: 1px solid $borderHex;
    border-radius: 6px;
    padding: 4px 10px;
    font-family: system-ui, -apple-system, BlinkMacSystemFont, 'Segoe UI', Roboto, sans-serif;
    font-size: 12px;
    font-weight: 600;
    line-height: 1.2;
    cursor: pointer;
    user-select: none;
    -webkit-user-select: none;
    transition: background-color 0.15s ease, color 0.15s ease, border-color 0.15s ease;
  }
  .copy-code-btn:active {
    opacity: 0.8;
  }
  .copy-code-btn.copied {
    background-color: $primaryHex;
    color: #ffffff;
    border-color: $primaryHex;
  }
  table {
    width: 100%;
    border-collapse: collapse;
    margin: 1em 0;
    font-size: 0.95rem;
  }
  th, td {
    border: 1px solid $borderHex;
    padding: 8px 12px;
    text-align: left;
  }
  th {
    background-color: $cardBgHex;
    font-weight: 600;
    color: $primaryHex;
  }
  hr {
    border: none;
    height: 1px;
    background-color: $borderHex;
    margin: 1.5em 0;
  }
  img {
    max-width: 100%;
    height: auto;
    border-radius: 8px;
  }

  /* Slash Command Popup Menu */
  .slash-menu {
    position: fixed;
    z-index: 99999;
    background-color: $cardBgHex;
    border: 1px solid $borderHex;
    border-radius: 12px;
    box-shadow: 0 10px 30px rgba(0,0,0,0.35);
    width: 250px;
    max-height: 280px;
    overflow-y: auto;
    display: none;
    padding: 6px;
    font-size: 14px;
  }
  .slash-item {
    padding: 10px 12px;
    border-radius: 8px;
    cursor: pointer;
    display: flex;
    align-items: center;
    gap: 12px;
    color: $textHex;
    user-select: none;
  }
  .slash-item:hover, .slash-item.selected {
    background-color: rgba(99, 102, 241, 0.2);
    color: $primaryHex;
  }
  .slash-icon {
    font-weight: bold;
    font-size: 13px;
    width: 28px;
    height: 28px;
    border-radius: 6px;
    background-color: rgba(99, 102, 241, 0.15);
    color: $primaryHex;
    display: flex;
    align-items: center;
    justify-content: center;
    flex-shrink: 0;
  }
</style>
</head>
<body>
<div id="note-editor-contenteditable" contenteditable="true" role="textbox" aria-multiline="true">$bodyContent</div>

<div id="slash-menu" class="slash-menu">
  <div class="slash-item" data-cmd="h1"><span class="slash-icon">H1</span>Encabezado 1</div>
  <div class="slash-item" data-cmd="h2"><span class="slash-icon">H2</span>Encabezado 2</div>
  <div class="slash-item" data-cmd="h3"><span class="slash-icon">H3</span>Encabezado 3</div>
  <div class="slash-item" data-cmd="ul"><span class="slash-icon">•</span>Lista con viñetas</div>
  <div class="slash-item" data-cmd="ol"><span class="slash-icon">1.</span>Lista numerada</div>
  <div class="slash-item" data-cmd="todo"><span class="slash-icon">☑</span>Casilla de verificación</div>
  <div class="slash-item" data-cmd="quote"><span class="slash-icon">“</span>Cita</div>
  <div class="slash-item" data-cmd="code"><span class="slash-icon">&lt;/&gt;</span>Bloque de código</div>
  <div class="slash-item" data-cmd="table"><span class="slash-icon">⊞</span>Tabla</div>
  <div class="slash-item" data-cmd="hr"><span class="slash-icon">—</span>Línea divisoria</div>
  <div class="slash-item" data-cmd="link"><span class="slash-icon">🔗</span>Enlace Web</div>
  <div class="slash-item" data-cmd="wikilink"><span class="slash-icon">[[ ]]</span>Enlace Interno (WikiLink)</div>
</div>

<script>
  (function() {
    var editor = document.getElementById('note-editor-contenteditable');
    var slashMenu = document.getElementById('slash-menu');
    var debounceTimer = null;

    window.scrollToHeader = function(headerText) {
      if (!headerText) return;
      var headers = editor.querySelectorAll('h1, h2, h3, h4, h5, h6');
      var cleanTarget = headerText.toLowerCase().trim();
      for (var i = 0; i < headers.length; i++) {
        var text = headers[i].innerText.toLowerCase();
        if (text.indexOf(cleanTarget) !== -1 || cleanTarget.indexOf(text) !== -1) {
          headers[i].scrollIntoView({ behavior: 'smooth', block: 'start' });
          break;
        }
      }
    };

    var lastSearchQuery = '';
    var lastSearchIdx = -1;
    window.scrollToSearchMatch = function(query, matchIndex) {
      if (!query) {
        lastSearchQuery = '';
        lastSearchIdx = -1;
        return;
      }
      if (query === lastSearchQuery && matchIndex === lastSearchIdx) return;
      lastSearchQuery = query;
      lastSearchIdx = matchIndex;
      try {
        var walker = document.createTreeWalker(editor, NodeFilter.SHOW_TEXT, null, false);
        var qLower = query.toLowerCase();
        var count = 0;
        var node;
        while ((node = walker.nextNode())) {
          var text = node.nodeValue || '';
          var lower = text.toLowerCase();
          var pos = 0;
          while ((pos = lower.indexOf(qLower, pos)) !== -1) {
            if (count === matchIndex) {
              var range = document.createRange();
              range.setStart(node, pos);
              range.setEnd(node, pos + query.length);
              var sel = window.getSelection();
              sel.removeAllRanges();
              sel.addRange(range);
              var el = node.parentElement;
              if (el) el.scrollIntoView({ behavior: 'smooth', block: 'center' });
              return;
            }
            count++;
            pos += qLower.length;
          }
        }
      } catch (e) {}
    };

    function notifyContentChanged() {
      if (window.AndroidBridge && window.AndroidBridge.onContentChanged) {
        var clone = editor.cloneNode(true);
        var btns = clone.querySelectorAll('.copy-code-btn');
        for (var i = 0; i < btns.length; i++) {
          btns[i].remove();
        }
        window.AndroidBridge.onContentChanged(clone.innerHTML);
      }
    }

    function extractCodeText(pre) {
      var preClone = pre.cloneNode(true);
      var btns = preClone.querySelectorAll('.copy-code-btn');
      for (var i = 0; i < btns.length; i++) {
        btns[i].remove();
      }
      var brs = preClone.querySelectorAll('br');
      for (var j = 0; j < brs.length; j++) {
        brs[j].parentNode.replaceChild(document.createTextNode('\n'), brs[j]);
      }
      var codeEl = preClone.querySelector('code');
      var text = codeEl ? codeEl.textContent : preClone.textContent;
      return (text || '').replace(/\n$/, '');
    }

    function setupCodeBlockCopyButtons() {
      var preBlocks = editor.querySelectorAll('pre');
      for (var i = 0; i < preBlocks.length; i++) {
        var pre = preBlocks[i];
        if (pre.querySelector('.copy-code-btn')) continue;

        var btn = document.createElement('button');
        btn.type = 'button';
        btn.className = 'copy-code-btn';
        btn.setAttribute('contenteditable', 'false');
        btn.setAttribute('aria-label', 'Copiar código');
        btn.textContent = 'Copiar';

        btn.addEventListener('mousedown', function(e) {
          e.preventDefault();
          e.stopPropagation();
        });
        btn.addEventListener('touchstart', function(e) {
          e.stopPropagation();
        }, { passive: true });
        btn.addEventListener('click', function(e) {
          e.preventDefault();
          e.stopPropagation();
          var targetBtn = e.currentTarget;
          var parentPre = targetBtn.parentElement;
          if (!parentPre) return;
          var rawCode = extractCodeText(parentPre);
          if (window.AndroidBridge && window.AndroidBridge.onCopyCode) {
            window.AndroidBridge.onCopyCode(rawCode);
          }
          targetBtn.textContent = '¡Copiado!';
          targetBtn.classList.add('copied');
          clearTimeout(targetBtn._copyTimer);
          targetBtn._copyTimer = setTimeout(function() {
            targetBtn.textContent = 'Copiar';
            targetBtn.classList.remove('copied');
          }, 1800);
        });

        pre.insertBefore(btn, pre.firstChild);
      }
    }

    setupCodeBlockCopyButtons();

    // Scroll restoration & reporting
    window.addEventListener('load', function() {
      setupCodeBlockCopyButtons();
      setTimeout(function() {
        var maxScroll = document.documentElement.scrollHeight - window.innerHeight;
        if (maxScroll > 0 && $initialScrollRatio > 0) {
          window.scrollTo(0, $initialScrollRatio * maxScroll);
        }
      }, 120);
    });

    window.addEventListener('scroll', function() {
      var maxScroll = document.documentElement.scrollHeight - window.innerHeight;
      var ratio = maxScroll > 0 ? (window.scrollY / maxScroll) : 0;
      if (window.AndroidBridge && window.AndroidBridge.onScrollRatioChanged) {
        window.AndroidBridge.onScrollRatioChanged(ratio);
      }
    });

    editor.addEventListener('input', function() {
      setupCodeBlockCopyButtons();
      clearTimeout(debounceTimer);
      debounceTimer = setTimeout(notifyContentChanged, 300);
    });

    editor.addEventListener('blur', function() {
      clearTimeout(debounceTimer);
      notifyContentChanged();
    });

    // Slash command popup logic
    function showSlashMenu(rect) {
      slashMenu.style.top = Math.min(rect.bottom + 8, window.innerHeight - 300) + 'px';
      slashMenu.style.left = Math.min(Math.max(16, rect.left), window.innerWidth - 270) + 'px';
      slashMenu.style.display = 'block';
    }

    function hideSlashMenu() {
      slashMenu.style.display = 'none';
    }

    function filterSlashItems(query) {
      var items = slashMenu.querySelectorAll('.slash-item');
      var count = 0;
      items.forEach(function(item) {
        var text = item.innerText.toLowerCase();
        var cmd = item.getAttribute('data-cmd').toLowerCase();
        if (!query || text.indexOf(query) !== -1 || cmd.indexOf(query) !== -1) {
          item.style.display = 'flex';
          count++;
        } else {
          item.style.display = 'none';
        }
      });
      if (count === 0) hideSlashMenu();
    }

    function executeSlashCommand(cmd) {
      var sel = window.getSelection();
      if (!sel.rangeCount) return;
      var range = sel.getRangeAt(0);

      // Clean trailing slash
      var node = range.startContainer;
      if (node.nodeType === Node.TEXT_NODE) {
        var val = node.nodeValue;
        var idx = val.lastIndexOf('/');
        if (idx !== -1) {
          node.nodeValue = val.substring(0, idx);
        }
      }

      hideSlashMenu();

      switch(cmd) {
        case 'h1': document.execCommand('formatBlock', false, '<h1>'); break;
        case 'h2': document.execCommand('formatBlock', false, '<h2>'); break;
        case 'h3': document.execCommand('formatBlock', false, '<h3>'); break;
        case 'ul': document.execCommand('insertUnorderedList', false, null); break;
        case 'ol': document.execCommand('insertOrderedList', false, null); break;
        case 'todo':
          var p = document.createElement('p');
          p.innerHTML = '<input type="checkbox"> Tarea';
          range.insertNode(p);
          break;
        case 'quote': document.execCommand('formatBlock', false, '<blockquote>'); break;
        case 'code':
          var pre = document.createElement('pre');
          var code = document.createElement('code');
          code.innerText = '// código aquí';
          pre.appendChild(code);
          range.insertNode(pre);
          setupCodeBlockCopyButtons();
          break;
        case 'table':
          var table = document.createElement('table');
          table.innerHTML = '<thead><tr><th>Columna 1</th><th>Columna 2</th></tr></thead><tbody><tr><td>Dato 1</td><td>Dato 2</td></tr></tbody>';
          range.insertNode(table);
          break;
        case 'hr':
          document.execCommand('insertHorizontalRule', false, null);
          break;
        case 'link':
          var url = prompt('Ingrese la URL:', 'https://');
          if (url) document.execCommand('createLink', false, url);
          break;
        case 'wikilink':
          var title = prompt('Título de la nota vinculada:', '');
          if (title) {
            var a = document.createElement('a');
            a.className = 'internal-link';
            a.setAttribute('href', '#!');
            a.setAttribute('data-note-name', title);
            a.innerText = '[[' + title + ']]';
            range.insertNode(a);
          }
          break;
      }
      notifyContentChanged();
      setTimeout(function() {
        editor.focus();
      }, 50);
    }

    slashMenu.addEventListener('mousedown', function(e) {
      e.preventDefault();
    });

    slashMenu.addEventListener('touchstart', function(e) {
      var item = e.target.closest('.slash-item');
      if (item) {
        e.preventDefault();
        executeSlashCommand(item.getAttribute('data-cmd'));
      }
    }, { passive: false });

    slashMenu.addEventListener('click', function(e) {
      var item = e.target.closest('.slash-item');
      if (item) {
        e.preventDefault();
        executeSlashCommand(item.getAttribute('data-cmd'));
      }
    });

    editor.addEventListener('keyup', function(e) {
      if (e.key === 'Escape') {
        hideSlashMenu();
        return;
      }
      var sel = window.getSelection();
      if (!sel.rangeCount) return;
      var range = sel.getRangeAt(0);
      var text = range.startContainer.nodeValue || '';
      var pos = range.startOffset;

      var lastSlash = text.lastIndexOf('/', pos);
      if (lastSlash !== -1 && (lastSlash === 0 || /\s/.test(text[lastSlash - 1]))) {
        var query = text.substring(lastSlash + 1, pos).toLowerCase();
        if (query.indexOf(' ') === -1) {
          var rect = range.getBoundingClientRect();
          showSlashMenu(rect);
          filterSlashItems(query);
          return;
        }
      }
      hideSlashMenu();
    });

    // Checkbox toggle listener
    document.addEventListener('change', function(e) {
      if (e.target && e.target.type === 'checkbox') {
        if (e.target.checked) {
          e.target.setAttribute('checked', 'checked');
        } else {
          e.target.removeAttribute('checked');
        }
        notifyContentChanged();
      }
    });

    // Internal wikilink click listener
    document.addEventListener('click', function(e) {
      var link = e.target.closest('a.internal-link, a[data-note-name]');
      if (link) {
        e.preventDefault();
        var targetTitle = link.getAttribute('data-note-name') || link.innerText.trim();
        if (window.AndroidBridge && window.AndroidBridge.onWikiLink) {
          window.AndroidBridge.onWikiLink(targetTitle);
        }
      }
    });
  })();
</script>
</body>
</html>
""".trimIndent()
}


