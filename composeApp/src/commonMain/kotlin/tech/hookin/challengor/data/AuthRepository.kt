package tech.hookin.challengor.data

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import tech.hookin.challengor.model.Role
import tech.hookin.challengor.model.UserProfile
import tech.hookin.challengor.model.newId
import tech.hookin.challengor.BuildSecrets

/** Local accounts and the logged-in user. Replaced by server login once the backend exists. */
class AuthRepository(
    private val store: LocalStore,
    private val passwordHasher: PasswordHasher,
    private val clock: AppClock,
) {
    val currentUser: Flow<UserProfile?> = store.state
        .map { it.currentProfile() }
        .distinctUntilChanged()

    fun currentUser(): UserProfile? = store.current.currentProfile()

    fun isNameTaken(name: String): Boolean =
        store.current.activeAccounts().any { it.name.equals(name.trim(), ignoreCase = true) }

    fun isEmailTaken(email: String): Boolean =
        store.current.activeAccounts().any { it.email.equals(email.trim(), ignoreCase = true) }

    /** Creates an account and logs it in. Returns `null` if the name or email is already taken. */
    fun register(name: String, email: String, password: String): UserProfile? {
        val trimmedName = name.trim()
        val trimmedEmail = email.trim()
        if (trimmedName.isEmpty() || isNameTaken(trimmedName) || isEmailTaken(trimmedEmail)) return null

        val salt = passwordHasher.newSalt()
        val now = clock.nowMillis()
        val account = LocalAccount(
            id = newId(),
            name = trimmedName,
            email = trimmedEmail,
            createdAt = now,
            role = roleFor(trimmedEmail),
            passwordHash = passwordHasher.hash(password, salt),
            salt = salt,
            updatedAt = now,
        )
        store.update { it.copy(accounts = it.accounts + account, currentUserId = account.id) }
        return account.toProfile(includeEmail = true)
    }

    /**
     * Creates a profile that lives only on this device (no email, no password) and makes it the
     * current user. Returns `null` if the name is empty or already taken.
     */
    fun createLocalProfile(name: String): UserProfile? {
        val trimmedName = name.trim()
        if (trimmedName.isEmpty() || isNameTaken(trimmedName)) return null
        val now = clock.nowMillis()
        val account = LocalAccount(
            id = newId(),
            name = trimmedName,
            email = "",
            createdAt = now,
            role = Role.USER,
            passwordHash = "",
            salt = "",
            updatedAt = now,
        )
        store.update { it.copy(accounts = it.accounts + account, currentUserId = account.id) }
        return account.toProfile(includeEmail = true)
    }

    /** Renames the current user. Returns `false` if the name is empty or taken by someone else. */
    fun rename(name: String): Boolean {
        val trimmedName = name.trim()
        val me = store.current.currentUserId ?: return false
        val taken = store.current.activeAccounts().any { it.id != me && it.name.equals(trimmedName, ignoreCase = true) }
        if (trimmedName.isEmpty() || taken) return false
        val now = clock.nowMillis()
        store.update { state ->
            state.copy(accounts = state.accounts.map { if (it.id == me) it.copy(name = trimmedName, updatedAt = now) else it })
        }
        return true
    }

    /** Returns `null` if the email is unknown or the password is wrong. */
    fun login(email: String, password: String): UserProfile? {
        // A profile merged into another one can't be logged into; its data lives in the other one now.
        val account = store.current.activeAccounts()
            // Local profiles and sample creators have no password and can't be logged into.
            .filter { it.passwordHash.isNotEmpty() }
            .find { it.email.equals(email.trim(), ignoreCase = true) }
            ?.takeIf { passwordHasher.verify(password, it.salt, it.passwordHash) }
            ?: return null
        store.update { it.copy(currentUserId = account.id) }
        return account.toProfile(includeEmail = true)
    }

    fun logout() = store.update { it.copy(currentUserId = null) }

    private fun LocalState.currentProfile(): UserProfile? =
        accounts.find { it.id == currentUserId }?.toProfile(includeEmail = true)

    companion object {
        /**
         * [adminEmails] (lowercase) come from the build: `challengor.adminEmails` in the git-ignored
         * local.properties or as a Gradle property, see composeApp/build.gradle.kts. Empty without it.
         */
        fun roleFor(email: String, adminEmails: Set<String> = BuildSecrets.adminEmails): Role =
            if (email.trim().lowercase() in adminEmails) Role.ADMIN else Role.USER
    }
}
