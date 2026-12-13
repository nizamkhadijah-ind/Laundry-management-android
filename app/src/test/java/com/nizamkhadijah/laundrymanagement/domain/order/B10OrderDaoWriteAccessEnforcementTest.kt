package com.nizamkhadijah.laundrymanagement.domain.order

import com.nizamkhadijah.laundrymanagement.data.local.dao.OrderDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.RepositoryOnlyOrderDaoWrite
import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.data.repository.B10OrderDaoWriteAccess
import com.nizamkhadijah.laundrymanagement.data.repository.OrderCreationRepositoryImpl
import java.io.ByteArrayInputStream
import java.io.DataInputStream
import java.io.File
import java.lang.reflect.Modifier
import java.util.jar.JarFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Verifies repository-only write enforcement and tenant-scoped read hardening for B10–B12
 * (`OrderDao`) via compiled production bytecode constant-pool, interface, and annotation auditing,
 * Java reflection + JVM bytecode `ACC_PROTECTED` checks on primitive writes, and sealed witness uniqueness.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class B10OrderDaoWriteAccessEnforcementTest {

    private data class ParsedClassFile(
        val thisClassInternalName: String,
        val interfaces: Set<String>,
        val classAnnotations: Set<String>,
        val classAnnotationEnums: Map<String, Map<String, String>>,
        val methodAccessFlags: Map<String, List<Int>>,
        val methodAnnotations: Map<String, Set<String>>,
        val referencedClasses: Set<String>,
        val methodRefs: Set<Pair<String, String>>,
        val utf8Strings: Set<String>
    )

    private fun readAnnotations(
        input: DataInputStream,
        utf8: Array<String?>,
        outTypes: MutableSet<String>,
        outEnums: MutableMap<String, MutableMap<String, String>>? = null
    ) {
        val count = input.readUnsignedShort()
        repeat(count) {
            val (typeDesc, enums) = readSingleAnnotation(input, utf8)
            outTypes.add(typeDesc)
            if (outEnums != null && enums.isNotEmpty()) {
                outEnums.getOrPut(typeDesc) { LinkedHashMap() }.putAll(enums)
            }
        }
    }

    private fun readSingleAnnotation(
        input: DataInputStream,
        utf8: Array<String?>
    ): Pair<String, Map<String, String>> {
        val typeIdx = input.readUnsignedShort()
        val typeDesc = utf8[typeIdx].orEmpty()
        val numPairs = input.readUnsignedShort()
        val enumValues = LinkedHashMap<String, String>()
        repeat(numPairs) {
            val elemName = utf8[input.readUnsignedShort()].orEmpty()
            val enumVal = readOrSkipElementValue(input, utf8)
            if (enumVal != null) {
                enumValues[elemName] = enumVal
            }
        }
        return typeDesc to enumValues
    }

    private fun readOrSkipElementValue(input: DataInputStream, utf8: Array<String?>): String? {
        return when (val tag = input.readUnsignedByte().toChar()) {
            'B', 'C', 'D', 'F', 'I', 'J', 'S', 'Z', 's', 'c' -> {
                input.skipBytes(2)
                null
            }
            'e' -> {
                input.readUnsignedShort()
                val constNameIdx = input.readUnsignedShort()
                utf8[constNameIdx]
            }
            '@' -> {
                readSingleAnnotation(input, utf8)
                null
            }
            '[' -> {
                val count = input.readUnsignedShort()
                repeat(count) { readOrSkipElementValue(input, utf8) }
                null
            }
            else -> error("Unsupported annotation element_value tag '$tag'")
        }
    }

    private fun parseClassFile(bytes: ByteArray): ParsedClassFile {
        DataInputStream(ByteArrayInputStream(bytes)).use { input ->
            val magic = input.readInt()
            check(magic == 0xCAFEBABE.toInt()) { "Invalid class magic: $magic" }
            input.readUnsignedShort()
            input.readUnsignedShort()
            val cpCount = input.readUnsignedShort()

            val utf8 = arrayOfNulls<String>(cpCount)
            val classNameIndex = IntArray(cpCount) { -1 }
            val nameAndTypeNameIndex = IntArray(cpCount) { -1 }
            val methodRefList = mutableListOf<Pair<Int, Int>>()

            var idx = 1
            while (idx < cpCount) {
                when (val tag = input.readUnsignedByte()) {
                    1 -> utf8[idx] = input.readUTF()
                    3, 4 -> input.skipBytes(4)
                    5, 6 -> {
                        input.skipBytes(8)
                        idx += 1
                    }
                    7 -> classNameIndex[idx] = input.readUnsignedShort()
                    8, 16, 19, 20 -> input.skipBytes(2)
                    9, 17, 18 -> input.skipBytes(4)
                    10, 11 -> {
                        val ownerIdx = input.readUnsignedShort()
                        val natIdx = input.readUnsignedShort()
                        methodRefList.add(ownerIdx to natIdx)
                    }
                    12 -> {
                        nameAndTypeNameIndex[idx] = input.readUnsignedShort()
                        input.skipBytes(2)
                    }
                    15 -> input.skipBytes(3)
                    else -> error("Unsupported JVM constant pool tag $tag at index $idx")
                }
                idx += 1
            }

            input.readUnsignedShort()
            val thisClassIdx = input.readUnsignedShort()
            input.readUnsignedShort()
            val interfacesCount = input.readUnsignedShort()
            val interfaces = LinkedHashSet<String>(interfacesCount)
            repeat(interfacesCount) {
                val ifaceCpIdx = input.readUnsignedShort()
                val ifaceName = utf8[classNameIndex[ifaceCpIdx]]
                if (ifaceName != null) {
                    interfaces.add(ifaceName)
                }
            }

            val fieldsCount = input.readUnsignedShort()
            repeat(fieldsCount) {
                input.readUnsignedShort()
                input.readUnsignedShort()
                input.readUnsignedShort()
                val attrCount = input.readUnsignedShort()
                repeat(attrCount) {
                    input.readUnsignedShort()
                    val attrLen = input.readInt()
                    input.skipBytes(attrLen)
                }
            }

            val methodAccessFlags = LinkedHashMap<String, MutableList<Int>>()
            val methodAnnotations = LinkedHashMap<String, MutableSet<String>>()
            val methodsCount = input.readUnsignedShort()
            repeat(methodsCount) {
                val accessFlags = input.readUnsignedShort()
                val nameIdx = input.readUnsignedShort()
                input.readUnsignedShort()
                val methodName = utf8[nameIdx].orEmpty()
                methodAccessFlags.getOrPut(methodName) { ArrayList() }.add(accessFlags)
                val attrCount = input.readUnsignedShort()
                val anns = methodAnnotations.getOrPut(methodName) { LinkedHashSet() }
                repeat(attrCount) {
                    val attrName = utf8[input.readUnsignedShort()]
                    val attrLen = input.readInt()
                    if (attrName == "RuntimeVisibleAnnotations" || attrName == "RuntimeInvisibleAnnotations") {
                        readAnnotations(input, utf8, anns)
                    } else {
                        input.skipBytes(attrLen)
                    }
                }
            }

            val classAnnotations = LinkedHashSet<String>()
            val classAnnotationEnums = LinkedHashMap<String, MutableMap<String, String>>()
            val classAttrCount = input.readUnsignedShort()
            repeat(classAttrCount) {
                val attrName = utf8[input.readUnsignedShort()]
                val attrLen = input.readInt()
                if (attrName == "RuntimeVisibleAnnotations" || attrName == "RuntimeInvisibleAnnotations") {
                    readAnnotations(input, utf8, classAnnotations, classAnnotationEnums)
                } else {
                    input.skipBytes(attrLen)
                }
            }

            val thisClassName = utf8[classNameIndex[thisClassIdx]]
                ?: error("Missing this_class UTF8")

            val referencedClasses = LinkedHashSet<String>()
            for (i in 1 until cpCount) {
                val nameIdx = classNameIndex[i]
                if (nameIdx > 0) {
                    utf8[nameIdx]?.let { referencedClasses.add(it) }
                }
            }

            val methodRefs = LinkedHashSet<Pair<String, String>>()
            for ((ownerCpIdx, natCpIdx) in methodRefList) {
                val ownerNameIdx = classNameIndex[ownerCpIdx]
                val methodNameIdx = nameAndTypeNameIndex[natCpIdx]
                val ownerName = if (ownerNameIdx > 0) utf8[ownerNameIdx] else null
                val methodName = if (methodNameIdx > 0) utf8[methodNameIdx] else null
                if (ownerName != null && methodName != null) {
                    methodRefs.add(ownerName to methodName)
                }
            }

            return ParsedClassFile(
                thisClassInternalName = thisClassName,
                interfaces = interfaces,
                classAnnotations = classAnnotations,
                classAnnotationEnums = classAnnotationEnums,
                methodAccessFlags = methodAccessFlags,
                methodAnnotations = methodAnnotations,
                referencedClasses = referencedClasses,
                methodRefs = methodRefs,
                utf8Strings = utf8.filterNotNull().toSet()
            )
        }
    }

    private fun collectProductionClasses(): List<ParsedClassFile> {
        val anchorResource = "com/nizamkhadijah/laundrymanagement/data/local/database/AppDatabase.class"
        val classLoader = AppDatabase::class.java.classLoader
            ?: error("Missing ClassLoader for AppDatabase")
        val urls = classLoader.getResources(anchorResource).toList()

        val roots = urls
            .mapNotNull { url ->
                when (url.protocol) {
                    "file" -> {
                        val filePath = File(url.toURI()).invariantSeparatorsPath
                        if (filePath.endsWith("/$anchorResource")) {
                            File(filePath.removeSuffix("/$anchorResource"))
                        } else {
                            null
                        }
                    }
                    "jar" -> {
                        val jarPath = url.path.substringAfter("file:").substringBefore("!")
                        File(java.net.URI("file:$jarPath"))
                    }
                    else -> null
                }
            }
            .filter { it.exists() }
            .filterNot { file ->
                val p = file.invariantSeparatorsPath
                p.contains("UnitTest") || p.contains("test-classes")
            }
            .distinctBy { it.canonicalPath }

        assertTrue("Expected compiled production code roots (urls=$urls)", roots.isNotEmpty())

        val appPackagePrefix = "com/nizamkhadijah/laundrymanagement/"
        val parsed = mutableMapOf<String, ParsedClassFile>()
        for (root in roots) {
            if (root.isDirectory) {
                root.walkTopDown()
                    .filter { it.isFile && it.extension == "class" }
                    .forEach { file ->
                        val rel = file.relativeTo(root).invariantSeparatorsPath
                        if (rel.startsWith(appPackagePrefix) && !rel.endsWith("Test.class")) {
                            val cf = parseClassFile(file.readBytes())
                            parsed.putIfAbsent(cf.thisClassInternalName, cf)
                        }
                    }
            } else if (root.isFile && root.extension == "jar") {
                JarFile(root).use { jar ->
                    val entries = jar.entries()
                    while (entries.hasMoreElements()) {
                        val entry = entries.nextElement()
                        if (!entry.isDirectory &&
                            entry.name.endsWith(".class") &&
                            entry.name.startsWith(appPackagePrefix) &&
                            !entry.name.endsWith("Test.class")
                        ) {
                            val bytes = jar.getInputStream(entry).use { it.readBytes() }
                            val cf = parseClassFile(bytes)
                            parsed.putIfAbsent(cf.thisClassInternalName, cf)
                        }
                    }
                }
            }
        }
        return parsed.values.toList()
    }

    private fun verifyDaoPrimitiveWriteVisibility(
        daoClass: Class<*>,
        daoBytecode: ParsedClassFile,
        primitiveWriteMethods: Set<String>
    ) {
        val accPublic = 0x0001
        val accPrivate = 0x0002
        val accProtected = 0x0004
        val accSynthetic = 0x1000
        val daoName = daoClass.simpleName

        for (methodName in primitiveWriteMethods) {
            val reflectedMatches = daoClass.declaredMethods.filter { method ->
                !method.isSynthetic &&
                    !method.isBridge &&
                    !method.name.contains("\$lambda\$") &&
                    method.name.substringBefore('$') == methodName
            }
            assertTrue(
                "Missing primitive write method $daoName.$methodName in Java reflection",
                reflectedMatches.isNotEmpty()
            )
            for (method in reflectedMatches) {
                val mods = method.modifiers
                assertFalse(Modifier.isPublic(mods))
                assertFalse(Modifier.isPrivate(mods))
                assertTrue(Modifier.isProtected(mods))
            }

            val bytecodeMatches = daoBytecode.methodAccessFlags.entries
                .filter { (rawName, _) ->
                    !rawName.contains("\$lambda\$") &&
                        rawName.substringBefore('$') == methodName
                }
                .flatMap { (rawName, flagsList) ->
                    flagsList
                        .filter { (it and accSynthetic) == 0 }
                        .map { flags -> rawName to flags }
                }
            assertTrue(
                "Missing primitive write method $daoName.$methodName in compiled bytecode",
                bytecodeMatches.isNotEmpty()
            )
            for ((_, flags) in bytecodeMatches) {
                assertFalse((flags and accPublic) != 0)
                assertFalse((flags and accPrivate) != 0)
                assertTrue((flags and accProtected) != 0)
            }
        }
    }

    @Test
    @OptIn(RepositoryOnlyOrderDaoWrite::class)
    fun `compiled src-main bytecode proves repository-only B10-B12 OrderDao writes and protected primitives`() {
        val classes = collectProductionClasses()
        assertTrue("Expected compiled production classes", classes.size >= 40)
        val byName = classes.associateBy { it.thisClassInternalName }

        val orderDaoInternal = "com/nizamkhadijah/laundrymanagement/data/local/dao/OrderDao"
        val orderDaoImplInternal = "${orderDaoInternal}_Impl"
        val orderRefDaoInternal = "com/nizamkhadijah/laundrymanagement/data/local/dao/OrderReferenceDao"
        val orderRepoInternal = "com/nizamkhadijah/laundrymanagement/data/repository/OrderCreationRepositoryImpl"
        val orderAccessInternal = "com/nizamkhadijah/laundrymanagement/data/repository/B10OrderDaoWriteAccess"
        val optInDescriptor = "Lcom/nizamkhadijah/laundrymanagement/data/local/dao/RepositoryOnlyOrderDaoWrite;"
        val optInInternal = "com/nizamkhadijah/laundrymanagement/data/local/dao/RepositoryOnlyOrderDaoWrite"

        // 1. Sealed capability witness + private RepoWriteAccess + final repository + ERROR @RequiresOptIn
        assertTrue(optInDescriptor in byName.getValue(orderAccessInternal).classAnnotations)
        val implementors = classes
            .filter { orderAccessInternal in it.interfaces }
            .map { it.thisClassInternalName }
            .toSet()
        assertEquals(setOf("$orderRepoInternal\$RepoWriteAccess"), implementors)

        val witnessNestedClass = OrderCreationRepositoryImpl::class.java.declaredClasses
            .single { B10OrderDaoWriteAccess::class.java.isAssignableFrom(it) }
        assertTrue("RepoWriteAccess must be private", Modifier.isPrivate(witnessNestedClass.modifiers))
        assertTrue("OrderCreationRepositoryImpl must be final", Modifier.isFinal(OrderCreationRepositoryImpl::class.java.modifiers))

        val optInCf = byName.getValue(optInInternal)
        assertTrue("Lkotlin/RequiresOptIn;" in optInCf.classAnnotations)
        assertEquals("ERROR", optInCf.classAnnotationEnums["Lkotlin/RequiresOptIn;"]?.get("level"))

        // 2. Guarded DAO entrypoints carry @RepositoryOnlyOrderDaoWrite
        val orderDaoBytecode = byName.getValue(orderDaoInternal)
        val orderDaoImplBytecode = byName.getValue(orderDaoImplInternal)

        val guardedMethods = setOf("insertOrderSync", "insertOrderItemsSync", "insertOrderAdjustmentsSync")
        for (methodBase in guardedMethods) {
            val matched = orderDaoBytecode.methodAnnotations.entries
                .firstOrNull { (k, _) -> k.substringBefore('$') == methodBase }
            assertTrue("Missing guarded DAO method $methodBase", matched != null)
            assertTrue(
                "OrderDao method ${matched!!.key} must carry @RepositoryOnlyOrderDaoWrite",
                optInDescriptor in matched.value
            )
        }

        // 3. Primitive writes are strictly protected in reflection & bytecode (DAO + _Impl)
        val primitiveWriteMethods = setOf(
            "insertOrderRawSync",
            "insertOrderItemsRawSync",
            "insertOrderAdjustmentsRawSync"
        )
        verifyDaoPrimitiveWriteVisibility(OrderDao::class.java, orderDaoBytecode, primitiveWriteMethods)
        verifyDaoPrimitiveWriteVisibility(Class.forName(orderDaoImplInternal.replace('/', '.')), orderDaoImplBytecode, primitiveWriteMethods)

        // 4. Exhaustive Room write annotation audit on OrderDao
        val roomWriteAnnotations = setOf(
            "Landroidx/room/Insert;",
            "Landroidx/room/Update;",
            "Landroidx/room/Delete;",
            "Landroidx/room/Upsert;",
            "Landroidx/room/Transaction;"
        )
        val writeAnnotated = orderDaoBytecode.methodAnnotations
            .filterValues { anns -> anns.any { it in roomWriteAnnotations } }
            .keys.map { it.substringBefore('$') }.toSet()
        assertEquals(primitiveWriteMethods, writeAnnotated)

        // 5. Zero unauthorized production callers or raw SQL mutations in src/main
        for (cf in classes) {
            val name = cf.thisClassInternalName
            val isOrderDao = name == orderDaoInternal || name.startsWith("${orderDaoInternal}_Impl")
            val isOrderRefDao = name == orderRefDaoInternal || name.startsWith("${orderRefDaoInternal}_Impl")
            val isOrderRepo = name == orderRepoInternal || name.startsWith("$orderRepoInternal\$")

            if (!isOrderDao && !isOrderRepo && name != orderAccessInternal) {
                assertFalse(
                    "Unexpected OrderDao write reference in $name",
                    cf.methodRefs.any { (owner, method) ->
                        (owner == orderDaoInternal &&
                            (method.substringBefore('$') in guardedMethods || method in primitiveWriteMethods)) ||
                            (owner.startsWith(orderRepoInternal) && method.startsWith("isAuthorizedWriteAccess"))
                    }
                )
                assertFalse(
                    "Unexpected reference to B10OrderDaoWriteAccess in $name",
                    orderAccessInternal in cf.referencedClasses
                )
            }

            if (!isOrderDao && !isOrderRepo && name != orderAccessInternal && name != optInInternal) {
                assertFalse(
                    "Unexpected reference to @RepositoryOnlyOrderDaoWrite in $name",
                    optInInternal in cf.referencedClasses ||
                        optInDescriptor in cf.classAnnotations ||
                        cf.methodAnnotations.values.any { optInDescriptor in it } ||
                        optInDescriptor in cf.utf8Strings
                )
            }

            if (isOrderRepo) {
                assertFalse(
                    "OrderCreationRepositoryImpl must not call protected insert*RawSync directly",
                    cf.methodRefs.any { (owner, method) ->
                        owner == orderDaoInternal && method in primitiveWriteMethods
                    }
                )
            }

            val isDatabaseOrOrderDao = name.startsWith("com/nizamkhadijah/laundrymanagement/data/local/database/") ||
                isOrderDao ||
                isOrderRefDao
            if (!isDatabaseOrOrderDao) {
                val sqlBypassStrings = cf.utf8Strings.filter { s ->
                    val upper = s.uppercase()
                    upper.contains("INSERT INTO ORDERS") ||
                        upper.contains("UPDATE ORDERS") ||
                        upper.contains("DELETE FROM ORDERS") ||
                        upper.contains("INSERT INTO ORDER_ITEMS") ||
                        upper.contains("UPDATE ORDER_ITEMS") ||
                        upper.contains("DELETE FROM ORDER_ITEMS") ||
                        upper.contains("INSERT INTO ORDER_ADJUSTMENTS") ||
                        upper.contains("UPDATE ORDER_ADJUSTMENTS") ||
                        upper.contains("DELETE FROM ORDER_ADJUSTMENTS")
                }
                assertTrue(
                    "Unexpected raw SQL mutation targeting B10-B12 tables in $name: $sqlBypassStrings",
                    sqlBypassStrings.isEmpty()
                )
            }
        }
    }
}
