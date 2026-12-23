package com.example.data.category

/**
 * Supported vehicle categories across Zyphuel services.
 */
enum class VehicleType(val displayName: String, val shortCode: String) {
    BIKE("Motorcycle / Bike", "Bike"),
    CAR("Car", "Car"),
    SUV("SUV / 4x4", "SUV"),
    VAN("Van", "Van"),
    COMMERCIAL("Commercial Vehicle", "Commercial"),
    EV("Electric Vehicle (EV)", "EV");

    companion object {
        fun fromString(value: String?): VehicleType {
            if (value.isNullOrBlank()) return CAR
            return entries.firstOrNull { 
                it.name.equals(value, ignoreCase = true) || 
                it.displayName.contains(value, ignoreCase = true) || 
                it.shortCode.equals(value, ignoreCase = true) 
            } ?: CAR
        }
    }
}

/**
 * Operational service types.
 */
enum class CategoryServiceType(val label: String) {
    ON_DEMAND_DELIVERY("On-Demand Delivery"),
    DOORSTEP_WORKSHOP("Doorstep & Workshop"),
    EMERGENCY_ROADSIDE("24/7 Emergency Roadside"),
    SCHEDULED_APPOINTMENT("Scheduled Appointment"),
    FLEET_B2B("Fleet & Enterprise")
}

/**
 * Availability state of each category/service.
 */
enum class CategoryAvailability(val label: String, val colorHex: Long) {
    AVAILABLE("Available Now", 0xFF10B981),      // Green
    BUSY("High Demand", 0xFFF59E0B),           // Amber
    COMING_SOON("Coming Soon", 0xFF64748B),      // Slate
    CLOSED("Closed", 0xFFEF4444),               // Red
    EMERGENCY_ONLY("Emergency Only", 0xFFDC2626), // Deep Red
    UNAVAILABLE("Unavailable", 0xFF9CA3AF) // Gray
}

/**
 * Pricing configuration for each service category.
 */
data class PricingConfig(
    val basePrice: Double = 0.0,
    val unitPrice: Double = 0.0,
    val deliveryFee: Double = 250.0,
    val emergencySurcharge: Double = 0.0,
    val unitLabel: String = "Service",
    val isDynamicFuelRate: Boolean = false
)

/**
 * Individual Subcategory or Service Item.
 */
data class Subcategory(
    val id: String,
    val categoryId: String,
    val name: String,
    val description: String,
    val serviceGroup: String? = null,
    val isActive: Boolean = true,
    val basePrice: Double = 0.0,
    val unit: String = "Service",
    val estimatedDuration: String = "20-30 mins",
    val requiresVehicle: Boolean = true,
    val supportedVehicleTypes: List<VehicleType> = listOf(VehicleType.BIKE, VehicleType.CAR, VehicleType.SUV, VehicleType.VAN, VehicleType.COMMERCIAL, VehicleType.EV),
    val operationalRestrictions: String? = null,
    val isEmergency: Boolean = false,
    val badgeText: String? = null
)

/**
 * Primary Top-Level Category Model.
 */
data class Category(
    val id: String,
    val name: String,
    val shortDescription: String,
    val iconName: String,
    val isActive: Boolean = true,
    val sortOrder: Int,
    val availabilityStatus: CategoryAvailability = CategoryAvailability.AVAILABLE,
    val serviceType: CategoryServiceType,
    val supportedVehicleTypes: List<VehicleType> = listOf(VehicleType.BIKE, VehicleType.CAR, VehicleType.SUV, VehicleType.VAN, VehicleType.COMMERCIAL, VehicleType.EV),
    val locationCoverage: List<String> = listOf("Lahore Central", "Gulberg", "DHA", "Model Town", "Johar Town", "Bahria Town", "Cantt"),
    val estimatedResponseTime: String = "15-30 mins",
    val pricingConfig: PricingConfig = PricingConfig(),
    val backendServiceMapping: String,
    val subcategories: List<Subcategory> = emptyList()
)

/**
 * Search result item for instant global service search.
 */
data class ServiceSearchResult(
    val subcategory: Subcategory,
    val parentCategory: Category,
    val matchRelevance: Int = 0
)

/**
 * Master Seed Data Factory representing the comprehensive 10-category Zyphuel architecture.
 */
object CategoryCatalogSeed {

    fun getDefaultCategories(): List<Category> {
        return listOf(
            // 1. FUEL & ENERGY (Current Active Core Products)
            Category(
                id = "fuel_energy",
                name = "Fuel & Energy (Current Active)",
                shortDescription = "Super Euro-V Petrol, High-Speed Diesel & High-Octane 97 (Max 15L • Rs. 300–400 Tiered Fee)",
                iconName = "LocalGasStation",
                isActive = true,
                sortOrder = 1,
                availabilityStatus = CategoryAvailability.AVAILABLE,
                serviceType = CategoryServiceType.ON_DEMAND_DELIVERY,
                supportedVehicleTypes = listOf(VehicleType.BIKE, VehicleType.CAR, VehicleType.SUV, VehicleType.VAN, VehicleType.COMMERCIAL),
                locationCoverage = listOf("All Lahore Operational Zones", "Gulberg", "DHA", "Model Town", "Johar Town", "Bahria Town"),
                estimatedResponseTime = "Direct Dispatch (Mon-Thu 8AM-8PM, Fri 8AM-1PM, Sat-Sun 10AM-6PM)",
                pricingConfig = PricingConfig(deliveryFee = 300.0, isDynamicFuelRate = true, unitLabel = "L"),
                backendServiceMapping = "fuel_delivery_v1",
                subcategories = listOf(
                    // Current Active Fuel Products
                    Subcategory("petrol_regular", "fuel_energy", "Super Euro-V Petrol", "Certified Euro-V motor gasoline • 5L to 15L Max • Rs. 300–400 tiered delivery", "PETROL", true, 317.00, "L", "Direct Dispatch", badgeText = "CURRENT LIVE"),
                    Subcategory("petrol_octane", "fuel_energy", "High-Octane (RON 97)", "HOBC 97-Octane for luxury, turbo & performance vehicles • 5L to 15L Max", "PETROL", true, 350.00, "L", "Direct Dispatch", badgeText = "CURRENT LIVE"),
                    Subcategory("diesel_regular", "fuel_energy", "High-Speed Euro-V Diesel", "Euro-V High-Speed Diesel for SUVs, pickups & commercial vehicles • 5L to 15L Max", "DIESEL", true, 336.00, "L", "Direct Dispatch", badgeText = "CURRENT LIVE"),
                    Subcategory("diesel_generator", "fuel_energy", "Generator Diesel", "Backup Euro-V diesel delivery for home and commercial generators • Max 15L", "DIESEL", true, 336.00, "L", "Scheduled Dispatch", requiresVehicle = false, badgeText = "CURRENT LIVE")
                )
            ),
        )
    }
}

