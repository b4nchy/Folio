package app.folio.viewer

import android.app.Application
import android.net.Uri
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.folio.viewer.data.DocFile
import app.folio.viewer.data.DocType
import app.folio.viewer.data.DocumentRepository
import app.folio.viewer.data.FileSet
import app.folio.viewer.data.SortOrder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class AppViewModel(app: Application) : AndroidViewModel(app) {

    val repo = DocumentRepository(app)

    var hasAccess by mutableStateOf(repo.hasStorageAccess())
        private set
    private var scanned by mutableStateOf<List<DocFile>>(emptyList())
    private var savedRecents by mutableStateOf(repo.recents())

    /** Files being deleted: gone from every list at once, even before the delete is final. */
    private var hidden by mutableStateOf<List<DocFile>>(emptyList())

    private val hiddenSet by derivedStateOf { FileSet(hidden) }

    val files by derivedStateOf { scanned.filterNot { it in hiddenSet } }
    val recents by derivedStateOf { savedRecents.filterNot { it in hiddenSet } }

    /** Files that were just deleted and can still be brought back with Undo. Empty when there are none. */
    var pendingDelete by mutableStateOf<List<DocFile>>(emptyList())
        private set
    /** Files that could not be deleted, until the UI has said so. */
    var deleteFailed by mutableStateOf<List<DocFile>>(emptyList())

    /** Keys of the files ticked in the list. Read [selected], which skips files that have since gone. */
    private var selection by mutableStateOf<Set<String>>(emptySet())
    val selected by derivedStateOf { if (selection.isEmpty()) emptyList() else files.filter { it.key in selection } }

    /** True until the first scan has finished. */
    var loading by mutableStateOf(true)
        private set
    var refreshing by mutableStateOf(false)
        private set

    var filter by mutableStateOf<DocType?>(null)
    var query by mutableStateOf("")
    var sort by mutableStateOf(repo.sortOrder)
        private set

    /** Documents known by key, so the viewer route only needs the key. */
    private val known = HashMap<String, DocFile>()

    val visibleFiles by derivedStateOf {
        val q = query.trim()
        files.asSequence()
            .filter { filter == null || it.type == filter }
            .filter { q.isEmpty() || it.name.contains(q, ignoreCase = true) }
            .let { seq ->
                when (sort) {
                    SortOrder.DATE -> seq.sortedByDescending { it.modified }
                    SortOrder.NAME -> seq.sortedBy { it.name.lowercase() }
                    SortOrder.SIZE -> seq.sortedByDescending { it.size }
                }
            }
            .toList()
    }

    val counts by derivedStateOf { files.groupingBy { it.type }.eachCount() }

    private var scanJob: Job? = null

    init {
        refresh(initial = true)
    }

    fun onResume() {
        val now = repo.hasStorageAccess()
        if (now != hasAccess) {
            hasAccess = now
            refresh(initial = true)
        } else if (now && !loading) {
            refresh(initial = false, silent = true)
        }
        savedRecents = repo.recents()
    }

    fun refresh(initial: Boolean = false, silent: Boolean = false) {
        scanJob?.cancel()
        if (initial) loading = true else if (!silent) refreshing = true
        scanJob = viewModelScope.launch {
            val result = repo.scan()
            scanned = result
            result.forEach { known[it.key] = it }
            loading = false
            refreshing = false
        }
    }

    fun changeSort(order: SortOrder) {
        sort = order
        repo.sortOrder = order
    }

    fun remember(doc: DocFile) {
        known[doc.key] = doc
    }

    fun lookup(key: String): DocFile? = known[key] ?: recents.firstOrNull { it.key == key }

    suspend fun resolve(key: String): DocFile? =
        lookup(key) ?: repo.describe(Uri.parse(key))?.also { known[it.key] = it }

    fun markOpened(doc: DocFile) {
        repo.addRecent(doc)
        savedRecents = repo.recents()
    }

    fun forgetRecent(doc: DocFile) {
        repo.removeRecents(listOf(doc))
        savedRecents = repo.recents()
    }

    fun clearRecents() {
        repo.clearRecents()
        savedRecents = emptyList()
    }

    // ---------------------------------------------------------------- selecting

    fun toggleSelected(doc: DocFile) {
        selection = if (doc.key in selection) selection - doc.key else selection + doc.key
    }

    /** Ticks everything currently listed, or unticks it when all of it is ticked already. */
    fun toggleAllVisible() {
        val keys = visibleFiles.mapTo(HashSet()) { it.key }
        selection = if (selection.containsAll(keys)) selection - keys else selection + keys
    }

    fun clearSelection() {
        selection = emptySet()
    }

    // ---------------------------------------------------------------- deleting

    /** Outlives the screen, so a delete still completes when the app is closed right after. */
    private val deleteScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var undoTimer: Job? = null

    /** Hides the files now and deletes them for good once the undo time is over. */
    fun delete(docs: List<DocFile>) {
        if (docs.isEmpty()) return
        finishDelete()
        hidden = hidden + docs
        pendingDelete = docs
        undoTimer = deleteScope.launch {
            delay(UNDO_MILLIS)
            finishDelete()
        }
    }

    fun undoDelete() {
        val docs = pendingDelete.ifEmpty { return }
        undoTimer?.cancel()
        pendingDelete = emptyList()
        hidden = hidden - docs.toSet()
    }

    /** Deletes the waiting files now. Also called when Folio leaves the screen. */
    fun finishDelete() {
        val docs = pendingDelete.ifEmpty { return }
        undoTimer?.cancel()
        pendingDelete = emptyList()
        deleteScope.launch {
            val failed = repo.delete(docs)
            val gone = FileSet(docs - failed.toSet())
            // Even a failed delete gives a file a new uri, so what we remember about it is stale either way.
            val stale = docs.filter { it.path != null || it !in failed }
            repo.removeRecents(stale)
            savedRecents = repo.recents()
            val staleSet = FileSet(stale)
            known.values.removeAll { it in staleSet }
            scanned = scanned.filterNot { it in gone }
            if (failed.isNotEmpty()) deleteFailed = failed
            hidden = hidden - docs.toSet()
            if (hasAccess) refresh(silent = true)
        }
    }

    private companion object {
        const val UNDO_MILLIS = 8000L
    }
}
