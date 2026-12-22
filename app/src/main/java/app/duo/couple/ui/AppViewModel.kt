package app.duo.couple.ui

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.duo.couple.data.AvatarConfig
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
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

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

    fun clearMessages() {
        error = null
        notice = null
    }

    private fun launchBusy(block: suspend () -> Unit) {
        if (busy) return
        busy = true
        error = null
        notice = null
        viewModelScope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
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

    fun signUp(name: String, email: String, password: String) = launchBusy { repo.signUp(name, email, password) }

    fun signIn(email: String, password: String) = launchBusy { repo.signIn(email, password) }

    fun resetPassword(email: String) = launchBusy {
        repo.sendPasswordReset(email)
        notice = "If an account exists for that email, a reset link is on its way."
    }

    fun signOut() {
        viewModelScope.launch {
            OverlayService.stop(app)
            runCatching { repo.signOut() }
        }
    }

    fun deleteAccount(password: String, pair: PairInfo?) = launchBusy {
        OverlayService.stop(app)
        repo.deleteAccount(password, pair)
    }

    // ------------------------------------------------------------------ avatar

    fun saveAvatar(uid: String, name: String, avatar: AvatarConfig, onDone: () -> Unit = {}) = launchBusy {
        repo.saveAvatar(uid, name.trim().ifEmpty { "Me" }, avatar)
        onDone()
    }

    // ------------------------------------------------------------------ pairing

    fun createCode(me: UserProfile) = launchBusy { repo.createPair(me) }

    fun lookupCode(raw: String, me: String) = launchBusy { lookedUp = repo.lookupCode(raw, me) }

    fun clearLookup() {
        lookedUp = null
        error = null
    }

    fun requestJoin(info: CodeInfo, me: UserProfile) = launchBusy {
        repo.requestToJoin(info, me)
        lookedUp = null
    }

    fun approve(pair: PairInfo) = launchBusy { repo.approveJoin(pair) }

    fun decline(pair: PairInfo) = launchBusy { repo.declineJoin(pair.id) }

    fun cancelPairing(pair: PairInfo, me: String) = launchBusy { repo.cancelPairing(pair, me) }

    fun unpair(ready: SessionState.Ready, block: Boolean) = launchBusy {
        OverlayService.stop(app)
        repo.unpair(ready.pair, ready.me.uid, ready.partnerUid, ready.partnerName, block)
    }

    /** Called once the user is paired: registers for wake-up pushes and starts the overlay if it is enabled. */
    fun onReady() {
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
}
