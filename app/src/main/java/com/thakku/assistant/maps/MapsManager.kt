package com.thakku.assistant.maps

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class MapPlace(
    val id: String,
    val name: String,
    val category: String, // "Cafes", "Food", "EV Stations", "Parks", "Hospitals"
    val address: String,
    val rating: Float,
    val distance: String,
    val lat: Double,
    val lng: Double
)

data class RouteStep(
    val instruction: String,
    val distance: String,
    val iconName: String
)

data class RouteInfo(
    val destinationName: String,
    val driveDuration: String,
    val walkDuration: String,
    val totalDistance: String,
    val steps: List<RouteStep>
)

class MapsManager {
    val samplePlaces = listOf(
        MapPlace(
            id = "p-1",
            name = "Green Sprout Cafe",
            category = "Cafes",
            address = "42 Botanical Ave, Sector 4",
            rating = 4.8f,
            distance = "0.4 km",
            lat = 12.9716,
            lng = 77.5946
        ),
        MapPlace(
            id = "p-2",
            name = "University Central Library & Study Park",
            category = "Parks",
            address = "Campus Oval, North Wing",
            rating = 4.9f,
            distance = "1.2 km",
            lat = 12.9750,
            lng = 77.5990
        ),
        MapPlace(
            id = "p-3",
            name = "Supercharge EV Station Hub",
            category = "EV Stations",
            address = "Metro Interchange Level P1",
            rating = 4.7f,
            distance = "1.8 km",
            lat = 12.9690,
            lng = 77.5910
        ),
        MapPlace(
            id = "p-4",
            name = "Artisan Sourdough & Bowls",
            category = "Food",
            address = "18 Main Market Street",
            rating = 4.6f,
            distance = "0.9 km",
            lat = 12.9780,
            lng = 77.5930
        ),
        MapPlace(
            id = "p-5",
            name = "Apollo Apex Health Center",
            category = "Hospitals",
            address = "Crossroads Medical Boulevard",
            rating = 4.9f,
            distance = "2.4 km",
            lat = 12.9650,
            lng = 77.6050
        )
    )

    private val _selectedCategory = MutableStateFlow("All")
    val selectedCategory: StateFlow<String> = _selectedCategory.asStateFlow()

    private val _selectedPlace = MutableStateFlow<MapPlace?>(samplePlaces.first())
    val selectedPlace: StateFlow<MapPlace?> = _selectedPlace.asStateFlow()

    private val _activeRoute = MutableStateFlow<RouteInfo?>(null)
    val activeRoute: StateFlow<RouteInfo?> = _activeRoute.asStateFlow()

    fun selectCategory(cat: String) {
        _selectedCategory.value = cat
    }

    fun selectPlace(place: MapPlace) {
        _selectedPlace.value = place
        // Generate turn-by-turn route
        _activeRoute.value = RouteInfo(
            destinationName = place.name,
            driveDuration = "8 mins",
            walkDuration = "18 mins",
            totalDistance = place.distance,
            steps = listOf(
                RouteStep("Head north toward Campus Ring Road", "200 m", "straight"),
                RouteStep("Turn right onto Botanical Avenue", "500 m", "turn_right"),
                RouteStep("Continue past Central Park gate", "300 m", "straight"),
                RouteStep("Arrive at ${place.name} on the left", "50 m", "pin")
            )
        )
    }

    fun clearRoute() {
        _activeRoute.value = null
    }
}
