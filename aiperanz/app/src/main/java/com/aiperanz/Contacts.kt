package com.aiperanz

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.provider.ContactsContract.PhoneLookup

object Contacts {
    class C(val name: String, val number: String)

    private fun ok(ctx: Context) =
        ctx.checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED

    /** Cerca il contatto che somiglia di più al nome detto a voce ("mamma", "Maria", "dottor Rossi"). */
    fun find(ctx: Context, query: String): C? {
        if (!ok(ctx)) return null
        val q = query.trim().lowercase()
        if (q.isBlank()) return null
        var best: C? = null
        var bestScore = 0
        ctx.contentResolver.query(Phone.CONTENT_URI, arrayOf(Phone.DISPLAY_NAME, Phone.NUMBER), null, null, null)?.use { c ->
            while (c.moveToNext()) {
                val n = c.getString(0) ?: continue
                val num = c.getString(1) ?: continue
                val ln = n.lowercase()
                val score = when {
                    ln == q -> 4
                    ln.split(" ").contains(q) -> 3
                    ln.startsWith(q) -> 2
                    ln.contains(q) -> 1
                    else -> 0
                }
                if (score > bestScore) { best = C(n, num); bestScore = score }
            }
        }
        return best
    }

    fun nameOf(ctx: Context, number: String): String? {
        if (!ok(ctx)) return null
        val uri = Uri.withAppendedPath(PhoneLookup.CONTENT_FILTER_URI, Uri.encode(number))
        ctx.contentResolver.query(uri, arrayOf(PhoneLookup.DISPLAY_NAME), null, null, null)?.use {
            return if (it.moveToFirst()) it.getString(0) else null
        }
        return null
    }
}
