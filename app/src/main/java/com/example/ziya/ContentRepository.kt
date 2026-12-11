package com.example.ziya

import android.content.Context
import android.graphics.BitmapFactory
import android.util.AtomicFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URI
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.zip.ZipFile

public data class ContentSnapshot(
    val version: Long = 0,
    val entries: List<Entry> = emptyList(),
    val stories: Map<String, StoryContent> = emptyMap(),
    val scenes: Set<String> = emptySet(),
    val archive: File? = null,
)

/** Immutable archives; the AtomicFile is the only publication point. */
class ContentRepository(context: Context) {
    private val app = context.applicationContext
    private val directory = File(app.filesDir, "hot-content")
    private val pointer get() = AtomicFile(File(directory, "current"))

    fun load(): ContentSnapshot = synchronized(diskLock) {
        for (version in readPointer()) {
            try {
                return@synchronized parseArchive(archive(version), version)
            } catch (_: Exception) {
                // A damaged current archive must not hide a valid previous archive.
            }
        }
        ContentSnapshot()
    }

    suspend fun refresh(
        manifestUrl: String,
        currentVersion: Long,
        validate: (ContentSnapshot) -> Unit,
    ): ContentSnapshot? = withContext(Dispatchers.IO) {
        updateMutex.withLock {
            val coroutine = currentCoroutineContext()
            val manifestUri = checkedUri(manifestUrl)
            val manifest = connection(manifestUri).let { connection ->
                try {
                    connection.inputStream.use { jsonObject(readLimited(it, MANIFEST_LIMIT)) }
                } finally {
                    connection.disconnect()
                }
            }
            require(integer(manifest, "schemaVersion") == 1L) { "Unsupported manifest schema" }
            val version = integer(manifest, "version")
            require(version > 0) { "Invalid version" }
            val name = strictString(manifest, "archive")
            require(name == "content-$version.zip") { "Invalid archive name" }
            val size = integer(manifest, "size")
            require(size in 1..ARCHIVE_LIMIT) { "Invalid archive size" }
            val hash = strictString(manifest, "sha256")
            require(hash.matches(Regex("[0-9a-f]{64}"))) { "Invalid digest" }
            if (version <= currentVersion) return@withLock null
            val existing = load()
            if (version <= maxOf(currentVersion, existing.version)) return@withLock null
            coroutine.ensureActive()
            synchronized(diskLock) { require(directory.isDirectory || directory.mkdirs()) }
            val temporary = File.createTempFile("download-", ".tmp", directory)
            try {
                val digest = MessageDigest.getInstance("SHA-256")
                val download = connection(checkedUri(manifestUri.resolve(name).toASCIIString()))
                try {
                    require(download.contentLengthLong == -1L || download.contentLengthLong == size) {
                        "Archive Content-Length mismatch"
                    }
                    download.inputStream.use { input ->
                        temporary.outputStream().use { output ->
                            val buffer = ByteArray(32 * 1024)
                            var count = 0L
                            while (true) {
                                coroutine.ensureActive()
                                val n = input.read(buffer)
                                if (n < 0) break
                                count += n
                                require(count <= size) { "Archive exceeds declared size" }
                                digest.update(buffer, 0, n)
                                output.write(buffer, 0, n)
                            }
                            require(count == size) { "Truncated archive" }
                            output.fd.sync()
                        }
                    }
                } finally {
                    download.disconnect()
                }
                require(digest.digest().joinToString("") { "%02x".format(it.toInt() and 255) } == hash) {
                    "Archive digest mismatch"
                }
                coroutine.ensureActive()
                val parsed = parseArchive(temporary, version)
                validate(parsed)
                coroutine.ensureActive()
                synchronized(diskLock) {
                    // load() and publication share this lock, including across repository instances.
                    val previous = load().version
                    if (version <= maxOf(currentVersion, previous)) return@synchronized null
                    val destination = archive(version)
                    coroutine.ensureActive()
                    Files.move(
                        temporary.toPath(),
                        destination.toPath(),
                        StandardCopyOption.REPLACE_EXISTING,
                        StandardCopyOption.ATOMIC_MOVE,
                    )
                    val atomic = pointer
                    var stream: java.io.FileOutputStream? = null
                    try {
                        coroutine.ensureActive()
                        stream = atomic.startWrite()
                        stream.write("$version\n$previous\n".toByteArray(Charsets.UTF_8))
                        coroutine.ensureActive()
                        atomic.finishWrite(stream)
                    } catch (error: Throwable) {
                        if (stream != null) atomic.failWrite(stream)
                        throw error
                    }
                    check(readPointer().firstOrNull() == version)
                    // Cleanup is best effort; a committed pointer is never rolled back by cleanup.
                    runCatching {
                        directory.listFiles()?.forEach { file ->
                            val match = ARCHIVE_NAME.matchEntire(file.name)
                            if (match != null && match.groupValues[1].toLongOrNull() !in setOf(version, previous)) {
                                file.delete()
                            }
                        }
                    }
                    parsed.copy(archive = destination)
                }
            } finally {
                temporary.delete()
            }
        }
    }

    private fun archive(version: Long) = File(directory, "content-$version.zip")

    private fun readPointer(): List<Long> = try {
        pointer.openRead().use { input ->
            val text = readLimited(input, 128).toString(Charsets.UTF_8)
            val lines = text.trim().split('\n')
            require(lines.size in 1..2)
            lines.map { line ->
                require(line.matches(Regex("0|[1-9][0-9]{0,18}")))
                line.toLong()
            }.filter { it > 0 }.distinct()
        }
    } catch (_: Exception) {
        emptyList()
    }

    private fun parseArchive(file: File, version: Long): ContentSnapshot {
        require(file.length() in 1..ARCHIVE_LIMIT) { "Invalid archive size" }
        val bundledScenes = app.assets.open("story-scenes.json").use {
            parseScenes(jsonArray(readLimited(it, JSON_LIMIT)))
        }
        return ZipFile(file).use { zip ->
            val seen = HashSet<String>()
            val icons = HashSet<String>()
            var entries: List<Entry>? = null
            var stories: Map<String, StoryContent> = emptyMap()
            var expanded = 0L
            val members = zip.entries()
            while (members.hasMoreElements()) {
                val member = members.nextElement()
                val name = member.name
                require(seen.add(name) && seen.size <= 10002) { "Duplicate or excessive ZIP entries" }
                require(!member.isDirectory && '\\' !in name && !name.startsWith('/') &&
                    name.split('/').none { it == "." || it == ".." || it.isEmpty() }) { "Unsafe ZIP path" }
                val icon = ICON_NAME.matchEntire(name)
                require(name == "characters.json" || name == "character-stories.json" || icon != null) {
                    "Unknown ZIP entry: $name"
                }
                val limit = if (icon != null) PNG_LIMIT else JSON_LIMIT
                require(member.size in 0..limit.toLong()) { "ZIP entry too large" }
                val bytes = zip.getInputStream(member).use { readLimited(it, limit) }
                require(bytes.size.toLong() == member.size) { "ZIP size mismatch" }
                val crc = java.util.zip.CRC32().apply { update(bytes) }.value
                require(crc == member.crc) { "ZIP CRC mismatch" }
                expanded += bytes.size
                require(expanded <= ARCHIVE_LIMIT) { "Expanded archive too large" }
                when (name) {
                    "characters.json" -> entries = parseEntries(jsonArray(bytes))
                    "character-stories.json" -> stories = parseStories(jsonObject(bytes))
                    else -> {
                        require(bytes.size >= 8 && bytes.copyOfRange(0, 8).contentEquals(PNG_SIGNATURE)) { "Not a PNG" }
                        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
                        require(options.outMimeType == "image/png" && options.outWidth in 1..2048 &&
                            options.outHeight in 1..2048) { "Invalid PNG dimensions" }
                        icons.add(icon!!.groupValues[1])
                    }
                }
            }
            val scenes = bundledScenes + icons
            require(stories.values.all { it.scene in scenes }) { "Unknown story scene" }
            ContentSnapshot(version, requireNotNull(entries) { "Missing characters.json" }, stories, scenes, file)
        }
    }

    private fun parseEntries(array: JSONArray): List<Entry> {
        require(array.length() in 0..10000) { "Invalid character count" }
        return List(array.length()) { index ->
            val item = array.getJSONObject(index)
            val words = item.getJSONArray("words")
            require(words.length() <= 1000)
            Entry(
                strictString(item, "char"), strictString(item, "pinyin"),
                List(words.length()) { word ->
                    val value = words.get(word)
                    require(value is String && value.length <= 4096)
                    value
                },
                strictString(item, "meaning"), strictString(item, "category"),
            )
        }
    }

    private fun parseStories(root: JSONObject): Map<String, StoryContent> {
        require(root.length() <= 10000)
        val result = LinkedHashMap<String, StoryContent>()
        val keys = root.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            require(key.codePointCount(0, key.length) == 1 &&
                Character.UnicodeScript.of(key.codePointAt(0)) == Character.UnicodeScript.HAN) { "Invalid story key" }
            result[key] = parseStoryContent(root.getJSONObject(key))
        }
        return result
    }

    private fun parseScenes(array: JSONArray): Set<String> {
        require(array.length() <= 10000)
        return buildSet {
            for (i in 0 until array.length()) {
                val value = array.get(i)
                require(value is String && value.matches(Regex("[a-z][a-z0-9-]{0,62}")))
                require(add(value))
            }
        }
    }

    private fun checkedUri(value: String): URI {
        val uri = URI(value)
        require(uri.isAbsolute && !uri.isOpaque && uri.host != null &&
            uri.rawUserInfo == null && uri.rawQuery == null && uri.rawFragment == null &&
            (uri.scheme.equals("https", true) || uri.scheme.equals("http", true) &&
                (uri.host.equals("localhost", true) || uri.host == "127.0.0.1"))) { "Unsafe content URL" }
        require(uri.port == -1 || uri.port in 1..65535)
        return uri
    }

    private fun connection(uri: URI): HttpURLConnection {
        val connection = uri.toURL().openConnection() as HttpURLConnection
        try {
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 8000
            connection.readTimeout = 15000
            connection.requestMethod = "GET"
            connection.useCaches = false
            connection.setRequestProperty("Accept-Encoding", "identity")
            require(connection.responseCode == HttpURLConnection.HTTP_OK) { "HTTP ${connection.responseCode}" }
            require(connection.contentEncoding == null || connection.contentEncoding.equals("identity", true))
            return connection
        } catch (error: Throwable) {
            connection.disconnect()
            throw error
        }
    }

    private fun readLimited(input: InputStream, limit: Int): ByteArray {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        while (true) {
            val count = input.read(buffer)
            if (count < 0) return output.toByteArray()
            require(output.size().toLong() + count <= limit) { "Payload too large" }
            output.write(buffer, 0, count)
        }
    }

    private fun json(bytes: ByteArray): Any {
        val decoder = Charsets.UTF_8.newDecoder()
            .onMalformedInput(java.nio.charset.CodingErrorAction.REPORT)
            .onUnmappableCharacter(java.nio.charset.CodingErrorAction.REPORT)
        val text = decoder.decode(java.nio.ByteBuffer.wrap(bytes)).toString()
        val tokener = JSONTokener(text)
        val result = tokener.nextValue()
        require(tokener.nextClean() == '\u0000') { "Trailing JSON data" }
        return result
    }

    private fun jsonObject(bytes: ByteArray) = json(bytes) as? JSONObject ?: error("Expected JSON object")
    private fun jsonArray(bytes: ByteArray) = json(bytes) as? JSONArray ?: error("Expected JSON array")
    private fun strictString(obj: JSONObject, key: String): String {
        val value = obj.get(key)
        require(value is String && value.length <= 4096) { "Invalid $key" }
        return value
    }
    private fun integer(obj: JSONObject, key: String): Long {
        val value = obj.get(key)
        require(value is Int || value is Long) { "Invalid integer: $key" }
        return (value as Number).toLong()
    }

    private companion object {
        val diskLock = Any()
        val updateMutex = Mutex()
        const val ARCHIVE_LIMIT = 128L * 1024 * 1024
        const val JSON_LIMIT = 16 * 1024 * 1024
        const val PNG_LIMIT = 4 * 1024 * 1024
        const val MANIFEST_LIMIT = 16 * 1024
        val ARCHIVE_NAME = Regex("content-([1-9][0-9]*)\\.zip")
        val ICON_NAME = Regex("story-icons/([a-z][a-z0-9-]{0,62})\\.png")
        val PNG_SIGNATURE = byteArrayOf(0x89.toByte(), 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a)
    }
}
