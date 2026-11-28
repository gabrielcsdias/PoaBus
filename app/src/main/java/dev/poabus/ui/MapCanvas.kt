package dev.poabus.ui

import android.graphics.BitmapFactory
import android.os.Bundle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import dev.poabus.data.LineStop
import dev.poabus.data.Point
import dev.poabus.data.Vehicle
import dev.poabus.data.distanceMeters
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.LineString
import org.maplibre.geojson.Point as GeoPoint

/** Tema atual, para o basemap acompanhar claro/escuro. */
val LocalDarkMode = compositionLocalOf { false }

/** Cores semânticas que o Material 3 não cobre (procedência do ETA), por modo. */
data class ExtColors(val success: Color, val warning: Color)

val LocalExtColors = compositionLocalOf { ExtColors(Color(0xFF15803D), Color(0xFFB45309)) }

private const val SRC_STOPS = "src-stops"
private const val SRC_SELECTED = "src-selected"
private const val SRC_PATH = "src-path"
private const val SRC_VEHICLES = "src-vehicles"
private const val SRC_USER = "src-user"

/**
 * Basemap vetorial do OpenFreeMap: sem API key, sem limite relevante, nítido em qualquer zoom
 * (raster do OSM ficava borrado em tela 2.8x).
 *
 * `liberty` é o preset claro (OSM Liberty, fork do OSM Bright).
 * No escuro usamos uma variante própria em `assets/style_dark.json`: partimos do preset `dark`
 * deles e remapeamos a paleta — o original é quase preto (fundo rgb(12,12,12)) e dá às vias
 * 4 tons diferentes, o que faz avenida saltar sobre rua. A variante clareia o fundo e
 * aproxima os tons de via.
 */
private const val STYLE_DARK_ASSET = "style_dark.json"
private const val STYLE_LIGHT = "https://tiles.openfreemap.org/styles/liberty"

private fun darkStyleJson(context: android.content.Context): String =
    runCatching {
        context.assets.open(STYLE_DARK_ASSET).bufferedReader().use { it.readText() }
    }.getOrDefault(rasterFallback(true))

private fun styleBuilder(context: android.content.Context, dark: Boolean): Style.Builder =
    if (dark) Style.Builder().fromJson(darkStyleJson(context))
    else Style.Builder().fromUri(STYLE_LIGHT)

/**
 * Fallback raster caso o serviço vetorial não responda: CARTO, que também tem variante escura.
 */
private fun rasterFallback(dark: Boolean): String {
    val variant = if (dark) "dark_all" else "light_all"
    return """
    {
      "version": 8,
      "sources": {
        "carto": {
          "type": "raster",
          "tiles": ["https://a.basemaps.cartocdn.com/$variant/{z}/{x}/{y}.png"],
          "tileSize": 256,
          "minzoom": 0,
          "maxzoom": 19,
          "attribution": "© OpenStreetMap contributors © CARTO"
        }
      },
      "layers": [
        { "id": "carto", "type": "raster", "source": "carto" }
      ]
    }
    """.trimIndent()
}

private fun none() = FeatureCollection.fromFeatures(emptyList())

private fun stopsCollection(
    stops: List<LineStop>,
    favoriteStopIds: Set<String> = emptySet(),
): FeatureCollection =
    FeatureCollection.fromFeatures(
        stops.map {
            Feature.fromGeometry(GeoPoint.fromLngLat(it.location.lng, it.location.lat))
                .apply { addBooleanProperty("favorite", it.id in favoriteStopIds) }
        }
    )

private fun pathCollection(path: List<Point>): FeatureCollection {
    if (path.size < 2) return none()
    return FeatureCollection.fromFeature(
        Feature.fromGeometry(LineString.fromLngLats(path.map { GeoPoint.fromLngLat(it.lng, it.lat) }))
    )
}

@Composable
fun MapCanvas(
    modifier: Modifier = Modifier,
    stops: List<LineStop> = emptyList(),
    favoriteStopIds: Set<String> = emptySet(),
    selectedStop: LineStop? = null,
    path: List<Point> = emptyList(),
    vehicles: List<Vehicle> = emptyList(),
    userLocation: Point? = null,
    /** Altura das barras sobre o mapa, para o centro da câmera cair na área visível. */
    topInset: Dp = 0.dp,
    bottomInset: Dp = 0.dp,
    center: Point,
    centerToken: Int = 0,
    centerZoom: Double = 16.0,
    fitPath: Boolean = false,
    onStopTap: (LineStop) -> Unit = {},
    onCameraIdle: (Point, Point) -> Unit = { _, _ -> },
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val density = LocalDensity.current
    val dark = LocalDarkMode.current
    val topInsetPx = with(density) { topInset.roundToPx() }
    val bottomInsetPx = with(density) { bottomInset.roundToPx() }

    var map by remember(dark) { mutableStateOf<MapLibreMap?>(null) }
    var style by remember(dark) { mutableStateOf<Style?>(null) }
    var currentStops by remember(dark) { mutableStateOf(stops) }
    currentStops = stops

    val mapView = remember(dark) {
        MapLibre.getInstance(context)
        MapView(context).apply { onCreate(Bundle()) }
    }

    val lineColor = if (dark) "#60A5FA" else "#2563EB"
    val stopColor = if (dark) "#2DD4BF" else "#0F766E"
    val vehicleColor = if (dark) "#F87171" else "#DC2626"
    val userColor = if (dark) "#60A5FA" else "#1D4ED8"

    fun buildOverlays(m: MapLibreMap, s: Style) {
        runCatching {
            context.assets.open("star.png").use { input ->
                BitmapFactory.decodeStream(input)?.let { s.addImage("favorite-star", it) }
            }
        }
        s.addSource(GeoJsonSource(SRC_PATH, none()))
        s.addLayer(
            LineLayer("layer-path", SRC_PATH).withProperties(
                PropertyFactory.lineColor(lineColor),
                PropertyFactory.lineWidth(5f),
                PropertyFactory.lineCap("round"),
                PropertyFactory.lineJoin("round"),
                PropertyFactory.lineOpacity(0.9f),
            )
        )
        s.addSource(GeoJsonSource(SRC_STOPS, stopsCollection(currentStops, favoriteStopIds)))
        s.addLayer(
            CircleLayer("layer-stops", SRC_STOPS).withProperties(
                PropertyFactory.circleColor(stopColor),
                PropertyFactory.circleRadius(6f),
                PropertyFactory.circleStrokeColor("#FFFFFF"),
                PropertyFactory.circleStrokeWidth(2f),
            )
        )
        s.addLayer(
            SymbolLayer("layer-favorite-star", SRC_STOPS).withProperties(
                PropertyFactory.iconImage("favorite-star"),
                PropertyFactory.iconSize(0.34f),
                PropertyFactory.iconAllowOverlap(true),
                PropertyFactory.iconIgnorePlacement(true),
            ).withFilter(
                Expression.eq(Expression.get("favorite"), Expression.literal(true))
            )
        )
        s.addSource(GeoJsonSource(SRC_SELECTED, none()))
        s.addLayer(
            CircleLayer("layer-selected", SRC_SELECTED).withProperties(
                PropertyFactory.circleColor("#F59E0B"),
                PropertyFactory.circleRadius(10f),
                PropertyFactory.circleStrokeColor("#FFFFFF"),
                PropertyFactory.circleStrokeWidth(3f),
            )
        )
        s.addSource(GeoJsonSource(SRC_USER, none()))
        s.addLayer(
            CircleLayer("layer-user-halo", SRC_USER).withProperties(
                PropertyFactory.circleColor(userColor),
                PropertyFactory.circleRadius(16f),
                PropertyFactory.circleOpacity(0.18f),
            )
        )
        s.addLayer(
            CircleLayer("layer-user", SRC_USER).withProperties(
                PropertyFactory.circleColor(userColor),
                PropertyFactory.circleRadius(7f),
                PropertyFactory.circleStrokeColor("#FFFFFF"),
                PropertyFactory.circleStrokeWidth(3f),
            )
        )
        s.addSource(GeoJsonSource(SRC_VEHICLES, none()))
        s.addLayer(
            CircleLayer("layer-vehicles", SRC_VEHICLES).withProperties(
                PropertyFactory.circleColor(vehicleColor),
                PropertyFactory.circleRadius(7f),
                PropertyFactory.circleStrokeColor("#FFFFFF"),
                PropertyFactory.circleStrokeWidth(2.5f),
            )
        )

        s.getSourceAs<GeoJsonSource>(SRC_PATH)?.setGeoJson(pathCollection(path))
        style = s

        m.setPadding(0, topInsetPx, 0, bottomInsetPx)
        m.uiSettings.isCompassEnabled = false
        m.uiSettings.isRotateGesturesEnabled = false
        m.uiSettings.isTiltGesturesEnabled = false

        m.addOnCameraIdleListener {
            val b = m.projection.visibleRegion.latLngBounds
            onCameraIdle(
                Point(b.latitudeSouth, b.longitudeWest),
                Point(b.latitudeNorth, b.longitudeEast),
            )
        }
        m.addOnMapClickListener { latLng ->
            val tapped = currentStops.minByOrNull {
                distanceMeters(Point(latLng.latitude, latLng.longitude), it.location)
            }
            val near = tapped != null && distanceMeters(
                Point(latLng.latitude, latLng.longitude),
                tapped.location,
            ) < 60.0
            if (near && tapped != null) {
                onStopTap(tapped)
                true
            } else {
                false
            }
        }
    }

    DisposableEffect(dark) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> mapView.onStart()
                Lifecycle.Event.ON_RESUME -> mapView.onResume()
                Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                Lifecycle.Event.ON_STOP -> mapView.onStop()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)

        mapView.getMapAsync { m ->
            map = m
            runCatching {
                m.setStyle(styleBuilder(context, dark)) { s -> buildOverlays(m, s) }
            }.onFailure {
                m.setStyle(Style.Builder().fromJson(rasterFallback(dark))) { s -> buildOverlays(m, s) }
            }
        }

        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            mapView.onDestroy()
        }
    }

    // Se o basemap vetorial não carregar em 8s, troca pelo raster (que tem versão escura).
    LaunchedEffect(map, dark) {
        val m = map ?: return@LaunchedEffect
        kotlinx.coroutines.delay(8_000)
        if (style == null) {
            runCatching {
                m.setStyle(Style.Builder().fromJson(rasterFallback(dark))) { s -> buildOverlays(m, s) }
            }
        }
    }

    key(dark) {
        AndroidView(factory = { mapView }, modifier = modifier)
    }

    LaunchedEffect(map, topInsetPx, bottomInsetPx) {
        map?.setPadding(0, topInsetPx, 0, bottomInsetPx)
    }

    LaunchedEffect(map, centerToken) {
        if (centerToken > 0) {
            map?.animateCamera(
                CameraUpdateFactory.newLatLngZoom(LatLng(center.lat, center.lng), centerZoom),
                500,
            )
        }
    }

    LaunchedEffect(style, stops, favoriteStopIds) {
        style?.getSourceAs<GeoJsonSource>(SRC_STOPS)
            ?.setGeoJson(stopsCollection(stops, favoriteStopIds))
    }

    LaunchedEffect(style, selectedStop) {
        val source = style?.getSourceAs<GeoJsonSource>(SRC_SELECTED) ?: return@LaunchedEffect
        if (selectedStop == null) {
            source.setGeoJson(none())
        } else {
            source.setGeoJson(
                FeatureCollection.fromFeature(
                    Feature.fromGeometry(
                        GeoPoint.fromLngLat(selectedStop.location.lng, selectedStop.location.lat)
                    )
                )
            )
        }
    }

    LaunchedEffect(style, vehicles) {
        style?.getSourceAs<GeoJsonSource>(SRC_VEHICLES)?.setGeoJson(
            FeatureCollection.fromFeatures(
                vehicles.map { Feature.fromGeometry(GeoPoint.fromLngLat(it.lng, it.lat)) }
            )
        )
    }

    LaunchedEffect(style, userLocation) {
        val source = style?.getSourceAs<GeoJsonSource>(SRC_USER) ?: return@LaunchedEffect
        if (userLocation == null) {
            source.setGeoJson(none())
        } else {
            source.setGeoJson(
                FeatureCollection.fromFeature(
                    Feature.fromGeometry(GeoPoint.fromLngLat(userLocation.lng, userLocation.lat))
                )
            )
        }
    }

    LaunchedEffect(style, path, fitPath) {
        style?.getSourceAs<GeoJsonSource>(SRC_PATH)?.setGeoJson(pathCollection(path))
        if (!fitPath || path.size < 2) return@LaunchedEffect
        val builder = LatLngBounds.Builder()
        path.forEach { builder.include(LatLng(it.lat, it.lng)) }
        runCatching {
            map?.moveCamera(CameraUpdateFactory.newLatLngBounds(builder.build(), 90))
        }
    }
}
