package com.vaultkeeper.app.domain.usecase

import com.vaultkeeper.app.domain.model.Credential
import com.vaultkeeper.app.domain.repository.CredentialRepository
import java.security.GeneralSecurityException
import java.security.ProviderException

// LEARN: The one way to get a password in order to show, copy or fill it. Lists hold
// CredentialSummary, which has none, so this is always a deliberate request for one entry.
//
// It answers null instead of throwing when the password cannot be decrypted, because the caller is
// a tap on a row. An entry the Keystore refuses to open is a problem with that entry, to be
// reported next to it; an exception escaping a ViewModel would take the app down, and with it every
// password that can still be read.
class RevealCredentialUseCase(
    private val repository: CredentialRepository,
) {

    /** The credential with its password, or null if it is gone or cannot be decrypted. */
    suspend operator fun invoke(id: Long): Credential? = try {
        repository.getById(id)
    } catch (_: GeneralSecurityException) {
        null
    } catch (_: ProviderException) {
        // How a Keystore reports a hardware fault, and not a GeneralSecurityException.
        null
    } catch (_: IllegalArgumentException) {
        // The stored text is not a sealed payload at all.
        null
    }
}
