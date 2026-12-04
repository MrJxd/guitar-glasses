package com.guitarglasses

import android.app.Application
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter

/** Saves any crash to a file, so the next launch can show it on the glasses (there is no console on the glasses). */
class App : Application() {
    override fun onCreate() {
        super.onCreate()
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, e ->
            try { crashFile(this).writeText(describe(e)) } catch (_: Throwable) {}
            previous?.uncaughtException(thread, e)
        }
    }

    companion object {
        fun crashFile(app: android.content.Context) = File(app.filesDir, "last-crash.txt")
        fun describe(e: Throwable): String = StringWriter().also { e.printStackTrace(PrintWriter(it)) }.toString()
    }
}
