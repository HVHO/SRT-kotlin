package io.github.hvho1119.srt

internal object TestResourceLoader {
    internal fun readText(path: String): String {
        val resource = requireNotNull(javaClass.classLoader.getResource(path)) {
            "Missing test resource: $path"
        }
        return resource.openStream().bufferedReader().use { it.readText() }
    }
}
