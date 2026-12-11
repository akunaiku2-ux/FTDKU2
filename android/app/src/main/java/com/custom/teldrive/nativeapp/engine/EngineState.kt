package com.custom.teldrive.nativeapp.engine

/** Observable state of the embedded libteldrive.so engine. */
sealed class EngineState {
    data object Stopped : EngineState()
    data class Starting(val profileId: String) : EngineState()
    data class Ready(
        val profileId: String,
        val port: Int,
        val baseUrl: String,
        val pid: Int = 0
    ) : EngineState()

    data class Error(val profileId: String, val message: String) : EngineState()
}
