package com.example.gamesoundboard

object NativeEngine {
    init { System.loadLibrary("soundboard") }
    external fun load(pcm: ShortArray, sampleRate: Int): Boolean
    external fun play(loop: Boolean)
    external fun stop()
    external fun setVolume(v: Float)
    external fun release()
}
