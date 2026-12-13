package dev.trueproof.app

import android.app.Application

class TrueProofApplication : Application() {
    /** Built on first access, which is MainActivity.onCreate on a normal launch. */
    val container: TrueProofAppContainer by lazy { TrueProofAppContainer(this) }
}
