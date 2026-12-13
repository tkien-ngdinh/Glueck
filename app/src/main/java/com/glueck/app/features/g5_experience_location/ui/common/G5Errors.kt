package com.glueck.app.features.g5_experience_location.ui.common

import androidx.annotation.StringRes
import com.glueck.app.R
import com.glueck.app.core.contracts.ContractError

@StringRes
fun g5ErrorMessageRes(error: Throwable?): Int = when (error) {
    is ContractError.Unauthenticated -> R.string.g5_error_signed_out
    is ContractError.Forbidden -> R.string.g5_error_forbidden
    is ContractError.Expired -> R.string.g5_error_expired
    is ContractError.Busy -> R.string.g5_error_busy
    is ContractError.NotFound -> R.string.g5_error_not_found
    else -> R.string.state_error_generic
}
