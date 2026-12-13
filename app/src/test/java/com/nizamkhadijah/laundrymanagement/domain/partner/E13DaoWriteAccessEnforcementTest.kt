package com.nizamkhadijah.laundrymanagement.domain.partner

import com.nizamkhadijah.laundrymanagement.data.local.dao.PartnerCreditLotDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.RepositoryOnlyCreditLotDaoWrite
import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.data.repository.E13CreditLotDaoWriteAccess
import com.nizamkhadijah.laundrymanagement.data.repository.RoomPartnerCreditLotRepository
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
 * Verifies repository-only write enforcement for E13 `PartnerCreditLotDao` via compiled production
 * bytecode constant-pool, interface, and annotation auditing, Java reflection + JVM bytecode
 * `ACC_PROTECTED` checks on primitive writes (`insertRawSync`, `executeIngestVerifiedGrantRawSync`,
 * `consumeOneCreditRawSync`), sealed witness uniqueness, and repository-only credit consumption.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class E13DaoWriteAccessEnforcementTest {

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
    @OptIn(RepositoryOnlyCreditLotDaoWrite::class)
    fun `compiled src-main bytecode proves repository-only E13 DAO grant and credit consumption writes with protected primitives`() {
        val classes = collectProductionClasses()
        assertTrue("Expected comprehensive scan of compiled classes (${classes.size})", classes.size >= 40)
        val byName = classes.associateBy { it.thisClassInternalName }

        val e13DaoInternal = "com/nizamkhadijah/laundrymanagement/data/local/dao/PartnerCreditLotDao"
        val e13DaoImplInternal = "${e13DaoInternal}_Impl"
        val e13RepoInternal = "com/nizamkhadijah/laundrymanagement/data/repository/RoomPartnerCreditLotRepository"
        val e13AccessInternal = "com/nizamkhadijah/laundrymanagement/data/repository/E13CreditLotDaoWriteAccess"
        val optInDescriptor = "Lcom/nizamkhadijah/laundrymanagement/data/local/dao/RepositoryOnlyCreditLotDaoWrite;"
        val optInInternal = "com/nizamkhadijah/laundrymanagement/data/local/dao/RepositoryOnlyCreditLotDaoWrite"
        val orderCreationRepoInternal = "com/nizamkhadijah/laundrymanagement/data/repository/OrderCreationRepositoryImpl"
        val creditLedgerRepoInternal = "com/nizamkhadijah/laundrymanagement/data/repository/RoomPartnerCreditLedgerRepository"

        // 1. Sealed capability witness + private RepoWriteAccess + final repository + ERROR @RequiresOptIn
        assertTrue(optInDescriptor in byName.getValue(e13AccessInternal).classAnnotations)
        val e13Implementors = classes
            .filter { e13AccessInternal in it.interfaces }
            .map { it.thisClassInternalName }
            .toSet()
        assertEquals(setOf("$e13RepoInternal\$RepoWriteAccess"), e13Implementors)

        val witnessNestedClass = RoomPartnerCreditLotRepository::class.java.declaredClasses
            .single { E13CreditLotDaoWriteAccess::class.java.isAssignableFrom(it) }
        assertTrue("E13 RepoWriteAccess must be private", Modifier.isPrivate(witnessNestedClass.modifiers))
        assertTrue("RoomPartnerCreditLotRepository must be final", Modifier.isFinal(RoomPartnerCreditLotRepository::class.java.modifiers))

        val optInCf = byName.getValue(optInInternal)
        assertTrue("Lkotlin/RequiresOptIn;" in optInCf.classAnnotations)
        assertEquals("ERROR", optInCf.classAnnotationEnums["Lkotlin/RequiresOptIn;"]?.get("level"))

        // 2. Guarded DAO entrypoints carry @RepositoryOnlyCreditLotDaoWrite
        val e13DaoBytecode = byName.getValue(e13DaoInternal)
        val e13DaoImplBytecode = byName.getValue(e13DaoImplInternal)
        val guardedWriteMethods = setOf("persistVerifiedGrantSync", "consumeOneCreditSync")
        for (methodBase in guardedWriteMethods) {
            val matched = e13DaoBytecode.methodAnnotations.entries
                .firstOrNull { (k, _) -> k.substringBefore('$') == methodBase }
            assertTrue("Missing E13 guarded DAO method $methodBase", matched != null)
            assertTrue(
                "E13 DAO method ${matched!!.key} must carry @RepositoryOnlyCreditLotDaoWrite in bytecode",
                optInDescriptor in matched.value
            )
        }

        // 3. E13 primitive writes (`insertRawSync`, `executeIngestVerifiedGrantRawSync`, `consumeOneCreditRawSync`)
        //    are strictly `protected` in both Kotlin/Java reflection and JVM bytecode (including Room `_Impl`)
        val e13ProtectedWritePrimitives = setOf(
            "insertRawSync",
            "executeIngestVerifiedGrantRawSync",
            "consumeOneCreditRawSync"
        )
        verifyDaoPrimitiveWriteVisibility(
            daoClass = PartnerCreditLotDao::class.java,
            daoBytecode = e13DaoBytecode,
            primitiveWriteMethods = e13ProtectedWritePrimitives
        )
        verifyDaoPrimitiveWriteVisibility(
            daoClass = Class.forName(e13DaoImplInternal.replace('/', '.')),
            daoBytecode = e13DaoImplBytecode,
            primitiveWriteMethods = e13ProtectedWritePrimitives
        )

        // 4. Exhaustive annotation audit on PartnerCreditLotDao: every Room write/@Transaction/@Query
        //    is accounted for (`consumeOneCreditRawSync` is protected and tracked explicitly)
        val roomWriteAnnotations = setOf(
            "Landroidx/room/Insert;",
            "Landroidx/room/Update;",
            "Landroidx/room/Delete;",
            "Landroidx/room/Upsert;",
            "Landroidx/room/Transaction;"
        )
        val annotatedWriteMethods = e13DaoBytecode.methodAnnotations
            .filterValues { anns -> anns.any { it in roomWriteAnnotations } }
            .keys
            .map { it.substringBefore('$') }
            .toSet()
        assertTrue(
            "Unaudited @Insert/@Update/@Delete/@Upsert/@Transaction method on PartnerCreditLotDao: ${annotatedWriteMethods - e13ProtectedWritePrimitives}",
            annotatedWriteMethods.all { it in e13ProtectedWritePrimitives }
        )

        val e13ReadOnlyQueries = setOf(
            "getByIdSync",
            "getByIdInBusinessSync",
            "getByGrantReferenceSync",
            "findNextEligibleFefoLotSync",
            "listEligibleFefoLotsSync",
            "listByPartnerSync",
            "listByBusinessSync",
            "countAll",
            "countByBusinessSync"
        )
        val e13ProtectedQueryMutations = setOf("consumeOneCreditRawSync")
        val queryMethods = e13DaoBytecode.methodAnnotations
            .filterValues { anns -> "Landroidx/room/Query;" in anns }
            .keys
            .map { it.substringBefore('$') }
            .toSet()
        val unauditedQueries = queryMethods - e13ReadOnlyQueries - e13ProtectedQueryMutations
        assertTrue("Unaudited @Query on PartnerCreditLotDao: $unauditedQueries", unauditedQueries.isEmpty())

        // 5. Zero unauthorized production references or SQL mutations in src/main:
        //    only RoomPartnerCreditLotRepository may invoke guarded consumeOneCreditSync / persistVerifiedGrantSync,
        //    and OrderCreationRepositoryImpl / RoomPartnerCreditLedgerRepository must never touch E13 DAO writes directly.
        for (cf in classes) {
            val name = cf.thisClassInternalName
            val isE13Dao = name == e13DaoInternal || name.startsWith("${e13DaoInternal}_Impl")
            val isE13Repo = name == e13RepoInternal || name.startsWith("$e13RepoInternal\$")

            if (!isE13Dao && !isE13Repo && name != e13AccessInternal) {
                assertFalse(
                    "Unexpected E13 DAO write reference in $name",
                    cf.methodRefs.any { (owner, method) ->
                        (owner == e13DaoInternal &&
                            (method.substringBefore('$') in guardedWriteMethods ||
                                method.substringBefore('$') in e13ProtectedWritePrimitives)) ||
                            (owner.startsWith(e13RepoInternal) && method.startsWith("isAuthorizedWriteAccess"))
                    }
                )
                assertFalse(
                    "Unexpected reference to E13CreditLotDaoWriteAccess in $name",
                    e13AccessInternal in cf.referencedClasses
                )
            }

            if (name == orderCreationRepoInternal || name.startsWith("$orderCreationRepoInternal\$") ||
                name == creditLedgerRepoInternal || name.startsWith("$creditLedgerRepoInternal\$")
            ) {
                assertFalse(
                    "$name must not invoke E13 DAO consumption methods directly",
                    cf.methodRefs.any { (owner, method) ->
                        owner == e13DaoInternal &&
                            method.substringBefore('$') in setOf("consumeOneCreditSync", "consumeOneCreditRawSync")
                    }
                )
            }

            if (!isE13Dao && !isE13Repo && name != e13AccessInternal && name != optInInternal) {
                assertFalse(
                    "Unexpected reference to @RepositoryOnlyCreditLotDaoWrite in $name",
                    optInInternal in cf.referencedClasses ||
                        optInDescriptor in cf.classAnnotations ||
                        cf.methodAnnotations.values.any { optInDescriptor in it } ||
                        optInDescriptor in cf.utf8Strings
                )
            }

            if (isE13Repo) {
                assertFalse(
                    "RoomPartnerCreditLotRepository must not bypass guarded entrypoints via raw primitives",
                    cf.methodRefs.any { (owner, method) ->
                        owner == e13DaoInternal && method.substringBefore('$') in e13ProtectedWritePrimitives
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

            val isDatabaseOrDao = name.startsWith("com/nizamkhadijah/laundrymanagement/data/local/database/") || isE13Dao
            if (!isDatabaseOrDao) {
                val sqlBypassStrings = cf.utf8Strings.filter { s ->
                    val upper = s.uppercase()
                    upper.contains("INSERT INTO PARTNER_CREDIT_LOTS") ||
                        upper.contains("UPDATE PARTNER_CREDIT_LOTS") ||
                        upper.contains("DELETE FROM PARTNER_CREDIT_LOTS")
                }
                assertTrue(
                    "Unexpected raw SQL mutation targeting E13 table in $name: $sqlBypassStrings",
                    sqlBypassStrings.isEmpty()
                )
            }
        }
    }

    @Suppress("unused")
    private abstract class FixtureCreditLotDaoForVisibilityRegressionTest {
        protected fun protectedPrimitiveWrite() {}
        fun regressedPublicPrimitiveWrite() {}
    }

    @Test
    fun `visibility enforcement rejects regression if E13 protected DAO primitive becomes public`() {
        val fixtureClass = FixtureCreditLotDaoForVisibilityRegressionTest::class.java
        val resourcePath = fixtureClass.name.replace('.', '/') + ".class"
        val classBytes = fixtureClass.classLoader!!.getResourceAsStream(resourcePath)!!.use { it.readBytes() }
        val fixtureBytecode = parseClassFile(classBytes)

        verifyDaoPrimitiveWriteVisibility(fixtureClass, fixtureBytecode, setOf("protectedPrimitiveWrite"))

        val failure = try {
            verifyDaoPrimitiveWriteVisibility(fixtureClass, fixtureBytecode, setOf("regressedPublicPrimitiveWrite"))
            null
        } catch (err: AssertionError) {
            err
        }
        assertTrue(failure != null)
        assertTrue(
            failure!!.message!!.contains("FixtureCreditLotDaoForVisibilityRegressionTest") &&
                failure.message!!.contains("regressedPublicPrimitiveWrite")
        )
    }
}
