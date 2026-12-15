package com.keyvault.twofa.domain.result

/** Typed success/failure without exceptions for expected domain errors. */
sealed interface DomainResult<out T, out E> {
    data class Success<out T>(val value: T) : DomainResult<T, Nothing>
    data class Failure<out E>(val error: E) : DomainResult<Nothing, E>
}

inline fun <T, E, R> DomainResult<T, E>.map(transform: (T) -> R): DomainResult<R, E> = when (this) {
    is DomainResult.Success -> DomainResult.Success(transform(value))
    is DomainResult.Failure -> this
}

inline fun <T, E, R> DomainResult<T, E>.flatMap(transform: (T) -> DomainResult<R, E>): DomainResult<R, E> =
    when (this) {
        is DomainResult.Success -> transform(value)
        is DomainResult.Failure -> this
    }

inline fun <T, E, F> DomainResult<T, E>.mapError(transform: (E) -> F): DomainResult<T, F> = when (this) {
    is DomainResult.Success -> this
    is DomainResult.Failure -> DomainResult.Failure(transform(error))
}

inline fun <T, E> DomainResult<T, E>.onSuccess(action: (T) -> Unit): DomainResult<T, E> =
    also { if (it is DomainResult.Success) action(it.value) }

inline fun <T, E> DomainResult<T, E>.onFailure(action: (E) -> Unit): DomainResult<T, E> =
    also { if (it is DomainResult.Failure) action(it.error) }

fun <T, E> DomainResult<T, E>.getOrNull(): T? = (this as? DomainResult.Success)?.value

fun <T, E> DomainResult<T, E>.errorOrNull(): E? = (this as? DomainResult.Failure)?.error
