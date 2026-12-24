package com.kharcha.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Updates must never lose data: every Room version bump needs a migration. Unit tests run in app/. */
class SchemaMigrationGuardTest {
    private val source = File("src/main/java/com/kharcha/app/data/AppDatabase.kt").readText()
    /** Source without comments, so a commented-out migration doesn't count. */
    private val code = source.replace(Regex("""/\*[\s\S]*?\*/|//.*"""), "")

    // Room's @Database isn't retained at runtime, so the version is read from the source.
    private val current = Regex("""\bversion\s*=\s*(\d+)""").find(code)!!.groupValues[1].toInt()

    private val schemas = File("schemas/com.kharcha.app.data.AppDatabase")
        .listFiles().orEmpty().mapNotNull { if (it.extension == "json") it.nameWithoutExtension.toIntOrNull() else null }.sorted()

    @Test fun latestSchemaMatchesDatabaseVersion() {
        assertTrue("No exported Room schemas found", schemas.isNotEmpty())
        assertEquals("Exported schema and @Database version differ; build once and commit the schema", current, schemas.last())
    }

    @Test fun everyVersionStepHasAMigration() {
        for (v in schemas.first() until current) {
            val next = v + 1
            val auto = Regex("""AutoMigration\s*\(\s*from\s*=\s*$v\s*,\s*to\s*=\s*$next\b""").containsMatchIn(code)
            val manual = Regex("""\bMigration\s*\(\s*$v\s*,\s*$next\s*\)""").containsMatchIn(code)
            assertTrue("Room version bumped to $next without a migration from $v — users would lose data or crash", auto || manual)
            if (!auto) {
                assertTrue(
                    "Migration $v to $next is defined but not passed to addMigrations()",
                    Regex("""addMigrations\([^)]*\bMIGRATION_${v}_$next\b""").containsMatchIn(code),
                )
            }
        }
    }

    @Test fun neverFallsBackToDestructiveMigration() {
        assertFalse("Destructive fallback would wipe users' data on update", code.contains("fallbackToDestructiveMigration"))
    }
}
