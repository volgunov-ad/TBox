package vad.dashing.rootsvc

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.os.Binder
import android.os.Bundle
import android.os.IBinder
import android.util.Log
import org.json.JSONObject
import vad.dashing.rootsvc.client.Allowlist
import vad.dashing.rootsvc.client.RootSvcClient
import vad.dashing.rootsvc.client.RootSvcProtocol

/**
 * Issues the IVdAgent Binder to allowlisted clients (`getVdAgent`) and accepts registration
 * from the system/root VdAgent process (`registerVdAgent`).
 */
class RootSvcApiProvider : ContentProvider() {
    override fun onCreate(): Boolean {
        republishIfNeeded()
        return true
    }

    private fun republishIfNeeded() {
        Thread({
            try {
                Thread.sleep(1_500L)
            } catch (_: InterruptedException) {
                return@Thread
            }
            val alive = synchronized(lock) {
                val binder = vdBinder
                binder != null && binder.isBinderAlive
            }
            if (alive) {
                return@Thread
            }
            try {
                val args = JSONObject().put("republish", true)
                val result = RootSvcClient.call(
                    RootSvcProtocol.CMD_VD_ENSURE_AGENT,
                    args,
                    15_000L,
                )
                Log.i(TAG, "republish ensure ok=${result.isOk()} err=${result.err}")
            } catch (error: Exception) {
                Log.w(TAG, "republish ensure failed: ${error.message}")
            }
        }, "rootsvc-vd-republish").apply { isDaemon = true }.start()
    }

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle? {
        return when (method) {
            METHOD_REGISTER -> registerVdAgent(extras)
            METHOD_GET -> getVdAgent()
            else -> errorBundle("invalid_args", "unknown method $method")
        }
    }

    private fun registerVdAgent(extras: Bundle?): Bundle {
        val uid = Binder.getCallingUid()
        if (uid != 0 && uid != 1000) {
            Log.w(TAG, "registerVdAgent forbidden uid=$uid")
            return errorBundle("forbidden", "only system/root may register")
        }
        val binder = extras?.getBinder(EXTRA_VD_BINDER)
            ?: return errorBundle("invalid_args", "missing vd_binder")
        val version = extras.getInt(EXTRA_VERSION, -1)
        if (version != EXPECTED_VERSION) {
            return errorBundle("invalid_args", "unsupported version=$version")
        }
        synchronized(lock) {
            vdBinder?.unlinkToDeath(deathRecipient, 0)
            vdBinder = binder
            vdVersion = version
            try {
                binder.linkToDeath(deathRecipient, 0)
            } catch (_: Exception) {
                vdBinder = null
                return errorBundle("failed", "linkToDeath")
            }
        }
        Log.i(TAG, "registerVdAgent ok version=$version")
        return Bundle().apply {
            putString(KEY_STATUS, "ok")
            putInt(EXTRA_VERSION, version)
        }
    }

    private fun getVdAgent(): Bundle {
        val uid = Binder.getCallingUid()
        if (uid != 0 && uid != 1000) {
            val pkgs = context?.packageManager?.getPackagesForUid(uid)?.toList().orEmpty()
            if (!Allowlist.allows(pkgs, RootSvcProtocol.CMD_VD_USE)
                && !Allowlist.allows(pkgs, RootSvcProtocol.CMD_VD_ENSURE_AGENT)
            ) {
                return errorBundle("forbidden", "vd.use required")
            }
        }
        val binder: IBinder?
        val version: Int
        synchronized(lock) {
            binder = vdBinder
            version = vdVersion
        }
        if (binder == null || !binder.isBinderAlive) {
            return errorBundle("not_ready", "VdAgent not registered")
        }
        return Bundle().apply {
            putString(KEY_STATUS, "ok")
            putBinder(EXTRA_VD_BINDER, binder)
            putInt(EXTRA_VERSION, version)
        }
    }

    private fun errorBundle(code: String, message: String): Bundle =
        Bundle().apply {
            putString(KEY_STATUS, "error")
            putString(KEY_ERROR_CODE, code)
            putString(KEY_MESSAGE, message)
        }

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?,
    ): Cursor? = null

    override fun getType(uri: Uri): String? = null

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0

    override fun update(
        uri: Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<out String>?,
    ): Int = 0

    companion object {
        private const val TAG = "RootSvcApi"
        const val METHOD_REGISTER = "registerVdAgent"
        const val METHOD_GET = "getVdAgent"
        const val EXTRA_VD_BINDER = "vd_binder"
        const val EXTRA_VERSION = "version"
        const val KEY_STATUS = "status"
        const val KEY_ERROR_CODE = "errorCode"
        const val KEY_MESSAGE = "message"
        const val EXPECTED_VERSION = 16

        private val lock = Any()
        @Volatile private var vdBinder: IBinder? = null
        @Volatile private var vdVersion: Int = -1

        private val deathRecipient = IBinder.DeathRecipient {
            synchronized(lock) {
                vdBinder = null
                vdVersion = -1
            }
            Log.w(TAG, "VdAgent binder died")
        }
    }
}
