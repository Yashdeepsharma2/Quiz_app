package com.studypur.quizx.data.notes

import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.Query
import com.studypur.quizx.student.notes.Note
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await

interface NoteRepository {
    suspend fun upsert(note: Note): Note
    suspend fun delete(noteId: String)
    fun observeMine(userId: String): Flow<List<Note>>
    fun observeForContent(userId: String, contentId: String): Flow<List<Note>>
}

@Singleton
class NoteRepositoryImpl @Inject constructor(
    private val firestore: FirebaseFirestore
) : NoteRepository {

    override suspend fun upsert(note: Note): Note {
        val ref = if (note.noteId.isBlank())
            firestore.collection(COLLECTION).document()
        else
            firestore.collection(COLLECTION).document(note.noteId)
        // Always nil-out updatedAt so the server stamps the current time.
        // Preserve the original createdAt on edits (Firestore @ServerTimestamp
        // only fires when the field is null; passing through an existing Date
        // leaves it untouched).
        val toSave = note.copy(
            noteId = ref.id,
            createdAt = note.createdAt, // null on first write, preserved on edits
            updatedAt = null              // re-stamped on every write
        )
        ref.set(toSave).await()
        return toSave
    }

    override suspend fun delete(noteId: String) {
        firestore.collection(COLLECTION).document(noteId).delete().await()
    }

    override fun observeMine(userId: String): Flow<List<Note>> = callbackFlow {
        var registration: ListenerRegistration? = null
        registration = firestore.collection(COLLECTION)
            .whereEqualTo("userId", userId)
            .orderBy("updatedAt", Query.Direction.DESCENDING)
            .addSnapshotListener { snap, err ->
                if (err != null) { close(err); return@addSnapshotListener }
                trySend(snap?.toObjects(Note::class.java).orEmpty())
            }
        awaitClose { registration?.remove() }
    }

    override fun observeForContent(userId: String, contentId: String): Flow<List<Note>> = callbackFlow {
        var registration: ListenerRegistration? = null
        registration = firestore.collection(COLLECTION)
            .whereEqualTo("userId", userId)
            .whereEqualTo("contentId", contentId)
            .orderBy("updatedAt", Query.Direction.DESCENDING)
            .addSnapshotListener { snap, err ->
                if (err != null) { close(err); return@addSnapshotListener }
                trySend(snap?.toObjects(Note::class.java).orEmpty())
            }
        awaitClose { registration?.remove() }
    }

    private companion object {
        const val COLLECTION = "notes"
    }
}
