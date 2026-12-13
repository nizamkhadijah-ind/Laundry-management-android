package com.nizamkhadijah.laundrymanagement.domain.partner

import com.nizamkhadijah.laundrymanagement.data.local.dao.PartnerCreditTransactionDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.PartnerCreditUsageAllocationDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.RepositoryOnlyCreditLedgerDaoWrite
import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.data.repository.E14E15CreditLedgerDaoWriteAccess
import com.nizamkhadijah.laundrymanagement.data.repository.RoomPartnerCreditLedgerRepository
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
 * Verifies repository-only write enforcement and tenant-scoped read hardening for E14
 * `PartnerCreditTransactionDao` and E15 `PartnerCreditUsageAllocationDao` via compiled production
 * bytecode constant-pool, interface, and annotation auditing, Java reflection + JVM bytecode
 * `ACC_PROTECTED` checks on primitive writes, sealed witness uniqueness, and repository-only E13
 * `consumeOneCreditSync` enforcement in `src/main`.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class E14E15DaoWriteAccessEnforcementTest {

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
                assertFalse(
                    "DAO primitive write $daoName.${method.name} must not be public (modifiers=${Modifier.toString(mods)})",
                    Modifier.isPublic(mods)
                )
                assertFalse(
                    "DAO primitive write $daoName.${method.name} must not be private (modifiers=${Modifier.toString(mods)})",
                    Modifier.isPrivate(mods)
                )
                assertTrue(
                    "DAO primitive write $daoName.${method.name} must be protected (modifiers=${Modifier.toString(mods)})",
                    Modifier.isProtected(mods)
                )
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
            for ((rawName, flags) in bytecodeMatches) {
                assertFalse(
                    "Compiled bytecode for $daoName.$rawName must not have ACC_PUBLIC (flags=0x${flags.toString(16)})",
                    (flags and accPublic) != 0
                )
                assertFalse(
                    "Compiled bytecode for $daoName.$rawName must not have ACC_PRIVATE (flags=0x${flags.toString(16)})",
                    (flags and accPrivate) != 0
                )
                assertTrue(
                    "Compiled bytecode for $daoName.$rawName must have ACC_PROTECTED (flags=0x${flags.toString(16)})",
                    (flags and accProtected) != 0
                )
            }
        }
    }

    @Test
    @OptIn(RepositoryOnlyCreditLedgerDaoWrite::class)
    fun `compiled src-main bytecode proves repository-only E14 E15 writes, protected primitives, and tenant-scoped reads`() {
        val classes = collectProductionClasses()
        assertTrue("Expected comprehensive scan of compiled classes (${classes.size})", classes.size >= 40)
        val byName = classes.associateBy { it.thisClassInternalName }

        val e14DaoInternal = "com/nizamkhadijah/laundrymanagement/data/local/dao/PartnerCreditTransactionDao"
        val e14DaoImplInternal = "${e14DaoInternal}_Impl"
        val e15DaoInternal = "com/nizamkhadijah/laundrymanagement/data/local/dao/PartnerCreditUsageAllocationDao"
        val e15DaoImplInternal = "${e15DaoInternal}_Impl"
        val ledgerRepoInternal = "com/nizamkhadijah/laundrymanagement/data/repository/RoomPartnerCreditLedgerRepository"
        val ledgerAccessInternal = "com/nizamkhadijah/laundrymanagement/data/repository/E14E15CreditLedgerDaoWriteAccess"
        val optInDescriptor = "Lcom/nizamkhadijah/laundrymanagement/data/local/dao/RepositoryOnlyCreditLedgerDaoWrite;"
        val optInInternal = "com/nizamkhadijah/laundrymanagement/data/local/dao/RepositoryOnlyCreditLedgerDaoWrite"
        val e13DaoInternal = "com/nizamkhadijah/laundrymanagement/data/local/dao/PartnerCreditLotDao"
        val e13RepoInternal = "com/nizamkhadijah/laundrymanagement/data/repository/RoomPartnerCreditLotRepository"

        // 1. Sealed capability witness + private RepoWriteAccess + final repository + ERROR @RequiresOptIn
        assertTrue(optInDescriptor in byName.getValue(ledgerAccessInternal).classAnnotations)
        val implementors = classes
            .filter { ledgerAccessInternal in it.interfaces }
            .map { it.thisClassInternalName }
            .toSet()
        assertEquals(setOf("$ledgerRepoInternal\$RepoWriteAccess"), implementors)

        val witnessNestedClass = RoomPartnerCreditLedgerRepository::class.java.declaredClasses
            .single { E14E15CreditLedgerDaoWriteAccess::class.java.isAssignableFrom(it) }
        assertTrue("RepoWriteAccess must be private", Modifier.isPrivate(witnessNestedClass.modifiers))
        assertTrue("RoomPartnerCreditLedgerRepository must be final", Modifier.isFinal(RoomPartnerCreditLedgerRepository::class.java.modifiers))

        val optInCf = byName.getValue(optInInternal)
        assertTrue("Lkotlin/RequiresOptIn;" in optInCf.classAnnotations)
        assertEquals("ERROR", optInCf.classAnnotationEnums["Lkotlin/RequiresOptIn;"]?.get("level"))

        // 2. Guarded DAO entrypoints carry @RepositoryOnlyCreditLedgerDaoWrite
        val e14DaoBytecode = byName.getValue(e14DaoInternal)
        val e14DaoImplBytecode = byName.getValue(e14DaoImplInternal)
        val e15DaoBytecode = byName.getValue(e15DaoInternal)
        val e15DaoImplBytecode = byName.getValue(e15DaoImplInternal)

        val e14GuardedMethods = setOf("insertUseTransactionSync")
        val e15GuardedMethods = setOf("insertUsageAllocationSync")
        for (methodBase in e14GuardedMethods) {
            val matched = e14DaoBytecode.methodAnnotations.entries
                .firstOrNull { (k, _) -> k.substringBefore('$') == methodBase }
            assertTrue("Missing E14 guarded DAO method $methodBase", matched != null)
            assertTrue(
                "E14 DAO method ${matched!!.key} must carry @RepositoryOnlyCreditLedgerDaoWrite",
                optInDescriptor in matched.value
            )
        }
        for (methodBase in e15GuardedMethods) {
            val matched = e15DaoBytecode.methodAnnotations.entries
                .firstOrNull { (k, _) -> k.substringBefore('$') == methodBase }
            assertTrue("Missing E15 guarded DAO method $methodBase", matched != null)
            assertTrue(
                "E15 DAO method ${matched!!.key} must carry @RepositoryOnlyCreditLedgerDaoWrite",
                optInDescriptor in matched.value
            )
        }

        // 3. Primitive writes are strictly protected in reflection & bytecode (DAO + _Impl)
        val primitiveWriteMethods = setOf("insertRawSync")
        verifyDaoPrimitiveWriteVisibility(PartnerCreditTransactionDao::class.java, e14DaoBytecode, primitiveWriteMethods)
        verifyDaoPrimitiveWriteVisibility(Class.forName(e14DaoImplInternal.replace('/', '.')), e14DaoImplBytecode, primitiveWriteMethods)
        verifyDaoPrimitiveWriteVisibility(PartnerCreditUsageAllocationDao::class.java, e15DaoBytecode, primitiveWriteMethods)
        verifyDaoPrimitiveWriteVisibility(Class.forName(e15DaoImplInternal.replace('/', '.')), e15DaoImplBytecode, primitiveWriteMethods)

        // 4. Unscoped getByIdSync(id) must NOT exist on E14/E15 DAOs
        assertFalse(
            "PartnerCreditTransactionDao must not expose unscoped getByIdSync",
            PartnerCreditTransactionDao::class.java.declaredMethods.any { it.name == "getByIdSync" }
        )
        assertFalse(
            "PartnerCreditUsageAllocationDao must not expose unscoped getByIdSync",
            PartnerCreditUsageAllocationDao::class.java.declaredMethods.any { it.name == "getByIdSync" }
        )

        // 5. Exhaustive annotation audit on E14 & E15 DAOs
        val roomWriteAnnotations = setOf(
            "Landroidx/room/Insert;",
            "Landroidx/room/Update;",
            "Landroidx/room/Delete;",
            "Landroidx/room/Upsert;",
            "Landroidx/room/Transaction;"
        )
        val e14WriteAnnotated = e14DaoBytecode.methodAnnotations
            .filterValues { anns -> anns.any { it in roomWriteAnnotations } }
            .keys.map { it.substringBefore('$') }.toSet()
        assertEquals(primitiveWriteMethods, e14WriteAnnotated)

        val e15WriteAnnotated = e15DaoBytecode.methodAnnotations
            .filterValues { anns -> anns.any { it in roomWriteAnnotations } }
            .keys.map { it.substringBefore('$') }.toSet()
        assertEquals(primitiveWriteMethods, e15WriteAnnotated)

        val e14ExpectedQueries = setOf(
            "getByIdInBusinessSync",
            "getUseByOrderSync",
            "listBySourceOrderSync",
            "listByPartnerSync",
            "listByLotSync",
            "countAll",
            "countByBusinessSync"
        )
        val e14ActualQueries = e14DaoBytecode.methodAnnotations
            .filterValues { "Landroidx/room/Query;" in it }
            .keys.map { it.substringBefore('$') }.toSet()
        assertTrue("Unaudited @Query on PartnerCreditTransactionDao: ${e14ActualQueries - e14ExpectedQueries}", (e14ActualQueries - e14ExpectedQueries).isEmpty())

        val e15ExpectedQueries = setOf(
            "getByIdInBusinessSync",
            "getByOrderSync",
            "listByOrderSync",
            "getByTransactionSync",
            "listByTransactionSync",
            "listByLotSync",
            "countOrphanAllocationsForOrderSync",
            "sumAllocatedCreditsForLotSync",
            "countAll",
            "countByBusinessSync"
        )
        val e15ActualQueries = e15DaoBytecode.methodAnnotations
            .filterValues { "Landroidx/room/Query;" in it }
            .keys.map { it.substringBefore('$') }.toSet()
        assertTrue("Unaudited @Query on PartnerCreditUsageAllocationDao: ${e15ActualQueries - e15ExpectedQueries}", (e15ActualQueries - e15ExpectedQueries).isEmpty())

        // 6. Zero unauthorized production callers, SQL mutations, or direct E13 DAO consumption outside RoomPartnerCreditLotRepository
        for (cf in classes) {
            val name = cf.thisClassInternalName
            val isE13Dao = name == e13DaoInternal || name.startsWith("${e13DaoInternal}_Impl")
            val isE13Repo = name == e13RepoInternal || name.startsWith("$e13RepoInternal\$")
            val isE14Dao = name == e14DaoInternal || name.startsWith("${e14DaoInternal}_Impl")
            val isE15Dao = name == e15DaoInternal || name.startsWith("${e15DaoInternal}_Impl")
            val isLedgerRepo = name == ledgerRepoInternal || name.startsWith("$ledgerRepoInternal\$")

            if (!isE14Dao && !isE15Dao && !isLedgerRepo && name != ledgerAccessInternal) {
                assertFalse(
                    "Unexpected E14/E15 DAO write reference in $name",
                    cf.methodRefs.any { (owner, method) ->
                        (owner == e14DaoInternal &&
                            (method.substringBefore('$') in e14GuardedMethods || method in primitiveWriteMethods)) ||
                            (owner == e15DaoInternal &&
                                (method.substringBefore('$') in e15GuardedMethods || method in primitiveWriteMethods)) ||
                            (owner.startsWith(ledgerRepoInternal) && method.startsWith("isAuthorizedWriteAccess"))
                    }
                )
                assertFalse(
                    "Unexpected reference to E14E15CreditLedgerDaoWriteAccess in $name",
                    ledgerAccessInternal in cf.referencedClasses
                )
            }

            if (!isE14Dao && !isE15Dao && !isLedgerRepo && name != ledgerAccessInternal && name != optInInternal) {
                assertFalse(
                    "Unexpected reference to @RepositoryOnlyCreditLedgerDaoWrite in $name",
                    optInInternal in cf.referencedClasses ||
                        optInDescriptor in cf.classAnnotations ||
                        cf.methodAnnotations.values.any { optInDescriptor in it } ||
                        optInDescriptor in cf.utf8Strings
                )
            }

            if (isLedgerRepo) {
                assertFalse(
                    "RoomPartnerCreditLedgerRepository must not call protected insertRawSync directly",
                    cf.methodRefs.any { (owner, method) ->
                        (owner == e14DaoInternal || owner == e15DaoInternal) && method in primitiveWriteMethods
                    }
                )
            }

            if (!isE13Dao) {
                assertFalse(
                    "Only PartnerCreditLotDao may invoke protected consumeOneCreditRawSync ($name)",
                    cf.methodRefs.any { (owner, method) ->
                        owner == e13DaoInternal && method.substringBefore('$') == "consumeOneCreditRawSync"
                    }
                )
            }
            if (!isE13Dao && !isE13Repo) {
                assertFalse(
                    "Only RoomPartnerCreditLotRepository may invoke guarded E13 consumeOneCreditSync in src/main ($name)",
                    cf.methodRefs.any { (owner, method) ->
                        owner == e13DaoInternal && method.substringBefore('$') == "consumeOneCreditSync"
                    }
                )
            }

            val isDatabaseOrDao = name.startsWith("com/nizamkhadijah/laundrymanagement/data/local/database/") || isE14Dao || isE15Dao
            if (!isDatabaseOrDao) {
                val sqlBypassStrings = cf.utf8Strings.filter { s ->
                    val upper = s.uppercase()
                    upper.contains("INSERT INTO PARTNER_CREDIT_TRANSACTIONS") ||
                        upper.contains("UPDATE PARTNER_CREDIT_TRANSACTIONS") ||
                        upper.contains("DELETE FROM PARTNER_CREDIT_TRANSACTIONS") ||
                        upper.contains("INSERT INTO PARTNER_CREDIT_USAGE_ALLOCATIONS") ||
                        upper.contains("UPDATE PARTNER_CREDIT_USAGE_ALLOCATIONS") ||
                        upper.contains("DELETE FROM PARTNER_CREDIT_USAGE_ALLOCATIONS")
                }
                assertTrue(
                    "Unexpected raw SQL mutation targeting E14/E15 tables in $name: $sqlBypassStrings",
                    sqlBypassStrings.isEmpty()
                )
            }
        }
    }

    @Suppress("unused")
    private abstract class FixtureLedgerDaoForVisibilityRegressionTest {
        protected fun insertRawSync() {}
        fun regressedPublicInsertSync() {}
    }

    @Test
    fun `visibility enforcement rejects regression if E14 E15 protected DAO primitive becomes public`() {
        val fixtureClass = FixtureLedgerDaoForVisibilityRegressionTest::class.java
        val resourcePath = fixtureClass.name.replace('.', '/') + ".class"
        val classBytes = fixtureClass.classLoader!!.getResourceAsStream(resourcePath)!!.use { it.readBytes() }
        val fixtureBytecode = parseClassFile(classBytes)

        verifyDaoPrimitiveWriteVisibility(fixtureClass, fixtureBytecode, setOf("insertRawSync"))

        val failure = try {
            verifyDaoPrimitiveWriteVisibility(fixtureClass, fixtureBytecode, setOf("regressedPublicInsertSync"))
            null
        } catch (err: AssertionError) {
            err
        }
        assertTrue(failure != null)
        assertTrue(
            failure!!.message!!.contains("FixtureLedgerDaoForVisibilityRegressionTest") &&
                failure.message!!.contains("regressedPublicInsertSync")
        )
    }
}
