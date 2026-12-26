package com.kyrox.agent.runtime

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

data class TermuxResult(val stdout:String,val stderr:String,val exitCode:Int,val error:String?=null) {
    fun combined():String = buildString {
        if(stdout.isNotBlank()) append(stdout)
        if(stderr.isNotBlank()) { if(isNotEmpty()) append("\n"); append(stderr) }
        if(error!=null) { if(isNotEmpty()) append("\n"); append(error) }
        append("\n[exit code: $exitCode]")
    }
}

/** Executes commands as the normal Termux app user, never as Android root. */
class TermuxShell(private val context:Context) {
    fun isInstalled():Boolean = try {
        if (Build.VERSION.SDK_INT >= 33) context.packageManager.getPackageInfo("com.termux", PackageManager.PackageInfoFlags.of(0))
        else @Suppress("DEPRECATION") context.packageManager.getPackageInfo("com.termux",0)
        true
    } catch (_:Exception) { false }

    fun execute(agent:String,command:String,emit:(ToolEvent)->Unit):String {
        require(command.isNotBlank()) { "Empty command" }
        require(command.toByteArray().size < 64*1024) { "Command is too large for the Termux bridge" }
        check(isInstalled()) { "Termux is not installed. Install the official Termux app first." }
        val id=nextId.incrementAndGet()
        val future=TermuxResultReceiver.register(id)
        val intent=Intent("com.termux.RUN_COMMAND").apply {
            setClassName("com.termux","com.termux.app.RunCommandService")
            putExtra("com.termux.RUN_COMMAND_PATH","/data/data/com.termux/files/usr/bin/bash")
            putExtra("com.termux.RUN_COMMAND_ARGUMENTS",arrayOf("-lc","mkdir -p \"\$HOME/storage/shared/KyroX\" && cd \"\$HOME/storage/shared/KyroX\" && $command"))
            putExtra("com.termux.RUN_COMMAND_WORKDIR","~/")
            putExtra("com.termux.RUN_COMMAND_BACKGROUND",true)
            putExtra("com.termux.RUN_COMMAND_COMMAND_LABEL","KyroX · $agent")
            putExtra("com.termux.RUN_COMMAND_COMMAND_DESCRIPTION","Command requested by KyroX Agent")
            val callback=Intent(context,TermuxResultReceiver::class.java).putExtra(TermuxResultReceiver.EXTRA_ID,id)
            val flags=PendingIntent.FLAG_ONE_SHOT or if(Build.VERSION.SDK_INT>=31) PendingIntent.FLAG_MUTABLE else 0
            putExtra("com.termux.RUN_COMMAND_PENDING_INTENT",PendingIntent.getBroadcast(context,id,callback,flags))
        }
        emit(ToolEvent(agent,"TERMUX COMMAND",command,"Dispatched to Termux · ~/storage/shared/KyroX"))
        try { context.startService(intent) }
        catch(e:SecurityException) {
            TermuxResultReceiver.remove(id)
            throw IllegalStateException("Termux permission is missing. Open Android Settings → Apps → KyroX Agent → Permissions and allow 'Run commands in Termux environment'. Also set allow-external-apps=true in Termux.",e)
        } catch(e:Exception) {
            TermuxResultReceiver.remove(id)
            throw IllegalStateException("Could not start Termux: ${e.message}",e)
        }
        val result=try { future.get(10,TimeUnit.MINUTES) } catch(e:Exception) {
            TermuxResultReceiver.remove(id)
            throw IllegalStateException("Termux command timed out or returned no result. Check Termux notification/log.",e)
        }
        val output=result.combined()
        emit(ToolEvent(agent,"TERMUX RESULT",command,output.take(12000),result.exitCode))
        return output
    }
    companion object { private val nextId=AtomicInteger(1000) }
}
