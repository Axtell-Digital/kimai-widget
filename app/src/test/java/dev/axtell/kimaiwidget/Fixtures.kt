package dev.axtell.kimaiwidget

object Fixtures {
    fun read(name: String): String =
        requireNotNull(javaClass.classLoader!!.getResourceAsStream("kimai-2.75/$name")) { "missing fixture $name" }
            .bufferedReader().use { it.readText() }
}
