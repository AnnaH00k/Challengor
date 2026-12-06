@file:OptIn(ExperimentalWasmJsInterop::class)

package tech.hookin.challengor.data.sync

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.Serializable
import tech.hookin.challengor.data.AppJson
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

// Folder sync in the browser with the File System Access API (Chrome and Edge only; the button is
// hidden elsewhere). The folder's handle is kept in IndexedDB ("challengor-sync" / "handles");
// SyncLink.token is its key there. After a reload the browser may ask again: the engine then shows
// "needs access" and the "Sync now" tap asks for it (NeedsUserGesture).
// The JavaScript side is in installGlue(); bytes cross over as strings with one char per byte.

/** Whether this browser can open a local folder. */
private val folderAccessSupported: Boolean by lazy { hasDirectoryPicker() }

/** A folder picked with the browser's folder picker. */
object WebFolderProvider : SyncProvider, NeedsUserGesture {
    override val kind = SyncProviderKind.FOLDER
    override val isSupported get() = folderAccessSupported
    override val displayName = "Folder"

    override suspend fun open(link: SyncLink): SyncBackend {
        if (!access(link.token, ask = false)) throw SyncException.NoPermission()
        return WebFolderSyncBackend(link.token)
    }

    /** Must run from a user tap: the browser only shows its prompt then. */
    override suspend fun requestAccess(link: SyncLink): Boolean = access(link.token, ask = true)

    private suspend fun access(key: String, ask: Boolean): Boolean = call { done, fail ->
        jsAccess(key, ask, { granted -> done(granted) }, fail)
    }
}

/** "Choose folder": the browser's folder picker. Called straight from the click, as browsers require. */
object WebFolderConnector : SyncConnector {
    override val kind = SyncProviderKind.FOLDER
    override val label = "Choose folder"
    override val isSupported get() = folderAccessSupported

    @Composable
    override fun rememberConnect(onLinked: (SyncLink?) -> Unit): () -> Unit {
        val currentOnLinked by rememberUpdatedState(onLinked)
        return {
            ensureGlue()
            jsPick(
                { key, name -> currentOnLinked(SyncLink(SyncProviderKind.FOLDER, key, name.ifBlank { "Folder" })) },
                { _, _ -> currentOnLinked(null) },
            )
        }
    }
}

/**
 * [SyncBackend] on a folder handle. Writes go through `createWritable()`, which the browser writes
 * to a temporary file and swaps in on close, so they are all-or-nothing. The version is the file's
 * change time plus size.
 */
class WebFolderSyncBackend(private val key: String) : SyncBackend {

    override suspend fun list(folder: String): List<RemoteEntry> {
        val path = checked(folder)
        val json: String = call { done, fail -> jsList(key, path, { done(it) }, fail) }
        return AppJson.decodeFromString<List<JsEntry>>(json)
            .filter { !SyncPaths.isTemporary(it.name) }
            .sortedBy { it.name }
            .map { RemoteEntry(it.name, it.size, it.version) }
    }

    override suspend fun read(path: String): ByteArray? {
        val checked = checkedFile(path)
        return call { done, fail ->
            jsRead(key, checked, { found, data -> done(if (found) data.binaryToBytes() else null) }, fail)
        }
    }

    override suspend fun write(path: String, bytes: ByteArray): RemoteEntry {
        val checked = checkedFile(path)
        val json: String = call { done, fail -> jsWrite(key, checked, bytes.toBinaryString(), { done(it) }, fail) }
        val entry = AppJson.decodeFromString<JsEntry>(json)
        return RemoteEntry(entry.name, entry.size, entry.version)
    }

    override suspend fun delete(path: String) {
        val checked = checkedFile(path)
        call<Unit> { done, fail -> jsRemove(key, checked, { done(Unit) }, fail) }
    }

    private fun checked(path: String): String = SyncPaths.segments(path).joinToString("/")

    private fun checkedFile(path: String): String {
        if (SyncPaths.segments(path).isEmpty()) throw SyncException.Other("Bad path: $path")
        return path
    }

    @Serializable
    private data class JsEntry(val name: String, val size: Long, val version: String)
}

/** Runs one JavaScript call that reports back through `done` or `fail(code, message)`. */
private suspend fun <T> call(start: (done: (T) -> Unit, fail: (String, String) -> Unit) -> Unit): T {
    ensureGlue()
    return suspendCancellableCoroutine { cont ->
        start(
            { value -> if (cont.isActive) cont.resume(value) },
            { code, message -> if (cont.isActive) cont.resumeWithException(syncException(code, message)) },
        )
    }
}

private fun syncException(code: String, message: String): SyncException = when (code) {
    "NoPermission" -> SyncException.NoPermission()
    "NotFound" -> SyncException.NotFound(message.ifBlank { "The sync folder can't be found" })
    else -> SyncException.Other(message.ifBlank { "The sync folder can't be used" })
}

/** One char (0–255) per byte: strings cross to JavaScript cheaply on both js and wasm. */
private fun ByteArray.toBinaryString(): String = CharArray(size) { (this[it].toInt() and 0xFF).toChar() }.concatToString()

private fun String.binaryToBytes(): ByteArray = ByteArray(length) { this[it].code.toByte() }

private var glueInstalled = false

private fun ensureGlue() {
    if (!glueInstalled) {
        installGlue()
        glueInstalled = true
    }
}

private fun hasDirectoryPicker(): Boolean =
    js("typeof window !== 'undefined' && typeof window.showDirectoryPicker === 'function'")

private fun jsPick(done: (String, String) -> Unit, fail: (String, String) -> Unit): Unit =
    js("globalThis.challengorFolderSync.pick(done, fail)")

private fun jsAccess(key: String, ask: Boolean, done: (Boolean) -> Unit, fail: (String, String) -> Unit): Unit =
    js("globalThis.challengorFolderSync.access(key, ask, done, fail)")

private fun jsList(key: String, path: String, done: (String) -> Unit, fail: (String, String) -> Unit): Unit =
    js("globalThis.challengorFolderSync.list(key, path, done, fail)")

private fun jsRead(key: String, path: String, done: (Boolean, String) -> Unit, fail: (String, String) -> Unit): Unit =
    js("globalThis.challengorFolderSync.read(key, path, done, fail)")

private fun jsWrite(key: String, path: String, data: String, done: (String) -> Unit, fail: (String, String) -> Unit): Unit =
    js("globalThis.challengorFolderSync.write(key, path, data, done, fail)")

private fun jsRemove(key: String, path: String, done: () -> Unit, fail: (String, String) -> Unit): Unit =
    js("globalThis.challengorFolderSync.remove(key, path, done, fail)")

/**
 * Defines `globalThis.challengorFolderSync`. Every function ends in `done(...)` or
 * `fail(code, message)`, code being "NoPermission", "NotFound", "Abort" or "Other". Paths are
 * checked in Kotlin before they get here.
 */
private fun installGlue(): Unit = js(
    """(function () {
  if (globalThis.challengorFolderSync) return;
  var handles = {};
  var RW = { mode: 'readwrite' };

  function openDb() {
    return new Promise(function (resolve, reject) {
      var req = indexedDB.open('challengor-sync', 1);
      req.onupgradeneeded = function () { req.result.createObjectStore('handles'); };
      req.onsuccess = function () { resolve(req.result); };
      req.onerror = function () { reject(req.error); };
    });
  }
  function store(mode, use) {
    return openDb().then(function (db) {
      return new Promise(function (resolve, reject) {
        var tx = db.transaction('handles', mode);
        var req = use(tx.objectStore('handles'));
        tx.oncomplete = function () { db.close(); resolve(req.result); };
        tx.onerror = tx.onabort = function () { db.close(); reject(tx.error); };
      });
    });
  }
  function failure(code, message) { var e = new Error(message); e.syncCode = code; return e; }
  function isMissing(e) { return !!e && (e.name === 'NotFoundError' || e.name === 'TypeMismatchError'); }
  function root(key) {
    if (handles[key]) return Promise.resolve(handles[key]);
    return store('readonly', function (s) { return s.get(key); }).then(function (h) {
      if (!h) throw failure('NotFound', 'This browser no longer knows the sync folder, please connect again');
      handles[key] = h;
      return h;
    });
  }
  function ready(key) {
    return root(key).then(function (h) {
      return h.queryPermission(RW).then(function (p) {
        if (p !== 'granted') throw failure('NoPermission', 'Access to the sync folder is needed again');
        return h;
      });
    });
  }
  // A missing sub folder or file is fine; a missing root is not. This tells them apart.
  function rootThere(h) {
    return h.keys().next().then(function () {}, function (e) {
      if (isMissing(e)) throw failure('NotFound', 'The sync folder can not be found');
      throw e;
    });
  }
  function parts(path) { return path === '' ? [] : path.split('/'); }
  function dir(h, names, create) {
    return names.reduce(function (p, name) {
      return p.then(function (d) { return d.getDirectoryHandle(name, { create: create }); });
    }, Promise.resolve(h));
  }
  function info(name, file) { return { name: name, size: file.size, version: file.lastModified + '-' + file.size }; }
  function toBinary(buffer) {
    var u = new Uint8Array(buffer), out = [], step = 8192;
    for (var i = 0; i < u.length; i += step) out.push(String.fromCharCode.apply(null, u.subarray(i, i + step)));
    return out.join('');
  }
  function fromBinary(s) {
    var u = new Uint8Array(s.length);
    for (var i = 0; i < s.length; i++) u[i] = s.charCodeAt(i);
    return u;
  }
  function run(make, done, fail) {
    var p;
    try { p = make(); } catch (e) { p = Promise.reject(e); }
    p.then(done, function (e) {
      var code = e && e.syncCode ? e.syncCode
        : e && (e.name === 'NotAllowedError' || e.name === 'SecurityError') ? 'NoPermission'
        : e && e.name === 'AbortError' ? 'Abort' : 'Other';
      fail(code, String((e && e.message) || e));
    });
  }

  globalThis.challengorFolderSync = {
    pick: function (done, fail) {
      run(function () {
        return window.showDirectoryPicker({ mode: 'readwrite', id: 'challengor-sync' }).then(function (h) {
          var key = 'folder-' + Date.now().toString(36) + '-' + Math.random().toString(36).slice(2);
          return store('readwrite', function (s) { return s.put(h, key); }).then(function () {
            handles[key] = h;
            return [key, h.name];
          });
        });
      }, function (r) { done(r[0], r[1]); }, fail);
    },
    access: function (key, ask, done, fail) {
      run(function () {
        return root(key).then(function (h) {
          return h.queryPermission(RW).then(function (p) {
            return p === 'granted' || !ask ? p : h.requestPermission(RW);
          });
        });
      }, function (p) { done(p === 'granted'); }, fail);
    },
    list: function (key, path, done, fail) {
      run(function () {
        return ready(key).then(function (h) {
          return dir(h, parts(path), false).then(function (d) {
            var out = [], it = d.values();
            function next() {
              return it.next().then(function (r) {
                if (r.done) return out;
                var entry = r.value;
                if (entry.kind !== 'file') return next();
                return entry.getFile().then(function (f) { out.push(info(entry.name, f)); return next(); },
                  function (e) { if (isMissing(e)) return next(); throw e; });
              });
            }
            return next();
          }, function (e) {
            if (!isMissing(e)) throw e;
            return rootThere(h).then(function () { return []; });
          });
        });
      }, function (out) { done(JSON.stringify(out)); }, fail);
    },
    read: function (key, path, done, fail) {
      var names = parts(path), name = names.pop();
      run(function () {
        return ready(key).then(function (h) {
          return dir(h, names, false)
            .then(function (d) { return d.getFileHandle(name); })
            .then(function (fh) { return fh.getFile(); })
            .then(function (f) { return f.arrayBuffer(); })
            .then(function (b) { return toBinary(b); }, function (e) {
              if (!isMissing(e)) throw e;
              return rootThere(h).then(function () { return null; });
            });
        });
      }, function (s) { if (s === null) done(false, ''); else done(true, s); }, fail);
    },
    write: function (key, path, data, done, fail) {
      var names = parts(path), name = names.pop();
      run(function () {
        return ready(key).then(function (h) {
          return dir(h, names, true)
            .then(function (d) { return d.getFileHandle(name, { create: true }); })
            .then(function (fh) {
              return fh.createWritable().then(function (w) {
                return w.write(fromBinary(data)).then(function () { return w.close(); }, function (e) {
                  return w.abort().then(function () { throw e; }, function () { throw e; });
                });
              }).then(function () { return fh.getFile(); });
            })
            .catch(function (e) {
              if (!isMissing(e)) throw e;
              return rootThere(h).then(function () { throw e; });
            });
        });
      }, function (f) { done(JSON.stringify(info(name, f))); }, fail);
    },
    remove: function (key, path, done, fail) {
      var names = parts(path), name = names.pop();
      run(function () {
        return ready(key).then(function (h) {
          return dir(h, names, false).then(function (d) { return d.removeEntry(name); }).catch(function (e) {
            if (!isMissing(e)) throw e;
            return rootThere(h);
          });
        });
      }, function () { done(); }, fail);
    }
  };
})()"""
)
