package app.template.patches.youtube

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.AppTarget
import app.morphe.patcher.patch.ApkFileType
import app.morphe.patcher.patch.Compatibility
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.patch.classDefByOrNull
import app.morphe.patcher.patch.classDefForEach
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.patch.patch
import app.morphe.patcher.patch.resourceXml
import app.morphe.patcher.patch.resourceXmlOrNull
import app.morphe.patcher.patch.stringOption
import app.morphe.patcher.util.returnEarly

private const val EXTENSION_CLASS =
    "Lapp/template/extension/ytwithheld/WithheldRelay;"

private const val SETTINGS_ACTIVITY_CLASS =
    "app.template.extension.ytwithheld.WithheldSettingsActivity"

private const val RESTART_ACTIVITY_CLASS =
    "app.template.extension.ytwithheld.WithheldRestartActivity"

private const val SETTINGS_PREF_KEY = "yt_withheld_settings"
private const val SETTINGS_CATEGORY_KEY = "yt_withheld_settings_category"

private val COMPATIBILITY_YOUTUBE = Compatibility(
    name = "YouTube",
    packageName = "com.google.android.youtube",
    apkFileType = ApkFileType.APK_REQUIRED,
    appIconColor = 0xFF0033,
    signatures = setOf(
        // Android 13+
        "5aad2bee6db95d17e05a08d7d1e64c10a1511879154483916b6ae6c7fd9cb0c6",
        // Android 7+
        "3d7a1223019aa39d9ea0e3436ab7c0896bfb4fb679f4de5fe7c23f326c8f994a",
    ),
    targets = listOf(
        // version = null: compatible with every YouTube version, so Morphe
        // keeps the patch listed instead of excluding it when YouTube
        // updates. The hook matches by Cronet superclass and constructor
        // shape, not by version; if a future build breaks that shape,
        // patching fails loudly instead of silently doing nothing.
        AppTarget(
            version = null,
            minSdk = 29,
        ),
    ),
)

/**
 * Cronet request builder base classes. In YouTube 21.50.524 the concrete
 * builders are obfuscated (verified in the stock APK: a final class extending
 * ExperimentalUrlRequest$Builder with constructor
 * (String, UrlRequest$Callback, Executor, <engine>), and the matching
 * BidirectionalStream builder), so they are found by superclass and
 * constructor shape instead of by name. The request URL is p1 in both.
 */
private val CRONET_BUILDER_SUPERCLASSES = setOf(
    "Lorg/chromium/net/UrlRequest\$Builder;",
    "Lorg/chromium/net/ExperimentalUrlRequest\$Builder;",
    "Lorg/chromium/net/BidirectionalStream\$Builder;",
    "Lorg/chromium/net/ExperimentalBidirectionalStream\$Builder;",
)

private fun extensionMethod(name: String) =
    Fingerprint(definingClass = EXTENSION_CLASS, name = name).method

/** Merges the relay extension into the app. Not selectable on its own. */
private val withheldExtensionPatch = bytecodePatch {
    extendWith("extensions/extension.mpe")
}

private fun resolveApplicationDescriptor(packageName: String, rawAppName: String?): String? {
    val name = rawAppName?.trim().orEmpty()
    if (name.isEmpty()) return null
    val fullName = when {
        name.startsWith(".") -> packageName + name
        !name.contains(".") -> "$packageName.$name"
        else -> name
    }
    return "L${fullName.replace('.', '/')};"
}

@Suppress("unused")
val bypassWithheldPatch = patch(
    name = "Bypass country withheld restrictions",
    description = "Routes YouTube Innertube API requests through your own relay " +
        "(for example a Cloudflare Worker you deploy yourself) so channels and videos " +
        "withheld in your country open. Adds a settings entry inside YouTube Settings " +
        "to toggle the relay, change the URL, keep offline downloads direct, and restart YouTube. " +
        "Streaming and images stay direct. Leave the relay URL empty to disable; no relay is bundled, for your privacy.",
    default = false,
) {
    compatibleWith(COMPATIBILITY_YOUTUBE)

    dependsOn(withheldExtensionPatch)

    val apiRelayUrl by stringOption(
        key = "apiRelayUrl",
        default = "",
        title = "Serverless API relay URL (no VPN)",
        description = "Optional HTTPS relay URL (e.g. your own Cloudflare Worker) baked in as the " +
            "initial default. You can enable/disable or change it anytime inside YouTube Settings. " +
            "Keep it private. Leave empty to disable by default.",
    )

    execute {
        val resolvedRelayUrl = apiRelayUrl?.trim().orEmpty().let { raw ->
            when {
                raw.equals("NONE", ignoreCase = true) || raw.equals("OFF", ignoreCase = true) -> ""
                else -> raw
            }
        }
        extensionMethod("getRelayUrl").returnEarly(resolvedRelayUrl)

        // Rewrite the request URL at the top of every concrete Cronet request
        // builder constructor. At least one must be found, otherwise the patch
        // would silently do nothing.
        var hooked = 0
        classDefForEach { classDef ->
            if (classDef.superclass !in CRONET_BUILDER_SUPERCLASSES) return@classDefForEach
            // Skip Cronet's own abstract API classes; only concrete builders.
            if (classDef.type.startsWith("Lorg/chromium/net/")) return@classDefForEach

            for (method in mutableClassDefBy(classDef).methods) {
                if (method.name != "<init>") continue
                val params = method.parameterTypes
                if (params.size != 4) continue
                if (params[0] != "Ljava/lang/String;") continue
                if (!params[1].endsWith("\$Callback;")) continue
                if (params[2] != "Ljava/util/concurrent/Executor;") continue

                method.addInstructions(
                    0,
                    """
                        invoke-static { p1 }, $EXTENSION_CLASS->rewriteUrl(Ljava/lang/String;)Ljava/lang/String;
                        move-result-object p1
                    """.trimIndent(),
                )
                hooked++
            }
        }

        check(hooked > 0) {
            "No Cronet request builder constructor found in this YouTube build"
        }

        // Register our non-exported settings activity without touching GoogleApiActivity,
        // so we do not conflict with official Morphe patches.
        var manifestPackage: String = COMPATIBILITY_YOUTUBE.packageName ?: "com.google.android.youtube"
        var appClassDescriptor: String? = null
        resourceXml("AndroidManifest.xml").use { manifest ->
            manifest.root.attribute("package")?.takeIf { it.isNotBlank() }?.let {
                manifestPackage = it
            }
            val application = manifest.elements("application").first()
            appClassDescriptor = resolveApplicationDescriptor(
                manifestPackage,
                application.attribute("android:name"),
            )

            val alreadyRegistered = application.children("activity").any {
                it.attribute("android:name") == SETTINGS_ACTIVITY_CLASS
            }
            if (!alreadyRegistered) {
                application.appendChild("activity") {
                    setAttribute("android:name", SETTINGS_ACTIVITY_CLASS)
                    setAttribute("android:label", "Country withheld bypass")
                    setAttribute("android:exported", "false")
                    setAttribute("android:configChanges", "orientation|screenSize|keyboardHidden")
                    setAttribute("android:theme", "@android:style/Theme.Material.NoActionBar")
                }
            }

            val restartRegistered = application.children("activity").any {
                it.attribute("android:name") == RESTART_ACTIVITY_CLASS
            }
            if (!restartRegistered) {
                application.appendChild("activity") {
                    setAttribute("android:name", RESTART_ACTIVITY_CLASS)
                    setAttribute("android:exported", "false")
                    setAttribute("android:excludeFromRecents", "true")
                    setAttribute("android:process", ":ytwithheld_restart")
                    setAttribute("android:theme", "@android:style/Theme.Translucent.NoTitleBar")
                }
            }
        }

        // Initialize SharedPreferences early in Application.onCreate() when available.
        // WithheldRelay also falls back to ActivityThread.currentApplication().
        var currentType = appClassDescriptor
        val visited = mutableSetOf<String>()
        while (currentType != null && currentType != "Landroid/app/Application;" && visited.add(currentType)) {
            val classDef = classDefByOrNull(currentType) ?: break
            val hasConcreteOnCreate = classDef.methods.any {
                it.name == "onCreate" &&
                    it.parameterTypes.isEmpty() &&
                    it.returnType == "V" &&
                    it.implementation != null
            }
            if (hasConcreteOnCreate) {
                val onCreate = mutableClassDefBy(classDef).methods.first {
                    it.name == "onCreate" &&
                        it.parameterTypes.isEmpty() &&
                        it.returnType == "V"
                }
                onCreate.addInstructions(
                    0,
                    "invoke-static { p0 }, $EXTENSION_CLASS->init(Landroid/content/Context;)V",
                )
                break
            }
            currentType = classDef.superclass
        }
    }

    finalize {
        // Read the final manifest package here so clones / renamed packages work automatically.
        var targetPackage: String = COMPATIBILITY_YOUTUBE.packageName ?: "com.google.android.youtube"
        resourceXml("AndroidManifest.xml").use { manifest ->
            manifest.root.attribute("package")?.takeIf { it.isNotBlank() }?.let {
                targetPackage = it
            }
        }

        fun app.morphe.patcher.xml.XmlElement.addWithheldPreference(index: Int) {
            insertChild(index, "Preference") {
                setAttribute("android:key", SETTINGS_PREF_KEY)
                setAttribute("android:title", "Country withheld bypass")
                setAttribute("android:summary", "Toggle relay, edit URL, offline downloads bypass")
                appendChild("intent") {
                    setAttribute("android:targetPackage", targetPackage)
                    setAttribute("android:targetClass", SETTINGS_ACTIVITY_CLASS)
                }
            }
        }

        var modified = false

        resourceXmlOrNull("res/xml/settings_fragment.xml")?.use { xml ->
            if (xml.elementByAttributeOrNull("android:key", SETTINGS_PREF_KEY) == null) {
                xml.elements("PreferenceScreen").first().addWithheldPreference(0)
            }
            modified = true
        }

        resourceXmlOrNull("res/xml/settings_fragment_cairo.xml")?.use { xml ->
            if (xml.elementByAttributeOrNull("android:key", SETTINGS_PREF_KEY) == null) {
                xml.elements("PreferenceScreen").first().insertChild(0, "PreferenceCategory") {
                    setAttribute("android:key", SETTINGS_CATEGORY_KEY)
                    setAttribute("android:title", "Country withheld bypass")
                    addWithheldPreference(0)
                }
            }
            modified = true
        }

        if (!modified) {
            throw PatchException(
                "Neither res/xml/settings_fragment.xml nor res/xml/settings_fragment_cairo.xml found"
            )
        }
    }
}
