package com.glueck.app.features.g4_care_coordination.ui.common

import androidx.annotation.StringRes
import com.glueck.app.R
import com.glueck.app.core.contracts.ContractError

@StringRes
fun g4ErrorMessageRes(error: Throwable?): Int = when (error) {
    is ContractError.Unauthenticated -> R.string.g4_error_signed_out
    is ContractError.Forbidden -> R.string.g4_error_forbidden
    is ContractError.Expired -> R.string.g4_error_expired
    is ContractError.Conflict -> R.string.g4_error_conflict
    is ContractError.NotFound -> R.string.g4_error_not_found
    else -> R.string.state_error_generic
}
