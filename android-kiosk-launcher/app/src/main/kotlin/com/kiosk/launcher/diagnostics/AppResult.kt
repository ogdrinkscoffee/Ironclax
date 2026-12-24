package com.kiosk.launcher.diagnostics

/**
 * Canonical failure taxonomy across Ironclax OS boundaries.
 * Replaces silent catch blocks, empty strings, and implicit null coercions.
 */
enum class ErrorCode {
    TRANSPORT_TIMEOUT,
    HTTP_FAILURE,
    SCHEMA_MISMATCH,
    VERSION_CONFLICT,
    CRYPTO_FAILURE,
    STORAGE_FAILURE,
    PERMISSION_DENIED,
    CANCELLED,
    UNEXPECTED
}

/**
 * Structured, non-sensitive error descriptor emitted across transport, storage,
 * crypto, policy, and asset-verification boundaries.
 */
data class AppFailure(
    val code: ErrorCode,
    val tag: String,
    val message: String,
    val httpStatus: Int? = null,
    val correlationId: String? = null,
    val retryable: Boolean = false,
    val causeName: String? = null
)

/**
 * Explicit result envelope enforcing typed outcomes at every internal boundary.
 */
sealed interface AppResult<out T> {
    data class Ok<T>(val value: T) : AppResult<T>
    data class Err(val failure: AppFailure) : AppResult<Nothing>

    val isOk: Boolean get() = this is Ok<*>
    val isErr: Boolean get() = this is Err

    fun getOrNull(): T? = when (this) {
        is Ok -> value
        is Err -> null
    }

    fun failureOrNull(): AppFailure? = when (this) {
        is Ok -> null
        is Err -> failure
    }
}
