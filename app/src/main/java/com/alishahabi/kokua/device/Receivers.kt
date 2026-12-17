package com.alishahabi.kokua.device

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.alishahabi.kokua.work.WorkScheduler

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        WorkScheduler.schedulePeriodic(context)
    }
}
