package com.glueck.app.features.g1_profile_comms.ui.common

import androidx.annotation.StringRes
import com.glueck.app.R
import com.glueck.app.core.contracts.ContractError

@StringRes
fun errorMessageRes(error: Throwable?): Int = when (error) {
    is ContractError.Unauthenticated -> R.string.g1_error_signed_out
    is ContractError.Forbidden -> R.string.g1_error_forbidden
    is ContractError.Expired -> R.string.g1_error_expired
    is ContractError.Conflict -> R.string.g1_error_conflict
    is ContractError.Busy -> R.string.g1_error_busy
    is ContractError.NotFound -> R.string.g1_error_not_found
    is ContractError.Network -> R.string.g1_error_network
    else -> R.string.state_error_generic
}
