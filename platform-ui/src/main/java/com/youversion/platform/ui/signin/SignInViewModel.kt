package com.youversion.platform.ui.signin

import android.app.Application
import android.content.Intent
import androidx.annotation.StringRes
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.application
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.InitializerViewModelFactoryBuilder
import androidx.lifecycle.viewmodel.initializer
import com.youversion.platform.core.YouVersionPlatformConfiguration
import com.youversion.platform.core.api.YouVersionApi
import com.youversion.platform.core.di.PlatformInternalApi
import com.youversion.platform.core.di.PlatformKoinGraph
import com.youversion.platform.core.highlights.domain.BibleHighlightsRepository
import com.youversion.platform.ui.R
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * @param hasUnsyncedHighlights whether any highlight change has yet to reach the server, which decides which sign-out
 *   confirmation is shown. Evaluated on each sign-out request rather than held as a value: the answer changes as the
 *   user highlights, and the Koin graph it reads from is not guaranteed to be configured when this view model is
 *   constructed.
 */
public class SignInViewModel internal constructor(
    application: Application,
    private val hasUnsyncedHighlights: () -> Boolean,
) : AndroidViewModel(application) {
    private val _state = MutableStateFlow(SignInViewState())
    public val state: StateFlow<SignInViewState> by lazy { _state.asStateFlow() }

    private val _events = Channel<Event>()
    public val events: Flow<Event> = _events.receiveAsFlow()

    public constructor(application: Application) : this(
        application = application,
        hasUnsyncedHighlights = {
            PlatformKoinGraph.koinApplication.koin
                .get<BibleHighlightsRepository>()
                .hasPendingOperations()
        },
    )

    init {
        YouVersionPlatformConfiguration.configState
            .onEach { config ->
                _state.update {
                    it.updated(
                        isSignedIn = config?.isSignedIn == true,
                        isSignInEnabled = config?.isSignInEnabled != false,
                        userName = YouVersionApi.users.currentUserName,
                        userEmail = YouVersionApi.users.currentUserEmail,
                    )
                }
            }.launchIn(viewModelScope)
    }

    public fun onAction(action: Action) {
        when (action) {
            is Action.ProcessAuthCallback -> {
                handleProcessAuthCallback(action)
            }

            is Action.SignOut -> {
                handleSignOut(action)
            }

            is Action.CancelSignOut -> {
                cancelSignOut()
            }

            is Action.UpdateSignInState -> {
                updateSignInState()
            }
        }
    }

    private fun handleProcessAuthCallback(action: Action.ProcessAuthCallback) {
        viewModelScope.launch {
            try {
                _state.update { it.updated(isProcessing = true) }
                YouVersionAuthentication.handleAuthCallback(application, action.intent)
            } catch (_: Exception) {
                _events.send(Event.AuthenticationError)
            } finally {
                _state.update { it.updated(isProcessing = false) }
            }
        }
    }

    private fun handleSignOut(action: Action.SignOut) {
        if (action.requireConfirmation) {
            val confirmation =
                if (hasUnsyncedHighlights()) {
                    SignOutConfirmation.UNSYNCED_HIGHLIGHTS
                } else {
                    SignOutConfirmation.STANDARD
                }
            _state.update { it.updated(signOutConfirmation = confirmation) }
        } else {
            _state.update { it.updated(signOutConfirmation = null) }
            YouVersionApi.users.signOut()
        }
    }

    private fun cancelSignOut() {
        _state.update { it.updated(signOutConfirmation = null) }
    }

    private fun updateSignInState() {
        viewModelScope.launch {
            val hasValidToken = YouVersionApi.hasValidToken()
            if (!hasValidToken) {
                YouVersionPlatformConfiguration.clearAuthData()
            }
        }
    }

    /**
     * Which sign-out confirmation to present, and the copy that presents it. [UNSYNCED_HIGHLIGHTS] warns that highlight
     * changes have not reached the server yet and will be lost, so it is offered whenever such changes are outstanding.
     */
    public enum class SignOutConfirmation(
        @StringRes internal val titleResourceId: Int,
        @StringRes internal val messageResourceId: Int,
        @StringRes internal val confirmButtonResourceId: Int,
    ) {
        STANDARD(
            titleResourceId = R.string.sign_out,
            messageResourceId = R.string.sign_out_confirmation_message,
            confirmButtonResourceId = R.string.sign_out,
        ),
        UNSYNCED_HIGHLIGHTS(
            titleResourceId = R.string.sign_out_pending_highlights_question,
            messageResourceId = R.string.sign_out_pending_highlights_explanation,
            confirmButtonResourceId = R.string.sign_out_pending_highlights_confirm,
        ),
    }

    // ----- State
    public class SignInViewState
        @PlatformInternalApi
        constructor(
            public val isProcessing: Boolean = false,
            public val isSignedIn: Boolean = false,
            public val isSignInEnabled: Boolean = true,
            public val userName: String? = null,
            public val userEmail: String? = null,
            public val signOutConfirmation: SignOutConfirmation? = null,
        ) {
            override fun equals(other: Any?): Boolean {
                if (this === other) return true
                if (other !is SignInViewState) return false
                return isProcessing == other.isProcessing &&
                    isSignedIn == other.isSignedIn &&
                    isSignInEnabled == other.isSignInEnabled &&
                    userName == other.userName &&
                    userEmail == other.userEmail &&
                    signOutConfirmation == other.signOutConfirmation
            }

            override fun hashCode(): Int {
                var result = isProcessing.hashCode()
                result = 31 * result + isSignedIn.hashCode()
                result = 31 * result + isSignInEnabled.hashCode()
                result = 31 * result + userName.hashCode()
                result = 31 * result + userEmail.hashCode()
                result = 31 * result + signOutConfirmation.hashCode()
                return result
            }

            override fun toString(): String =
                "SignInViewState(isProcessing=$isProcessing, isSignedIn=$isSignedIn, " +
                    "isSignInEnabled=$isSignInEnabled, userName=$userName, userEmail=${userEmail?.let {
                        "<redacted>"
                    }}, signOutConfirmation=$signOutConfirmation)"
        }

    // ----- Events
    public interface Event {
        public data object AuthenticationError : Event
    }

    // ----- Actions
    public sealed interface Action {
        public class ProcessAuthCallback(
            public val intent: Intent,
        ) : Action {
            override fun equals(other: Any?): Boolean {
                if (this === other) return true
                if (other !is ProcessAuthCallback) return false
                return intent == other.intent
            }

            override fun hashCode(): Int = intent.hashCode()

            override fun toString(): String = "ProcessAuthCallback(intent=<redacted>)"
        }

        public class SignOut(
            public val requireConfirmation: Boolean = false,
        ) : Action {
            override fun equals(other: Any?): Boolean {
                if (this === other) return true
                if (other !is SignOut) return false
                return requireConfirmation == other.requireConfirmation
            }

            override fun hashCode(): Int = requireConfirmation.hashCode()

            override fun toString(): String = "SignOut(requireConfirmation=$requireConfirmation)"
        }

        public data object CancelSignOut : Action

        public data object UpdateSignInState : Action
    }

    // ----- Injection
    public companion object {
        public fun factory(): ViewModelProvider.Factory =
            InitializerViewModelFactoryBuilder()
                .apply {
                    initializer {
                        val application = checkNotNull(get(ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY))
                        SignInViewModel(application)
                    }
                }.build()
    }
}

private fun SignInViewModel.SignInViewState.updated(
    isProcessing: Boolean = this.isProcessing,
    isSignedIn: Boolean = this.isSignedIn,
    isSignInEnabled: Boolean = this.isSignInEnabled,
    userName: String? = this.userName,
    userEmail: String? = this.userEmail,
    signOutConfirmation: SignInViewModel.SignOutConfirmation? = this.signOutConfirmation,
) = SignInViewModel.SignInViewState(
    isProcessing = isProcessing,
    isSignedIn = isSignedIn,
    isSignInEnabled = isSignInEnabled,
    userName = userName,
    userEmail = userEmail,
    signOutConfirmation = signOutConfirmation,
)
