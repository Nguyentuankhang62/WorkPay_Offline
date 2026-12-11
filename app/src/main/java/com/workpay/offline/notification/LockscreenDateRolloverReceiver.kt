package com.workpay.offline.notification

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * BroadcastReceiver siêu nhẹ chỉ chạy vài chục mili-giây khi bước sang ngày mới để cập nhật lịch màn hình khóa.
 */
class LockscreenDateRolloverReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                LockscreenScheduleNotifier.syncFromStorageOnce(context)
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        const val ACTION_MIDNIGHT_ROLLOVER = "com.workpay.offline.ACTION_MIDNIGHT_ROLLOVER"
    }
}
