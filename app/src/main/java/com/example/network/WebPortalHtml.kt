package com.example.network

import com.example.model.FileCategory
import com.example.model.ShareableItem
import com.example.model.formatFileSize

object WebPortalHtml {

    fun render(items: List<ShareableItem>): String {
        val totalSize = items.sumOf { it.sizeBytes.coerceAtLeast(0L) }
        val fileCards = if (items.isEmpty()) {
            """
            <div class="empty-card">
                <div class="empty-icon">📭</div>
                <h2>لا توجد ملفات متاحة حالياً</h2>
                <p>اطلب من المرسل اختيار الملفات ثم اضغط تحديث الصفحة.</p>
            </div>
            """.trimIndent()
        } else {
            items.joinToString("\n") { item ->
                val badge = categoryEmoji(item.category)
                val catLabel = item.category.arabicLabel
                val escapedName = escapeHtml(item.name)
                val sizeStr = escapeHtml(formatFileSize(item.sizeBytes))
                val previewHtml = when (item.category) {
                    FileCategory.PHOTO ->
                        """<a class="btn-secondary" href="/preview/${item.id}" target="_blank">معاينة</a>"""
                    FileCategory.VIDEO, FileCategory.AUDIO ->
                        """<a class="btn-secondary" href="/preview/${item.id}" target="_blank">تشغيل</a>"""
                    else -> ""
                }
                """
                <article class="file-card">
                    <div class="file-meta">
                        <div class="file-badge">$badge</div>
                        <div class="file-info">
                            <div class="file-name">$escapedName</div>
                            <div class="file-sub">
                                <span class="cat-pill">$catLabel</span>
                                <span class="dot">•</span>
                                <span class="size-text">$sizeStr</span>
                            </div>
                        </div>
                    </div>
                    <div class="actions">
                        $previewHtml
                        <a class="btn-download" href="/download/${item.id}" download="$escapedName">
                            <span>تنزيل</span>
                        </a>
                    </div>
                </article>
                """.trimIndent()
            }
        }

        return """
        <!DOCTYPE html>
        <html lang="ar" dir="rtl">
        <head>
            <meta charset="UTF-8" />
            <meta name="viewport" content="width=device-width, initial-scale=1.0" />
            <title>نقل سريع — بوابة تنزيل الملفات</title>
            <style>
                :root {
                    --bg: #071120;
                    --surface: #0e1b31;
                    --surface-2: #162744;
                    --primary: #22d3ee;
                    --secondary: #34d399;
                    --text: #f1f5f9;
                    --muted: #94a3b8;
                    --border: #263b5e;
                }
                * { box-sizing: border-box; margin: 0; padding: 0; }
                body {
                    font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Tahoma, Arial, sans-serif;
                    background: radial-gradient(circle at top right, #0f294a 0%, var(--bg) 55%);
                    color: var(--text);
                    min-height: 100vh;
                    padding: 20px 16px 40px;
                    line-height: 1.6;
                }
                .container {
                    max-width: 680px;
                    margin: 0 auto;
                }
                .hero {
                    background: linear-gradient(135deg, rgba(34,211,238,0.16), rgba(52,211,153,0.12));
                    border: 1px solid rgba(34,211,238,0.3);
                    border-radius: 22px;
                    padding: 22px 20px;
                    margin-bottom: 20px;
                    display: flex;
                    flex-direction: column;
                    gap: 10px;
                }
                .hero-top {
                    display: flex;
                    align-items: center;
                    justify-content: space-between;
                    gap: 12px;
                    flex-wrap: wrap;
                }
                .brand {
                    display: flex;
                    align-items: center;
                    gap: 10px;
                }
                .logo {
                    width: 42px;
                    height: 42px;
                    border-radius: 12px;
                    background: linear-gradient(135deg, var(--primary), var(--secondary));
                    color: #042f3b;
                    display: grid;
                    place-items: center;
                    font-size: 20px;
                    font-weight: 800;
                }
                h1 { font-size: 20px; font-weight: 800; }
                .subtitle { color: var(--muted); font-size: 14px; }
                .stats-row {
                    display: flex;
                    gap: 10px;
                    flex-wrap: wrap;
                    margin-top: 4px;
                }
                .stat-chip {
                    background: rgba(14, 27, 49, 0.85);
                    border: 1px solid var(--border);
                    padding: 6px 12px;
                    border-radius: 999px;
                    font-size: 13px;
                    color: var(--text);
                }
                .refresh-btn {
                    background: var(--surface-2);
                    color: var(--primary);
                    border: 1px solid rgba(34,211,238,0.35);
                    padding: 8px 14px;
                    border-radius: 12px;
                    font-size: 13px;
                    font-weight: 700;
                    cursor: pointer;
                    text-decoration: none;
                }
                .list {
                    display: flex;
                    flex-direction: column;
                    gap: 12px;
                }
                .file-card {
                    background: var(--surface);
                    border: 1px solid var(--border);
                    border-radius: 18px;
                    padding: 16px;
                    display: flex;
                    flex-direction: column;
                    gap: 14px;
                }
                .file-meta {
                    display: flex;
                    align-items: center;
                    gap: 14px;
                }
                .file-badge {
                    width: 48px;
                    height: 48px;
                    border-radius: 14px;
                    background: var(--surface-2);
                    display: grid;
                    place-items: center;
                    font-size: 22px;
                    flex-shrink: 0;
                }
                .file-info { min-width: 0; flex: 1; }
                .file-name {
                    font-size: 15px;
                    font-weight: 700;
                    word-break: break-word;
                    margin-bottom: 4px;
                }
                .file-sub {
                    display: flex;
                    align-items: center;
                    gap: 8px;
                    font-size: 13px;
                    color: var(--muted);
                }
                .cat-pill {
                    background: rgba(34,211,238,0.14);
                    color: var(--primary);
                    padding: 2px 9px;
                    border-radius: 999px;
                    font-size: 12px;
                    font-weight: 600;
                }
                .actions {
                    display: flex;
                    gap: 10px;
                    justify-content: flex-end;
                }
                .btn-download {
                    flex: 1;
                    text-align: center;
                    text-decoration: none;
                    background: linear-gradient(135deg, var(--primary), var(--secondary));
                    color: #042f3b;
                    font-weight: 800;
                    font-size: 15px;
                    padding: 12px 18px;
                    border-radius: 12px;
                }
                .btn-secondary {
                    text-align: center;
                    text-decoration: none;
                    background: var(--surface-2);
                    color: var(--text);
                    border: 1px solid var(--border);
                    font-weight: 600;
                    font-size: 14px;
                    padding: 12px 16px;
                    border-radius: 12px;
                }
                .empty-card {
                    background: var(--surface);
                    border: 1px dashed var(--border);
                    border-radius: 20px;
                    padding: 40px 20px;
                    text-align: center;
                }
                .empty-icon { font-size: 42px; margin-bottom: 10px; }
                .empty-card h2 { font-size: 18px; margin-bottom: 6px; }
                .empty-card p { color: var(--muted); font-size: 14px; }
                @media (min-width: 560px) {
                    .file-card {
                        flex-direction: row;
                        align-items: center;
                        justify-content: space-between;
                    }
                    .btn-download { flex: 0 0 auto; min-width: 128px; }
                }
            </style>
        </head>
        <body>
            <main class="container">
                <header class="hero">
                    <div class="hero-top">
                        <div class="brand">
                            <div class="logo">✈</div>
                            <div>
                                <h1>نقل سريع</h1>
                                <p class="subtitle">بوابة التنزيل المباشر عبر الشبكة المحلية</p>
                            </div>
                        </div>
                        <a class="refresh-btn" href="/">↻ تحديث</a>
                    </div>
                    <div class="stats-row">
                        <span class="stat-chip">الملفات المتاحة: <strong>${items.size}</strong></span>
                        <span class="stat-chip">الحجم الإجمالي: <strong>${escapeHtml(formatFileSize(totalSize))}</strong></span>
                    </div>
                </header>
                <section class="list">
                    $fileCards
                </section>
            </main>
        </body>
        </html>
        """.trimIndent()
    }

    private fun categoryEmoji(category: FileCategory): String = when (category) {
        FileCategory.APP -> "📦"
        FileCategory.PHOTO -> "🖼️"
        FileCategory.VIDEO -> "🎬"
        FileCategory.AUDIO -> "🎵"
        FileCategory.OTHER -> "📄"
    }

    private fun escapeHtml(input: String): String =
        input
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
            .replace("'", "&#39;")
}
