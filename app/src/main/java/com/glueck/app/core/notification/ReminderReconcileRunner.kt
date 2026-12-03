package com.glueck.app.core.notification

import android.util.Log
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout

/** Process-scoped, short local work only. Persistent sync/retry belongs to a future Worker. */
@Singleton
class ReminderReconcileRunner @Inject constructor(
    private val dispatcher: ReminderReconcileDispatcher,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    fun dispatch(kind: ReminderReceiverKind, action: String?, onFinished: () -> Unit) {
        scope.launch {
            try {
                withTimeout(8_000L) {
                    if (dispatcher.dispatch(kind, action).isFailure) {
                        Log.w(TAG, "Local reminder reconciliation did not complete")
                    }
                }
            } catch (_: TimeoutCancellationException) {
                Log.w(TAG, "Local reminder reconciliation timed out")
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // Do not log schedule IDs, source data or exceptions containing private payloads.
                Log.w(TAG, "Local reminder reconciliation failed")
            } finally {
                onFinished()
            }
        }
    }

    private companion object {
        const val TAG = "ReminderReconcile"
    }
}
