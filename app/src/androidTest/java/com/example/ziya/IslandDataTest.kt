package com.example.ziya

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import android.graphics.Bitmap
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.File
import java.io.InputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Instrumented data tests. They use real packaged assets, real loopback HTTP, real ZIP files,
 * real SHA-256 and isolated UUID preferences/files. No production URL, credentials, network
 * generation, app reset or Gradle command is used.
 */
@RunWith(AndroidJUnit4::class)
class IslandDataTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val saveKey = "ziya-island:v1"
    private val spring = Entry("春", "chūn", listOf("春天", "春风"), "一年中天气渐渐暖和的季节。", "nature")
    private val summer = Entry("夏", "xià", listOf("夏天", "夏季"), "一年中天气炎热的季节。", "nature")
    private val autumn = Entry("秋", "qiū", listOf("秋天", "秋风"), "一年中天气凉爽、树叶飘落的季节。", "nature")

    @Test
    fun packagedAssets_matchInitialStoreAndStories() = isolated { sandbox ->
        val store = GameStore(sandbox)
        val packaged = JSONArray(asset("characters.json"))
        val readings = JSONObject(asset("pinyin-readings.json"))
        val strokes = JSONArray(asset("stroke-characters.json")).strings().toSet()
        val scenes = JSONArray(asset("story-scenes.json")).strings().toSet()
        assertTrue(packaged.length() > 0)
        assertEquals(packaged.length(), store.entries.size)
        store.entries.forEachIndexed { index, entry ->
            val raw = packaged.getJSONObject(index)
            assertEquals(Entry(raw.getString("char"), raw.getString("pinyin"),
                raw.getJSONArray("words").strings(), raw.getString("meaning"), raw.getString("category")), entry)
            assertTrue("Missing packaged reading for ${entry.char}",
                entry.pinyin in readings.getJSONArray(entry.char).strings())
            assertTrue("Missing packaged stroke index for ${entry.char}", entry.char in strokes)
        }
        assertFalse(spring.char in store.builtinChars)
        assertFalse(summer.char in store.builtinChars)
        assertTrue(readings.has(spring.char))

        val stories = JSONObject(asset("character-stories.json"))
        val keys = stories.keys()
        var parsed = 0
        while (keys.hasNext()) {
            val char = keys.next()
            val entry = store.entries.firstOrNull { it.char == char } ?: continue
            val story = StoryAssets.story(sandbox, entry, store.content)
            assertEquals("Story $char must keep three frames", 3, story.frames.size)
            assertTrue("Story $char has an unknown scene", story.scene in scenes)
            parsed++
        }
        assertTrue(parsed > 0)
        val spokenTexts = buildSet {
            add("从圆点出发，顺着箭头写。")
            store.entries.forEach { entry ->
                add(entry.char)
                addAll(entry.words)
            }
            val packagedStories = JSONObject(asset("character-stories.json"))
            val storyKeys = packagedStories.keys()
            while (storyKeys.hasNext()) {
                packagedStories.getJSONObject(storyKeys.next()).getJSONArray("frames").strings().forEach(::add)
            }
        }
        spokenTexts.forEach { text ->
            context.assets.openFd("voice/${sha256(text.toByteArray(Charsets.UTF_8))}.mp3").use {
                assertTrue("Voice clip for '$text' must be stored uncompressed", it.length > 0)
            }
        }
        listOf("correct", "character_complete", "treasure").forEach { effect ->
            context.assets.openFd("audio-effects/$effect.wav").use { descriptor ->
                assertTrue("Offline effect must be uncompressed: $effect", descriptor.length > 44)
            }
            context.assets.open("audio-effects/$effect.wav").use { input ->
                val header = ByteArray(12)
                assertEquals(12, input.read(header))
                assertEquals("RIFF", String(header, 0, 4, Charsets.US_ASCII))
                assertEquals("WAVE", String(header, 8, 4, Charsets.US_ASCII))
            }
        }
        assertNull(store.warning)
    }

    @Test(timeout = 90_000)
    fun refreshV1_verifiesManifestSizeHash_andAppliesNewContent() = isolated { sandbox ->
        HttpFixture().use { fixture ->
            val packaged = JSONArray(asset("characters.json"))
            val entries = packaged.plus(spring, summer)
            val frames = listOf("春天来了，小草发芽。", "春风吹过，花朵开放。", "一年之计在于春。")
            val archive = zip(entries, JSONObject().put("春", story("sun", frames)),
                mapOf("sun" to png(2, 2)))
            val manifest = manifest(1, archive)
            fixture.put("/manifest.json", manifest)
            fixture.put("/content-1.zip", archive)

            val repository = ContentRepository(sandbox)
            val store = GameStore(sandbox)
            val snapshot = requireNotNull(refresh(repository, fixture, 0, store::validateContent)) {
                "Version 1 must be accepted"
            }
            assertEquals(1L, snapshot.version)
            assertEquals(1L, repository.load().version)
            assertEquals(packaged.length() + 2, snapshot.entries.size)
            assertEquals(packaged.strings("char"), snapshot.entries.take(packaged.length()).map { it.char })
            val downloadedSpring = snapshot.entries.single { it.char == spring.char }
            assertEquals(spring.pinyin, downloadedSpring.pinyin)
            assertEquals(spring.words, downloadedSpring.words)
            assertFalse(spring.char in store.builtinChars)
            assertEquals(frames, snapshot.stories.getValue(spring.char).frames)
            assertTrue("Story scene must be available to Contents", "sun" in snapshot.scenes)

            // The repository only accepts bytes that exactly match the manifest.
            val saved = requireNotNull(snapshot.archive) { "Snapshot must keep its immutable archive" }
            val manifestJson = JSONObject(fixture.body("/manifest.json").toString(Charsets.UTF_8))
            assertEquals(archive.size.toLong(), manifestJson.getLong("size"))
            assertEquals(sha256(archive), manifestJson.getString("sha256"))
            assertEquals(manifestJson.getLong("size"), saved.length())
            assertEquals(manifestJson.getString("sha256"), sha256(saved.readBytes()))

            val remoteStory = StoryAssets.story(sandbox, downloadedSpring, snapshot)
            assertEquals(frames, remoteStory.frames)
            val remoteImage = requireNotNull(StoryAssets.image(sandbox, "sun", snapshot)) {
                "Remote story icon must decode"
            }
            assertEquals(2, remoteImage.width)

            instrumentation.runOnMainSync { store.applyContent(snapshot) }
            assertEquals(1L, store.content.version)
            assertEquals(packaged.strings("char"),
                store.entries.take(packaged.length()).map { it.char })
            assertEquals(packaged.length(), store.entries.indexOfFirst { it.char == spring.char })
            assertTrue(store.entries.any { it.char == summer.char })
            store.validateContent(snapshot)

            // Re-reading the same version is a no-op and never downloads the archive again.
            val archiveRequests = fixture.zipRequests
            refresh(repository, fixture, 1, store::validateContent)
            assertEquals(archiveRequests, fixture.zipRequests)
            assertEquals(1L, repository.load().version)
            assertEquals(packaged.length() + 2, store.entries.size)
        }
    }

    @Test(timeout = 90_000)
    fun refreshV2_appendsStory_andOfflineRebuildKeepsProgress() = isolated { sandbox ->
        HttpFixture().use { fixture ->
            val packaged = JSONArray(asset("characters.json"))
            val v1Entries = packaged.plus(spring, summer)
            val v1Archive = zip(v1Entries, JSONObject().put("春", story("sun", listOf("一", "二", "三"))))
            fixture.put("/manifest.json", manifest(1, v1Archive))
            fixture.put("/content-1.zip", v1Archive)

            val repository = ContentRepository(sandbox)
            val store = GameStore(sandbox)
            val v1 = requireNotNull(refresh(repository, fixture, 0, store::validateContent))
            instrumentation.runOnMainSync { store.applyContent(v1) }
            val known = store.entries.take(3).map { it.char }.toSet()
            store.updateProgress(Progress(known = known, traced = known, stars = 7,
                reviewedThrough = 3, stationEnds = listOf(3)))
            assertNull(store.warning)

            val v2Frames = listOf("秋天的树叶黄了。", "秋风吹来，果实成熟。", "秋天是收获的季节。")
            val v2Entries = packaged.plus(spring, summer, autumn)
            val v2Archive = zip(v2Entries, JSONObject()
                .put("春", story("sun", listOf("春风", "春雨", "春花")))
                .put("秋", story("fire", v2Frames)))
            fixture.put("/manifest.json", manifest(2, v2Archive))
            fixture.put("/content-2.zip", v2Archive)

            val v2 = requireNotNull(refresh(repository, fixture, repository.load().version, store::validateContent)) {
                "Version 2 append must be accepted"
            }
            assertEquals(2L, v2.version)
            assertEquals(v2Frames, v2.stories.getValue(autumn.char).frames)
            assertTrue("New story scene must be available to Contents", "fire" in v2.scenes)
            assertTrue(v2.entries.any { it.char == autumn.char })
            instrumentation.runOnMainSync { store.applyContent(v2) }

            assertEquals(2L, store.content.version)
            assertEquals(known, store.progress.known)
            assertEquals(known, store.progress.traced)
            assertEquals(7, store.progress.stars)
            assertEquals(3, store.progress.reviewedThrough)
            assertEquals(listOf(3), store.progress.stationEnds)
            assertEquals(packaged.length(), store.entries.indexOfFirst { it.char == spring.char })
            assertEquals(packaged.length() + 2, store.entries.indexOfFirst { it.char == autumn.char })
            assertEquals(v2Frames, StoryAssets.story(sandbox, autumn, store.content).frames)

            // A new store for the next process run: same isolated prefs, cached content only.
            val cached = repository.load()
            assertEquals(2L, cached.version)
            val rebuilt = GameStore(sandbox, cached)
            assertNull(rebuilt.warning)
            assertEquals(2L, rebuilt.content.version)
            assertTrue(rebuilt.entries.any { it.char == autumn.char })
            assertEquals(known, rebuilt.progress.known)
            assertEquals(known, rebuilt.progress.traced)
            assertEquals(7, rebuilt.progress.stars)
            assertEquals(3, rebuilt.progress.reviewedThrough)
            assertEquals(listOf(3), rebuilt.progress.stationEnds)
            assertEquals(v2Frames, StoryAssets.story(sandbox, autumn, rebuilt.content).frames)
        }
    }

    @Test(timeout = 120_000)
    fun badShaBadFormatDeleteAndReorder_keepLastGoodCacheAndRoute() = isolated { sandbox ->
        HttpFixture().use { fixture ->
            val packaged = JSONArray(asset("characters.json"))
            val goodEntries = packaged.plus(spring, summer)
            val goodFrames = listOf("春天", "春风", "春雨")
            val goodArchive = zip(goodEntries, JSONObject().put("春", story("sun", goodFrames)))
            fixture.put("/manifest.json", manifest(1, goodArchive))
            fixture.put("/content-1.zip", goodArchive)

            val repository = ContentRepository(sandbox)
            val store = GameStore(sandbox)
            val v1 = requireNotNull(refresh(repository, fixture, 0, store::validateContent))
            instrumentation.runOnMainSync { store.applyContent(v1) }
            val routeBefore = store.entries.toList()

            fun reject(version: Long, archive: ByteArray, manifestBytes: ByteArray) {
                fixture.put("/manifest.json", manifestBytes)
                fixture.put("/content-$version.zip", archive)
                val rejected = runCatching { refresh(repository, fixture, 1, store::validateContent) }
                assertTrue("Malformed v$version must be rejected", rejected.isFailure)
                assertEquals("Rejected v$version must not replace last-good", 1L, repository.load().version)
                assertEquals(routeBefore, store.entries)
                assertEquals(1L, store.content.version)
            }

            // Wrong SHA-256, even with a correctly sized archive.
            val badShaArchive = zip(goodEntries.plus(autumn), JSONObject().put("秋", story("fire", goodFrames)))
            reject(2, badShaArchive, manifest(2, badShaArchive, sha = "0".repeat(64)))

            // Invalid characters.json shape inside an otherwise valid ZIP/manifest.
            val badFormatArchive = zipFiles(mapOf("characters.json" to "{}".toByteArray(Charsets.UTF_8)))
            reject(3, badFormatArchive, manifest(3, badFormatArchive))

            // Reordering already installed remote characters would move a learned route.
            val reordered = packaged.plus(summer, spring)
            val reorderedArchive = zip(reordered, JSONObject().put("春", story("sun", goodFrames)))
            reject(4, reorderedArchive, manifest(4, reorderedArchive))

            // Dropping an installed remote character is rejected for the same reason.
            val deleted = packaged.plus(spring)
            val deletedArchive = zip(deleted, JSONObject().put("春", story("sun", goodFrames)))
            reject(5, deletedArchive, manifest(5, deletedArchive))

            val cached = repository.load()
            assertEquals(1L, cached.version)
            assertEquals(routeBefore.map { it.char }, cached.entries.map { it.char })
            assertEquals(goodFrames, cached.stories.getValue(spring.char).frames)
            val rebuilt = GameStore(sandbox, cached)
            assertEquals(routeBefore, rebuilt.entries)
            assertEquals(goodFrames, StoryAssets.story(sandbox, spring, rebuilt.content).frames)
        }
    }

    @Test
    fun legacyApprovedCustomKeepsPlaceAndStory_andCorruptSaveIsNeverOverwritten() {
        isolated { sandbox ->
            HttpFixture().use { fixture ->
                val packaged = JSONArray(asset("characters.json"))
                val legacySpring = spring.copy(meaning = "家长审核过的本地春天释义。")
                val legacyProgress = Progress(
                    known = setOf("日", "月", "山", "春"), traced = setOf("日", "月", "山", "春"),
                    stars = 5, reviewedThrough = 3, stationEnds = listOf(3)
                )
                val prefs = sandbox.getSharedPreferences("ziya-island", Context.MODE_PRIVATE)
                assertTrue(prefs.edit().putString(saveKey, legacySave(legacySpring, legacyProgress)).commit())

                // Remote metadata may not move or replace the parent-approved local entry.
                val remoteSpring = spring.copy(meaning = "远端内容里的春天故事释义。")
                val frames = listOf("本地春天的故事。", "家长审核的春天。", "远端三帧故事。")
                val archive = zip(packaged.plus(remoteSpring), JSONObject().put("春", story("sun", frames)))
                fixture.put("/manifest.json", manifest(10, archive))
                fixture.put("/content-10.zip", archive)

                val repository = ContentRepository(sandbox)
                val snapshot = requireNotNull(refresh(repository, fixture, 0) { })
                val store = GameStore(sandbox, snapshot)
                assertNull(store.warning)
                assertEquals(packaged.length(), store.entries.indexOfFirst { it.char == legacySpring.char })
                assertEquals(legacySpring, store.entries.first { it.char == legacySpring.char })
                assertEquals(legacyProgress.known, store.progress.known)
                assertEquals(legacyProgress.traced, store.progress.traced)
                assertEquals(legacyProgress.stars, store.progress.stars)
                assertEquals(legacyProgress.stationEnds, store.progress.stationEnds)
                assertEquals(frames, StoryAssets.story(sandbox, legacySpring, store.content).frames)
            }
        }
        isolated { sandbox ->
            val prefs = sandbox.getSharedPreferences("ziya-island", Context.MODE_PRIVATE)
            listOf("{broken-json", "{\"version\":999}").forEach { raw ->
                assertTrue(prefs.edit().putString(saveKey, raw).commit())
                val store = GameStore(sandbox)
                assertFalse(store.warning.isNullOrBlank())
                store.updateProgress(Progress(stars = 2))
                assertEquals(raw, prefs.getString(saveKey, null))
                assertFalse(GameStore(sandbox).warning.isNullOrBlank())
            }
        }
    }

    @Test(timeout = 90_000)
    fun publishedCatalog_addsFiftyCharactersAndKeepsCompletedRoute() = isolated { sandbox ->
        val source = instrumentation.context.assets
        val entries = JSONArray(source.open("characters.json").bufferedReader(Charsets.UTF_8).use { it.readText() })
        val stories = JSONObject(source.open("character-stories.json").bufferedReader(Charsets.UTF_8).use { it.readText() })
        val icons = source.list("story-icons")!!.associate { name ->
            name.removeSuffix(".png") to source.open("story-icons/$name").use { it.readBytes() }
        }
        val store = GameStore(sandbox)
        val original = store.entries.toList()
        val known = original.map { it.char }.toSet()
        store.updateProgress(Progress(known = known, traced = known, stars = 120,
            reviewedThrough = original.size, lastChar = original.last().char))
        assertNull(store.warning)
        val progress = store.progress

        HttpFixture().use { fixture ->
            val archive = zip(entries, stories, icons)
            fixture.put("/manifest.json", manifest(2, archive))
            fixture.put("/content-2.zip", archive)
            val repository = ContentRepository(sandbox)
            val snapshot = requireNotNull(refresh(repository, fixture, 0, store::validateContent))
            instrumentation.runOnMainSync { store.applyContent(snapshot) }

            assertEquals(110, store.entries.size)
            assertEquals(original, store.entries.take(original.size))
            assertEquals("风花草叶林河海石田竹大小上下左右前后多少我你他她子女老师家友来去出入开关吃喝学爱早晚白红黑好生字包球",
                store.entries.drop(original.size).joinToString("") { it.char })
            assertEquals(110, snapshot.stories.size)
            store.entries.drop(original.size).forEach { entry ->
                val story = StoryAssets.story(sandbox, entry, snapshot)
                assertEquals(3, story.frames.size)
                val image = requireNotNull(StoryAssets.image(sandbox, story.scene, snapshot))
                assertEquals(720, image.width)
                assertEquals(600, image.height)
                val question = store.round(listOf(entry), "picture").single()
                assertEquals("picture", question.kind)
                assertEquals(3, question.options.size)
            }
            val restored = GameStore(sandbox, repository.load())
            assertNull(restored.warning)
            assertEquals(store.entries, restored.entries)
            assertEquals(progress, restored.progress)
            assertEquals("风", restored.journey().next?.char)
        }
    }

    private fun refresh(
        repository: ContentRepository,
        fixture: HttpFixture,
        currentVersion: Long,
        validate: (ContentSnapshot) -> Unit,
    ): ContentSnapshot? = runBlocking {
        withTimeout(20_000) { repository.refresh(fixture.manifestUrl, currentVersion, validate) }
    }

    private fun asset(name: String) = context.assets.open(name).bufferedReader(Charsets.UTF_8).use { it.readText() }

    private fun JSONArray.strings(): List<String> = List(length()) { getString(it) }
    private fun JSONArray.strings(key: String): List<String> =
        List(length()) { getJSONObject(it).getString(key) }

    private fun legacySave(entry: Entry, progress: Progress): String = JSONObject()
        .put("version", 1)
        .put("progress", JSONObject().put("version", 1)
            .put("known", JSONArray(progress.known.toList()))
            .put("traced", JSONArray(progress.traced.toList()))
            .put("stars", progress.stars)
            .put("reviewedThrough", progress.reviewedThrough)
            .put("stationEnds", JSONArray(progress.stationEnds))
            .put("date", progress.date)
            .put("dailyChars", JSONArray(progress.dailyChars.toList()))
            .put("streak", progress.streak)
            .put("sound", progress.sound)
            .put("lastChar", JSONObject.NULL))
        .put("customEntries", JSONArray().put(entryJson(entry)))
        .put("pending", JSONArray())
        .put("settings", JSONObject().put("endpoint", "").put("model", ""))
        .toString()

    private fun entryJson(entry: Entry) = JSONObject()
        .put("char", entry.char).put("pinyin", entry.pinyin)
        .put("words", JSONArray(entry.words)).put("meaning", entry.meaning)
        .put("category", entry.category)

    private fun JSONArray.plus(vararg entries: Entry): JSONArray = JSONArray().also { result ->
        for (index in 0 until length()) result.put(get(index))
        entries.forEach { result.put(entryJson(it)) }
    }

    private fun story(scene: String, frames: List<String>) = JSONObject()
        .put("kind", "meaning").put("scene", scene).put("frames", JSONArray(frames))

    private fun manifest(version: Long, archive: ByteArray, sha: String = sha256(archive)) = JSONObject()
        .put("schemaVersion", 1).put("version", version)
        .put("archive", "content-$version.zip")
        .put("size", archive.size).put("sha256", sha)
        .toString().toByteArray(Charsets.UTF_8)

    private fun zip(entries: JSONArray, stories: JSONObject? = null,
                    icons: Map<String, ByteArray> = emptyMap()): ByteArray {
        val files = linkedMapOf<String, ByteArray>()
        files["characters.json"] = entries.toString().toByteArray(Charsets.UTF_8)
        if (stories != null) files["character-stories.json"] = stories.toString().toByteArray(Charsets.UTF_8)
        icons.forEach { (id, bytes) -> files["story-icons/$id.png"] = bytes }
        return zipFiles(files)
    }

    private fun zipFiles(files: Map<String, ByteArray>): ByteArray {
        val output = ByteArrayOutputStream()
        ZipOutputStream(output).use { zip ->
            files.toSortedMap().forEach { (name, bytes) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(bytes)
                zip.closeEntry()
            }
        }
        return output.toByteArray()
    }

    private fun png(width: Int, height: Int): ByteArray {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(android.graphics.Color.RED)
        return ByteArrayOutputStream().also { output ->
            check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, output))
            bitmap.recycle()
        }.toByteArray()
    }

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes)
            .joinToString("") { (it.toInt() and 0xff).toString(16).padStart(2, '0') }

    private fun isolated(block: (Sandbox) -> Unit) {
        Sandbox(context).use(block)
    }

    /** UUID-scoped prefs/files; packaged assets still come from the real APK. */
    private class Sandbox(base: Context) : ContextWrapper(base), Closeable {
        private val id = UUID.randomUUID().toString()
        private val prefix = "island-data-test-$id-"
        private val files = File(base.filesDir, prefix).apply { mkdirs() }
        private val cache = File(base.cacheDir, prefix).apply { mkdirs() }
        private val noBackup = File(base.noBackupFilesDir, prefix).apply { mkdirs() }
        private val created = mutableSetOf<String>()

        override fun getApplicationContext(): Context = this
        override fun getFilesDir(): File = files
        override fun getCacheDir(): File = cache
        override fun getNoBackupFilesDir(): File = noBackup
        override fun getDir(name: String, mode: Int): File =
            File(files, name).apply { mkdirs() }

        override fun getSharedPreferences(name: String, mode: Int): SharedPreferences {
            val isolatedName = prefix + name
            created += isolatedName
            return baseContext.getSharedPreferences(isolatedName, mode)
        }

        override fun close() {
            files.deleteRecursively()
            cache.deleteRecursively()
            noBackup.deleteRecursively()
            // Only UUID names created by this wrapper, never the user's ziya-island preferences.
            created.forEach { name -> baseContext.deleteSharedPreferences(name) }
        }
    }

    /** Real loopback on the device, one bounded HTTP exchange per connection. */
    private class HttpFixture : Closeable {
        private val server = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1")).apply {
            soTimeout = 1_000
        }
        private val routes = ConcurrentHashMap<String, ByteArray>()
        private val paths = CopyOnWriteArrayList<String>()
        @Volatile private var running = true
        private val worker = Thread({ acceptLoop() }, "island-content-http").apply {
            isDaemon = true
            start()
        }
        val manifestUrl get() = "http://127.0.0.1:${server.localPort}/manifest.json"
        val zipRequests get() = paths.count { it.endsWith(".zip") }

        fun put(path: String, body: ByteArray) {
            routes[path] = body.copyOf()
        }

        fun body(path: String): ByteArray = routes[path]?.copyOf() ?: error("Missing fixture route $path")

        private fun acceptLoop() {
            while (running) {
                val socket = try {
                    server.accept()
                } catch (_: Exception) {
                    if (running) continue else break
                }
                try {
                    socket.use(::respond)
                } catch (_: Exception) {
                    // A closing test or a failed connection must not stall the fixture.
                }
            }
        }

        private fun respond(socket: Socket) {
            socket.soTimeout = 5_000
            val input = socket.getInputStream().buffered()
            val requestLine = readLine(input) ?: return
            val path = requestLine.split(' ').getOrNull(1)?.substringBefore('?') ?: "/"
            while (true) {
                val header = readLine(input) ?: break
                if (header.isEmpty()) break
            }
            paths += path
            val body = routes[path]
            val status = if (body == null) "404 Not Found" else "200 OK"
            val type = if (path.endsWith(".zip")) "application/zip" else "application/json"
            val bytes = body ?: ByteArray(0)
            socket.getOutputStream().apply {
                write(("HTTP/1.1 $status\r\nContent-Type: $type\r\nContent-Length: ${bytes.size}\r\n" +
                    "Connection: close\r\n\r\n").toByteArray(Charsets.US_ASCII))
                write(bytes)
                flush()
            }
        }

        private fun readLine(input: InputStream): String? {
            val bytes = ByteArrayOutputStream()
            while (true) {
                val next = input.read()
                if (next < 0) return if (bytes.size() == 0) null else bytes.toString("US-ASCII")
                if (next == '\n'.code) return bytes.toString("US-ASCII").removeSuffix("\r")
                require(bytes.size() < 8_192)
                bytes.write(next)
            }
        }

        override fun close() {
            running = false
            try {
                server.close()
            } catch (_: Exception) {
            }
            worker.join(3_000)
        }
    }
}
