package app.voxilume.control

import android.content.ContentProvider
import android.content.ContentValues
import android.net.Uri
import android.os.Binder
import android.os.Bundle
import app.voxilume.engine.ENGINE

private const val SHELL_UID = 2000

/** The engine hands us its connection here, because only it can find us and not the other way round. */
class EngineDoor : ContentProvider() {
    override fun onCreate() = true

    /** Android leaves the check of the caller to us here. An engine from another app could listen in or keep the mic muted. */
    override fun call(method: String, arg: String?, extras: Bundle?): Bundle? {
        val caller = Binder.getCallingUid()
        if (caller != SHELL_UID) throw SecurityException("not for uid $caller")
        val engine = extras?.getBinder(ENGINE) ?: return null
        val context = context!!
        context.mainExecutor.execute { Controller.get(context).connected(engine) }
        return null
    }

    override fun query(uri: Uri, columns: Array<String>?, where: String?, args: Array<String>?, order: String?) = null
    override fun getType(uri: Uri) = null
    override fun insert(uri: Uri, values: ContentValues?) = null
    override fun delete(uri: Uri, where: String?, args: Array<String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, where: String?, args: Array<String>?) = 0
}
