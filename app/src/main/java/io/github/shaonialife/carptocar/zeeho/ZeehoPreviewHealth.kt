package io.github.shaonialife.carptocar.zeeho

/** Decoder error state shown by the fullscreen preview until a new bind is requested. */
class ZeehoPreviewHealth {
    @Volatile var error: String? = null
        private set
    fun fail(message: String) { error = message }
    fun retry() { error = null }
}
