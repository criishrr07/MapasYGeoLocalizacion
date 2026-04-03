package com.example.mapasygeolocalizacion

import android.Manifest
import android.annotation.SuppressLint
import android.content.pm.PackageManager
import android.os.Bundle
import android.preference.PreferenceManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.zIndex
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.mapasygeolocalizacion.ui.theme.MapasYGeoLocalizacionTheme
import com.example.mapasygeolocalizacion.viewmodel.MapViewModel
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationServices
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polyline

class MainActivity : ComponentActivity() {

    private val mapViewModel: MapViewModel by viewModels()
    private lateinit var fusedLocationClient: FusedLocationProviderClient

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        // Configuramos las preferencias de almacenamiento necesarias para OSMDroid antes de renderizar el mapa
        Configuration.getInstance().load(this, PreferenceManager.getDefaultSharedPreferences(this))
        
        fusedLocationClient = LocationServices.getFusedLocationProviderClient(this)

        setContent {
            MapasYGeoLocalizacionTheme {
                Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
                    MainScreen(
                        modifier = Modifier.padding(innerPadding),
                        viewModel = mapViewModel,
                        onRequestLocation = { fetchLocation() }
                    )
                }
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun fetchLocation() {
        val permission = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
        if (permission == PackageManager.PERMISSION_GRANTED) {
            fusedLocationClient.lastLocation.addOnSuccessListener { location ->
                if (location != null) {
                    mapViewModel.updateCurrentLocation(location.latitude, location.longitude)
                } else {
                    Toast.makeText(this, "No se pudo obtener la ubicación actual", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }
}

@Composable
fun MainScreen(modifier: Modifier = Modifier, viewModel: MapViewModel, onRequestLocation: () -> Unit) {
    val context = LocalContext.current
    val homeAddress by viewModel.homeAddress.collectAsStateWithLifecycle()
    val currentLocation by viewModel.currentLocation.collectAsStateWithLifecycle()
    val routePoints by viewModel.routePoints.collectAsStateWithLifecycle()
    val isLoading by viewModel.isLoading.collectAsStateWithLifecycle()
    val errorMessage by viewModel.errorMessage.collectAsStateWithLifecycle()

    // Implementamos un ActivityResultLauncher para gestionar de forma moderna la petición de permisos de ubicación al usuario
    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        if (isGranted) {
            onRequestLocation()
        } else {
            Toast.makeText(context, "Permiso de ubicación denegado", Toast.LENGTH_LONG).show()
        }
    }

    LaunchedEffect(Unit) {
        val hasPermission = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (hasPermission) {
            onRequestLocation()
        } else {
            permissionLauncher.launch(Manifest.permission.ACCESS_FINE_LOCATION)
        }
    }

    // Observamos el estado del errorMessage y disparamos un Toast emergente cada vez que detectamos un error en la capa del ViewModel
    LaunchedEffect(errorMessage) {
        errorMessage?.let {
            Toast.makeText(context, it, Toast.LENGTH_LONG).show()
            viewModel.clearError()
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        // El mapa ocupará todo el espacio del contenedor 'Box', funcionando como fondo de nuestra aplicación
        OSMMapView(
            currentLocation = currentLocation,
            routePoints = routePoints
        )

        // Panel de controles superior: flota sobre el mapa fijando alignment hacia arriba y aplicando z-index para que el mapa pueda moverse debajo sin taparlo
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
                .align(Alignment.TopCenter)
                .zIndex(1f), // Fija este elemento por encima del mapa
            elevation = CardDefaults.cardElevation(defaultElevation = 8.dp)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                OutlinedTextField(
                    value = homeAddress,
                    onValueChange = { viewModel.updateHomeAddress(it) },
                    label = { Text("Dirección de Destino (Mi Casa)") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
                
                Spacer(modifier = Modifier.height(16.dp))
                
                Button(
                    onClick = {
                        viewModel.calculateRoute()
                    },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !isLoading
                ) {
                    if (isLoading) {
                        CircularProgressIndicator(modifier = Modifier.size(24.dp), color = Color.White)
                    } else {
                        Text("Trazar Ruta a Casa")
                    }
                }
            }
        }
    }
}

@Composable
fun OSMMapView(currentLocation: GeoPoint?, routePoints: List<GeoPoint>) {
    AndroidView(
        factory = { context ->
            MapView(context).apply {
                setTileSource(TileSourceFactory.MAPNIK)
                setMultiTouchControls(true)
                controller.setZoom(15.0)
            }
        },
        update = { mapView ->
            mapView.overlays.clear()

            // Comprobamos si dispongos de las coordenadas actuales del usuario para colocar un marcador o "pin" inicial indicando el origen
            currentLocation?.let { loc ->
                if (routePoints.isEmpty()) {
                    mapView.controller.setCenter(loc)
                }

                val startMarker = Marker(mapView)
                startMarker.position = loc
                startMarker.title = "Mi Ubicación"
                startMarker.setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
                mapView.overlays.add(startMarker)
            }

            // Si el ViewModel nos proporciona puntos de ruta, trazamos una línea (Polyline) uniendo las diferentes coordenadas sobre el mapa
            if (routePoints.isNotEmpty()) {
                val polyline = Polyline()
                polyline.setPoints(routePoints)
                polyline.color = android.graphics.Color.BLUE
                polyline.width = 10f
                mapView.overlays.add(polyline)

                // Asignamos un segundo marcador visual, en la última coordenada de la ruta obtenida, para identificar el punto final o meta
                val endMarker = Marker(mapView)
                endMarker.position = routePoints.last()
                endMarker.title = "Destino (Casa)"
                endMarker.setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
                mapView.overlays.add(endMarker)

                // Ajustamos el enfoque de la cámara del mapa hacia nuestro entorno para poder ver de cerca el comienzo del trazado de la ruta
                mapView.controller.setCenter(currentLocation ?: routePoints.first())
                mapView.controller.setZoom(13.0)
            }

            mapView.invalidate()
        },
        modifier = Modifier.fillMaxSize()
    )
}