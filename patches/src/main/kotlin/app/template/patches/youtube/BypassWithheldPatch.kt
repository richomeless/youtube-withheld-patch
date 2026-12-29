package app.template.patches.youtube

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.AppTarget
import app.morphe.patcher.patch.ApkFileType
import app.morphe.patcher.patch.Compatibility
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.patch.classDefForEach
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.patch.patch
import app.morphe.patcher.patch.stringOption
import app.morphe.patcher.util.returnEarly

private const val EXTENSION_CLASS =
    "Lapp/template/extension/ytwithheld/WithheldRelay;"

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

@Suppress("unused")
val bypassWithheldPatch = patch(
    name = "Bypass country withheld restrictions",
    description = "Routes YouTube Innertube API requests through your own relay " +
        "(for example a Cloudflare Worker you deploy yourself) so channels and videos " +
        "withheld in your country open. Streaming and images stay direct. " +
        "Leave the relay URL empty to disable; no relay is bundled, for your privacy.",
    default = false,
) {
    compatibleWith(COMPATIBILITY_YOUTUBE)

    dependsOn(withheldExtensionPatch)

    val apiRelayUrl by stringOption(
        key = "apiRelayUrl",
        default = "",
        title = "Serverless API relay URL (no VPN)",
        description = "HTTPS relay URL (e.g. your own Cloudflare Worker) that forwards " +
            "Innertube API requests from another country. Keep it private. " +
            "Leave empty to disable.",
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
    }
}
