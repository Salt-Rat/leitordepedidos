package br.com.leitordepedidos

import android.Manifest
import android.app.Application
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import br.com.leitordepedidos.data.*
import br.com.leitordepedidos.domain.*
import br.com.leitordepedidos.feature.Capture
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { MaterialTheme { OrdersApp(this, viewModel()) } }
    }
}

class OrdersModel(app: Application) : AndroidViewModel(app) {
    val repo = Repository(LocalDb.open(app))
    val orders = repo.dao.orders().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val streets = repo.dao.streets().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val plan = repo.journey.stateIn(viewModelScope, SharingStarted.Eagerly, Plan())
    private val mutableBusy = MutableStateFlow(false)
    val busy = mutableBusy.asStateFlow()
    private val mutableMessage = MutableStateFlow("")
    val message = mutableMessage.asStateFlow()
    var draft by mutableStateOf<Order?>(null)
    var extraction by mutableStateOf<Reading?>(null)
    private val preferences = app.getSharedPreferences("settings", Context.MODE_PRIVATE)
    var server = preferences.getString("server", "").orEmpty()
        private set
    var token = ""
        private set
    var city = preferences.getString("city", "").orEmpty()
        private set
    var uf = preferences.getString("uf", "").orEmpty()
        private set

    init {
        app.cacheDir.listFiles()?.filter { it.name.startsWith("cupom-") && it.extension == "jpg" }?.forEach { it.delete() }
        run { repo.recover() }
    }

    fun settings(url: String, credential: String, city: String, uf: String) {
        server = url.trim()
        token = credential.trim()
        this.city = city.trim()
        this.uf = uf.trim().uppercase()
        preferences.edit().putString("server", server).putString("city", this.city).putString("uf", this.uf).apply()
    }

    fun run(action: suspend () -> Unit) {
        if (!mutableBusy.compareAndSet(false, true)) return
        mutableMessage.value = ""
        viewModelScope.launch {
            try { action() }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                mutableMessage.value = if (e is java.io.IOException) "Falha de conexão. Confira o servidor e tente novamente."
                    else e.message?.takeIf { it.length <= 160 } ?: "Não foi possível concluir a ação."
            } finally { mutableBusy.value = false }
        }
    }

    fun calculate(settings: (Plan) -> Plan, simulation: Boolean) = run {
        repo.configure(settings)
        val (attempt, request) = repo.prepare()
        try {
            val result = if (BuildConfig.DEBUG && simulation) {
                RouteResult(request.revision, request.order(request.stops.indices.reversed().toList()), 0, 0)
            } else RemoteRoutes(server, token).calculate(request, attempt)
            repo.result(attempt, request, result)
        } catch (e: Exception) {
            repo.result(attempt, request, null)
            throw e
        }
    }
}

@Composable
private fun OrdersApp(activity: MainActivity, model: OrdersModel) {
    val orders by model.orders.collectAsStateWithLifecycle()
    val streets by model.streets.collectAsStateWithLifecycle()
    val plan by model.plan.collectAsStateWithLifecycle()
    val busy by model.busy.collectAsStateWithLifecycle()
    val message by model.message.collectAsStateWithLifecycle()
    var screen by rememberSaveable { mutableStateOf("Pedidos") }
    var editing by model::draft
    var reading by model::extraction
    var street by remember { mutableStateOf<Street?>(null) }
    var delete by remember { mutableStateOf<Order?>(null) }
    var cameraSession by remember { mutableIntStateOf(0) }
    var why by rememberSaveable { mutableStateOf("") }
    var search by rememberSaveable { mutableStateOf("") }
    var confirmClear by remember { mutableStateOf(false) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        if (it) screen = "Câmera" else why = "Câmera não autorizada. Você pode digitar o pedido."
    }
    fun startPhoto() {
        editing = null
        reading = null
        if (activity.checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
            screen = "Câmera"
        else permission.launch(Manifest.permission.CAMERA)
    }
    fun back() {
        val order = editing
        if (order != null && order.state == "RASCUNHO") model.run { model.repo.save(order, false) }
        editing = null
        reading = null
        street = null
        screen = "Pedidos"
    }
    BackHandler(screen != "Pedidos") { if (!busy) back() }

    Scaffold { inset ->
        Column(Modifier.padding(inset).verticalScroll(rememberScrollState()).padding(16.dp).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(screen, style = MaterialTheme.typography.headlineMedium)
            if (message.isNotBlank()) Text(message, color = MaterialTheme.colorScheme.error)
            if (why.isNotBlank()) Text(why)
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (screen != "Pedidos" && screen != "Câmera") TextButton(onClick = ::back, enabled = !busy) { Text("Voltar") }
            when (screen) {
                "Pedidos" -> {
                    Row {
                        Button(onClick = ::startPhoto, enabled = !busy) { Text("Fotografar") }
                        TextButton(onClick = {
                            editing = Order(address = Address(cidade = model.city, uf = model.uf))
                            reading = null
                            screen = "Revisar pedido"
                        }) { Text("Digitar pedido") }
                    }
                    Row {
                        TextButton(onClick = { screen = "Ruas" }) { Text("Ruas") }
                        TextButton(onClick = { screen = "Configuração" }) { Text("Configuração") }
                    }
                    Field("Buscar rua ou bairro", search) { search = it }
                    val visible = orders.filter { normalized(search) in normalized(it.address.rua + " " + it.address.bairro) }
                    val visiblePending = visible.filter { it.state == "PENDENTE" }.map { it.id }
                    if (visiblePending.isNotEmpty()) TextButton(enabled = !busy, onClick = {
                        model.run { model.repo.configure { p -> p.copy(ids = (p.ids + visiblePending).distinct()) } }
                    }) { Text("Selecionar pendentes visíveis") }
                    Button(onClick = { screen = "Rota" }, enabled = plan.ids.isNotEmpty() && !busy) {
                        Text("Rota · ${plan.ids.size} pedidos")
                    }
                    if (orders.isEmpty()) Text("Nenhum pedido cadastrado.")
                    visible.forEach { order ->
                        HorizontalDivider()
                        Row {
                            if (order.state == "PENDENTE") Checkbox(order.id in plan.ids, { selected ->
                                model.run { model.repo.configure { p ->
                                    p.copy(ids = if (selected) (p.ids + order.id).distinct() else p.ids - order.id)
                                } }
                            }, enabled = !busy)
                            Column(Modifier.weight(1f)) {
                                Text(order.address.rua.ifBlank { "Pedido sem endereço" } + " " + order.address.numero)
                                Text(order.address.bairro + " · " + order.state.lowercase())
                            }
                            if (order.state != "ENTREGUE") TextButton(onClick = {
                                reading = null; editing = order; screen = "Revisar pedido"
                            }) { Text("Editar") }
                        }
                        if (order.state != "ENTREGUE") TextButton(onClick = { delete = order }) { Text("Excluir") }
                    }
                    if (orders.any { it.state == "ENTREGUE" })
                        TextButton(onClick = { confirmClear = true }) { Text("Limpar histórico concluído") }
                }
                "Câmera" -> {
                    key(cameraSession) {
                        Capture(onRead = { new ->
                            val current = editing
                            if (current == null) {
                                reading = new
                                editing = Order(receiptKey = new.receiptKey, address = new.address.copy(
                                    cidade = new.address.cidade.ifBlank { model.city }, uf = new.address.uf.ifBlank { model.uf }))
                            } else {
                                val before = reading?.address
                                reading = new
                                editing = current.copy(address = preserveReview(current.address, before, new.address))
                            }
                        }, close = ::back)
                    }
                    if (editing == null) TextButton(onClick = {
                        editing = Order(address = Address(cidade = model.city, uf = model.uf))
                    }) { Text("Digitar manualmente") }
                }
                "Ruas" -> streets.forEach { row ->
                    TextButton(onClick = { street = row; screen = "Editar rua" }) {
                        Text("${row.address.rua} · ${row.address.bairro}, ${row.address.cidade}")
                    }
                }
                "Editar rua" -> street?.let { row ->
                    var name by remember(row.id) { mutableStateOf(row.address.rua) }
                    var apply by remember(row.id) { mutableStateOf(setOf<String>()) }
                    var merge by remember(row.id) { mutableStateOf(false) }
                    Text("Nome atual: ${row.address.rua}")
                    Field("Novo nome", name) { name = it }
                    Text("Escolha os pedidos pendentes que receberão a correção.")
                    orders.filter { it.streetId == row.id && it.state == "PENDENTE" }.forEach {
                        CheckLine("${it.address.numero} · ${it.address.complemento}", it.id in apply) { selected ->
                            apply = if (selected) apply + it.id else apply - it.id
                        }
                    }
                    CheckLine("Usar cadastro existente se o nome coincidir", merge) { merge = it }
                    Button(enabled = !busy && name.isNotBlank(), onClick = {
                        model.run { model.repo.rename(row, name, apply, merge); screen = "Ruas" }
                    }) { Text("Salvar rua") }
                }
                "Configuração" -> {
                    var url by remember { mutableStateOf(model.server) }
                    var credential by remember { mutableStateOf(model.token) }
                    var city by remember { mutableStateOf(model.city) }
                    var uf by remember { mutableStateOf(model.uf) }
                    Field("Servidor HTTPS", url) { url = it }
                    OutlinedTextField(credential, { credential = it }, label = { Text("Token de sessão") },
                        visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                        singleLine = true, modifier = Modifier.fillMaxWidth())
                    Field("Cidade sugerida", city) { city = it }
                    Field("UF sugerida", uf) { uf = it }
                    Button(onClick = { model.settings(url, credential, city, uf); screen = "Pedidos" }) { Text("Salvar") }
                }
                "Rota" -> RouteScreen(activity, model, plan, orders, busy)
            }
            editing?.let { order ->
                if (screen == "Câmera" || screen == "Revisar pedido") {
                    val duplicate = order.receiptKey != null && orders.any { it.id != order.id && it.receiptKey == order.receiptKey }
                    Review(order, reading, streets, busy, duplicate, { editing = order.copy(address = it) }) { confirm ->
                        model.run {
                            model.repo.save(order, confirm)
                            editing = null
                            reading = null
                            if (screen == "Câmera") cameraSession++ else screen = "Pedidos"
                        }
                    }
                }
            }
        }
    }
    delete?.let { order ->
        AlertDialog(onDismissRequest = { delete = null }, title = { Text("Excluir pedido?") },
            confirmButton = { TextButton(onClick = { delete = null; model.run { model.repo.delete(order) } }) { Text("Excluir") } },
            dismissButton = { TextButton(onClick = { delete = null }) { Text("Cancelar") } })
    }
    if (confirmClear) AlertDialog(onDismissRequest = { confirmClear = false },
        title = { Text("Limpar pedidos concluídos?") },
        confirmButton = { TextButton(onClick = { confirmClear = false; model.run { model.repo.clearHistory() } }) { Text("Limpar") } },
        dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Cancelar") } })
}

private fun preserveReview(current: Address, prior: Address?, next: Address): Address {
    if (prior == null) return current
    fun use(now: String, old: String, read: String) = if (now == old) read.ifBlank { now } else now
    return Address(use(current.rua, prior.rua, next.rua), use(current.numero, prior.numero, next.numero),
        use(current.bairro, prior.bairro, next.bairro), use(current.cidade, prior.cidade, next.cidade),
        use(current.uf, prior.uf, next.uf), use(current.complemento, prior.complemento, next.complemento),
        use(current.referencia, prior.referencia, next.referencia), current.cliente)
}

@Composable
private fun Review(order: Order, reading: Reading?, streets: List<Street>, busy: Boolean, duplicate: Boolean,
    change: (Address) -> Unit, save: (Boolean) -> Unit) {
    val a = order.address
    var confirmed by remember(order.id, a, reading) { mutableStateOf(false) }
    var keepBoth by remember(order.id) { mutableStateOf(false) }
    val cautions = reading?.alerts.orEmpty()
    Text(if (!a.valid()) "Vermelho · falta confirmar um endereço completo"
        else if (cautions.isNotEmpty() && !confirmed) "Amarelo · confira o endereço na nota"
        else "Verde · campos obrigatórios preenchidos")
    cautions.forEach { Text(when (it) {
        "QUEBRA_AMBIGUA" -> "Confira o número dividido em duas linhas."
        "NUMERO_AUSENTE" -> "Número não identificado."
        "CONFERIR_RUA" -> "Confira a quebra no nome da rua."
        "CONFERIR_BAIRRO" -> "Bairro e cidade têm o mesmo nome."
        "CONFERIR_ALIAS" -> "A nota traz um nome alternativo da rua."
        "UF_AUSENTE" -> "Confirme o estado."
        else -> "Confira o local de entrega na nota."
    }) }
    if (reading?.suggestions?.isNotEmpty() == true) Text(reading.suggestions.joinToString(" / "))
    Field("Rua", a.rua) { change(a.copy(rua = it)) }
    streets.filter { a.rua.trim().length >= 3 && normalized(a.rua) in normalized(it.address.rua) &&
        normalized(a.rua) != normalized(it.address.rua) }.take(3).forEach { street ->
        TextButton(onClick = { change(a.copy(rua = street.address.rua, bairro = street.address.bairro,
            cidade = street.address.cidade, uf = street.address.uf)) }) { Text("Usar ${street.address.rua} · ${street.address.bairro}") }
    }
    Field("Número", a.numero) { change(a.copy(numero = it)) }
    Field("Bairro", a.bairro) { change(a.copy(bairro = it)) }
    Field("Cidade", a.cidade) { change(a.copy(cidade = it)) }
    Field("UF", a.uf) { change(a.copy(uf = it.take(2).uppercase())) }
    Field("Complemento", a.complemento) { change(a.copy(complemento = it)) }
    Field("Referência", a.referencia) { change(a.copy(referencia = it)) }
    Field("Cliente", a.cliente) { change(a.copy(cliente = it)) }
    val explicit = reading != null || normalized(a.numero) == "s/n"
    if (explicit) CheckLine("Conferi o destino e tenho dados suficientes para a entrega", confirmed) { confirmed = it }
    if (duplicate) CheckLine("Possível repetição. Manter os dois pedidos?", keepBoth) { keepBoth = it }
    Button(enabled = !busy && a.valid() && (!explicit || confirmed) && (!duplicate || keepBoth),
        onClick = { save(true) }) { Text("Confirmar pedido") }
    if (order.state != "PENDENTE") TextButton(enabled = !busy, onClick = { save(false) }) { Text("Salvar rascunho") }
}

@Composable
private fun Field(label: String, text: String, change: (String) -> Unit) {
    OutlinedTextField(text, change, label = { Text(label) }, singleLine = true, modifier = Modifier.fillMaxWidth())
}
@Composable
private fun CheckLine(label: String, checked: Boolean, change: (Boolean) -> Unit) {
    Row { Checkbox(checked, change); Text(label, Modifier.padding(top = 12.dp)) }
}

@Composable
private fun RouteScreen(activity: MainActivity, model: OrdersModel, p: Plan, orders: List<Order>, busy: Boolean) {
    var origin by rememberSaveable { mutableStateOf(p.origin) }
    var end by rememberSaveable { mutableStateOf(p.end) }
    var external by rememberSaveable { mutableStateOf(p.external) }
    var last by rememberSaveable { mutableStateOf(p.last) }
    var group by rememberSaveable { mutableStateOf(p.group) }
    var demo by rememberSaveable { mutableStateOf(false) }
    var oneStop by rememberSaveable { mutableStateOf(false) }
    val settingsChanged = origin.trim() != p.origin || end != p.end || external.trim() != p.external || last != p.last || group != p.group
    val pending = orders.filter { it.id in p.ids && it.state == "PENDENTE" }
    val result = p.result
    Field("Partida (endereço completo)", origin) { origin = it }
    if (p.lastCompleted.isNotEmpty()) TextButton(onClick = { origin = p.lastCompleted }) { Text("Partir da última parada concluída") }
    listOf("RETORNO" to "Voltar à loja", "OUTRO" to "Outro destino", "PEDIDO" to "Terminar em uma entrega")
        .forEach { (value, label) -> Row { RadioButton(end == value, { end = value }); Text(label, Modifier.padding(top = 12.dp)) } }
    if (end == "OUTRO") Field("Destino final", external) { external = it }
    if (end == "PEDIDO") pending.forEach { order ->
        Row { RadioButton(last == order.id, { last = order.id }); Text("${order.address.rua}, ${order.address.numero}") }
    }
    Text("Carro · ${pending.size} pedidos pendentes")
    pending.groupBy { it.address.key() }.values.filter { it.size > 1 }.forEach { groupOrders ->
        Text("Mesmo endereço: " + groupOrders.joinToString(" / ") {
            "${it.address.rua}, ${it.address.numero} ${it.address.complemento}".trim()
        })
    }
    CheckLine("Agrupar endereços iguais", group) { group = it }
    if (BuildConfig.DEBUG) CheckLine("Simular cálculo para teste", demo) { demo = it }
    Button(enabled = pending.isNotEmpty() && !busy, onClick = {
        model.calculate({ old -> old.copy(origin = origin.trim(), end = end, external = external.trim(),
            last = last, group = group, returnTo = if (old.lastCompleted.isBlank()) origin.trim() else old.returnTo) }, demo)
    }) { Text(if (result == null) "Gerar rota" else "Recalcular") }

    if (result == null || settingsChanged) {
        if (p.addresses.isNotEmpty() || settingsChanged) Text("Gere a rota para aplicar as alterações.")
        return
    }
    if (result.distanceMeters == 0L && result.durationSeconds == 0L && BuildConfig.DEBUG)
        Text("Prévia sem estimativas de distância ou duração.")
    else Text("Google Maps · ${result.distanceMeters / 1000.0} km · ${(result.durationSeconds + 59) / 60} min")
    result.orderedStopIds.forEachIndexed { index, id ->
        Text("${index + 1}. ${p.addresses[id].orEmpty()}", style = MaterialTheme.typography.titleMedium)
        p.members[id].orEmpty().mapNotNull { member -> orders.find { it.id == member } }.forEach { order ->
            if (order.state == "ENTREGUE") Text("Entregue · ${order.address.complemento}")
            else TextButton(enabled = !busy, onClick = { model.run { model.repo.delivered(order.id) } }) {
                Text("Marcar entregue · ${order.address.complemento.ifBlank { order.address.numero }}")
            }
        }
    }
    val remaining = result.orderedStopIds.filter { id -> p.members[id].orEmpty().any { member -> pending.any { it.id == member } } }
    val final = when (p.end) { "RETORNO" -> p.returnTo; "OUTRO" -> p.external; else -> "" }
    val points = listOf(p.lastCompleted.ifBlank { p.origin }) + remaining.mapNotNull(p.addresses::get) +
        listOf(final).filter(String::isNotBlank)
    CheckLine("Navegar uma parada por vez", oneStop) { oneStop = it }
    val pieces = runCatching { mapsSegments(points, "DRIVE", if (oneStop) 0 else 3) }.getOrDefault(emptyList())
    val index = p.segment.coerceIn(0, (pieces.size - 1).coerceAtLeast(0))
    if (pieces.isNotEmpty()) {
        Text("Trecho ${index + 1} de ${pieces.size}")
        Button(enabled = !busy, onClick = { launchMaps(activity, mapsLink(pieces[index], "DRIVE"), pieces[index][1]) }) {
            Text("Abrir no Google Maps")
        }
        if (index + 1 < pieces.size) TextButton(enabled = !busy, onClick = {
            model.run { model.repo.segment(index + 1, p.revision) }
        }) { Text("Próximo trecho") }
    } else if (points.size > 1) {
        TextButton(onClick = { copyAddress(activity, points[1]) }) { Text("Copiar próximo endereço") }
    }
    if (pending.isEmpty()) Button(enabled = !busy, onClick = { model.run { model.repo.finish() } }) { Text("Finalizar lote") }
}

private fun launchMaps(context: Context, url: String, fallback: String) {
    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
    try { context.startActivity(Intent(intent).setPackage("com.google.android.apps.maps")) }
    catch (_: ActivityNotFoundException) {
        try { context.startActivity(intent) }
        catch (_: ActivityNotFoundException) {
            copyAddress(context, fallback)
            android.widget.Toast.makeText(context, "Endereço copiado.", android.widget.Toast.LENGTH_SHORT).show()
        }
    }
}
private fun copyAddress(context: Context, address: String) {
    context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("Endereço", address))
}
