package org.olcbox.app.ui.splash

import java.io.File

// java.io.tmpdir is the app cache dir on Android and the user temp dir on desktop. Losing the cache only
// means the bundled splash plays once until the next refresh.
//
// Files named keep_* (the account token) must survive the OS cleaning temp folders (macOS purges unused files
// from /var/folders after a few days): they go to ~/.imba first, and to the temp folder only where there is no
// writable home (Android). The token files are readable by the owner only.
internal actual object SplashDisk {
    private fun tmpFile(name: String) = File(File(System.getProperty("java.io.tmpdir"), "imba-splash"), name)

    private fun homeFile(name: String): File? = runCatching {
        System.getProperty("user.home")?.takeIf { it.length > 1 }?.let { File(File(it, ".imba"), name) }
    }.getOrNull()

    private fun candidates(name: String): List<File> =
        if (name.startsWith("keep_")) listOfNotNull(homeFile(name), tmpFile(name)) else listOf(tmpFile(name))

    actual fun read(name: String): ByteArray? =
        candidates(name).firstNotNullOfOrNull { f -> runCatching { f.takeIf { it.isFile }?.readBytes() }.getOrNull() }

    actual fun write(name: String, bytes: ByteArray) {
        val secret = name.startsWith("keep_")
        for (f in candidates(name)) {
            val ok = runCatching {
                f.parentFile.mkdirs()
                val tmp = File(f.parentFile, "$name.tmp")
                tmp.writeBytes(bytes)
                if (secret) {
                    tmp.setReadable(false, false); tmp.setReadable(true, true)
                    tmp.setWritable(false, false); tmp.setWritable(true, true)
                }
                if (!tmp.renameTo(f)) { f.delete(); tmp.renameTo(f) }      // never leave a half-written file behind
                f.isFile
            }.getOrDefault(false)
            // a kept file lives in ONE place: drop stale copies in the other candidate locations
            if (ok) {
                if (secret) candidates(name).filter { it != f }.forEach { runCatching { it.delete() } }
                return
            }
        }
    }
}
