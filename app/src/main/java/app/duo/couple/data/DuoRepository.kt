@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package app.duo.couple.data

import android.content.Context
import android.util.Log
import com.google.firebase.FirebaseApp
import com.google.firebase.Timestamp
import com.google.firebase.auth.EmailAuthProvider
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.userProfileChangeRequest
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.DocumentSnapshot.ServerTimestampBehavior
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.MetadataChanges
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.Source
import com.google.firebase.firestore.SetOptions
import com.google.firebase.messaging.FirebaseMessaging
import app.duo.couple.avatar3d.Avatar3dConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicBoolean

class PairingException(message: String) : Exception(message)

/**
 * Every Firebase call in the app goes through here. Documents are mapped by hand, so nothing relies on
 * reflection (and R8 needs no keep rules).
 *
 * Firestore layout (see firestore.rules):
 *   users/{uid}                    displayName, avatar{...}, pairId
 *   users/{uid}/tokens/{hash}      FCM tokens (readable only by their owner and the Cloud Function)
 *   users/{uid}/blocked/{uid}      people this user blocked
 *   pairCodes/{CODE}               pairId, ownerUid, ownerName, expiresAt   (get-only, never listable)
 *   pairs/{pairId}                 ownerUid, members[], status, joinerUid, ...
 *   pairs/{pairId}/messages/{id}   senderId, text, createdAt, status, replyTo*, mood, deleted
 *   pairs/{pairId}/presence/{uid}  online, typing, updatedAt
 */
class DuoRepository(private val context: Context, private val cache: SessionCache) {
    private sealed interface PairSnapshot {
        data object Loading : PairSnapshot
        data object Missing : PairSnapshot
        data class Available(val pair: PairInfo) : PairSnapshot
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val clearing = AtomicBoolean(false)
    private val sessionRetry = MutableStateFlow(0)

    /** False until the developer adds google-services.json. The UI shows a setup screen instead of crashing. */
    val firebaseReady: Boolean = FirebaseApp.getApps(context).isNotEmpty()

    private val auth: FirebaseAuth get() = FirebaseAuth.getInstance()
    private val db: FirebaseFirestore get() = FirebaseFirestore.getInstance()

    val currentUid: String? get() = if (firebaseReady) auth.currentUser?.uid else null

    // ------------------------------------------------------------------ auth

    private val authState: Flow<FirebaseUser?> = callbackFlow {
        val listener = FirebaseAuth.AuthStateListener { trySend(it.currentUser) }
        auth.addAuthStateListener(listener)
        awaitClose { auth.removeAuthStateListener(listener) }
    }

    suspend fun signUp(name: String, email: String, password: String) {
        val result = auth.createUserWithEmailAndPassword(email.trim(), password).await()
        val user = result.user ?: throw IllegalStateException("No user returned")
        user.updateProfile(userProfileChangeRequest { displayName = name.trim() }).await()
        db.collection("users").document(user.uid).set(
            mapOf("displayName" to name.trim().take(40), "pairId" to null, "createdAt" to FieldValue.serverTimestamp()),
        ).await()
    }

    suspend fun signIn(email: String, password: String) {
        auth.signInWithEmailAndPassword(email.trim(), password).await()
    }

    suspend fun sendPasswordReset(email: String) {
        auth.sendPasswordResetEmail(email.trim()).await()
    }

    suspend fun signOut() {
        val uid = currentUid
        if (uid != null) {
            runCatching { deleteTokenDoc(uid) }
            runCatching { FirebaseMessaging.getInstance().deleteToken().await() }
        }
        auth.signOut()
        cache.clear()
    }

    /** Ends the pairing, wipes this user's documents and deletes the account. Needs the password again. */
    suspend fun deleteAccount(password: String, pair: PairInfo?) {
        val user = auth.currentUser ?: return
        val email = user.email ?: throw IllegalStateException("No email on account")
        user.reauthenticate(EmailAuthProvider.getCredential(email, password)).await()
        val uid = user.uid
        if (pair != null && pair.status != PairStatus.ENDED) {
            runCatching { endPair(pair.id, uid) }
        }
        runCatching { FirebaseMessaging.getInstance().deleteToken().await() }
        val userRef = db.collection("users").document(uid)
        for (sub in listOf("tokens", "blocked")) {
            val docs = userRef.collection(sub).get().await()
            if (!docs.isEmpty) {
                val batch = db.batch()
                docs.documents.forEach { batch.delete(it.reference) }
                batch.commit().await()
            }
        }
        userRef.delete().await()
        user.delete().await()
        cache.clear()
    }

    // ------------------------------------------------------------------ session

    private fun documentFlow(path: String): Flow<DocumentSnapshot?> = callbackFlow {
        val reg = db.document(path).addSnapshotListener { snap, err ->
            if (err != null) {
                Log.w(TAG, "listen $path failed: ${err.message}")
                trySend(null)
            } else {
                trySend(snap)
            }
        }
        awaitClose { reg.remove() }
    }

    fun profile(uid: String): Flow<UserProfile?> =
        documentFlow("users/$uid").map { it?.let(::parseUser) }

    private fun sessionProfile(uid: String): Flow<UserProfile?> = callbackFlow {
        val reg = db.collection("users").document(uid)
            .addSnapshotListener(MetadataChanges.INCLUDE) { snap, err ->
                if (err != null) {
                    Log.e(TAG, "profile listener failed for uid=$uid", err)
                    close(err)
                } else {
                    trySend(snap?.let(::parseUser))
                }
            }
        awaitClose { reg.remove() }
    }

    fun retrySession() {
        sessionRetry.value += 1
    }

    private fun pairFlow(pairId: String): Flow<PairSnapshot> = callbackFlow {
        val reg = db.collection("pairs").document(pairId)
            .addSnapshotListener(MetadataChanges.INCLUDE) { snap, err ->
                when {
                    err != null -> Log.w(TAG, "pair listener failed for pairId=$pairId", err)
                    snap == null -> Log.w(TAG, "pair listener returned no snapshot for pairId=$pairId")
                    !snap.exists() && (snap.metadata.isFromCache || snap.metadata.hasPendingWrites()) ->
                        trySend(PairSnapshot.Loading)
                    !snap.exists() -> trySend(PairSnapshot.Missing)
                    else -> parsePair(snap)?.let { trySend(PairSnapshot.Available(it)) }
                        ?: Log.e(TAG, "pair document is malformed for pairId=$pairId")
                }
            }
        awaitClose { reg.remove() }
    }

    /** The single source of truth for which screen the app should be on. */
    val session: Flow<SessionState> = combine(authState, sessionRetry) { user, _ -> user }
        .flatMapLatest { user ->
            if (user == null) {
                flowOf(SessionState.SignedOut)
            } else {
                flow {
                    emit(SessionState.Loading)
                    ensureUserProfile(user)
                    emitAll(sessionProfile(user.uid).flatMapLatest { me ->
                        when {
                            me == null -> flowOf(
                                SessionState.SessionError("Your Firestore profile is missing. Tap Try again to reload it."),
                            )
                            me.avatar == null -> flowOf(SessionState.NeedsAvatar(me.uid, me.displayName))
                            me.pairId == null -> flowOf(SessionState.NeedsPairing(me, null))
                            else -> pairFlow(me.pairId).mapNotNull { pairSnapshot ->
                                when (pairSnapshot) {
                                    PairSnapshot.Loading -> null
                                    PairSnapshot.Missing -> resolvePair(me, null)
                                    is PairSnapshot.Available -> resolvePair(me, pairSnapshot.pair)
                                }
                            }
                        }
                    })
                }
                    .catch { e ->
                        if (e is TimeoutCancellationException) {
                            Log.e(TAG, "Timed out loading profile for uid=${user.uid}", e)
                            emit(SessionState.SessionError("Loading your Firebase data timed out. Check your connection and try again."))
                        } else if (e is kotlinx.coroutines.CancellationException) {
                            throw e
                        } else {
                            Log.e(TAG, "Could not load profile for uid=${user.uid}", e)
                            emit(SessionState.SessionError(sessionErrorMessage(e)))
                        }
                    }
            }
        }.distinctUntilChanged()

    private suspend fun ensureUserProfile(user: FirebaseUser) = withTimeout(PROFILE_TIMEOUT_MS) {
        val profileRef = db.collection("users").document(user.uid)
        val snapshot = profileRef.get(Source.SERVER).await()
        if (!snapshot.exists()) {
            val name = user.displayName.orEmpty().trim().take(40).ifEmpty { "Me" }
            profileRef.set(
                mapOf(
                    "displayName" to name,
                    "pairId" to null,
                    "createdAt" to FieldValue.serverTimestamp(),
                ),
            ).await()
            Log.i(TAG, "Initialized missing Firestore profile for uid=${user.uid}")
        }
    }

    private fun sessionErrorMessage(error: Throwable): String = when (error) {
        is FirebaseFirestoreException -> when (error.code) {
            FirebaseFirestoreException.Code.PERMISSION_DENIED ->
                "DUO can't read the Firestore data it needs. Publish the firestore.rules from the repository and try again."
            FirebaseFirestoreException.Code.NOT_FOUND ->
                "The Firestore database hasn't been created for this Firebase project yet."
            FirebaseFirestoreException.Code.UNAVAILABLE,
            FirebaseFirestoreException.Code.DEADLINE_EXCEEDED ->
                "Can't reach Firestore right now. Check your connection and try again."
            else -> "Couldn't load your Firebase data (${error.code}). Try again."
        }
        else -> "Couldn't initialize your Firebase profile. Check your connection and try again."
    }

    private fun resolvePair(me: UserProfile, pair: PairInfo?): SessionState {
        val myAvatar = me.avatar
        if (myAvatar != null) cache.myAvatar = myAvatar
        cache.uid = me.uid
        if (pair == null || pair.status == PairStatus.ENDED) {
            clearMyPairId(me.uid)
            return SessionState.NeedsPairing(me, null)
        }
        val inPair = me.uid in pair.members
        if (!inPair && pair.joinerUid != me.uid) { // our request was declined or cancelled
            clearMyPairId(me.uid)
            return SessionState.NeedsPairing(me, null)
        }
        if (pair.status == PairStatus.ACTIVE && inPair) {
            val partner = pair.partnerOf(me.uid) ?: return SessionState.NeedsPairing(me, null)
            cache.pairId = pair.id
            cache.partnerUid = partner
            cache.partnerName = pair.nameOf(partner)
            return SessionState.Ready(me, pair, partner, pair.nameOf(partner))
        }
        return SessionState.NeedsPairing(me, pair)
    }

    private fun clearMyPairId(uid: String) {
        if (!clearing.compareAndSet(false, true)) return
        cache.pairId = null
        cache.partnerUid = null
        cache.partnerAvatar = null
        scope.launch {
            try {
                db.collection("users").document(uid).update("pairId", null).await()
            } catch (e: Exception) {
                Log.w(TAG, "could not clear pairId", e)
            } finally {
                clearing.set(false)
            }
        }
    }

    suspend fun saveAvatar(uid: String, name: String, avatar: AvatarConfig) {
        db.collection("users").document(uid)
            .set(mapOf("displayName" to name.take(40), "avatar" to avatar.sanitized().toMap()), SetOptions.merge())
            .await()
        cache.myAvatar = avatar
    }

    suspend fun saveAvatar3d(uid: String, avatar: Avatar3dConfig) {
        db.collection("users").document(uid)
            .set(mapOf("avatar3d" to avatar.sanitized().toMap()), SetOptions.merge())
            .await()
    }

    // ------------------------------------------------------------------ pairing

    /** User A: creates a waiting pair plus a code that expires after 24 hours. */
    suspend fun createPair(me: UserProfile): PairInfo {
        var lastError: Exception? = null
        repeat(5) {
            val code = PairingCodes.generate()
            val pairRef = db.collection("pairs").document()
            val codeRef = db.collection("pairCodes").document(code)
            val expires = Timestamp(java.util.Date(System.currentTimeMillis() + CODE_TTL_MS))
            try {
                db.runBatch { b ->
                    b.set(pairRef, mapOf(
                        "code" to code, "ownerUid" to me.uid, "members" to listOf(me.uid),
                        "memberNames" to mapOf(me.uid to me.displayName), "status" to "pending",
                        "joinerUid" to null, "joinerName" to null, "createdAt" to FieldValue.serverTimestamp(),
                        "expiresAt" to expires,
                    ))
                    b.set(codeRef, mapOf(
                        "pairId" to pairRef.id, "ownerUid" to me.uid,
                        "ownerName" to me.displayName.take(40), "expiresAt" to expires,
                    ))
                    b.update(db.collection("users").document(me.uid), "pairId", pairRef.id)
                }.await()
                return PairInfo(pairRef.id, code, me.uid, listOf(me.uid), mapOf(me.uid to me.displayName),
                    PairStatus.PENDING, "", "", 0L)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "pair-code creation attempt failed", e)
                lastError = e
            }
        }
        throw lastError ?: IllegalStateException("Could not create a pairing code")
    }

    /** Step 1 of joining: show who the code belongs to before anything is sent. */
    suspend fun lookupCode(rawCode: String, me: String): CodeInfo {
        val code = PairingCodes.normalize(rawCode)
        if (!PairingCodes.isValid(code)) throw PairingException("Codes have 8 letters and numbers.")
        val snap = try {
            db.collection("pairCodes").document(code).get().await()
        } catch (e: Exception) {
            throw PairingException("That code isn't valid or has expired.")
        }
        if (!snap.exists()) throw PairingException("That code isn't valid or has expired.")
        val owner = snap.getString("ownerUid").orEmpty()
        if (owner == me) throw PairingException("That's your own code. Share it with your partner instead.")
        return CodeInfo(code, snap.getString("pairId").orEmpty(), owner, snap.getString("ownerName").orEmpty())
    }

    /** Step 2: user B asks to connect. The owner still has to approve. */
    suspend fun requestToJoin(info: CodeInfo, me: UserProfile) {
        try {
            db.runBatch { b ->
                b.update(db.collection("pairs").document(info.pairId),
                    mapOf("joinerUid" to me.uid, "joinerName" to me.displayName.take(40)))
                b.update(db.collection("users").document(me.uid), "pairId", info.pairId)
            }.await()
        } catch (e: Exception) {
            throw PairingException("Couldn't send the request. The code may have been used already.")
        }
    }

    /** User A approves, which makes the pair active for both phones. */
    suspend fun approveJoin(pair: PairInfo) {
        val joiner = pair.joinerUid
        if (joiner.isEmpty()) return
        db.runBatch { b ->
            b.update(db.collection("pairs").document(pair.id), mapOf(
                "status" to "active",
                "members" to listOf(pair.ownerUid, joiner),
                "memberNames" to mapOf(pair.ownerUid to pair.nameOf(pair.ownerUid), joiner to pair.joinerName),
                "activatedAt" to FieldValue.serverTimestamp(),
            ))
            if (pair.code.isNotEmpty()) b.delete(db.collection("pairCodes").document(pair.code))
        }.await()
    }

    suspend fun declineJoin(pairId: String) {
        db.collection("pairs").document(pairId).update(mapOf("joinerUid" to null, "joinerName" to null)).await()
    }

    /** Works for both sides: the owner abandons the pair, or the joiner withdraws their request. */
    suspend fun cancelPairing(pair: PairInfo, me: String) {
        if (pair.ownerUid == me) {
            db.runBatch { b ->
                b.update(db.collection("pairs").document(pair.id),
                    mapOf("status" to "ended", "endedBy" to me, "endedAt" to FieldValue.serverTimestamp()))
                if (pair.code.isNotEmpty()) b.delete(db.collection("pairCodes").document(pair.code))
                b.update(db.collection("users").document(me), "pairId", null)
            }.await()
        } else {
            db.runBatch { b ->
                b.update(db.collection("pairs").document(pair.id), mapOf("joinerUid" to null, "joinerName" to null))
                b.update(db.collection("users").document(me), "pairId", null)
            }.await()
        }
        cache.pairId = null
    }

    private suspend fun endPair(pairId: String, me: String) {
        db.collection("pairs").document(pairId)
            .update(mapOf("status" to "ended", "endedBy" to me, "endedAt" to FieldValue.serverTimestamp()))
            .await()
    }

    /** Disconnects both phones. With [block], that person can never request to pair with this user again. */
    suspend fun unpair(pair: PairInfo, me: String, partnerUid: String, partnerName: String, block: Boolean) {
        db.runBatch { b ->
            b.update(db.collection("pairs").document(pair.id),
                mapOf("status" to "ended", "endedBy" to me, "endedAt" to FieldValue.serverTimestamp()))
            b.update(db.collection("users").document(me), "pairId", null)
            if (block) {
                b.set(db.collection("users").document(me).collection("blocked").document(partnerUid),
                    mapOf("name" to partnerName, "at" to FieldValue.serverTimestamp()))
            }
        }.await()
        cache.pairId = null
        cache.partnerUid = null
        cache.partnerAvatar = null
    }

    fun blockedUsers(me: String): Flow<List<Pair<String, String>>> = callbackFlow {
        val reg = db.collection("users").document(me).collection("blocked").addSnapshotListener { snap, err ->
            if (err != null || snap == null) {
                trySend(emptyList())
            } else {
                trySend(snap.documents.map { it.id to it.getString("name").orEmpty() })
            }
        }
        awaitClose { reg.remove() }
    }

    suspend fun unblock(me: String, uid: String) {
        db.collection("users").document(me).collection("blocked").document(uid).delete().await()
    }

    // ------------------------------------------------------------------ messages

    private fun messagesRef(pairId: String) = db.collection("pairs").document(pairId).collection("messages")

    /** Newest first, including local writes that the server hasn't confirmed yet. */
    fun messages(
        pairId: String,
        limit: Long = 300,
        onListenerError: (Exception) -> Unit = {
            Log.e(TAG, "Message listener failed for pairId=$pairId uid=$currentUid", it)
        },
    ): Flow<List<ChatMessage>> = callbackFlow {
        Log.i(TAG, "Starting message listener for pairId=$pairId uid=$currentUid")
        val reg = messagesRef(pairId)
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(limit)
            .addSnapshotListener(MetadataChanges.INCLUDE) { snap, err ->
                when {
                    err != null -> {
                        Log.e(TAG, "Message listener failed for pairId=$pairId uid=$currentUid", err)
                        onListenerError(err)
                    }
                    snap == null -> {
                        val error = IllegalStateException("Firestore returned an empty message snapshot")
                        Log.e(TAG, "Message listener returned no snapshot for pairId=$pairId")
                        onListenerError(error)
                    }
                    else -> {
                        val messages = snap.documents.mapNotNull(::parseMessage)
                        Log.d(TAG, "Received ${messages.size} messages for pairId=$pairId fromCache=${snap.metadata.isFromCache}")
                        trySend(messages)
                    }
                }
            }
        awaitClose { reg.remove() }
    }

    /** Firestore queues the write while offline and the listener shows it as pending. */
    suspend fun sendMessage(pairId: String, me: String, text: String, replyTo: ChatMessage?): String {
        val clean = text.trim().take(MAX_TEXT)
        if (clean.isEmpty()) return ""
        val authenticatedUid = currentUid
        check(authenticatedUid != null && authenticatedUid == me) {
            "Message sender does not match the authenticated Firebase user"
        }
        val data = HashMap<String, Any>()
        data["senderId"] = me
        data["text"] = clean
        data["createdAt"] = FieldValue.serverTimestamp()
        data["status"] = "sent"
        data["mood"] = MoodDetector.detect(clean).wire
        data["deleted"] = false
        if (replyTo != null && !replyTo.deleted) {
            data["replyToId"] = replyTo.id
            data["replyToText"] = replyTo.text.take(120)
        }
        val messageRef = messagesRef(pairId).document()
        try {
            messageRef.set(data).await()
            Log.d(TAG, "Message ${messageRef.id} committed for pairId=$pairId senderUid=$me")
            return messageRef.id
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Message write failed for pairId=$pairId senderUid=$me", e)
            throw e
        }
    }

    /** One-shot read used when a push arrives and the overlay service is not running. */
    suspend fun fetchMessage(pairId: String, messageId: String): ChatMessage? =
        parseMessage(messagesRef(pairId).document(messageId).get().await())

    suspend fun deleteMessage(pairId: String, messageId: String) {
        messagesRef(pairId).document(messageId).update(mapOf("deleted" to true, "text" to "")).await()
    }

    suspend fun markStatus(pairId: String, ids: List<String>, status: MessageStatus) {
        if (ids.isEmpty()) return
        ids.chunked(400).forEach { chunk ->
            val batch = db.batch()
            chunk.forEach { batch.update(messagesRef(pairId).document(it), "status", status.wire) }
            batch.commit().await()
        }
    }

    // ------------------------------------------------------------------ presence and typing

    fun setPresence(pairId: String, me: String, online: Boolean, typing: Boolean) {
        db.collection("pairs").document(pairId).collection("presence").document(me)
            .set(mapOf("online" to online, "typing" to typing, "updatedAt" to FieldValue.serverTimestamp()), SetOptions.merge())
            .addOnFailureListener { Log.w(TAG, "presence write failed: ${it.message}") }
    }

    /**
     * The partner is "online" or "typing" only while fresh updates keep arriving. Timers are local, so
     * device clock differences don't matter and a crashed phone never stays "typing" forever.
     */
    fun partnerState(pairId: String, partnerUid: String): Flow<PartnerState> {
        val raw = documentFlow("pairs/$pairId/presence/$partnerUid")
        return raw.transformLatest { snap ->
            val online = snap?.getBoolean("online") == true
            val typing = snap?.getBoolean("typing") == true
            val seen = snap?.getTimestamp("updatedAt", ServerTimestampBehavior.ESTIMATE)?.toDate()?.time ?: 0L
            emit(PartnerState(online, typing, seen))
            var remainingOnline = ONLINE_TTL_MS
            if (typing) {
                delay(TYPING_TTL_MS)
                emit(PartnerState(online, false, seen))
                remainingOnline -= TYPING_TTL_MS
            }
            if (online) {
                delay(remainingOnline)
                emit(PartnerState(false, false, seen))
            }
        }
    }

    // ------------------------------------------------------------------ push

    suspend fun registerPushToken() {
        val uid = currentUid ?: return
        val token = FirebaseMessaging.getInstance().token.await()
        storeToken(uid, token)
    }

    suspend fun storeToken(uid: String, token: String) {
        db.collection("users").document(uid).collection("tokens").document(hash(token))
            .set(mapOf("token" to token, "platform" to "android", "updatedAt" to FieldValue.serverTimestamp()))
            .await()
    }

    private suspend fun deleteTokenDoc(uid: String) {
        val token = FirebaseMessaging.getInstance().token.await()
        db.collection("users").document(uid).collection("tokens").document(hash(token)).delete().await()
    }

    private fun hash(s: String): String =
        MessageDigest.getInstance("SHA-256").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }.take(40)

    // ------------------------------------------------------------------ parsing

    private fun parseUser(doc: DocumentSnapshot): UserProfile? {
        if (!doc.exists()) return null
        return UserProfile(
            uid = doc.id,
            displayName = doc.getString("displayName").orEmpty(),
            avatar = AvatarConfig.fromMap(doc.get("avatar") as? Map<*, *>),
            pairId = doc.getString("pairId"),
            avatar3d = Avatar3dConfig.fromMap(doc.get("avatar3d") as? Map<*, *>),
        )
    }

    private fun parsePair(doc: DocumentSnapshot): PairInfo? {
        if (!doc.exists()) return null
        val members = (doc.get("members") as? List<*>)?.filterIsInstance<String>().orEmpty()
        val names = HashMap<String, String>()
        (doc.get("memberNames") as? Map<*, *>)?.forEach { (k, v) ->
            if (k is String) names[k] = (v as? String).orEmpty()
        }
        return PairInfo(
            id = doc.id,
            code = doc.getString("code").orEmpty(),
            ownerUid = doc.getString("ownerUid").orEmpty(),
            members = members,
            memberNames = names,
            status = PairStatus.parse(doc.getString("status")),
            joinerUid = doc.getString("joinerUid").orEmpty(),
            joinerName = doc.getString("joinerName").orEmpty(),
            activatedAtMs = doc.getTimestamp("activatedAt", ServerTimestampBehavior.ESTIMATE)?.toDate()?.time ?: 0L,
        )
    }

    private fun parseMessage(doc: DocumentSnapshot): ChatMessage? {
        val sender = doc.getString("senderId") ?: return null
        val created = doc.getTimestamp("createdAt", ServerTimestampBehavior.ESTIMATE)?.toDate()?.time
            ?: System.currentTimeMillis()
        val status = when {
            doc.metadata.hasPendingWrites() -> MessageStatus.SENDING
            doc.getString("status") == "read" -> MessageStatus.READ
            doc.getString("status") == "delivered" -> MessageStatus.DELIVERED
            else -> MessageStatus.SENT
        }
        return ChatMessage(
            id = doc.id,
            senderId = sender,
            text = doc.getString("text").orEmpty(),
            createdAtMs = created,
            status = status,
            replyToId = doc.getString("replyToId"),
            replyToText = doc.getString("replyToText"),
            mood = Mood.parse(doc.getString("mood")),
            deleted = doc.getBoolean("deleted") == true,
        )
    }

    private companion object {
        const val TAG = "DuoRepository"
        const val PROFILE_TIMEOUT_MS = 20_000L
        const val MAX_TEXT = 2000
        const val CODE_TTL_MS = 24L * 60 * 60 * 1000
        const val TYPING_TTL_MS = 6_000L
        const val ONLINE_TTL_MS = 75_000L
    }
}
