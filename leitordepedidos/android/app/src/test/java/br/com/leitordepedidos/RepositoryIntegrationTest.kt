package br.com.leitordepedidos

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import br.com.leitordepedidos.data.*
import br.com.leitordepedidos.domain.*
import br.com.leitordepedidos.feature.LocalReceiptReader
import com.google.gson.JsonParser
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class RepositoryIntegrationTest {
    private val context: Context get() = RuntimeEnvironment.getApplication()
    private fun order(id: String) = Order(id = id, address = Address("Rua A", id, "Centro", "Diamantina", "MG", cliente = "Ana Paula"))

    @Test fun extractedNameSurvivesDatabaseReopen() = runBlocking {
        val database = "customer-integration.db"
        context.deleteDatabase(database)
        var db = Room.databaseBuilder(context, LocalDb::class.java, database).build()
        val reading = LocalReceiptReader.parse("Cliente: Maria José\nEndereço: Rua A, 10\nBairro: Centro")
        try {
            Repository(db).save(Order(id = "customer", address = reading.address), false)
            db.close()
            db = Room.databaseBuilder(context, LocalDb::class.java, database).build()
            val saved = requireNotNull(db.dao().order("customer"))
            assertEquals("Maria José", saved.address.cliente)
            assertEquals("Diamantina", saved.address.cidade)
            assertEquals("MG", saved.address.uf)
        } finally { db.close(); context.deleteDatabase(database) }
    }

    @Test fun groupsAndExplicitSelectionLimitTheLocalRoute() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, LocalDb::class.java).build()
        try {
            val repo = Repository(db)
            listOf("10", "20", "30").forEach { repo.save(order(it), true) }
            repo.assignRoute(setOf("10", "20"), "Centro")
            repo.assignRoute(setOf("30"), "Outro grupo")
            val ids = repo.dao.orders().first().filter { it.routeName == "Centro" }.map { it.id }
            repo.configure { it.copy(ids = ids, origin = "Rua da Glória, 10, Diamantina, MG") }
            repo.calculateLocal()
            val plan = repo.journey.first()
            assertEquals(listOf("10", "20"), plan.result?.orderedStopIds)
            assertFalse(plan.members.values.flatten().contains("30"))
            assertEquals(3, repo.dao.orders().first().size)
            val link = mapsLink(listOf(plan.origin) + plan.result!!.orderedStopIds.map { plan.addresses.getValue(it) }, "DRIVE")
            assertTrue(link.contains("api=1"))
            assertTrue(link.contains("waypoints="))
            assertFalse(link.contains("key="))
            assertEquals("Ana Paula", repo.dao.order("10")?.address?.cliente)
        } finally { db.close() }
    }

    @Test fun deletingSelectedOrdersKeepsOthersAndInvalidatesRoute() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, LocalDb::class.java).build()
        try {
            val repo = Repository(db)
            listOf("10", "20", "30").forEach { repo.save(order(it), true) }
            repo.configure { it.copy(ids = listOf("10", "20"), origin = "Origem") }
            repo.calculateLocal()
            repo.delivered("10")
            repo.deleteOrders(setOf("10"))
            assertEquals(setOf("20", "30"), repo.dao.orders().first().map { it.id }.toSet())
            assertEquals(listOf("20"), repo.journey.first().ids)
            assertNull(repo.journey.first().result)
            assertTrue(repo.journey.first().addresses.isEmpty())
            assertTrue(repo.journey.first().members.isEmpty())
            repo.deleteOrders(setOf("20", "30"))
            assertTrue(repo.dao.orders().first().isEmpty())
            assertTrue(repo.journey.first().ids.isEmpty())
            repo.deleteOrders(emptySet())
        } finally { db.close() }
    }

    @Test fun migrationKeepsExistingCustomerAndAddsEmptyGroup() = runBlocking {
        val name = "migration-integration.db"
        context.deleteDatabase(name)
        val path = context.getDatabasePath(name)
        path.parentFile!!.mkdirs()
        val schemaText = javaClass.classLoader!!.getResourceAsStream("br.com.leitordepedidos.data.LocalDb/1.json")!!.bufferedReader().use { it.readText() }
        val schema = JsonParser.parseString(schemaText).asJsonObject.getAsJsonObject("database")
        SQLiteDatabase.openOrCreateDatabase(path, null).use { old ->
            schema.getAsJsonArray("entities").forEach { entity ->
                val table = entity.asJsonObject
                val tableName = table.get("tableName").asString
                old.execSQL(table.get("createSql").asString.replace("\${TABLE_NAME}", tableName))
                table.getAsJsonArray("indices")?.forEach { index ->
                    old.execSQL(index.asJsonObject.get("createSql").asString.replace("\${TABLE_NAME}", tableName))
                }
            }
            old.execSQL("INSERT INTO orders (id,state,revision,created,rua,numero,bairro,cidade,uf,complemento,referencia,cliente) VALUES ('old','PENDENTE',0,1,'Rua A','10','Centro','Diamantina','MG','','','Maria José')")
            old.version = 1
        }
        val db = Room.databaseBuilder(context, LocalDb::class.java, name).addMigrations(LocalDb.MIGRATION_1_2).build()
        try {
            val saved = requireNotNull(db.dao().order("old"))
            assertEquals("Maria José", saved.address.cliente)
            assertEquals("", saved.routeName)
            Repository(db).assignRoute(setOf("old"), "Centro")
            assertEquals("Centro", db.dao().order("old")?.routeName)
        } finally { db.close(); context.deleteDatabase(name) }
    }
}
