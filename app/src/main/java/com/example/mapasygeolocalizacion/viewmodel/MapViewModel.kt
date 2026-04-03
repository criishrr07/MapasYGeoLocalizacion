package com.example.mapasygeolocalizacion.viewmodel

import android.app.Application
import android.location.Geocoder
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.mapasygeolocalizacion.api.RetrofitClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.osmdroid.util.GeoPoint
import java.util.Locale

class MapViewModel(application: Application) : AndroidViewModel(application) {

    private val _homeAddress = MutableStateFlow("")
    val homeAddress: StateFlow<String> = _homeAddress.asStateFlow()

    private val _currentLocation = MutableStateFlow<GeoPoint?>(null)
    val currentLocation: StateFlow<GeoPoint?> = _currentLocation.asStateFlow()

    private val _routePoints = MutableStateFlow<List<GeoPoint>>(emptyList())
    val routePoints: StateFlow<List<GeoPoint>> = _routePoints.asStateFlow()

    private val _isLoading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    fun updateHomeAddress(address: String) {
        _homeAddress.value = address
    }

    fun updateCurrentLocation(lat: Double, lon: Double) {
        _currentLocation.value = GeoPoint(lat, lon)
    }

    fun clearError() {
        _errorMessage.value = null
    }

    fun calculateRoute() {
        val context = getApplication<Application>()
        val address = homeAddress.value
        val startLoc = currentLocation.value
        
        if (address.isBlank()) {
            _errorMessage.value = "Por favor, ingresa la dirección de tu casa"
            return
        }
        if (startLoc == null) {
            _errorMessage.value = "Ubicación actual no disponible. Verifica que tienes GPS activado."
            return
        }

        viewModelScope.launch {
            _isLoading.value = true
            _errorMessage.value = null
            
            try {
                // Convertimos la dirección de texto en coordenadas geográficas (Latitud y Longitud)
                // Se utiliza Dispatchers.IO para ejecutar este proceso en un hilo en segundo plano, evitando congelar la interfaz gráfica
                val destinationPoint = withContext(Dispatchers.IO) {
                    val geocoder = Geocoder(context, Locale.getDefault())
                    val addresses = geocoder.getFromLocationName(address, 1)
                    if (!addresses.isNullOrEmpty()) {
                        val destination = addresses[0]
                        GeoPoint(destination.latitude, destination.longitude)
                    } else {
                        null
                    }
                }

                if (destinationPoint == null) {
                    _errorMessage.value = "No se pudo encontrar la dirección ingresada."
                    _isLoading.value = false
                    return@launch
                }

                // Realizamos la solicitud al servicio de enrutamiento público (OSRM) para obtener los puntos del trayecto
                val coordinatesStr = "${startLoc.longitude},${startLoc.latitude};${destinationPoint.longitude},${destinationPoint.latitude}"

                val response = withContext(Dispatchers.IO) {
                    RetrofitClient.instance.getRoute(coordinates = coordinatesStr)
                }
                
                if (response.routes.isNotEmpty()) {
                    val coords = response.routes[0].geometry.coordinates
                    // Invertimos las coordenadas recibidas porque el estándar GeoJSON las devuelve como [Longitud, Latitud], pero el mapa requiere (Latitud, Longitud)
                    val points = coords.map { GeoPoint(it[1], it[0]) } 
                    _routePoints.value = points
                } else {
                     _errorMessage.value = "No se encontró una ruta hacia el destino."
                }
                
            } catch (e: Exception) {
                Log.e("MapViewModel", "Error calculating route", e)
                _errorMessage.value = "Error al trazar la ruta. Revisa tu dirección y conexión a Internet."
            } finally {
                _isLoading.value = false
            }
        }
    }
}
