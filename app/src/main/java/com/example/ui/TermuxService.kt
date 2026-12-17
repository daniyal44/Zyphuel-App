package com.example.ui

import android.content.Context
import android.content.Intent
import android.net.Uri

/**
 * Tiny static helper used by the admin top bar download button.
 * Replace this with the real app navigation / download helper if the
 * project already has one elsewhere.
 */
object TermuxService {
    fun launchUrl(context: Context, url: String) {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }
}
