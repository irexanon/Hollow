package com.hollow.app.isolation.hook

import android.annotation.SuppressLint
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Binder
import android.os.Build
import android.os.DeadObjectException
import android.os.ParcelFileDescriptor
import android.os.UserHandle
import android.os.UserManager
import android.util.Base64
import com.hollow.app.isolation.model.DisguiseIconPreset
import com.hollow.app.isolation.model.IsolationRuleManager
import com.hollow.app.isolation.model.LauncherVisibilityMode
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

/**
 * Android 14+ system-wide icon overlays using `FabricatedOverlay` and `OverlayManager`.
 * Overrides target package icon resource drawables via `idmap2d` so every surface
 * (Launchers, Settings, Share Sheet, Notification Shade, Recents) renders custom disguised
 * icons even for unhooked processes, backed by client-side Drawable hooks as fallback.
 */
internal object Android14IconOverlayEngine {

    const val OVERLAY_PREFIX = "hollow_"
    const val SEPOLICY_DIR = "/data/system/hollow_overlays"
    const val SEPOLICY_READY_FILE = "$SEPOLICY_DIR/sepolicy_ready"
    private const val ICON_DIR = "/data/system/hollow_icons"
    private const val ANDROID_NS = "http://schemas.android.com/apk/res/android"
    private const val MAX_ICON_BYTES = 2 * 1024 * 1024

    @Volatile
    var blockedBySelinux: Boolean = false
        private set

    private val syncExecutor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "Hollow-A14Overlays").apply { isDaemon = true }
    }

    // instanceKey -> applied signature ("changedAt:preset:iconLen:hash")
    private val appliedSignatures = ConcurrentHashMap<String, String>()

    val supported: Boolean
        get() = Build.VERSION.SDK_INT >= 34

    private class OverlayApi(
        val builderCtor: java.lang.reflect.Constructor<*>,
        val setValue: java.lang.reflect.Method,
        val build: java.lang.reflect.Method,
        val getIdentifier: java.lang.reflect.Method,
        val idCtor: java.lang.reflect.Constructor<*>,
        val txBuilderCtor: java.lang.reflect.Constructor<*>,
        val txRegister: java.lang.reflect.Method,
        val txUnregister: java.lang.reflect.Method,
        val txSetEnabled: java.lang.reflect.Method,
        val txBuild: java.lang.reflect.Method,
        val commit: java.lang.reflect.Method,
        val getOverlayInfo: java.lang.reflect.Method?,
        val getOverlayInfosForTarget: java.lang.reflect.Method?,
        val overlayInfoGetId: java.lang.reflect.Method?,
        val idGetName: java.lang.reflect.Method?,
        val idGetPkg: java.lang.reflect.Method?
    )

    private val api: OverlayApi? by lazy {
        if (!supported) return@lazy null
        runCatching {
            val fo = Class.forName("android.content.om.FabricatedOverlay")
            val fb = Class.forName("android.content.om.FabricatedOverlay\$Builder")
            val id = Class.forName("android.content.om.OverlayIdentifier")
            val tx = Class.forName("android.content.om.OverlayManagerTransaction")
            val tb = Class.forName("android.content.om.OverlayManagerTransaction\$Builder")
            val om = Class.forName("android.content.om.OverlayManager")
            val infoCls = runCatching { Class.forName("android.content.om.OverlayInfo") }.getOrNull()
            OverlayApi(
                builderCtor = fb.getConstructor(String::class.java, String::class.java, String::class.java),
                setValue = fb.getMethod("setResourceValue", String::class.java, ParcelFileDescriptor::class.java, String::class.java),
                build = fb.getMethod("build"),
                getIdentifier = fo.getMethod("getIdentifier"),
                idCtor = id.getConstructor(String::class.java, String::class.java),
                txBuilderCtor = tb.getConstructor(),
                txRegister = tb.getMethod("registerFabricatedOverlay", fo),
                txUnregister = tb.getMethod("unregisterFabricatedOverlay", id),
                txSetEnabled = tb.getMethod("setEnabled", id, java.lang.Boolean.TYPE, Integer.TYPE),
                txBuild = tb.getMethod("build"),
                commit = om.getMethod("commit", tx),
                getOverlayInfo = infoCls?.let { runCatching { om.getMethod("getOverlayInfo", id, UserHandle::class.java) }.getOrNull() },
                getOverlayInfosForTarget = runCatching { om.getMethod("getOverlayInfosForTarget", String::class.java, UserHandle::class.java) }.getOrNull(),
                overlayInfoGetId = infoCls?.let { runCatching { it.getMethod("getOverlayIdentifier") }.getOrNull() },
                idGetName = runCatching { id.getMethod("getOverlayName") }.getOrNull(),
                idGetPkg = runCatching { id.getMethod("getPackageName") }.getOrNull()
            )
        }.getOrNull()
    }

    /**
     * Disables `<overlayable>` enforcement in `IdmapDaemon` for HollowX overlays (`hollow_*`)
     * so pre-installed/system apps can also receive fabricated icon overlays on Android 14+.
     */
    fun hookIdmapDaemon(classLoader: ClassLoader) {
        if (!supported) return
        val idmapDaemon = XposedHelpers.findClassIfExists("com.android.server.om.IdmapDaemon", classLoader) ?: return
        val cb = object : XC_MethodHook() {
            override fun beforeHookedMethod(param: MethodHookParam) {
                val name = param.args.getOrNull(2) as? String
                if (name != null && name.startsWith(OVERLAY_PREFIX)) {
                    if (param.args.size > 4 && param.args[4] is Boolean) {
                        param.args[4] = false
                    }
                }
            }
        }
        for (m in idmapDaemon.declaredMethods) {
            if (m.name != "createIdmap" && m.name != "verifyIdmap") continue
            val types = m.parameterTypes
            if (types.size >= 6 &&
                types[1] == String::class.java &&
                types[2] == String::class.java &&
                types[4] == Boolean::class.javaPrimitiveType
            ) {
                try {
                    XposedBridge.hookMethod(m, cb)
                } catch (_: Throwable) {}
            }
        }
    }

    fun isSepolicyMarkerActive(): Boolean = try {
        val marker = File(SEPOLICY_READY_FILE)
        if (!marker.isFile) {
            false
        } else {
            val parts = marker.readText().trim().split(':', limit = 2)
            val markerBootId = parts.getOrNull(1)?.trim().orEmpty()
            val currentBootId = File("/proc/sys/kernel/random/boot_id").readText().trim()
            markerBootId.isNotEmpty() && markerBootId == currentBootId
        }
    } catch (_: Throwable) {
        false
    }

    fun syncOverlaysAsync(
        ctx: Context?,
        rules: Map<String, IsolationRuleManager.StealthRule>,
        enabled: Boolean
    ) {
        if (!supported || ctx == null) return
        val a = api ?: return
        syncExecutor.execute {
            try {
                if (!enabled || rules.isEmpty()) {
                    removeAllTrackedOverlays(ctx, a)
                    return@execute
                }
                if (blockedBySelinux && !isSepolicyMarkerActive()) {
                    return@execute
                }
                blockedBySelinux = false

                val desired = LinkedHashMap<String, IsolationRuleManager.StealthRule>()
                for ((key, rule) in rules) {
                    if (rule.packageName == IsolationRuleManager.MODULE_PKG) continue
                    if (rule.visibilityMode != LauncherVisibilityMode.DISGUISED) continue
                    val hasIcon = rule.customIconBase64.isNotBlank() || rule.iconPreset != DisguiseIconPreset.DEFAULT
                    if (!hasIcon) continue
                    desired[key] = rule
                }

                // Remove overlays no longer desired
                val toRemove = appliedSignatures.keys.filter { it !in desired }
                for (key in toRemove) {
                    unregisterOverlayByInstanceKey(ctx, a, key)
                    appliedSignatures.remove(key)
                }

                val om = overlayManager(ctx) ?: return@execute
                val allUsers = queryAllUsers(ctx)

                for ((key, rule) in desired) {
                    if (blockedBySelinux) break
                    val sig = "${rule.changedAt}:${rule.iconPreset.name}:${rule.customIconBase64.length}:${rule.customIconBase64.hashCode()}"
                    if (appliedSignatures[key] == sig) continue
                    val ok = applyOverlay(ctx, a, om, rule, allUsers)
                    if (ok) {
                        appliedSignatures[key] = sig
                    }
                }
            } catch (_: Throwable) {}
        }
    }

    private fun overlayName(pkg: String, userId: Int): String =
        if (userId > 0) "${OVERLAY_PREFIX}u${userId}_" + pkg.replace('.', '_')
        else OVERLAY_PREFIX + pkg.replace('.', '_')

    private fun iconFile(pkg: String, userId: Int): File =
        File(ICON_DIR, if (userId > 0) "${userId}_$pkg.png" else "$pkg.png")

    private fun overlayManager(ctx: Context): Any? = ctx.getSystemService("overlay")

    private fun queryAllUsers(ctx: Context): List<Int> {
        val out = LinkedHashSet<Int>()
        out.add(0)
        try {
            val um = ctx.getSystemService(Context.USER_SERVICE) as? UserManager
            @Suppress("UNCHECKED_CAST")
            val users = um?.let {
                runCatching { XposedHelpers.callMethod(it, "getUsers", false) as? List<*> }.getOrNull()
                    ?: runCatching { XposedHelpers.callMethod(it, "getUsers") as? List<*> }.getOrNull()
            }
            users?.forEach { ui ->
                val id = runCatching { XposedHelpers.getIntField(ui, "id") }.getOrNull()
                if (id != null && id >= 0) out.add(id)
            }
        } catch (_: Throwable) {}
        return out.toList()
    }

    private fun buildIconPngBytes(rule: IsolationRuleManager.StealthRule): ByteArray? {
        if (rule.customIconBase64.isNotBlank()) {
            return runCatching {
                val decoded = Base64.decode(rule.customIconBase64, Base64.DEFAULT)
                if (decoded.isEmpty() || decoded.size > MAX_ICON_BYTES) null else decoded
            }.getOrNull()
        }
        val bgColor = when (rule.iconPreset) {
            DisguiseIconPreset.CALCULATOR -> Color.parseColor("#1E3A5F")
            DisguiseIconPreset.NOTES -> Color.parseColor("#3E2E14")
            DisguiseIconPreset.CALENDAR -> Color.parseColor("#18392B")
            DisguiseIconPreset.CLOCK -> Color.parseColor("#2A244D")
            DisguiseIconPreset.WEATHER -> Color.parseColor("#16384C")
            DisguiseIconPreset.SYSTEM_UTILITY -> Color.parseColor("#262B33")
            else -> return null
        }
        val symbol = when (rule.iconPreset) {
            DisguiseIconPreset.CALCULATOR -> "±="
            DisguiseIconPreset.NOTES -> "≡"
            DisguiseIconPreset.CALENDAR -> "31"
            DisguiseIconPreset.CLOCK -> "◷"
            DisguiseIconPreset.WEATHER -> "☀"
            DisguiseIconPreset.SYSTEM_UTILITY -> "⚙"
            else -> return null
        }
        val size = 192
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.color = bgColor
        canvas.drawRoundRect(RectF(8f, 8f, 184f, 184f), 44f, 44f, paint)
        paint.color = Color.WHITE
        paint.textAlign = Paint.Align.CENTER
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        paint.textSize = 76f
        val yPos = (size / 2f) - ((paint.descent() + paint.ascent()) / 2f)
        canvas.drawText(symbol, size / 2f, yPos, paint)
        return ByteArrayOutputStream().use { baos ->
            bmp.compress(Bitmap.CompressFormat.PNG, 100, baos)
            bmp.recycle()
            baos.toByteArray()
        }
    }

    @SuppressLint("WrongConstant")
    private fun applyOverlay(
        ctx: Context,
        a: OverlayApi,
        om: Any,
        rule: IsolationRuleManager.StealthRule,
        allUsers: List<Int>
    ): Boolean {
        val pkg = rule.packageName
        val png = buildIconPngBytes(rule) ?: return false
        val identity = Binder.clearCallingIdentity()
        try {
            val targets = resolveIconResourceNames(ctx, pkg, rule.userId, allUsers)
            if (targets.isEmpty()) return false

            val dir = File(ICON_DIR).apply {
                mkdirs()
                setExecutable(true, false)
            }
            val file = iconFile(pkg, rule.userId)
            writeAtomicWorldReadable(file, png)

            val ovName = overlayName(pkg, rule.userId)
            val sdk = Build.VERSION.SDK_INT
            val fullConfigs = listOf("ldpi", "mdpi", "tvdpi", "hdpi", "xhdpi", "xxhdpi", "xxxhdpi", "anydpi", "nodpi")
                .map { "$it-v$sdk" }

            val id = try {
                registerOverlay(a, om, pkg, ovName, targets, file, fullConfigs)
            } catch (t: Throwable) {
                if (isSelinuxError(t)) {
                    blockedBySelinux = true
                    return false
                }
                try {
                    registerOverlay(a, om, pkg, ovName, targets, file, listOf(null))
                } catch (t2: Throwable) {
                    if (isSelinuxError(t2)) blockedBySelinux = true
                    return false
                }
            } ?: return false

            val tx = a.txBuilderCtor.newInstance()
            val targetUsers = if (rule.userId in allUsers) listOf(rule.userId) else allUsers
            for (u in targetUsers) {
                a.txSetEnabled.invoke(tx, id, true, u)
            }
            a.commit.invoke(om, a.txBuild.invoke(tx))
            return true
        } catch (t: Throwable) {
            if (isSelinuxError(t)) blockedBySelinux = true
            return false
        } finally {
            Binder.restoreCallingIdentity(identity)
        }
    }

    private fun registerOverlay(
        a: OverlayApi,
        om: Any,
        pkg: String,
        ovName: String,
        resourceNames: List<String>,
        file: File,
        configs: List<String?>
    ): Any? {
        val openedFds = ArrayList<ParcelFileDescriptor>()
        try {
            val builder = a.builderCtor.newInstance("android", ovName, pkg)
            for (resName in resourceNames) {
                for (cfg in configs) {
                    val fd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
                    openedFds.add(fd)
                    a.setValue.invoke(builder, resName, fd, cfg)
                }
            }
            val overlay = a.build.invoke(builder)
            val tx = a.txBuilderCtor.newInstance()
            a.txRegister.invoke(tx, overlay)
            a.commit.invoke(om, a.txBuild.invoke(tx))
            return a.getIdentifier.invoke(overlay)
        } finally {
            for (fd in openedFds) {
                runCatching { fd.close() }
            }
        }
    }

    private fun resolveIconResourceNames(
        ctx: Context,
        pkg: String,
        ruleUserId: Int,
        allUsers: List<Int>
    ): List<String> {
        val pm = ctx.packageManager
        val usersToTry = LinkedHashSet<Int>().apply {
            add(ruleUserId)
            addAll(allUsers)
        }
        var ai: ApplicationInfo? = null
        for (u in usersToTry) {
            ai = runCatching {
                XposedHelpers.callMethod(pm, "getApplicationInfoAsUser", pkg, 0, u) as? ApplicationInfo
            }.getOrNull()
            if (ai != null) break
        }
        if (ai == null) {
            ai = runCatching { pm.getApplicationInfo(pkg, 0) }.getOrNull() ?: return emptyList()
        }
        val res = runCatching { pm.getResourcesForApplication(ai) }.getOrNull() ?: return emptyList()
        val ids = LinkedHashSet<Int>()
        if (ai.icon != 0) ids.add(ai.icon)
        val launchIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setPackage(pkg)
        @Suppress("UNCHECKED_CAST")
        val resolved = runCatching {
            XposedHelpers.callMethod(
                pm,
                "queryIntentActivitiesAsUser",
                launchIntent,
                PackageManager.MATCH_DISABLED_COMPONENTS,
                ruleUserId
            ) as? List<android.content.pm.ResolveInfo>
        }.getOrNull().orEmpty()
        for (ri in resolved) {
            val info = ri.activityInfo ?: continue
            if (info.icon == 0) continue
            val cn = ComponentName(info.packageName, info.name)
            val state = runCatching {
                XposedHelpers.callMethod(pm, "getComponentEnabledSetting", cn, ruleUserId) as? Int
            }.getOrNull() ?: runCatching { pm.getComponentEnabledSetting(cn) }.getOrNull()
            val enabled = when (state) {
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> true
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED_USER,
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED_UNTIL_USED -> false
                else -> info.enabled
            }
            if (enabled) ids.add(info.icon)
        }

        val outNames = LinkedHashSet<String>()
        for (id in ids) {
            val adaptiveFgBg = readAdaptiveLayerIds(res, id)
            if (adaptiveFgBg != null) {
                val (fgId, bgId) = adaptiveFgBg
                val fgName = if (fgId != 0) runCatching { res.getResourceName(fgId) }.getOrNull() else null
                val bgName = if (bgId != 0) runCatching { res.getResourceName(bgId) }.getOrNull() else null
                if (fgName != null && bgName != null && fgName.startsWith("$pkg:") && bgName.startsWith("$pkg:")) {
                    val isBgColor = runCatching { res.getResourceTypeName(bgId) == "color" }.getOrDefault(false)
                    if (!isBgColor) {
                        outNames.add(fgName)
                        outNames.add(bgName)
                        continue
                    }
                }
            }
            val flatName = runCatching { res.getResourceName(id) }.getOrNull()
            if (flatName != null) outNames.add(flatName)
        }
        return outNames.toList()
    }

    private fun readAdaptiveLayerIds(res: Resources, id: Int): Pair<Int, Int>? {
        val p = try {
            res.getXml(id)
        } catch (_: Throwable) {
            return null
        }
        return try {
            var fg = 0
            var bg = 0
            var ev = p.eventType
            while (ev != XmlPullParser.END_DOCUMENT) {
                if (ev == XmlPullParser.START_TAG) {
                    if (p.depth == 1 && p.name != "adaptive-icon") return null
                    if (p.depth == 2) {
                        val ref = p.getAttributeResourceValue(ANDROID_NS, "drawable", 0)
                        when (p.name) {
                            "foreground" -> fg = ref
                            "background" -> bg = ref
                        }
                    }
                }
                ev = p.next()
            }
            fg to bg
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { p.close() }
        }
    }

    private fun removeAllTrackedOverlays(ctx: Context, a: OverlayApi) {
        for (key in appliedSignatures.keys.toList()) {
            unregisterOverlayByInstanceKey(ctx, a, key)
            appliedSignatures.remove(key)
        }
    }

    private fun unregisterOverlayByInstanceKey(ctx: Context, a: OverlayApi, instanceKey: String) {
        val colonIdx = instanceKey.lastIndexOf(':')
        val pkg = if (colonIdx > 0) instanceKey.substring(0, colonIdx) else instanceKey
        val userId = if (colonIdx > 0) instanceKey.substring(colonIdx + 1).toIntOrNull() ?: 0 else 0
        val ovName = overlayName(pkg, userId)
        val om = overlayManager(ctx) ?: return
        val identity = Binder.clearCallingIdentity()
        try {
            val id = a.idCtor.newInstance("android", ovName)
            val tx = a.txBuilderCtor.newInstance()
            a.txUnregister.invoke(tx, id)
            a.commit.invoke(om, a.txBuild.invoke(tx))
        } catch (_: Throwable) {
        } finally {
            runCatching { iconFile(pkg, userId).delete() }
            Binder.restoreCallingIdentity(identity)
        }
    }

    private fun writeAtomicWorldReadable(target: File, bytes: ByteArray) {
        val tmp = File(target.parentFile, ".${target.name}.tmp")
        FileOutputStream(tmp).use { it.write(bytes) }
        tmp.setReadable(true, false)
        if (!tmp.renameTo(target)) {
            target.writeBytes(bytes)
            tmp.delete()
        }
        target.setReadable(true, false)
    }

    private fun isSelinuxError(t: Throwable): Boolean {
        var cur: Throwable? = t
        while (cur != null) {
            if (cur is DeadObjectException || cur is SecurityException) return true
            cur = cur.cause.takeIf { it !== cur }
        }
        val msg = t.toString().lowercase()
        return "deadobject" in msg || "unable to open" in msg || "commit failed" in msg ||
            "securityexception" in msg || "permission denied" in msg || "idmap" in msg
    }
}
