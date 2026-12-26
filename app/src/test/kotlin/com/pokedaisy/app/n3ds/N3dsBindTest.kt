package com.pokedaisy.app.n3ds

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Both 3DS cores' libraries export only their bind function (n3ds/src/main/cpp/exports.map), which registers N3dsNative's
 * natives by name and JVM signature (pk_n3ds_jni.cpp's PK_N3DS_BIND). A native added on one side and not the other
 * would fail at the first call (or the bind itself) on a device: this keeps the two lists equal.
 */
class N3dsBindTest {
    private fun file(path: String) = listOf(File("../$path"), File(path)).first { it.isFile }

    private fun descriptor(type: String): String = when (type.trim().removeSuffix("?").substringBefore(" =").trim()) {
        "String" -> "Ljava/lang/String;"
        "Array<String>" -> "[Ljava/lang/String;"
        "Class<*>" -> "Ljava/lang/Class;"
        "Surface" -> "Landroid/view/Surface;"
        "Int" -> "I"
        "Long" -> "J"
        "Float" -> "F"
        "Double" -> "D"
        "Boolean" -> "Z"
        "Unit", "" -> "V"
        "IntArray" -> "[I"
        "ByteArray" -> "[B"
        else -> error("no JNI descriptor for $type")
    }

    @Test fun everyNativeIsRegistered() {
        val kotlin = file("app/src/main/kotlin/com/pokedaisy/app/n3ds/N3dsNative.kt").readText()
        val fromKotlin = Regex("""@JvmStatic\s+(?:private\s+)?external\s+fun\s+(\w+)\(([^)]*)\)(?:\s*:\s*([\w<>*?]+))?""")
            .findAll(kotlin)
            .filterNot { it.groupValues[1].startsWith("bind") }
            .associate { m ->
                val params = m.groupValues[2].split(',').filter { it.isNotBlank() }
                    .joinToString("") { descriptor(it.substringAfter(':')) }
                m.groupValues[1] to "($params)${descriptor(m.groupValues[3])}"
            }
        val cpp = file("n3ds/src/main/cpp/pk_n3ds_jni.cpp").readText()
        val fromCpp = Regex("""\{"(\w+)", "([^"]+)", PK_N3DS_FN\((\w+)\)\}""").findAll(cpp).associate { m ->
            assertEquals("the table's name and function differ", m.groupValues[1], m.groupValues[3])
            m.groupValues[1] to m.groupValues[2]
        }
        assertEquals(fromKotlin.toSortedMap(), fromCpp.toSortedMap())
    }

    @Test fun onlyTheBindFunctionsAreExported() {
        val map = file("n3ds/src/main/cpp/exports.map").readText()
        val global = map.substringAfter("global:").substringBefore("local:")
        assertEquals(listOf("Java_com_pokedaisy_app_n3ds_N3dsNative_bind*;"), global.trim().lines().map { it.trim() })
        // The pattern takes in exactly the two bind functions the front end defines (PK_N3DS_BIND).
        val cpp = file("n3ds/src/main/cpp/pk_n3ds_jni.cpp").readText()
        assertEquals(
            setOf("Java_com_pokedaisy_app_n3ds_N3dsNative_bindAzahar", "Java_com_pokedaisy_app_n3ds_N3dsNative_bindAzaharRf"),
            Regex("""Java_com_pokedaisy_app_n3ds_N3dsNative_bind\w*""").findAll(cpp).map { it.value }.toSet(),
        )
    }
}
