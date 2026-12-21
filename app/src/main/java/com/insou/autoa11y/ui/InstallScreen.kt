package com.insou.autoa11y.ui

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.insou.autoa11y.installer.ApkAnalyzer
import com.insou.autoa11y.installer.ApkKind
import com.insou.autoa11y.installer.PkgInfo
import com.insou.autoa11y.shell.ShellGateway
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.utils.overScrollVertical
import top.yukonga.miuix.kmp.utils.scrollEndHaptic

private data class Staged(
    val cacheFile: File,
    val displayName: String,
    val sizeBytes: Long,
    val kind: ApkKind,
    val info: PkgInfo?,
)

@Composable
fun InstallScreen(
    contentPadding: PaddingValues,
    listState: LazyListState,
    scrollBehavior: ScrollBehavior,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var staged by remember { mutableStateOf<Staged?>(null) }
    var analyzing by remember { mutableStateOf(false) }
    var installing by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<String?>(null) }

    var optReplace by remember { mutableStateOf(true) }
    var optTest by remember { mutableStateOf(true) }
    var optDowngrade by remember { mutableStateOf(false) }
    var optGrant by remember { mutableStateOf(false) }
    var optBypass by remember { mutableStateOf(false) }

    fun flags(): Int = (if (optReplace) 1 else 0) or (if (optTest) 2 else 0) or
        (if (optDowngrade) 4 else 0) or (if (optGrant) 8 else 0) or (if (optBypass) 16 else 0)

    fun stage(uri: Uri) {
        analyzing = true
        result = null
        staged = null
        scope.launch {
            try {
                val s = withContext(Dispatchers.IO) { analyze(context, uri) }
                staged = s
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                result = "分析失败: ${e.message ?: e.toString()}"
            } finally {
                analyzing = false
            }
        }
    }

    fun install() {
        val s = staged ?: return
        if (installing) return
        val options = flags()
        installing = true
        result = null
        scope.launch {
            try {
                result = ShellGateway.call { service ->
                    ParcelFileDescriptor.open(s.cacheFile, ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
                        if (s.kind == ApkKind.SPLIT_BUNDLE) {
                            service.installSplits(fd, s.info?.packageName.orEmpty(), options)
                        } else {
                            service.installApk(fd, options)
                        }
                    }
                }
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                result = "失败: ${e.message ?: e.toString()}"
            } finally {
                installing = false
            }
        }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) stage(uri)
    }

    LaunchedEffect(result) {
        if (result != null) {
            delay(250)
            val lastIndex = (listState.layoutInfo.totalItemsCount - 1).coerceAtLeast(0)
            listState.animateScrollToItem(lastIndex)
        }
    }

    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .scrollEndHaptic()
            .overScrollVertical(onOffsetChanged = { scrollBehavior.state.overscrollOffset = it })
            .nestedScroll(scrollBehavior.nestedScrollConnection),
        overscrollEffect = null,
        contentPadding = contentPadding,
    ) {
        item(key = "shizuku_banner") { ShizukuBanner() }

        item(key = "file_title") { SmallTitle(text = "文件") }
        item(key = "file_picker") {
            Card(
                modifier = Modifier
                    .padding(horizontal = 12.dp)
                    .padding(bottom = 12.dp),
            ) {
                ArrowPreference(
                    title = when {
                        analyzing -> "正在分析…"
                        staged != null -> "重新选择文件"
                        else -> "选择 .apk / .apks / .apkm / .xapk / .apk.1"
                    },
                    summary = "内容自动识别格式，经 Shizuku 以 shell 权限静默安装",
                    onClick = { if (!analyzing && !installing) picker.launch(arrayOf("*/*")) },
                    enabled = !analyzing && !installing,
                )
            }
        }

        staged?.let { s ->
            val kindLabel = when {
                s.kind == ApkKind.SINGLE_APK -> "单 APK"
                s.kind == ApkKind.SPLIT_BUNDLE -> buildString {
                    append("拆分包（${s.info?.splits?.size ?: "?"} 个 apk）")
                    if ((s.info?.obbCount ?: 0) > 0) append(" · 含 ${s.info?.obbCount} 个 OBB")
                }

                s.kind == ApkKind.ENCRYPTED -> "加密 apkm（暂不支持）"
                else -> "未知格式"
            }
            item(key = "staged_summary") {
                Card(
                    modifier = Modifier
                        .padding(horizontal = 12.dp)
                        .padding(bottom = 12.dp),
                ) {
                    BasicComponent(
                        title = s.displayName,
                        summary = "$kindLabel · ${s.sizeBytes / 1024 / 1024} MB",
                    )
                }
            }

            s.info?.let { info ->
                item(key = "app_info_title") { SmallTitle(text = "应用信息") }
                item(key = "app_info_card") {
                    Card(
                        modifier = Modifier
                            .padding(horizontal = 12.dp)
                            .padding(bottom = 12.dp),
                    ) {
                        BasicComponent(
                            title = "${info.appName}  ${info.versionName ?: ""} (${info.versionCode})",
                            summary = info.packageName +
                                if (info.splits.isNotEmpty()) {
                                    " · ${info.splits.joinToString(", ") { it.removePrefix("split_") }}"
                                } else {
                                    ""
                                },
                        )
                    }
                }
            }

            item(key = "options_title") { SmallTitle(text = "安装选项") }
            item(key = "options_card") {
                Card(
                    modifier = Modifier
                        .padding(horizontal = 12.dp)
                        .padding(bottom = 12.dp),
                ) {
                    SwitchPreference(
                        title = "替换已安装应用 (-r)",
                        checked = optReplace,
                        onCheckedChange = { optReplace = it },
                    )
                    SwitchPreference(
                        title = "允许测试包 (-t)",
                        checked = optTest,
                        onCheckedChange = { optTest = it },
                    )
                    SwitchPreference(
                        title = "允许降级 (-d)",
                        checked = optDowngrade,
                        onCheckedChange = { optDowngrade = it },
                    )
                    SwitchPreference(
                        title = "授予全部运行时权限 (-g)",
                        checked = optGrant,
                        onCheckedChange = { optGrant = it },
                    )
                    SwitchPreference(
                        title = "绕过低 targetSdk 拦截",
                        checked = optBypass,
                        onCheckedChange = { optBypass = it },
                    )
                }
            }

            item(key = "install_button") {
                TextButton(
                    text = if (installing) "安装中…" else "开始静默安装",
                    onClick = { install() },
                    enabled = !installing && s.kind != ApkKind.UNKNOWN && s.kind != ApkKind.ENCRYPTED,
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                )
            }
        }

        result?.let {
            item(key = "result_title") { SmallTitle(text = "结果") }
            item(key = "result_card") {
                Card(
                    modifier = Modifier
                        .padding(horizontal = 12.dp)
                        .padding(bottom = 12.dp),
                ) {
                    BasicComponent(title = it)
                }
            }
        }
    }
}

private fun analyze(context: Context, uri: Uri): Staged {
    val cacheDir = File(context.cacheDir, "install").apply { mkdirs() }
    cacheDir.listFiles()?.forEach { it.delete() }
    val cacheFile = File(cacheDir, "staged_${System.currentTimeMillis()}")
    context.contentResolver.openInputStream(uri)!!.use { input ->
        cacheFile.outputStream().use { input.copyTo(it) }
    }
    val kind = ApkAnalyzer.detect(cacheFile)
    val info = if (kind == ApkKind.UNKNOWN) null else ApkAnalyzer.parse(context, cacheFile, kind)
    val display = uri.lastPathSegment?.substringAfterLast('/') ?: uri.toString()
    return Staged(cacheFile, display, cacheFile.length(), kind, info)
}
