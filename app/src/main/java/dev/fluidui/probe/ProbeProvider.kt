package dev.fluidui.probe

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.os.Binder
import android.os.Bundle
import java.io.File

/** Accepts the System UI report, from System UI only. */
class ProbeProvider : ContentProvider() {

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle? {
        val context = context ?: return null
        val callers = context.packageManager.getPackagesForUid(Binder.getCallingUid()).orEmpty()
        if ("com.android.systemui" !in callers) throw SecurityException("Only System UI may send reports")
        val report = extras?.getString("report") ?: return null
        if (method == "report") file(context).writeText(report.take(120_000))
        return Bundle.EMPTY
    }

    override fun onCreate() = true
    override fun query(u: Uri, p: Array<out String>?, s: String?, a: Array<out String>?, o: String?): Cursor? = null
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, s: String?, a: Array<out String>?) = 0
    override fun update(uri: Uri, v: ContentValues?, s: String?, a: Array<out String>?) = 0

    companion object {
        fun file(context: Context) = File(context.filesDir, "systemui-report.txt")
    }
}
