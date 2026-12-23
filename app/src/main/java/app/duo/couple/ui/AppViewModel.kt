package app.duo.couple.ui

import android.app.Application
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.duo.couple.data.AvatarConfig
import app.duo.couple.avatar3d.Avatar3dConfig
import app.duo.couple.data.CodeInfo
import app.duo.couple.data.PairInfo
import app.duo.couple.data.PairingException
import app.duo.couple.data.SessionState
import app.duo.couple.data.UserProfile
import app.duo.couple.duo
import app.duo.couple.overlay.OverlayService
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout

/** Everything outside the chat itself: account, avatar, pairing and settings. */
class AppViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application.duo
    val repo = app.repo
    val settings = app.settings
    val firebaseReady: Boolean = repo.firebaseReady

    val session: StateFlow<SessionState> =
        (if (firebaseReady) repo.session else flowOf(SessionState.NeedsFirebase))
            .stateIn(
                viewModelScope, SharingStarted.Eagerly,
                if (firebaseReady) SessionState.Loading else SessionState.NeedsFirebase,
            )

    var busy by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    var notice by mutableStateOf<String?>(null)
        private set
    var lookedUp by mutableStateOf<CodeInfo?>(null)
        private set
    var generatedPair by mutableStateOf<PairInfo?>(null)
        private set

    fun clearMessages() {
        error = null
        notice = null
    }

    private fun launchBusy(operation: String, block: suspend () -> Unit) {
        if (busy) return
        busy = true
        error = null
        notice = null
        viewModelScope.launch {
            try {
                withTimeout(OPERATION_TIMEOUT_MS) { block() }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "$operation timed out", e)
                error = "That took too long. Check your connection and try again."
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "$operation failed", e)
                error = friendly(e)
            } finally {
                busy = false
            }
        }
    }

    private fun friendly(e: Throwable): String = when (e) {
        is PairingException -> e.message ?: "Something went wrong."
        is FirebaseNetworkException -> "No connection. Check your internet and try again."
        is FirebaseAuthException -> when (e.errorCode) {
            "ERROR_INVALID_EMAIL" -> "That email address doesn't look right."
            "ERROR_WRONG_PASSWORD", "ERROR_INVALID_CREDENTIAL", "ERROR_USER_NOT_FOUND" -> "Email or password is incorrect."
            "ERROR_EMAIL_ALREADY_IN_USE" -> "An account with this email already exists. Try signing in."
            "ERROR_WEAK_PASSWORD" -> "Choose a stronger password."
            "ERROR_TOO_MANY_REQUESTS" -> "Too many attempts. Wait a little and try again."
            "ERROR_REQUIRES_RECENT_LOGIN" -> "Please sign in again, then retry."
            "ERROR_OPERATION_NOT_ALLOWED" -> "Email sign-in is switched off in your Firebase project. Enable it under Authentication."
            else -> "Couldn't complete that (${e.errorCode})."
        }
        is FirebaseFirestoreException -> when (e.code) {
            FirebaseFirestoreException.Code.PERMISSION_DENIED -> "Not allowed. Check that the Firestore rules from the README are published."
            FirebaseFirestoreException.Code.UNAVAILABLE -> "No connection. Check your internet and try again."
            else -> "Something went wrong (${e.code})."
        }
        else -> "Something went wrong. Please try again."
    }

    // ------------------------------------------------------------------ account

    fun signUp(name: String, email: String, password: String) =
        launchBusy("Account creation") { repo.signUp(name, email, password) }

    fun signIn(email: String, password: String) =
        launchBusy("Sign-in") { repo.signIn(email, password) }

    fun resetPassword(email: String) = launchBusy("Password reset") {
        repo.sendPasswordReset(email)
        notice = "If an account exists for that email, a reset link is on its way."
    }

    fun signOut() {
        viewModelScope.launch {
            OverlayService.stop(app)
            try {
                repo.signOut()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Sign-out failed", e)
                error = friendly(e)
            } finally {
                generatedPair = null
            }
        }
    }

    fun deleteAccount(password: String, pair: PairInfo?) = launchBusy("Account deletion") {
        OverlayService.stop(app)
        repo.deleteAccount(password, pair)
    }

    // ------------------------------------------------------------------ avatar

    fun saveAvatar(uid: String, name: String, avatar: AvatarConfig, onDone: () -> Unit = {}) =
        launchBusy("Saving character") {
            repo.saveAvatar(uid, name.trim().ifEmpty { "Me" }, avatar)
            onDone()
        }

    fun saveAvatar3d(uid: String, avatar: Avatar3dConfig, onDone: () -> Unit = {}) =
        launchBusy("Saving 3D avatar") {
            repo.saveAvatar3d(uid, avatar)
            onDone()
        }

    fun retrySession() = repo.retrySession()

    // ------------------------------------------------------------------ pairing

    fun createCode(me: UserProfile) = launchBusy("Creating pairing code") {
        generatedPair = repo.createPair(me)
    }

    fun lookupCode(raw: String, me: String) =
        launchBusy("Looking up pairing code") { lookedUp = repo.lookupCode(raw, me) }

    fun clearLookup() {
        lookedUp = null
        error = null
    }

    fun requestJoin(info: CodeInfo, me: UserProfile) = launchBusy("Sending pairing request") {
        repo.requestToJoin(info, me)
        lookedUp = null
        generatedPair = null
    }

    fun approve(pair: PairInfo) = launchBusy("Approving pairing request") { repo.approveJoin(pair) }

    fun decline(pair: PairInfo) = launchBusy("Declining pairing request") { repo.declineJoin(pair.id) }

    fun cancelPairing(pair: PairInfo, me: String) = launchBusy("Canceling pairing request") {
        repo.cancelPairing(pair, me)
        if (generatedPair?.id == pair.id) generatedPair = null
    }

    fun unpair(ready: SessionState.Ready, block: Boolean) = launchBusy("Unpairing") {
        OverlayService.stop(app)
        repo.unpair(ready.pair, ready.me.uid, ready.partnerUid, ready.partnerName, block)
    }

    /** Called once the user is paired: registers for wake-up pushes and starts the overlay if it is enabled. */
    fun onReady() {
        generatedPair = null
        viewModelScope.launch { runCatching { repo.registerPushToken() } }
        OverlayService.syncWithSettings(app)
    }

    // ------------------------------------------------------------------ settings

    fun setOverlayEnabled(enabled: Boolean) {
        settings.update { it.copy(overlayEnabled = enabled) }
        OverlayService.syncWithSettings(app)
    }

    fun blocked(me: String) = repo.blockedUsers(me)

    fun unblock(me: String, uid: String) {
        viewModelScope.launch { runCatching { repo.unblock(me, uid) } }
    }

    fun resetOverlayPosition() {
        settings.overlayX = -1
        settings.overlayY = -1
    }

    private companion object {
        const val TAG = "AppViewModel"
        const val OPERATION_TIMEOUT_MS = 30_000L
    }
}
