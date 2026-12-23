package com.liaocl.unlockphone.ui

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.PersistableBundle

/**
 * 将敏感文本写入剪贴板。Android 13+ 通过 [ClipDescription.EXTRA_IS_SENSITIVE] 标记，
 * 让系统剪贴板预览隐藏明文；旧版本保持普通的 [ClipboardManager.setPrimaryClip] 行为。
 *
 * 仅用于用户明确触发的复制入口；配对码不提供复制按钮，[label] 也不得包含敏感值。
 */
fun copySensitiveText(context: Context, label: String, text: String) {
    val clipboard = context.getSystemService(ClipboardManager::class.java) ?: return
    val clip = ClipData.newPlainText(label, text)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        clip.description.setExtras(
            PersistableBundle().apply {
                putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
            },
        )
    }
    clipboard.setPrimaryClip(clip)
}
