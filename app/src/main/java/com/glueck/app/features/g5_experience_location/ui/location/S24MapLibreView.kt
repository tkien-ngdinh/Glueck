package com.glueck.app.features.g5_experience_location.ui.location

import android.graphics.Color as AndroidColor
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.glueck.app.BuildConfig
import com.glueck.app.R
import com.glueck.app.core.contracts.LocationPoint
import com.glueck.app.core.designsystem.GlueckTheme
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.Point

private const val MARKER_SOURCE_ID = "glueck-location-marker-source"
private const val MARKER_HALO_LAYER_ID = "glueck-location-marker-halo"
private const val MARKER_DOT_LAYER_ID = "glueck-location-marker-dot"

private val DEFAULT_FALLBACK_LAT_LNG = LatLng(10.7626, 106.6602)

private fun vietmapRasterStyleJson(isDark: Boolean, apiKey: String): String {
    val styleId = if (isDark) "dm" else "lm"
    val tileUrl = "https://maps.vietmap.vn/api/$styleId/{z}/{x}/{y}.png?apikey=$apiKey"
    return """
        {
          "version": 8,
          "sources": {
            "vietmap-raster": {
              "type": "raster",
              "tiles": ["$tileUrl"],
              "tileSize": 256,
              "minzoom": 0,
              "maxzoom": 19,
              "attribution": "© Vietmap"
            }
          },
          "layers": [
            {
              "id": "vietmap-raster-layer",
              "type": "raster",
              "source": "vietmap-raster",
              "minzoom": 0,
              "maxzoom": 20
            }
          ]
        }
    """.trimIndent()
}

/**
 * MapLibre Android + Vietmap raster tiles view (Vietnam-compliant sovereignty map,
 * supports Light `lm` and Dark `dm` styles, no paid Google Maps SDK billing required).
 *
 * Uses raster PNG tiles instead of Vietmap's proprietary-encoded `.pbf` vector tiles
 * so standard MapLibre renders crisp streets natively without `invalid tag exception`.
 * API key is read securely from `BuildConfig.VIETMAP_API_KEY` (stored in gitignored `local.properties`).
 */
@Composable
fun S24MapLibreView(
    point: LocationPoint?,
    isEmergencySos: Boolean,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.2f
    val apiKey = BuildConfig.VIETMAP_API_KEY
    var mapInitError by remember { mutableStateOf(false) }

    if (apiKey.isBlank()) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .padding(horizontal = 24.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = stringResource(R.string.g5_s24_map_key_missing),
                style = MaterialTheme.typography.bodySmall,
                color = GlueckTheme.colors.textMuted,
            )
        }
        return
    }

    val mapLibreReady = remember(context) {
        runCatching {
            MapLibre.getInstance(context.applicationContext)
            true
        }.getOrElse {
            mapInitError = true
            false
        }
    }

    if (!mapLibreReady || mapInitError) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = stringResource(R.string.g5_s24_no_point_yet),
                style = MaterialTheme.typography.bodySmall,
                color = GlueckTheme.colors.textMuted,
            )
        }
        return
    }

    val mapView = remember {
        runCatching {
            MapView(context).apply { onCreate(null) }
        }.getOrNull()
    }

    if (mapView == null) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.surfaceVariant),
        )
        return
    }

    var mapRef by remember { mutableStateOf<MapLibreMap?>(null) }
    var markerSourceRef by remember { mutableStateOf<GeoJsonSource?>(null) }
    var loadedDarkStyle by remember { mutableStateOf<Boolean?>(null) }
    val dangerMarkerArgb = GlueckTheme.colors.danger.toArgb()
    val normalMarkerArgb = MaterialTheme.colorScheme.primary.toArgb()
    val dotColor = if (isEmergencySos) dangerMarkerArgb else normalMarkerArgb

    DisposableEffect(lifecycleOwner, mapView) {
        var destroyed = false
        val destroyOnce = {
            if (!destroyed) {
                destroyed = true
                runCatching { mapView.onPause() }
                runCatching { mapView.onStop() }
                runCatching { mapView.onDestroy() }
            }
        }
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> if (!destroyed) mapView.onStart()
                Lifecycle.Event.ON_RESUME -> if (!destroyed) mapView.onResume()
                Lifecycle.Event.ON_PAUSE -> if (!destroyed) mapView.onPause()
                Lifecycle.Event.ON_STOP -> if (!destroyed) mapView.onStop()
                Lifecycle.Event.ON_DESTROY -> destroyOnce()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            destroyOnce()
        }
    }

    // Load or switch Vietmap Light/Dark raster style cleanly
    LaunchedEffect(mapRef, isDark, apiKey) {
        val map = mapRef ?: return@LaunchedEffect
        if (loadedDarkStyle == isDark) return@LaunchedEffect
        loadedDarkStyle = isDark
        markerSourceRef = null
        val styleJson = vietmapRasterStyleJson(isDark = isDark, apiKey = apiKey)
        map.setStyle(Style.Builder().fromJson(styleJson)) { style ->
            val initialGeoJson = point?.let {
                FeatureCollection.fromFeature(
                    Feature.fromGeometry(Point.fromLngLat(it.longitude, it.latitude)),
                )
            } ?: FeatureCollection.fromFeatures(emptyArray())
            val source = GeoJsonSource(MARKER_SOURCE_ID, initialGeoJson)
            style.addSource(source)
            style.addLayer(
                CircleLayer(MARKER_HALO_LAYER_ID, MARKER_SOURCE_ID).withProperties(
                    PropertyFactory.circleRadius(20f),
                    PropertyFactory.circleColor(dotColor),
                    PropertyFactory.circleOpacity(0.22f),
                ),
            )
            style.addLayer(
                CircleLayer(MARKER_DOT_LAYER_ID, MARKER_SOURCE_ID).withProperties(
                    PropertyFactory.circleRadius(9f),
                    PropertyFactory.circleColor(dotColor),
                    PropertyFactory.circleStrokeColor(AndroidColor.WHITE),
                    PropertyFactory.circleStrokeWidth(3f),
                ),
            )
            markerSourceRef = source
        }
    }

    // Update marker position & camera whenever coordinates or SOS status changes
    LaunchedEffect(point, dotColor, mapRef, markerSourceRef) {
        val map = mapRef ?: return@LaunchedEffect
        val target = point?.let { LatLng(it.latitude, it.longitude) } ?: DEFAULT_FALLBACK_LAT_LNG
        val geoJson = point?.let {
            FeatureCollection.fromFeature(
                Feature.fromGeometry(Point.fromLngLat(it.longitude, it.latitude)),
            )
        } ?: FeatureCollection.fromFeatures(emptyArray())
        markerSourceRef?.setGeoJson(geoJson)
        map.style?.getLayerAs<CircleLayer>(MARKER_DOT_LAYER_ID)?.setProperties(
            PropertyFactory.circleColor(dotColor),
        )
        map.style?.getLayerAs<CircleLayer>(MARKER_HALO_LAYER_ID)?.setProperties(
            PropertyFactory.circleColor(dotColor),
        )
        map.animateCamera(
            CameraUpdateFactory.newCameraPosition(
                CameraPosition.Builder()
                    .target(target)
                    .zoom(if (point != null) 15.5 else 13.0)
                    .build(),
            ),
            600,
        )
    }

    Box(modifier = modifier) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = {
                mapView.apply {
                    getMapAsync { map ->
                        map.uiSettings.isAttributionEnabled = false
                        map.uiSettings.isLogoEnabled = false
                        val initialTarget = point?.let { LatLng(it.latitude, it.longitude) }
                            ?: DEFAULT_FALLBACK_LAT_LNG
                        map.cameraPosition = CameraPosition.Builder()
                            .target(initialTarget)
                            .zoom(if (point != null) 15.5 else 13.0)
                            .build()
                        mapRef = map
                    }
                }
            },
        )

        // Compact Vietmap attribution badge positioned clear of the bottom sheet overlap
        Surface(
            shape = RoundedCornerShape(6.dp),
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 12.dp, bottom = 104.dp),
        ) {
            Text(
                text = stringResource(R.string.g5_s24_map_attribution),
                fontSize = 10.sp,
                maxLines = 1,
                softWrap = false,
                color = GlueckTheme.colors.textMuted,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
            )
        }
    }
}
