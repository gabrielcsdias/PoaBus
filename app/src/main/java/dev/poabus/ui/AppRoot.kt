package dev.poabus.ui

import android.Manifest
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.DirectionsBus
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.poabus.data.Arrival
import dev.poabus.data.LineStop
import dev.poabus.data.LastView
import dev.poabus.data.LocationHelper
import dev.poabus.data.Point
import dev.poabus.data.Prefs
import dev.poabus.data.RouteStore
import dev.poabus.data.ScheduledArrival
import dev.poabus.data.ThemeMode
import dev.poabus.data.SearchItem
import dev.poabus.data.StopService
import dev.poabus.data.distanceMeters
import dev.poabus.data.etaMinutes
import kotlinx.coroutines.delay

private val Ink = Color(0xFF0B1220)
private val Accent = Color(0xFF2563EB)

/** Âmbar pedido para a estrela ativa nos headers escuros. */
private val FavoriteStar = Color(0xFFF59E0B)

@Composable
fun AppRoot(vm: PoaViewModel = viewModel()) {
    val context = LocalContext.current
    var themeMode by remember { mutableStateOf(Prefs.theme(context)) }
    val dark = when (themeMode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }

    val scheme = if (dark) {
        darkColorScheme(
            primary = Color(0xFF60A5FA),
            onPrimary = Color(0xFF0B1220),
            background = Color(0xFF070B14),
            onBackground = Color(0xFFF1F5F9),
            surface = Color(0xFF0F172A),
            onSurface = Color(0xFFF1F5F9),
            surfaceVariant = Color(0xFF1E293B),
            onSurfaceVariant = Color(0xFF94A3B8),
            outline = Color(0xFF334155),
            outlineVariant = Color(0xFF334155),
        )
    } else {
        lightColorScheme(
            primary = Accent,
            onPrimary = Color.White,
            background = Color(0xFFF8FAFC),
            onBackground = Color(0xFF0F172A),
            surface = Color.White,
            onSurface = Color(0xFF0F172A),
            surfaceVariant = Color(0xFFF1F5F9),
            onSurfaceVariant = Color(0xFF64748B),
            outline = Color(0xFFE2E8F0),
            outlineVariant = Color(0xFFE2E8F0),
        )
    }
    val ext = if (dark) {
        ExtColors(success = Color(0xFF4ADE80), warning = Color(0xFFFBBF24))
    } else {
        ExtColors(success = Color(0xFF15803D), warning = Color(0xFFB45309))
    }

    MaterialTheme(colorScheme = scheme) {
        BackHandler(enabled = vm.canGoBack) { vm.goBack() }

        // Volta do WhatsApp/outro app: reconsulta o que está na tela na hora.
        LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.refreshOnResume() }

        val locationLauncher = rememberLauncherForActivityResult(
            ActivityResultContracts.RequestPermission()
        ) { granted ->
            if (granted) {
                openAtLastKnown(context, vm)
            } else {
                val saved = LastView.load(context)
                vm.updateUserLocation(saved)
                vm.centerOn(saved ?: LocationHelper.fallback)
            }
        }

        LaunchedEffect(Unit) {
            // Nada aqui pode derrubar o app na abertura: cache e arquivos são opcionais.
            runCatching { vm.loadFavorites(context) }
            runCatching { RouteStore.init(context) }
            if (runCatching { LocationHelper.hasPermission(context) }.getOrDefault(false)) {
                runCatching { openAtLastKnown(context, vm) }
            } else {
                // Sem permissão ainda: já abre no último ponto visto, se houver.
                val saved = LastView.load(context)
                if (saved != null) {
                    vm.updateUserLocation(saved)
                    vm.centerOn(saved)
                }
                locationLauncher.launch(Manifest.permission.ACCESS_FINE_LOCATION)
            }
        }

        // Ponto azul acompanhando o usuário enquanto o app está na tela.
        // Só atualiza a posição: a câmera continua onde o usuário deixou.
        val hasLocation = runCatching { LocationHelper.hasPermission(context) }.getOrDefault(false)
        DisposableEffect(hasLocation) {
            if (!hasLocation) return@DisposableEffect onDispose {}
            val cancel = runCatching {
                LocationHelper.startUpdates(context) { point ->
                    runCatching { LastView.save(context, point) }
                    vm.updateUserLocation(point)
                }
            }.getOrNull()
            onDispose { runCatching { cancel?.invoke() } }
        }

        CompositionLocalProvider(LocalDarkMode provides dark, LocalExtColors provides ext) {
        Surface(modifier = Modifier.fillMaxSize()) {
            when {
                vm.favoritesOpen -> FavoritesScreen(
                    favoriteStops = vm.favoriteStops,
                    favoriteLines = vm.favoriteLines,
                    onBack = vm::closeFavorites,
                    onOpenStop = { fav ->
                        vm.closeFavorites()
                        vm.closeSettings()
                        val p = Point(fav.lat, fav.lng)
                        vm.tapStop(LineStop(fav.id, fav.name, p))
                        vm.centerOn(p, zoomIn = false)
                    },
                    onOpenLine = { fav ->
                        vm.closeFavorites()
                        vm.closeSettings()
                        vm.openLine(LineRef(fav.id, fav.code, fav.subtitle))
                    },
                    onRemoveStop = { fav ->
                        vm.toggleFavoriteStop(context, LineStop(fav.id, fav.name, Point(fav.lat, fav.lng)))
                    },
                    onRemoveLine = { fav ->
                        vm.toggleFavoriteLine(context, LineRef(fav.id, fav.code, fav.subtitle))
                    },
                )
                vm.settingsOpen -> SettingsScreen(
                    current = themeMode,
                    onTheme = { mode ->
                        Prefs.setTheme(context, mode)
                        themeMode = mode
                    },
                    onBack = vm::closeSettings,
                    onOpenFavorites = vm::openFavorites,
                )
                vm.selected != null -> LineScreen(vm)
                vm.searchOpen -> SearchScreen(vm)
                else -> HomeScreen(
                    vm = vm,
                    context = context,
                    onRecenter = { openAtLastKnown(context, vm) },
                    onViewportChanged = { center -> LastView.save(context, center) },
                )
            }
        }
        }
    }
}

// ---------------------------------------------------------------- home

@Composable
private fun HomeScreen(
    vm: PoaViewModel,
    context: Context,
    onRecenter: () -> Unit,
    onViewportChanged: (Point) -> Unit,
) {
    // Painel por conteúdo: lista de paradas fica fixa, detalhe cresce com as linhas.
    val sheetHeight = if (vm.arrivalsService != null) {
        360.dp
    } else if (vm.sheetStop == null) {
        296.dp
    } else {
        (176 + vm.stopServices.size * 56).coerceIn(176, 340).dp
    }
    Column(modifier = Modifier.fillMaxSize().background(Ink)) {
        Spacer(Modifier.height(WindowInsets.statusBars.asPaddingValues().calculateTopPadding()))
        Box(modifier = Modifier.fillMaxSize()) {
        MapCanvas(
            modifier = Modifier.fillMaxSize(),
            userLocation = vm.userLocation,
            favoriteStopIds = vm.favoriteStops.map { it.id }.toSet(),
            topInset = 76.dp,
            bottomInset = sheetHeight,
            stops = vm.nearbyStops.map { it.stop },
            selectedStop = vm.sheetStop,
            center = vm.homeCenter,
            centerToken = vm.centerToken,
            onStopTap = { stop ->
                vm.tapStop(stop)
                vm.centerOn(stop.location, zoomIn = false)
            },
            onCameraIdle = { sw, ne ->
                vm.loadViewport(sw, ne)
                onViewportChanged(Point((sw.lat + ne.lat) / 2, (sw.lng + ne.lng) / 2))
            },
        )

        Surface(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(horizontal = 12.dp, vertical = 10.dp)
                .fillMaxWidth(),
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surface,
            shadowElevation = 6.dp,
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { vm.openSearch() }
                    .padding(start = 18.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    Icons.Default.Search,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.width(12.dp))
                Text(
                    text = "Buscar linha",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 15.sp,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = vm::openSettings) {
                    Icon(
                        Icons.Default.Settings,
                        contentDescription = "Configurações",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        FloatingActionButton(
            onClick = onRecenter,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 16.dp, bottom = 316.dp),
            containerColor = Color.White,
            contentColor = Accent,
        ) {
            Icon(Icons.Default.MyLocation, contentDescription = "Centralizar em mim")
        }

        Surface(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(sheetHeight),
            shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
            color = MaterialTheme.colorScheme.surface,
            shadowElevation = 12.dp,
        ) {
            if (vm.arrivalsService != null && vm.arrivalsStop != null) {
                // Serviço mais fresco do ViewModel (o polling atualiza a cada 15 s).
                val arrivalsService = vm.stopServices
                    .firstOrNull { it.lineId == vm.arrivalsService!!.lineId }
                    ?: vm.arrivalsService!!
                LineArrivalsPanel(
                    service = arrivalsService,
                    stop = vm.arrivalsStop!!,
                    live = vm.liveArrivals(arrivalsService.lineId),
                    scheduled = vm.scheduledEtas[arrivalsService.lineId].orEmpty(),
                    lastRefreshMs = vm.stopRefreshAt,
                    refreshing = vm.refreshingStop,
                    onRefresh = vm::refreshStop,
                    onBack = vm::closeArrivals,
                    onOpenLine = { vm.openLine(arrivalsService) },
                )
            } else if (vm.sheetStop == null) {
                NearbyStopsPanel(vm)
            } else {
                StopPanel(vm, context)
            }
        }
        }
    }
}

@Composable
private fun NearbyStopsPanel(vm: PoaViewModel) {
    // Parada favorita já aparece na seção de cima: evita a mesma linha duas vezes
    // com distâncias diferentes (uma de você, outra do centro do mapa).
    val favIds = vm.favoriteStops.map { it.id }.toSet()
    val nearby = vm.nearbyStops.filter { it.stop.id !in favIds }
    Column(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 24.dp),
        ) {
            if (vm.favoriteStops.isNotEmpty()) {
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 20.dp, end = 16.dp, top = 14.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Favoritas",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Spacer(Modifier.weight(1f))
                        Text(
                            text = if (vm.favoriteStops.size == 1) {
                                "1 parada"
                            } else {
                                "${vm.favoriteStops.size} paradas"
                            },
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                items(vm.favoriteStops, key = { "fav_${it.id}" }) { fav ->
                    val point = Point(fav.lat, fav.lng)
                    // Favorita mede distância de VOCÊ; a lista de próximas mede do centro do mapa.
                    val from = vm.userLocation ?: vm.homeCenter
                    NearbyStopRow(
                        label = shortAddress(fav.name),
                        distance = formatDistance(distanceMeters(from, point)),
                        onClick = {
                            vm.tapStop(LineStop(fav.id, fav.name, point))
                            vm.centerOn(point, zoomIn = false)
                        },
                    )
                }
            }

            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 20.dp, end = 16.dp, top = 14.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Paradas próximas",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Spacer(Modifier.weight(1f))
                    if (vm.loadingStops) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    } else {
                        Text(
                            text = if (nearby.size == 1) {
                                "1 parada"
                            } else {
                                "${nearby.size} paradas"
                            },
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            vm.stopsHint?.let {
                item {
                    Text(
                        text = it,
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                    )
                }
            }

            items(nearby, key = { it.stop.id }) { item ->
                NearbyStopRow(
                    label = shortAddress(item.stop.mnemonic),
                    distance = formatDistance(item.distanceMeters),
                    onClick = {
                        vm.tapStop(item.stop)
                        vm.centerOn(item.stop.location, zoomIn = false)
                    },
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
        }
    }
}

@Composable
private fun NearbyStopRow(label: String, distance: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .heightIn(min = 52.dp)
            .padding(horizontal = 20.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            Icons.Default.DirectionsBus,
            contentDescription = null,
            tint = Color(0xFF0F766E),
            modifier = Modifier.size(16.dp),
        )
        Spacer(Modifier.width(12.dp))
        Text(
            text = label,
            fontSize = 13.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(10.dp))
        Text(
            text = distance,
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun StopPanel(vm: PoaViewModel, context: Context) {
    val stop = vm.sheetStop ?: return
    val distance = vm.nearbyStops.firstOrNull { it.stop.id == stop.id }?.distanceMeters

    // O ViewModel reconsulta o GPS a cada 15 s; este tick faz o minuto cair também
    // entre uma atualização e outra, em vez de congelar em "4 min".
    var tick by remember(stop.id) { mutableIntStateOf(0) }
    LaunchedEffect(stop.id) {
        while (true) {
            delay(STOP_TICK_MS)
            tick++
        }
    }
    // Relógio da lista: anda a cada tick (e a cada atualização do polling).
    val nowMs = remember(tick) { System.currentTimeMillis() }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 4.dp, end = 16.dp, top = 6.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = vm::closeStopSheet) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Voltar")
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = shortAddress(stop.mnemonic),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = buildString {
                            if (distance != null) append(formatDistance(distance))
                            if (vm.stopServices.isNotEmpty()) {
                                if (isNotEmpty()) append(" · ")
                                val n = vm.stopServices.size
                                append(if (n == 1) "1 linha" else "$n linhas")
                            }
                        },
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    Spacer(Modifier.width(6.dp))
                    // Timer do refresh automático da lista.
                    RefreshHint(vm.stopRefreshAt, STOP_REFRESH_MS)
                }
            }
            if (vm.loadingServices) {
                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
            }
            val favorite = vm.isCurrentStopFavorite
            IconButton(onClick = { vm.toggleFavoriteStop(context, stop) }) {
                Icon(
                    imageVector = if (favorite) Icons.Filled.Star else Icons.Outlined.StarBorder,
                    contentDescription = if (favorite) {
                        "Remover dos favoritos"
                    } else {
                        "Favoritar parada"
                    },
                    tint = if (favorite) {
                        FavoriteStar
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            }
        }

        vm.servicesError?.let {
            Text(
                text = it,
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
            )
        }

        if (!vm.loadingServices && vm.servicesError == null && vm.stopServices.isEmpty()) {
            Text(
                text = "Nenhuma linha reportando nesta parada.",
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
            )
        }

        // Entrar em outra parada (ou reabrir esta) recomeça do topo.
        val listState = remember(stop.id, vm.stopVisit) { LazyListState() }
        PullToRefreshBox(
            isRefreshing = vm.refreshingStop,
            onRefresh = vm::refreshStop,
            modifier = Modifier.fillMaxSize(),
        ) {
        LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
            val ordered = vm.stopServices.sortedWith(
                compareByDescending<StopService> { vm.isFavoriteLine(it.lineId, it.title) }
                    .thenBy {
                        liveMinutesOf(vm.liveArrivals(it.lineId).firstOrNull(), nowMs)
                            ?: vm.nextScheduledMinutes(it.lineId, nowMs)
                            ?: Int.MAX_VALUE
                    }
            )
            items(ordered, key = { it.lineId }) { service ->
                ServiceRow(
                    service = service,
                    isFavorite = vm.isFavoriteLine(service.lineId, service.title),
                    live = vm.liveArrivals(service.lineId).firstOrNull(),
                    scheduled = vm.nextScheduled(service.lineId, nowMs),
                    nowMs = nowMs,
                    onToggleFavorite = {
                        vm.toggleFavoriteLine(
                            context,
                            LineRef(service.lineId, service.title, service.subtitle),
                        )
                    },
                ) { vm.openArrivals(service, stop) }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
        }
        }
    }
}

@Composable
private fun ServiceRow(
    service: StopService,
    isFavorite: Boolean = false,
    live: Arrival? = null,
    scheduled: ScheduledArrival? = null,
    nowMs: Long = System.currentTimeMillis(),
    onToggleFavorite: () -> Unit = {},
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(start = 20.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(48.dp, 34.dp)
                .background(Accent.copy(alpha = 0.10f), RoundedCornerShape(10.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = service.title,
                color = Accent,
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp,
                maxLines = 1,
            )
        }
        Spacer(Modifier.width(12.dp))
        Text(
            text = service.subtitle.ifBlank { service.title },
            fontSize = 13.sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(10.dp))
        // `live` é o ETA calculado por GPS; `scheduled` é a grade horária
        // (partida programada + percurso), a mesma conta do painel da linha.
        val liveMinutes = liveMinutesOf(live, nowMs)
        val scheduledMinutes = scheduled?.let { etaMinutes(it.etaMs, nowMs) }
        val minutes = liveMinutes ?: scheduledMinutes
        // Amanhã não vira "680 min": mostra o horário, como o painel da linha.
        val clock = scheduled
            ?.takeIf { liveMinutes == null && it.dayOffset > 0 }
            ?.let { "amanhã ${clockLabel(it.etaMs)}" }
        val ext = LocalExtColors.current
        val sourceColor = when {
            liveMinutes != null -> ext.success
            scheduledMinutes != null -> ext.warning
            else -> MaterialTheme.colorScheme.onSurfaceVariant
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(
                text = clock ?: etaLabel(minutes),
                fontSize = if (clock != null) 13.sp else 15.sp,
                fontWeight = FontWeight.Bold,
                color = sourceColor,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .background(sourceColor, CircleShape)
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    text = when {
                        liveMinutes != null -> "tempo real"
                        scheduledMinutes != null -> "previsto"
                        else -> "sem previsão"
                    },
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = sourceColor,
                )
            }
        }
        // Estrela de favoritar a linha sem sair da lista da parada.
        // O IconButton consome o toque, então não abre a tela de chegadas.
        IconButton(
            onClick = onToggleFavorite,
            modifier = Modifier.size(40.dp),
        ) {
            Icon(
                imageVector = if (isFavorite) Icons.Filled.Star else Icons.Outlined.StarBorder,
                contentDescription = if (isFavorite) {
                    "Remover dos favoritos"
                } else {
                    "Favoritar linha"
                },
                tint = if (isFavorite) {
                    FavoriteStar
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
        }
    }
}

// ---------------------------------------------------------------- busca

@Composable
private fun SearchScreen(vm: PoaViewModel) {
    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Ink)
                .statusBarsPadding()
                .padding(start = 4.dp, end = 16.dp, top = 4.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = vm::closeSearch) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Voltar", tint = Color.White)
            }
            Text(
                text = "Buscar linha",
                color = Color.White,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
            )
        }

        OutlinedTextField(
            value = vm.query,
            onValueChange = vm::onQueryChange,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            label = { Text("Número ou nome da linha") },
            placeholder = { Text("T1, 250-2, Assis Brasil…") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { vm.search() }),
            trailingIcon = {
                IconButton(onClick = vm::search) {
                    Icon(Icons.Default.Search, contentDescription = "Buscar")
                }
            },
        )

        if (vm.searching) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }

        vm.searchError?.let {
            Text(
                text = it,
                color = MaterialTheme.colorScheme.error,
                fontSize = 13.sp,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
            )
        }

        LazyColumn(modifier = Modifier.fillMaxSize()) {
            if (vm.query.isBlank() && vm.favoriteLines.isNotEmpty()) {
                item {
                    Text(
                        text = "Linhas favoritas",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 6.dp),
                    )
                }
                items(vm.favoriteLines, key = { "fav_line_${it.id}" }) { fav ->
                    ResultRow(
                        title = fav.code,
                        subtitle = fav.subtitle.ifBlank { fav.code },
                    ) {
                        vm.openLine(LineRef(fav.id, fav.code, fav.subtitle))
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }
            }
            items(vm.results, key = { it.id }) { item ->
                SearchResultRow(item) { vm.openLine(item) }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
        }
    }
}

@Composable
private fun SearchResultRow(item: SearchItem, onClick: () -> Unit) {
    ResultRow(
        title = item.title,
        subtitle = item.subtitle.ifBlank { item.title },
        onClick = onClick,
    )
}

@Composable
private fun ResultRow(title: String, subtitle: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(52.dp)
                .background(Accent.copy(alpha = 0.10f), RoundedCornerShape(12.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = title,
                color = Accent,
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp,
                maxLines = 1,
            )
        }
        Spacer(Modifier.width(14.dp))
        Text(
            text = subtitle,
            fontSize = 15.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

// ---------------------------------------------------------------- linha

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LineScreen(vm: PoaViewModel) {
    val context = LocalContext.current
    val line = vm.selected ?: return
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(1000)
            now = System.currentTimeMillis()
        }
    }

    Scaffold(
        topBar = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Ink)
                    .statusBarsPadding()
                    .padding(start = 4.dp, end = 16.dp, top = 4.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = vm::backFromLine) {
                    Icon(
                        Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Voltar",
                        tint = Color.White,
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = line.title,
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 20.sp,
                    )
                    Text(
                        text = line.subtitle,
                        color = Color(0xFF94A3B8),
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                val tracking = vm.vehicles.isNotEmpty()
                val chipColor = if (tracking) Color(0xFF4ADE80) else Color(0xFFFBBF24)
                Surface(
                    color = chipColor.copy(alpha = 0.18f),
                    shape = RoundedCornerShape(50),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .background(chipColor, CircleShape)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = if (tracking) "tempo real" else "previsto",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = chipColor,
                        )
                    }
                }
                Spacer(Modifier.width(4.dp))
                val favorite = vm.isFavoriteLine(line)
                IconButton(onClick = { vm.toggleFavoriteLine(context, line) }) {
                    Icon(
                        imageVector = if (favorite) Icons.Filled.Star else Icons.Outlined.StarBorder,
                        contentDescription = if (favorite) {
                            "Remover dos favoritos"
                        } else {
                            "Favoritar linha"
                        },
                        tint = if (favorite) FavoriteStar else Color.White,
                    )
                }
                IconButton(onClick = vm::refreshLine) {
                    Icon(Icons.Default.Refresh, contentDescription = "Atualizar", tint = Color.White)
                }
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(250.dp)
                    .background(MaterialTheme.colorScheme.surfaceVariant)
            ) {
                MapCanvas(
                    modifier = Modifier.fillMaxSize(),
                    path = vm.path,
                    vehicles = vm.vehicles,
                    stops = emptyList(),
                    selectedStop = vm.stops.getOrNull(vm.targetStopIndex),
                    center = vm.path.firstOrNull() ?: vm.homeCenter,
                    centerToken = 0,
                    fitPath = true,
                )
                if (vm.loadingLine) {
                    CircularProgressIndicator(
                        modifier = Modifier.align(Alignment.Center),
                        color = Accent,
                    )
                }
                if (vm.vehicles.isEmpty() && !vm.loadingLine) {
                    Surface(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(12.dp),
                        shape = RoundedCornerShape(8.dp),
                        color = Color(0xFFFFF7ED),
                    ) {
                        Text(
                            text = "Nenhum veículo reportando agora",
                            fontSize = 12.sp,
                            color = Color(0xFF9A3412),
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        )
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    Icons.Default.DirectionsBus,
                    contentDescription = null,
                    tint = Color(0xFFDC2626),
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = buildString {
                        val n = vm.vehicles.size
                        append(if (n == 1) "1 veículo" else "$n veículos")
                        if (vm.lastRefreshAt > 0) {
                            val age = ((now - vm.lastRefreshAt) / 1000).coerceAtLeast(0)
                            append(" · atualizado há ${age}s")
                        }
                    },
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(8.dp))
                val freshest = vm.vehicles.minOfOrNull { it.ageSeconds }
                if (freshest != null && freshest != Long.MAX_VALUE) {
                    Text(
                        text = "GPS há ${freshest}s",
                        fontSize = 11.sp,
                        maxLines = 1,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            val listState = rememberLazyListState()
            LaunchedEffect(vm.targetStopIndex, vm.stops.size) {
                if (vm.targetStopIndex in vm.stops.indices) {
                    listState.scrollToItem(vm.targetStopIndex)
                }
            }

            // Uma passada só: garante que o ETA não caia de uma parada para a seguinte.
            val etasPorParada = vm.etasForAllStops()
            PullToRefreshBox(
                isRefreshing = vm.refreshingLine,
                onRefresh = { vm.refreshLine(showIndicator = true) },
                modifier = Modifier.weight(1f).fillMaxWidth(),
            ) {
            LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
                itemsIndexed(vm.stops, key = { _, s -> s.id }) { index, stop ->
                    StopRow(
                        index = index,
                        stop = stop,
                        selected = index == vm.targetStopIndex,
                        minutes = etasPorParada.getOrNull(index),
                        onClick = { vm.selectStop(index) },
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }
            }
            }
        }
    }
}

@Composable
private fun StopRow(
    index: Int,
    stop: LineStop,
    selected: Boolean,
    minutes: Int?,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .background(if (selected) Accent.copy(alpha = 0.07f) else Color.Transparent)
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(modifier = Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "%02d".format(index),
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.width(28.dp),
            )
            Text(
                text = shortAddress(stop.mnemonic),
                fontSize = 13.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(12.dp))
        if (minutes != null) {
            Text(
                text = etaLabel(minutes),
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = when {
                    minutes <= 3 -> Color(0xFF15803D)
                    minutes <= 10 -> Color(0xFFB45309)
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
        }
    }
}

// ---------------------------------------------------------------- helpers



/**
 * Abre o mapa na melhor posição disponível: última conhecida do sistema ou última vista
 * pelo app. Em seguida pede um fix novo e recentraliza se ele chegar.
 */
private fun openAtLastKnown(context: android.content.Context, vm: PoaViewModel) {
    val initial = LocationHelper.lastKnown(context) ?: LastView.load(context)
    vm.updateUserLocation(initial)
    vm.centerOn(initial ?: LocationHelper.fallback)

    LocationHelper.current(context) { fresh ->
        if (fresh != null) {
            LastView.save(context, fresh)
            vm.updateUserLocation(fresh)
            vm.centerOn(fresh)
        }
    }
}
