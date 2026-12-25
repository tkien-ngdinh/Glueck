package com.glueck.app.core.navigation

import java.io.File
import java.net.URLClassLoader
import org.junit.Assert.assertEquals
import org.junit.Test

/** A push in a new process builds a route from one screen object before anything read the table. */
class GlueckScreenInitTest {

    @Test
    fun aScreenObjectCanBeTheFirstThingUsed() {
        val classpath = System.getProperty("java.class.path")!!
            .split(File.pathSeparator).map { File(it).toURI().toURL() }.toTypedArray()
        // A loader of its own: other tests must not have initialized these classes already.
        URLClassLoader(classpath, null).use { loader ->
            val base = "com.glueck.app.core.navigation.GlueckScreen"
            Class.forName("$base\$S11TwoWayCall", true, loader)

            val screen = Class.forName(base, true, loader)
            val companion = screen.getField("Companion").get(null)
            val all = companion.javaClass.getMethod("getAllScreens").invoke(companion) as List<*>
            assertEquals(ScreenId.entries.size, all.filterNotNull().size)
        }
    }
}
