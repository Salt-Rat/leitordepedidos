package br.com.leitordepedidos

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import br.com.leitordepedidos.data.*
import br.com.leitordepedidos.domain.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RepositoryTest {
    @Test fun correctionsInvalidateRouteWithoutLosingOrders() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), LocalDb::class.java).build()
        try {
            val repo = Repository(db)
            val a = Order(address = Address("Rua A", "25", "Centro", "Diamantina", "MG"))
            val b = a.copy(id = "b", address = a.address.copy(complemento = "Apto 2"))
            repo.save(a, true)
            repo.save(a, true)
            repo.save(b, true)
            assertEquals(2, repo.dao.orders().first().size)
            repo.configure { it.copy(origin = "Origem", ids = listOf(a.id, b.id), group = true) }
            val (attempt, request) = repo.prepare()
            assertEquals(1, request.stops.size)
            repo.result(attempt, request, RouteResult(request.revision, request.ids(), 0, 0))
            repo.delivered(a.id)
            assertEquals("ENTREGUE", repo.dao.order(a.id)?.state)
            assertEquals("PENDENTE", repo.dao.order(b.id)?.state)
            repo.save(b.copy(address = b.address.copy(rua = "Rua B")), true)
            assertNull(repo.journey.first().result)
            val (_, recalculation) = repo.prepare()
            assertTrue(recalculation.stops.single().address.startsWith("Rua B"))
        } finally { db.close() }
    }
}
