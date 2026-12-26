package com.kyrox.agent.runtime

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap

class TermuxResultReceiver:BroadcastReceiver() {
    override fun onReceive(context:Context,intent:Intent) {
        val id=intent.getIntExtra(EXTRA_ID,-1)
        val bundle=intent.getBundleExtra("result")
        complete(id,TermuxResult(bundle?.getString("stdout").orEmpty(),bundle?.getString("stderr").orEmpty(),bundle?.getInt("exitCode",-1) ?: -1,bundle?.getString("errmsg")))
    }
    companion object {
        const val EXTRA_ID="kyrox_execution_id"
        private val waiting=ConcurrentHashMap<Int,CompletableFuture<TermuxResult>>()
        fun register(id:Int)=CompletableFuture<TermuxResult>().also { waiting[id]=it }
        fun remove(id:Int) { waiting.remove(id) }
        fun complete(id:Int,result:TermuxResult) { waiting.remove(id)?.complete(result) }
    }
}
