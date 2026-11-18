package cn.yunji.journal

import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import cn.yunji.journal.core.database.*
import cn.yunji.journal.core.security.VaultCrypto
import cn.yunji.journal.data.PreconceptionRepository
import kotlinx.coroutines.runBlocking
import net.zetetic.database.sqlcipher.driver.SQLCipherDriver
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.Clock
import java.time.ZoneOffset
import java.time.Instant
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class PreconceptionMigrationTest {
    @Test fun encryptedSchema15GraphMigratesWithAllOldRowsAndNewOwnershipIntact()=runBlocking {
        val context=ApplicationProvider.getApplicationContext<android.content.Context>()
        val file=File(context.cacheDir,"ttc-migration-${UUID.randomUUID()}.db")
        val key=VaultCrypto.randomKey();System.loadLibrary("sqlcipher")
        var db: JournalDatabase?=null
        try {
            val text=InstrumentationRegistry.getInstrumentation().context.assets
                .open("cn.yunji.journal.core.database.JournalDatabase/15.json").bufferedReader().use {it.readText()}
            val schema=JSONObject(text).getJSONObject("database")
            val entities=schema.getJSONArray("entities")
            val tables=(0 until entities.length()).map {entities.getJSONObject(it)}
            val oldColumns: Map<String,List<String>> = tables.associate { entity ->
                val fields=entity.getJSONArray("fields")
                entity.getString("tableName") to (0 until fields.length()).map {fields.getJSONObject(it).getString("columnName")}
            }
            val before: Map<String,List<List<String?>>>
            SQLCipherDriver(key.copyOf(),null,null).open(file.path).use {connection->
                connection.execSQL("PRAGMA foreign_keys=ON")
                tables.forEach {entity->
                    val name=entity.getString("tableName")
                    connection.execSQL(entity.getString("createSql").replace("\${TABLE_NAME}",name))
                    entity.optJSONArray("indices")?.let {indices->for(i in 0 until indices.length())
                        connection.execSQL(indices.getJSONObject(i).getString("createSql").replace("\${TABLE_NAME}",name))}
                }
                val setup=schema.getJSONArray("setupQueries")
                for(i in 0 until setup.length())connection.execSQL(setup.getString(i))
                seedGraph(connection,tables)
                connection.prepare("PRAGMA foreign_key_check").use {assertFalse(it.step())}
                before=tables.associate {it.getString("tableName").let {name->name to rows(connection,name,oldColumns[name])}}
                connection.execSQL("PRAGMA user_version=15")
            }
            db=JournalDatabase.open(context,file,key)
            val legacy=db.journalDao().allPregnancies().single() // Room validates the actual migrated schema here.
            assertEquals(legacy.id,db.journalDao().allCareProfiles().single().id)
            assertEquals("PREGNANCY",db.journalDao().careProfile(legacy.id)?.kind)
            assertTrue(db.preconceptionDao().allProfiles().isEmpty())
            db.close();db=null
            SQLCipherDriver(key.copyOf(),null,null).open(file.path).use {connection->
                for((name,expected) in before)assertEquals("旧表内容必须保留：$name",expected,rows(connection,name,oldColumns[name]))
                connection.prepare("PRAGMA user_version").use {assertTrue(it.step());assertEquals(19L,it.getLong(0))}
                connection.prepare("PRAGMA foreign_key_check").use {assertFalse(it.step())}
            }
            db=JournalDatabase.open(context,file,key)
            val repo=PreconceptionRepository(db,Clock.fixed(Instant.parse("2026-11-18T12:00:00Z"),ZoneOffset.UTC),ZoneOffset.UTC)
            val owner=repo.createProfile("迁移后的合成备孕","2026-11-01")
            assertEquals(1,db.journalDao().allPregnancies().size)
            assertEquals(2,db.journalDao().allCareProfiles().size)
            // Shared rows can belong to a real preconception root without a fake pregnancy row.
            db.journalDao().insertMedication(MedicationEntity("new-drug",owner,"合成药品","","",1))
            assertEquals(owner,db.journalDao().medication("new-drug")?.pregnancyId)
            assertNull(db.journalDao().pregnancy(owner))
            db.close();db=null
            assertFalse(file.readBytes().take(16).toByteArray().toString(Charsets.US_ASCII).startsWith("SQLite format 3"))
            val wrongKey=VaultCrypto.randomKey()
            val wrong=JournalDatabase.open(context,file,wrongKey)
            try {assertTrue(runCatching {wrong.journalDao().allPregnancies()}.isFailure)}
            finally {wrong.close();wrongKey.fill(0)}
        } finally {
            db?.close();key.fill(0)
            listOf("","-wal","-shm").forEach {File(file.path+it).delete()}
        }
    }

    @Test fun failedMigrationRollsBackTheDatabaseVersionAndOriginalRows()=runBlocking {
        val context=ApplicationProvider.getApplicationContext<android.content.Context>()
        val file=File(context.cacheDir,"ttc-migration-failure-${UUID.randomUUID()}.db")
        val key=VaultCrypto.randomKey();System.loadLibrary("sqlcipher")
        var db: JournalDatabase?=null
        try {
            val text=InstrumentationRegistry.getInstrumentation().context.assets
                .open("cn.yunji.journal.core.database.JournalDatabase/15.json").bufferedReader().use {it.readText()}
            val schema=JSONObject(text).getJSONObject("database")
            SQLCipherDriver(key.copyOf(),null,null).open(file.path).use {connection->
                val entities=schema.getJSONArray("entities")
                for(i in 0 until entities.length()) {
                    val entity=entities.getJSONObject(i);val name=entity.getString("tableName")
                    connection.execSQL(entity.getString("createSql").replace("\${TABLE_NAME}",name))
                    entity.optJSONArray("indices")?.let {indices->for(j in 0 until indices.length())
                        connection.execSQL(indices.getJSONObject(j).getString("createSql").replace("\${TABLE_NAME}",name))}
                }
                val setup=schema.getJSONArray("setupQueries")
                for(i in 0 until setup.length())connection.execSQL(setup.getString(i))
                connection.execSQL("PRAGMA foreign_keys=OFF")
                connection.execSQL("INSERT INTO medications (id,pregnancyId,name,specification,dosageForm,createdAt,revision) VALUES ('broken','missing','合成损坏引用','','',1,1)")
                connection.execSQL("PRAGMA user_version=15")
            }
            db=JournalDatabase.open(context,file,key)
            assertTrue(runCatching {db.journalDao().allPregnancies()}.isFailure)
            db.close();db=null
            SQLCipherDriver(key.copyOf(),null,null).open(file.path).use {connection->
                connection.prepare("PRAGMA user_version").use {assertTrue(it.step());assertEquals(15L,it.getLong(0))}
                connection.prepare("SELECT name FROM medications WHERE id='broken'").use {assertTrue(it.step());assertEquals("合成损坏引用",it.getText(0))}
                connection.prepare("SELECT name FROM sqlite_master WHERE type='table' AND (name='care_profiles' OR name LIKE '_ttc_%')").use {assertFalse(it.step())}
            }
        } finally {
            db?.close();key.fill(0);listOf("","-wal","-shm").forEach {File(file.path+it).delete()}
        }
    }

    /** Synthetic mechanical graph: one row per old table, including drafts, tombstones and coordinator data. */
    private fun seedGraph(connection: SQLiteConnection,tables: List<JSONObject>) {
        val pending=tables.toMutableList();val saved=mutableMapOf<String,Map<String,Any>>()
        while(pending.isNotEmpty()) {
            var progressed=false
            for(entity in pending.toList()) {
                val keys=entity.optJSONArray("foreignKeys")
                val fks=if(keys==null)emptyList() else (0 until keys.length()).map {keys.getJSONObject(it)}
                if(fks.any {it.getString("table") !in saved})continue
                val name=entity.getString("tableName");val fields=entity.getJSONArray("fields")
                val values=linkedMapOf<String,Any>()
                for(i in 0 until fields.length()) {
                    val field=fields.getJSONObject(i);val column=field.getString("columnName")
                    values[column]=if(field.getString("affinity") in setOf("INTEGER","REAL"))123L else "synthetic_${name}_$column"
                }
                for(fk in fks) {
                    val parent=checkNotNull(saved[fk.getString("table")]);val columns=fk.getJSONArray("columns");val referenced=fk.getJSONArray("referencedColumns")
                    for(i in 0 until columns.length())values[columns.getString(i)]=checkNotNull(parent[referenced.getString(i)])
                }
                val columns=values.keys.toList()
                connection.prepare("INSERT INTO `$name` (${columns.joinToString(",") {"`$it`"}}) VALUES (${columns.joinToString(",") {"?"}})").use {statement->
                    values.values.forEachIndexed {index,value->if(value is Long)statement.bindLong(index+1,value) else statement.bindText(index+1,value.toString())}
                    statement.step()
                }
                saved[name]=values;pending.remove(entity);progressed=true
            }
            check(progressed) {"测试夹具存在无法排序的外键"}
        }
    }
    /** Compares only columns that existed before the upgrade; new nullable columns must stay outside this check. */
    private fun rows(connection: SQLiteConnection,table: String,columns: List<String>?=null): List<List<String?>> =
        connection.prepare(if(columns==null)"SELECT * FROM `$table`"
            else "SELECT "+columns.joinToString(",") {"`$it`"}+" FROM `$table`").use {statement->
            buildList {while(statement.step())add((0 until statement.getColumnCount()).map {i->
                when {statement.isNull(i)->null;statement.getColumnType(i)==1->"integer:"+statement.getLong(i)
                    statement.getColumnType(i)==2->"real:"+statement.getDouble(i);else->"text:"+statement.getText(i)}
            })}
        }
}