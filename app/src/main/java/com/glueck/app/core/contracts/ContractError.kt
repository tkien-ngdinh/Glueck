package com.glueck.app.core.contracts

/**
 * Standard cross-package contract error codes (proposal_v2 section IV.C3).
 * API implementations across G1–G5 must map exceptions to these stable error types.
 */
sealed class ContractError(
    override val message: String,
    val retryable: Boolean = false,
) : Exception(message) {
    class Unauthenticated(message: String = "Unauthenticated") : ContractError(message)
    class Forbidden(message: String = "Forbidden") : ContractError(message)
    class Expired(message: String = "Grant or session expired") : ContractError(message)
    class Conflict(
        val serverRevision: Long? = null,
        message: String = "Version conflict",
    ) : ContractError(message)
    class Busy(message: String = "Resource or participant busy") : ContractError(message, retryable = true)
    class NotFound(message: String = "Not found") : ContractError(message)
    class Network(message: String = "Network unavailable") : ContractError(message, retryable = true)
    class Retryable(message: String = "Temporary error") : ContractError(message, retryable = true)
}
