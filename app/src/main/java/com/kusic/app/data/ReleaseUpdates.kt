package com.kusic.app.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import com.kusic.app.BuildConfig
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.serialization.json.*
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

const val REPO_URL = "https://github.com/chango0520/kusic"

fun Context.visitKusic(path: String = "") {
    try {
        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(REPO_URL + path)))
    } catch (_: android.content.ActivityNotFoundException) {
        Toast.makeText(this,"未找到可打开 GitHub 的应用",Toast.LENGTH_SHORT).show()
    }
}

internal fun versionParts(value: String): List<Int>? {
    if (!Regex("v?[0-9]{1,8}\\.[0-9]{1,8}\\.[0-9]{1,8}").matches(value)) return null
    return value.removePrefix("v").split('.').map { it.toInt() }
}
internal fun isNewer(tag: String, current: String): Boolean {
    val remote = versionParts(tag) ?: return false
    val installed = versionParts(current) ?: return false
    for (i in remote.indices) if (remote[i] != installed[i]) return remote[i] > installed[i]
    return false
}
internal fun stableTag(body: String): String {
    val root = Json.parseToJsonElement(body).jsonObject
    check(root["draft"]?.jsonPrimitive?.booleanOrNull == false && root["prerelease"]?.jsonPrimitive?.booleanOrNull == false)
    val tag = root.getValue("tag_name").jsonPrimitive.content
    require(versionParts(tag)!=null)
    check(root.getValue("assets").jsonArray.any {
        it.jsonObject["name"]?.jsonPrimitive?.content?.endsWith(".apk",ignoreCase=true)==true
    })
    return tag
}

data class UpdateUi(val checking:Boolean=false, val available:String?=null, val message:String?=null)

class ReleaseUpdates(private val context: Context) {
    private val prefs by lazy { context.getSharedPreferences("release_updates",Context.MODE_PRIVATE) }
    // Independent client: no NetEase cookies, identifiers or authentication headers.
    private val client by lazy { OkHttpClient.Builder().callTimeout(10,TimeUnit.SECONDS).build() }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val mutable = MutableStateFlow(UpdateUi())
    val ui = mutable.asStateFlow()
    private var autoChecked = false

    fun dismiss(ignore: Boolean = false) {
        if (ignore) mutable.value.available?.let { prefs.edit().putString("ignored",it).apply() }
        mutable.value = UpdateUi()
    }

    fun checkLatest(manual: Boolean) {
        if (mutable.value.checking || (!manual && autoChecked)) return
        autoChecked = true
        mutable.value = UpdateUi(checking=true)
        scope.launch {
            try {
                val (tag,ignored) = withContext(Dispatchers.IO) {
                    val request = Request.Builder().url("https://api.github.com/repos/chango0520/kusic/releases/latest")
                        .header("Accept","application/vnd.github+json").header("User-Agent","Kusic-Android").build()
                    client.newCall(request).execute().use { response ->
                        check(response.isSuccessful)
                        stableTag(requireNotNull(response.body).string()) to prefs.getString("ignored",null)
                    }
                }
                mutable.value = when {
                    isNewer(tag,BuildConfig.VERSION_NAME) && (manual || tag != ignored) -> UpdateUi(available=tag)
                    manual -> UpdateUi(message="已是最新版本")
                    else -> UpdateUi()
                }
            } catch (e: CancellationException) { throw e }
              catch (_:Exception) { mutable.value = UpdateUi(message=if(manual) "暂时无法检查，请稍后重试" else null) }
        }
    }
}
