package tech.hookin.challengor.data.sync

/** An in-memory sync root. [failWith] makes every call throw, e.g. to test being offline. */
class FakeSyncBackend : SyncBackend {
    val files = LinkedHashMap<String, ByteArray>()
    private val versions = HashMap<String, Int>()
    var writes = 0
        private set
    val reads = mutableListOf<String>()
    var failWith: SyncException? = null

    override suspend fun list(folder: String): List<RemoteEntry> {
        failWith?.let { throw it }
        val prefix = "$folder/"
        return files.keys.filter { it.startsWith(prefix) && '/' !in it.removePrefix(prefix) }.sorted().map { entry(it) }
    }

    override suspend fun read(path: String): ByteArray? {
        failWith?.let { throw it }
        reads += path
        return files[path]
    }

    override suspend fun write(path: String, bytes: ByteArray): RemoteEntry {
        failWith?.let { throw it }
        writes++
        files[path] = bytes
        versions[path] = (versions[path] ?: 0) + 1
        return entry(path)
    }

    override suspend fun delete(path: String) {
        failWith?.let { throw it }
        files.remove(path)
        versions.remove(path)
    }

    fun text(path: String): String? = files[path]?.decodeToString()

    private fun entry(path: String) =
        RemoteEntry(path.substringAfterLast('/'), files.getValue(path).size.toLong(), "v${versions[path]}")
}

/** A folder provider that always opens [backend]. */
class FakeSyncProvider(
    val backend: SyncBackend,
    override val kind: SyncProviderKind = SyncProviderKind.FOLDER,
) : SyncProvider {
    override val isSupported = true
    override val displayName = "Fake folder"
    var opened = 0
        private set

    override suspend fun open(link: SyncLink): SyncBackend {
        opened++
        return backend
    }
}

val fakeLink = SyncLink(SyncProviderKind.FOLDER, token = "/fake", label = "Fake")
