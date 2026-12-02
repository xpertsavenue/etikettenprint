package de.etiketten.studio

import java.io.File
import java.util.zip.ZipFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MaterialIconsTest {
    // Gradle runs unit tests in the module directory.
    private val names = File("src/main/assets/material-icons.txt").readLines()

    /** Names of the filled icons in the jar that holds [sample]. */
    private fun inLibrary(sample: String): List<String> {
        val prefix = "androidx/compose/material/icons/filled/"
        val jar = File(Class.forName("${prefix.replace('/', '.')}${sample}Kt").protectionDomain.codeSource.location.toURI())
        return ZipFile(jar).use { zip ->
            zip.entries().asSequence().map { it.name }
                .filter { it.startsWith(prefix) && it.endsWith("Kt.class") }
                .map { it.removePrefix(prefix).removeSuffix("Kt.class") }.toList()
        }
    }

    /** Fails after a library update; then rewrite the asset from these class names. */
    @Test fun theNameListMatchesTheLibrary() {
        // "Add" comes with the core icons, "Abc" with the extended ones.
        assertEquals((inLibrary("Add") + inLibrary("Abc")).distinct().sorted(), names)
    }

    @Test fun everyNameLoadsFilledAndOutlined() {
        assertTrue("${names.size} Icons", names.size > 2000)
        val missing = names.filter { MaterialIcons.load(it, false) == null || MaterialIcons.load(it, true) == null }
        assertEquals(emptyList<String>(), missing)
    }

    @Test fun unknownOrOddNamesLoadNothing() {
        for (name in listOf("", "NoSuchIcon", "outlined.Home", "Home;x", "../Home")) assertNull(name, MaterialIcons.load(name, false))
    }

    @Test fun searchMatchesAllWordsAndRanksPrefixesFirst() {
        val some = listOf("AddHome", "Home", "HomeWork", "LocalShipping", "Shop")
        assertEquals(listOf("Home", "HomeWork", "AddHome"), MaterialIcons.search(some, "home"))
        assertEquals(listOf("LocalShipping"), MaterialIcons.search(some, " ship local "))
        assertEquals(some, MaterialIcons.search(some, ""))
        assertEquals(emptyList<String>(), MaterialIcons.search(some, "zzz"))
    }
}
