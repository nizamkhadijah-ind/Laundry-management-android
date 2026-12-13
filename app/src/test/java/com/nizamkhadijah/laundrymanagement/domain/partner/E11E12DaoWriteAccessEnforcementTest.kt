package com.nizamkhadijah.laundrymanagement.domain.partner

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.nizamkhadijah.laundrymanagement.data.local.dao.PartnerProgramRuleDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.PerfumePartnerProfileDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.RepositoryOnlyPartnerDaoWrite
import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.data.repository.E11PartnerProfileDaoWriteAccess
import com.nizamkhadijah.laundrymanagement.data.repository.E12PartnerRuleDaoWriteAccess
import com.nizamkhadijah.laundrymanagement.data.repository.RoomPartnerProgramRuleRepository
import com.nizamkhadijah.laundrymanagement.data.repository.RoomPerfumePartnerProfileRepository
import com.nizamkhadijah.laundrymanagement.domain.license.Rfc8785JcsCanonicalizer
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
 * Verifies repository-only write enforcement for E11/E12 via compiled production bytecode
 * constant-pool, interface, and annotation auditing (beyond simple method-name reflection),
 * sealed witness uniqueness, and runtime fail-closed guarantees.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class E11E12DaoWriteAccessEnforcementTest {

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
                input.readUnsignedShort() // enum type_name_index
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
            input.readUnsignedShort() // minor
            input.readUnsignedShort() // major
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
                        idx += 1 // Long/Double occupy 2 constant-pool slots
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

            input.readUnsignedShort() // access_flags
            val thisClassIdx = input.readUnsignedShort()
            input.readUnsignedShort() // super_class
            val interfacesCount = input.readUnsignedShort()
            val interfaces = LinkedHashSet<String>(interfacesCount)
            repeat(interfacesCount) {
                val ifaceCpIdx = input.readUnsignedShort()
                val ifaceName = utf8[classNameIndex[ifaceCpIdx]]
                if (ifaceName != null) {
                    interfaces.add(ifaceName)
                }
            }

            // Skip fields + their attributes
            val fieldsCount = input.readUnsignedShort()
            repeat(fieldsCount) {
                input.readUnsignedShort() // access
                input.readUnsignedShort() // name
                input.readUnsignedShort() // desc
                val attrCount = input.readUnsignedShort()
                repeat(attrCount) {
                    input.readUnsignedShort() // attr_name
                    val attrLen = input.readInt()
                    input.skipBytes(attrLen)
                }
            }

            // Parse methods + their access flags and annotations
            val methodAccessFlags = LinkedHashMap<String, MutableList<Int>>()
            val methodAnnotations = LinkedHashMap<String, MutableSet<String>>()
            val methodsCount = input.readUnsignedShort()
            repeat(methodsCount) {
                val accessFlags = input.readUnsignedShort()
                val nameIdx = input.readUnsignedShort()
                input.readUnsignedShort() // desc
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

            // Parse class attributes -> annotations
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

            val allUtf8 = utf8.filterNotNull().toSet()
            return ParsedClassFile(
                thisClassInternalName = thisClassName,
                interfaces = interfaces,
                classAnnotations = classAnnotations,
                classAnnotationEnums = classAnnotationEnums,
                methodAccessFlags = methodAccessFlags,
                methodAnnotations = methodAnnotations,
                referencedClasses = referencedClasses,
                methodRefs = methodRefs,
                utf8Strings = allUtf8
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

        assertTrue(
            "Expected at least one production compiled code root (urls=$urls)",
            roots.isNotEmpty()
        )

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

    @Test
    @OptIn(RepositoryOnlyPartnerDaoWrite::class)
    fun `compiled src-main bytecode proves only owning repositories call E11 and E12 DAO writes or use sealed witnesses`() {
        val classes = collectProductionClasses()
        assertTrue(
            "Expected comprehensive scan of compiled app classes, scanned ${classes.size}",
            classes.size >= 40
        )
        val byName = classes.associateBy { it.thisClassInternalName }

        val e11DaoInternal = "com/nizamkhadijah/laundrymanagement/data/local/dao/PerfumePartnerProfileDao"
        val e12DaoInternal = "com/nizamkhadijah/laundrymanagement/data/local/dao/PartnerProgramRuleDao"
        val e11RepoInternal = "com/nizamkhadijah/laundrymanagement/data/repository/RoomPerfumePartnerProfileRepository"
        val e12RepoInternal = "com/nizamkhadijah/laundrymanagement/data/repository/RoomPartnerProgramRuleRepository"
        val e11AccessInternal = "com/nizamkhadijah/laundrymanagement/data/repository/E11PartnerProfileDaoWriteAccess"
        val e12AccessInternal = "com/nizamkhadijah/laundrymanagement/data/repository/E12PartnerRuleDaoWriteAccess"
        val optInDescriptor = "Lcom/nizamkhadijah/laundrymanagement/data/local/dao/RepositoryOnlyPartnerDaoWrite;"
        val optInInternal = "com/nizamkhadijah/laundrymanagement/data/local/dao/RepositoryOnlyPartnerDaoWrite"

        // 1. Sealed write-access interfaces must carry @RepositoryOnlyPartnerDaoWrite and have ONLY their single private RepoWriteAccess implementor
        assertTrue(optInDescriptor in byName.getValue(e11AccessInternal).classAnnotations)
        assertTrue(optInDescriptor in byName.getValue(e12AccessInternal).classAnnotations)

        val e11Implementors = classes
            .filter { e11AccessInternal in it.interfaces }
            .map { it.thisClassInternalName }
            .toSet()
        assertEquals(
            setOf("$e11RepoInternal\$RepoWriteAccess"),
            e11Implementors
        )
        val e12Implementors = classes
            .filter { e12AccessInternal in it.interfaces }
            .map { it.thisClassInternalName }
            .toSet()
        assertEquals(
            setOf("$e12RepoInternal\$RepoWriteAccess"),
            e12Implementors
        )

        val e11WitnessNestedClass = RoomPerfumePartnerProfileRepository::class.java.declaredClasses
            .single { E11PartnerProfileDaoWriteAccess::class.java.isAssignableFrom(it) }
        assertTrue(
            "E11 RepoWriteAccess witness must be private",
            Modifier.isPrivate(e11WitnessNestedClass.modifiers)
        )
        val e12WitnessNestedClass = RoomPartnerProgramRuleRepository::class.java.declaredClasses
            .single { E12PartnerRuleDaoWriteAccess::class.java.isAssignableFrom(it) }
        assertTrue(
            "E12 RepoWriteAccess witness must be private",
            Modifier.isPrivate(e12WitnessNestedClass.modifiers)
        )

        assertTrue(
            "RoomPerfumePartnerProfileRepository must be final so subclasses cannot inherit RepoWriteAccess",
            Modifier.isFinal(RoomPerfumePartnerProfileRepository::class.java.modifiers)
        )
        assertTrue(
            "RoomPartnerProgramRuleRepository must be final so subclasses cannot inherit RepoWriteAccess",
            Modifier.isFinal(RoomPartnerProgramRuleRepository::class.java.modifiers)
        )
        val optInCf = byName.getValue(optInInternal)
        assertTrue("Lkotlin/RequiresOptIn;" in optInCf.classAnnotations)
        assertEquals("ERROR", optInCf.classAnnotationEnums["Lkotlin/RequiresOptIn;"]?.get("level"))

        // 2. All guarded DAO write entrypoints carry @RepositoryOnlyPartnerDaoWrite in compiled bytecode
        val e11DaoClass = byName.getValue(e11DaoInternal)
        val e12DaoClass = byName.getValue(e12DaoInternal)
        val e11GuardedWriteMethods = setOf(
            "persistNewPendingProfileSync",
            "persistAuthenticatedActivationSync",
            "persistNonActiveTransitionSync"
        )
        val e12GuardedWriteMethods = setOf(
            "stageUnverifiedRuleSync",
            "persistVerifiedCentralRuleSync"
        )
        for (methodBase in e11GuardedWriteMethods) {
            val matched = e11DaoClass.methodAnnotations.entries
                .firstOrNull { (k, _) -> k.substringBefore('$') == methodBase }
            assertTrue("Missing E11 DAO guarded method $methodBase", matched != null)
            assertTrue(
                "E11 DAO method ${matched!!.key} must carry @RepositoryOnlyPartnerDaoWrite in bytecode",
                optInDescriptor in matched.value
            )
        }
        for (methodBase in e12GuardedWriteMethods) {
            val matched = e12DaoClass.methodAnnotations.entries
                .firstOrNull { (k, _) -> k.substringBefore('$') == methodBase }
            assertTrue("Missing E12 DAO guarded method $methodBase", matched != null)
            assertTrue(
                "E12 DAO method ${matched!!.key} must carry @RepositoryOnlyPartnerDaoWrite in bytecode",
                optInDescriptor in matched.value
            )
        }

        // 3. Zero production callers outside the owning repository and DAO reference E11/E12 write methods or tokens
        val e11RawPrimitives = setOf(
            "insertRawSync",
            "updateRawSync",
            "executeInsertPendingRawSync",
            "executeAuthenticatedActivationRawSync",
            "executeNonActiveTransitionRawSync"
        )
        val e12RawPrimitives = setOf(
            "insertRawSync",
            "updateEffectiveUntilAndSyncedAtRawSync",
            "executeStageUnverifiedRuleRawSync",
            "executeVerifiedCentralRuleSyncRawSync"
        )

        for (cf in classes) {
            val name = cf.thisClassInternalName
            val isE11Dao = name == e11DaoInternal || name.startsWith("${e11DaoInternal}_Impl")
            val isE12Dao = name == e12DaoInternal || name.startsWith("${e12DaoInternal}_Impl")
            val isE11Repo = name == e11RepoInternal || name.startsWith("$e11RepoInternal\$")
            val isE12Repo = name == e12RepoInternal || name.startsWith("$e12RepoInternal\$")

            if (!isE11Dao && !isE11Repo && name != e11AccessInternal) {
                assertFalse(
                    "Unexpected E11 DAO write reference in $name",
                    cf.methodRefs.any { (owner, method) ->
                        (owner == e11DaoInternal &&
                            (method.substringBefore('$') in e11GuardedWriteMethods || method in e11RawPrimitives)) ||
                            (owner.startsWith(e11RepoInternal) && method.startsWith("isAuthorizedWriteAccess"))
                    }
                )
                assertFalse(
                    "Unexpected reference to E11PartnerProfileDaoWriteAccess in $name",
                    e11AccessInternal in cf.referencedClasses
                )
            }

            if (!isE12Dao && !isE12Repo && name != e12AccessInternal) {
                assertFalse(
                    "Unexpected E12 DAO write reference in $name",
                    cf.methodRefs.any { (owner, method) ->
                        (owner == e12DaoInternal &&
                            (method.substringBefore('$') in e12GuardedWriteMethods || method in e12RawPrimitives)) ||
                            (owner.startsWith(e12RepoInternal) && method.startsWith("isAuthorizedWriteAccess"))
                    }
                )
                assertFalse(
                    "Unexpected reference to E12PartnerRuleDaoWriteAccess in $name",
                    e12AccessInternal in cf.referencedClasses
                )
            }

            if (!isE11Dao &&
                !isE12Dao &&
                !isE11Repo &&
                !isE12Repo &&
                name != e11AccessInternal &&
                name != e12AccessInternal &&
                name != optInInternal
            ) {
                assertFalse(
                    "Unexpected reference to @RepositoryOnlyPartnerDaoWrite in $name",
                    optInInternal in cf.referencedClasses ||
                        optInDescriptor in cf.classAnnotations ||
                        cf.methodAnnotations.values.any { optInDescriptor in it } ||
                        optInDescriptor in cf.utf8Strings
                )
            }

            if (isE11Repo) {
                assertFalse(
                    "E11 repository must not bypass guarded entrypoints via raw Room primitives",
                    cf.methodRefs.any { (owner, method) -> owner == e11DaoInternal && method in e11RawPrimitives }
                )
            }
            if (isE12Repo) {
                assertFalse(
                    "E12 repository must not bypass guarded entrypoints via raw Room primitives",
                    cf.methodRefs.any { (owner, method) -> owner == e12DaoInternal && method in e12RawPrimitives }
                )
            }

            val isAppDatabaseOrDao = name.startsWith("com/nizamkhadijah/laundrymanagement/data/local/database/") ||
                isE11Dao ||
                isE12Dao
            if (!isAppDatabaseOrDao) {
                val sqlBypassStrings = cf.utf8Strings.filter { s ->
                    val upper = s.uppercase()
                    upper.contains("INSERT INTO PERFUME_PARTNER_PROFILES") ||
                        upper.contains("UPDATE PERFUME_PARTNER_PROFILES") ||
                        upper.contains("DELETE FROM PERFUME_PARTNER_PROFILES") ||
                        upper.contains("INSERT INTO PARTNER_PROGRAM_RULES") ||
                        upper.contains("UPDATE PARTNER_PROGRAM_RULES") ||
                        upper.contains("DELETE FROM PARTNER_PROGRAM_RULES")
                }
                assertTrue(
                    "Unexpected SQL mutation targeting E11/E12 tables in $name: $sqlBypassStrings",
                    sqlBypassStrings.isEmpty()
                )
            }
        }
    }

    @Test
    fun `E12 synced_at promotion leaves already-synced rules immutable even when SQL promotion runs`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = PartnerTestSigningFixture.openInMemoryDb(context)
        val jcs = Rfc8785JcsCanonicalizer()
        val now = 1_700_000_000_000L
        val bizId = "biz-e12-promotion"
        PartnerTestSigningFixture.seedBusiness(db, bizId, now)

        try {
            val repo = RoomPartnerProgramRuleRepository(
                database = db,
                jcsCanonicalizer = jcs,
                centralSyncAuthenticator = PartnerTestSigningFixture.TestCentralPartnerRuleSyncAuthenticator(jcs),
                clock = PartnerClock { now }
            )

            // 1. Local staging keeps synced_at == null
            val staged = (repo.stageUnverifiedRule(
                UntrustedPartnerProgramRuleDraft(
                    businessId = bizId,
                    centralRuleId = "rule-promo",
                    ruleVersion = 1L,
                    ruleType = "CREDIT",
                    ruleConfig = """{"v":1}""",
                    effectiveFrom = 1_000L,
                    effectiveUntil = 5_000L
                )
            ) as PartnerRuleResult.Verified).value
            assertEquals(null, staged.syncedAt)

            // 2. Central sync promotes staged row cleanly
            val promoted = ((repo.syncCentralRule(
                PartnerTestSigningFixture.buildTestE12Envelope(
                    businessId = bizId,
                    centralRuleId = "rule-promo",
                    ruleVersion = 1L,
                    ruleType = "CREDIT",
                    ruleConfig = """{"v":1}""",
                    effectiveFrom = 1_000L,
                    effectiveUntil = 5_000L,
                    serverSyncedAtUtcMillis = 2_222L
                )
            ) as PartnerRuleResult.Verified).value as PartnerRuleSyncOutcome.Persisted).rule
            assertEquals(staged.id, promoted.id)
            assertEquals(2_222L, promoted.syncedAt)

            // 3. Subsequent central sync with newer serverSyncedAtUtcMillis does NOT mutate synced_at (IdempotentNoOp)
            val repeat = (repo.syncCentralRule(
                PartnerTestSigningFixture.buildTestE12Envelope(
                    businessId = bizId,
                    centralRuleId = "rule-promo",
                    ruleVersion = 1L,
                    ruleType = "CREDIT",
                    ruleConfig = """{"v":1}""",
                    effectiveFrom = 1_000L,
                    effectiveUntil = 5_000L,
                    serverSyncedAtUtcMillis = 9_999L
                )
            ) as PartnerRuleResult.Verified).value
            assertTrue(repeat is PartnerRuleSyncOutcome.IdempotentNoOp)
            assertEquals(2_222L, (repeat as PartnerRuleSyncOutcome.IdempotentNoOp).existingRule.syncedAt)
        } finally {
            db.close()
        }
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
    fun `E11 and E12 DAO primitive write methods and Room Impl overrides are strictly protected in reflection and bytecode`() {
        val classes = collectProductionClasses()
        val byName = classes.associateBy { it.thisClassInternalName }

        val e11DaoInternal = "com/nizamkhadijah/laundrymanagement/data/local/dao/PerfumePartnerProfileDao"
        val e11DaoImplInternal = "${e11DaoInternal}_Impl"
        val e12DaoInternal = "com/nizamkhadijah/laundrymanagement/data/local/dao/PartnerProgramRuleDao"
        val e12DaoImplInternal = "${e12DaoInternal}_Impl"

        val e11RawPrimitives = setOf(
            "insertRawSync",
            "updateRawSync",
            "executeInsertPendingRawSync",
            "executeAuthenticatedActivationRawSync",
            "executeNonActiveTransitionRawSync"
        )
        val e12RawPrimitives = setOf(
            "insertRawSync",
            "updateEffectiveUntilAndSyncedAtRawSync",
            "executeStageUnverifiedRuleRawSync",
            "executeVerifiedCentralRuleSyncRawSync"
        )

        val e11DaoClass = PerfumePartnerProfileDao::class.java
        val e11DaoImplClass = Class.forName(e11DaoImplInternal.replace('/', '.'))
        val e12DaoClass = PartnerProgramRuleDao::class.java
        val e12DaoImplClass = Class.forName(e12DaoImplInternal.replace('/', '.'))

        val e11DaoBytecode = byName.getValue(e11DaoInternal)
        val e11DaoImplBytecode = byName.getValue(e11DaoImplInternal)
        val e12DaoBytecode = byName.getValue(e12DaoInternal)
        val e12DaoImplBytecode = byName.getValue(e12DaoImplInternal)

        verifyDaoPrimitiveWriteVisibility(e11DaoClass, e11DaoBytecode, e11RawPrimitives)
        verifyDaoPrimitiveWriteVisibility(e11DaoImplClass, e11DaoImplBytecode, e11RawPrimitives)
        verifyDaoPrimitiveWriteVisibility(e12DaoClass, e12DaoBytecode, e12RawPrimitives)
        verifyDaoPrimitiveWriteVisibility(e12DaoImplClass, e12DaoImplBytecode, e12RawPrimitives)

        // Ensure every Room write/transaction annotation or non-read-only @Query on E11/E12 DAOs
        // is covered by the protected primitive audit
        val roomWriteAnnotations = setOf(
            "Landroidx/room/Insert;",
            "Landroidx/room/Update;",
            "Landroidx/room/Delete;",
            "Landroidx/room/Upsert;",
            "Landroidx/room/Transaction;"
        )
        val e11ReadOnlyQueries = setOf(
            "getByIdSync",
            "getByIdInBusinessSync",
            "getActiveByBusinessSync",
            "listActiveByBusinessSync",
            "getByPartnerCodeSync",
            "listByBusinessSync",
            "countAll",
            "countByBusinessSync"
        )
        val e12ReadOnlyQueries = setOf(
            "getByIdSync",
            "getByIdInBusinessSync",
            "listByBusinessSync",
            "listByCentralRuleSync",
            "getLatestByCentralRuleSync",
            "listEffectiveRulesAtSync",
            "listSyncedEffectiveRulesAtSync",
            "listUnsyncedEffectiveRulesAtSync",
            "countAll",
            "countByBusinessSync"
        )
        for ((daoName, cf, expectedPrimitives, readOnlyQueries) in listOf(
            listOf("PerfumePartnerProfileDao", e11DaoBytecode, e11RawPrimitives, e11ReadOnlyQueries),
            listOf("PartnerProgramRuleDao", e12DaoBytecode, e12RawPrimitives, e12ReadOnlyQueries)
        ).map {
            @Suppress("UNCHECKED_CAST")
            Tuple4(
                it[0] as String,
                it[1] as ParsedClassFile,
                it[2] as Set<String>,
                it[3] as Set<String>
            )
        }) {
            val annotatedWriteMethods = cf.methodAnnotations
                .filterValues { anns -> anns.any { it in roomWriteAnnotations } }
                .keys
                .map { it.substringBefore('$') }
                .toSet()
            assertTrue(
                "Unaudited @Insert/@Update/@Delete/@Upsert/@Transaction method on $daoName: ${annotatedWriteMethods - expectedPrimitives}",
                annotatedWriteMethods.all { it in expectedPrimitives }
            )
            val queryMethods = cf.methodAnnotations
                .filterValues { anns -> "Landroidx/room/Query;" in anns }
                .keys
                .map { it.substringBefore('$') }
                .toSet()
            val unauditedQueryMethods = queryMethods - readOnlyQueries - expectedPrimitives
            assertTrue(
                "Unaudited @Query method on $daoName (must be audited read-only or protected primitive): $unauditedQueryMethods",
                unauditedQueryMethods.isEmpty()
            )
        }
    }

    private data class Tuple4<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)

    @Suppress("unused")
    private abstract class FixturePartnerDaoForVisibilityRegressionTest {
        protected fun protectedPrimitiveWrite() {}
        fun regressedPublicPrimitiveWrite() {}
        internal fun regressedInternalPrimitiveWrite() {}
    }

    @Test
    fun `visibility enforcement detects regression when protected DAO primitive write becomes public or internal`() {
        val fixtureClass = FixturePartnerDaoForVisibilityRegressionTest::class.java
        val resourcePath = fixtureClass.name.replace('.', '/') + ".class"
        val classBytes = fixtureClass.classLoader!!
            .getResourceAsStream(resourcePath)!!
            .use { it.readBytes() }
        val fixtureBytecode = parseClassFile(classBytes)

        // Valid protected primitive passes cleanly
        verifyDaoPrimitiveWriteVisibility(
            daoClass = fixtureClass,
            daoBytecode = fixtureBytecode,
            primitiveWriteMethods = setOf("protectedPrimitiveWrite")
        )

        // Regression 1: changing protected -> public is rejected with clear DAO and method name
        val publicFailure = try {
            verifyDaoPrimitiveWriteVisibility(
                daoClass = fixtureClass,
                daoBytecode = fixtureBytecode,
                primitiveWriteMethods = setOf("regressedPublicPrimitiveWrite")
            )
            null
        } catch (err: AssertionError) {
            err
        }
        assertTrue(
            "Expected AssertionError for public regression, got null",
            publicFailure != null
        )
        assertTrue(
            "Error message must identify DAO and method name, got: ${publicFailure!!.message}",
            publicFailure.message!!.contains("FixturePartnerDaoForVisibilityRegressionTest") &&
                publicFailure.message!!.contains("regressedPublicPrimitiveWrite")
        )

        // Regression 2: changing protected -> Kotlin internal (compiled to JVM public) is rejected
        val internalFailure = try {
            verifyDaoPrimitiveWriteVisibility(
                daoClass = fixtureClass,
                daoBytecode = fixtureBytecode,
                primitiveWriteMethods = setOf("regressedInternalPrimitiveWrite")
            )
            null
        } catch (err: AssertionError) {
            err
        }
        assertTrue(
            "Expected AssertionError for internal regression, got null",
            internalFailure != null
        )
        assertTrue(
            "Error message must identify DAO and method name, got: ${internalFailure!!.message}",
            internalFailure.message!!.contains("FixturePartnerDaoForVisibilityRegressionTest") &&
                internalFailure.message!!.contains("regressedInternalPrimitiveWrite")
        )
    }
}
