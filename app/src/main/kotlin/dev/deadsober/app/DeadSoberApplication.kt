package dev.deadsober.app

import android.app.Application

class DeadSoberApplication : Application() {
    /** Built on first access, which is MainActivity.onCreate on a normal launch. */
    val container: DeadSoberAppContainer by lazy { DeadSoberAppContainer(this) }
}
