package br.com.leitordepedidos.data

import android.content.Context
import androidx.room.*
import br.com.leitordepedidos.domain.*
import com.google.gson.Gson
import kotlinx.coroutines.flow.map
import java.util.UUID

@Entity(tableName = "streets", indices = [Index(value = ["streetKey"], unique = true)])
data class Street(@PrimaryKey val id: String, val streetKey: String, @Embedded val address: Address)

@Entity(tableName = "orders", indices = [Index("state"), Index("created"), Index("streetId")],
    foreignKeys = [ForeignKey(entity = Street::class, parentColumns = ["id"], childColumns = ["streetId"], onDelete = ForeignKey.SET_NULL)])
data class Order(@PrimaryKey val id: String = UUID.randomUUID().toString(),
    @Embedded val address: Address = Address(), val state: String = "RASCUNHO",
    val streetId: String? = null, val revision: Long = 0, val created: Long = System.currentTimeMillis(),
    val delivered: Long? = null, val receiptKey: String? = null)

@Entity(tableName = "journey")
data class Journey(@PrimaryKey val id: Int = 1, val payload: String)

data class Plan(val revision: Long = 0, val ids: List<String> = emptyList(), val origin: String = "",
    val end: String = "RETORNO", val external: String = "", val last: String = "", val group: Boolean = false,
    val result: RouteResult? = null, val attempt: String? = null, val members: Map<String, List<String>> = emptyMap(),
    val addresses: Map<String, String> = emptyMap(), val segment: Int = 0,
    val lastCompleted: String = "", val returnTo: String = "")

@Dao
interface LocalDao {
    @Query("SELECT * FROM orders ORDER BY created") fun orders(): kotlinx.coroutines.flow.Flow<List<Order>>
    @Query("SELECT * FROM orders WHERE id = :id") suspend fun order(id: String): Order?
    @Query("SELECT * FROM orders WHERE streetId = :id") suspend fun linked(id: String): List<Order>
    @Query("SELECT * FROM streets ORDER BY rua") fun streets(): kotlinx.coroutines.flow.Flow<List<Street>>
    @Query("SELECT * FROM streets WHERE streetKey = :key") suspend fun street(key: String): Street?
    @Query("SELECT * FROM journey WHERE id = 1") fun journey(): kotlinx.coroutines.flow.Flow<Journey?>
    @Query("SELECT * FROM journey WHERE id = 1") suspend fun current(): Journey?
    @Upsert suspend fun save(value: Order)
    @Upsert suspend fun save(value: Street)
    @Upsert suspend fun save(value: Journey)
    @Delete suspend fun delete(value: Order)
    @Delete suspend fun delete(value: Street)
    @Query("DELETE FROM orders WHERE state = 'ENTREGUE'") suspend fun clearHistory()
}

@Database(entities = [Order::class, Street::class, Journey::class], version = 1)
abstract class LocalDb : RoomDatabase() {
    abstract fun dao(): LocalDao
    companion object {
        fun open(context: Context) = Room.databaseBuilder(context.applicationContext, LocalDb::class.java, "pedidos.db").build()
    }
}

class Repository(private val db: LocalDb) {
    val dao = db.dao()
    private val gson = Gson()
    private fun decode(row: Journey?) = row?.let { gson.fromJson(it.payload, Plan::class.java) } ?: Plan()
    val journey = dao.journey().map(::decode)
    private suspend fun plan() = decode(dao.current())
    private suspend fun persist(plan: Plan) = dao.save(Journey(payload = gson.toJson(plan)))
    private fun Plan.invalidate() = copy(revision = revision + 1, result = null, attempt = null, segment = 0)

    suspend fun save(order: Order, confirm: Boolean): Unit = db.withTransaction {
        val old = dao.order(order.id)
        check(old?.state != "ENTREGUE")
        require(!confirm || order.address.valid())
        val address = order.address
        val changed = old != null && (old.address.key() != address.key() || !confirm)
        val street = if (!confirm) null else dao.street(address.streetKey()) ?: Street(
            UUID.randomUUID().toString(), address.streetKey(),
            address.copy(numero = "", cliente = "", complemento = "", referencia = "")
        ).also { dao.save(it) }
        dao.save(order.copy(state = if (confirm) "PENDENTE" else "RASCUNHO", streetId = street?.id,
            revision = (old?.revision ?: 0) + if (changed) 1 else 0))
        val current = plan()
        if (changed && order.id in current.ids) persist(current.invalidate())
    }

    suspend fun rename(street: Street, newName: String, selected: Set<String>, merge: Boolean): Unit = db.withTransaction {
        require(newName.isNotBlank())
        val address = street.address.copy(rua = newName.trim())
        val match = dao.street(address.streetKey())?.takeIf { it.id != street.id }
        require(match == null || merge) { "Já existe uma rua com esse nome. Confirme a união." }
        val target = match ?: street.copy(streetKey = address.streetKey(), address = address).also { dao.save(it) }
        val linked = dao.linked(street.id)
        val affected = linked.filter { it.state == "PENDENTE" && it.id in selected }
        for (order in linked) {
            if (order in affected) dao.save(order.copy(streetId = target.id,
                address = order.address.copy(rua = address.rua), revision = order.revision + 1))
            else if (order.address.streetKey() != target.streetKey || target.id != street.id)
                dao.save(order.copy(streetId = null))
        }
        if (match != null) dao.delete(street)
        val current = plan()
        if (affected.any { it.id in current.ids }) persist(current.invalidate())
    }

    suspend fun delete(order: Order): Unit = db.withTransaction {
        if (dao.order(order.id)?.state != "ENTREGUE") {
            dao.delete(order)
            val p = plan()
            if (order.id in p.ids) persist(p.invalidate().copy(ids = p.ids - order.id))
        }
    }

    suspend fun clearHistory(): Unit = db.withTransaction {
        require(plan().ids.isEmpty()) { "Finalize o lote antes de limpar o histórico." }
        dao.clearHistory()
    }

    suspend fun configure(change: (Plan) -> Plan): Unit = db.withTransaction {
        val current = plan()
        val updated = change(current)
        if (current != updated) persist(updated.invalidate())
    }

    suspend fun prepare(): Pair<String, RouteRequest> = db.withTransaction {
        val p = plan()
        val orders = p.ids.mapNotNull { dao.order(it) }.filter { it.state != "ENTREGUE" }
        require(orders.isNotEmpty() && orders.all { it.state == "PENDENTE" && it.address.valid() }) {
            "Selecione pedidos com endereços confirmados."
        }
        val groups = orders.groupBy {
            if (p.group && normalized(it.address.numero) != "s/n") it.address.key() else it.id
        }.values
        val members = groups.associate { g -> g.first().id to g.map { it.id } }
        val stops = groups.map { Stop(it.first().id, it.first().address.routing()) }
        val final = if (p.end == "PEDIDO") stops.firstOrNull { p.last in members.getValue(it.id) } else null
        require(p.end != "PEDIDO" || final != null) { "Escolha uma entrega pendente como destino." }
        val returnTo = p.returnTo.ifBlank { p.origin }
        val destination = when (p.end) {
            "RETORNO" -> Destination(returnTo)
            "OUTRO" -> Destination(p.external)
            else -> Destination(requireNotNull(final).address, final.id)
        }
        val request = RouteRequest(p.revision, "DRIVE", p.origin, destination, stops.filterNot { it.id == final?.id })
        require(request.valid()) { "Confira origem, destino e o limite de 25 paradas intermediárias." }
        val attempt = UUID.randomUUID().toString()
        persist(p.copy(attempt = attempt, result = null, members = members, returnTo = returnTo,
            addresses = stops.associate { it.id to it.address }, segment = 0))
        attempt to request
    }

    suspend fun result(attempt: String, request: RouteRequest, result: RouteResult?): Unit = db.withTransaction {
        val p = plan()
        if (p.attempt == attempt && p.revision == request.revision) {
            persist(p.copy(attempt = null, result = result?.takeIf { it.matches(request) }))
        }
    }

    suspend fun recover(): Unit = db.withTransaction {
        val p = plan()
        if (p.attempt != null) persist(p.invalidate())
    }

    suspend fun delivered(id: String): Unit = db.withTransaction {
        val p = plan()
        val stop = p.members.entries.firstOrNull { id in it.value } ?: return@withTransaction
        if (p.result == null) return@withTransaction
        val order = dao.order(id)?.takeIf { it.state == "PENDENTE" } ?: return@withTransaction
        dao.save(order.copy(state = "ENTREGUE", delivered = System.currentTimeMillis()))
        if (stop.value.all { dao.order(it)?.state == "ENTREGUE" })
            persist(p.copy(lastCompleted = p.addresses.getValue(stop.key), segment = 0))
    }

    suspend fun segment(index: Int, revision: Long): Unit = db.withTransaction {
        val p = plan()
        if (p.result != null && p.revision == revision) persist(p.copy(segment = index))
    }

    suspend fun finish(): Unit = db.withTransaction {
        val p = plan()
        if (p.ids.none { dao.order(it)?.state == "PENDENTE" })
            persist(Plan(revision = p.revision + 1, origin = p.returnTo.ifBlank { p.origin }))
    }
}
