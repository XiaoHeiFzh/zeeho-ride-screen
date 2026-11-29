package io.github.shaonialife.carptocar.zeeho

/** Compare accessibility components as identities, accepting Android's short class form. */
internal object ZeehoAccessibilityState {
    fun matches(packageName: String, className: String, flattened: String?): Boolean {
        if (flattened.isNullOrBlank()) return false
        val separator = flattened.indexOf('/')
        if (separator <= 0 || separator == flattened.lastIndex) return false
        val actualPackage = flattened.substring(0, separator)
        val actualClass = flattened.substring(separator + 1).let {
            if (it.startsWith('.')) actualPackage + it else it
        }
        return actualPackage == packageName && actualClass == className
    }

    fun enabled(packageName: String, className: String,
                managerIds: List<String>, secureSetting: String?): Boolean =
        managerIds.any { matches(packageName, className, it) } ||
            secureSetting.orEmpty().split(':').any { matches(packageName, className, it) }
}
