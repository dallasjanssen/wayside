package app.wayside.tv

import androidx.media3.common.C
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import app.wayside.core.LiveRecovery

/**
 * Retries a failed segment or playlist inside the player, longer and more often than usual, so a short drop in
 * signal is ridden out on what's buffered instead of restarting the stream.
 */
class LivePolicy : DefaultLoadErrorHandlingPolicy() {
    override fun getMinimumLoadableRetryCount(dataType: Int): Int = 8

    override fun getRetryDelayMsFor(loadErrorInfo: LoadErrorHandlingPolicy.LoadErrorInfo): Long {
        val base = super.getRetryDelayMsFor(loadErrorInfo)
        if (base == C.TIME_UNSET) return base
        val status = (loadErrorInfo.exception as? HttpDataSource.InvalidResponseCodeException)?.responseCode
        if (status != null && LiveRecovery.isRefusal(status)) return C.TIME_UNSET
        return minOf(500L * loadErrorInfo.errorCount, 3_000L)
    }
}
