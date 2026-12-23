import Foundation

// MARK: - Roles

enum UserRole: String, Codable, CaseIterable, Identifiable {
    case customer
    case rider
    case admin

    var id: String { rawValue }

    var displayName: String {
        switch self {
        case .customer: return "Customer"
        case .rider: return "Rider"
        case .admin: return "Admin"
        }
    }
}

enum AuthProvider: String, Codable {
    case email = "Email"
    case google = "Google"
}

// MARK: - User

/// Mirrors `UserEntity` in Models.kt. Firestore documents may contain extra rider
/// verification fields written by Android clients; they are preserved in `extra`.
struct AppUser: Codable, Identifiable, Equatable {
    var email: String
    var name: String
    var phoneNumber: String
    var role: UserRole
    var isVerified: Bool
    var hasRequestedVerification: Bool
    var authProvider: AuthProvider
    var profilePictureBase64: String?
    var vehicleType: String?
    var vehicleNo: String?
    var riderNumber: Int?
    var riderId: String?
    var approvalStatus: String
    var accountStatus: String
    var isSuperAdmin: Bool
    var createdAt: Date
    var updatedAt: Date

    /// Fields iOS does not edit but must not drop when it writes the document back.
    var extra: [String: String]

    var id: String { email.lowercased() }

    var isAdmin: Bool { role == .admin || isSuperAdmin }
    var isActiveRider: Bool { role == .rider && isVerified }
    var displayInitials: String {
        let parts = name.split(separator: " ").prefix(2)
        let initials = parts.compactMap { $0.first }.map(String.init).joined()
        return initials.isEmpty ? "Z" : initials.uppercased()
    }

    static func empty(role: UserRole = .customer) -> AppUser {
        AppUser(
            email: "",
            name: "",
            phoneNumber: "",
            role: role,
            isVerified: false,
            hasRequestedVerification: false,
            authProvider: .email,
            profilePictureBase64: nil,
            vehicleType: nil,
            vehicleNo: nil,
            riderNumber: nil,
            riderId: nil,
            approvalStatus: "Pending",
            accountStatus: "Active",
            isSuperAdmin: false,
            createdAt: Date(),
            updatedAt: Date(),
            extra: [:]
        )
    }

    static func isSuperAdminEmail(_ email: String) -> Bool {
        email.compare(ZyphuelConfig.masterAdminEmail, options: .caseInsensitive) == .orderedSame
    }
}

// MARK: - Orders

enum OrderStatus: String, Codable, CaseIterable, Identifiable {
    case pending = "Pending"
    case assigned = "Assigned"
    case delivering = "Delivering"
    case completed = "Completed"
    case cancelled = "Cancelled"

    var id: String { rawValue }

    /// Statuses the Android app groups under "Current Order".
    var isCurrent: Bool {
        switch self {
        case .pending, .assigned, .delivering: return true
        case .completed, .cancelled: return false
        }
    }

    var stepIndex: Int {
        switch self {
        case .pending: return 0
        case .assigned: return 1
        case .delivering: return 2
        case .completed: return 3
        case .cancelled: return 0
        }
    }

    var iconName: String {
        switch self {
        case .pending: return "clock"
        case .assigned: return "person.badge.clock"
        case .delivering: return "truck.box"
        case .completed: return "checkmark.seal"
        case .cancelled: return "xmark.octagon"
        }
    }
}

struct FuelOrder: Codable, Identifiable, Equatable {
    var id: String
    var customerEmail: String
    var customerName: String
    var customerPhone: String
    var serviceType: String
    var quantityLiters: Int
    var unitPrice: Double
    var deliveryFee: Double
    var totalPrice: Double
    var deliveryAddress: String
    var paymentMethod: String
    var status: OrderStatus
    var riderEmail: String?
    var riderName: String?
    var createdAt: Date
    var etaMinutes: Int
    var rating: Int?
    var feedback: String?
    var destLat: Double?
    var destLng: Double?
    var originLat: Double?
    var originLng: Double?

    var isRated: Bool { rating != nil }

    /// Same 2-decimal convention as `formatPrice` on Android.
    var totalPriceLabel: String { MoneyFormatter.pkr(totalPrice) }

    static func draft(
        user: AppUser,
        serviceType: String,
        liters: Int,
        unitPrice: Double,
        address: String
    ) -> FuelOrder {
        let fee = PricingEngine.deliveryFee(liters: liters)
        return FuelOrder(
            id: UUID().uuidString,
            customerEmail: user.email,
            customerName: user.name.isEmpty ? "Zyphuel Customer" : user.name,
            customerPhone: user.phoneNumber,
            serviceType: serviceType,
            quantityLiters: liters,
            unitPrice: unitPrice,
            deliveryFee: fee,
            totalPrice: (unitPrice * Double(liters)) + fee,
            deliveryAddress: address,
            paymentMethod: "Cash on Delivery",
            status: .pending,
            riderEmail: nil,
            riderName: nil,
            createdAt: Date(),
            etaMinutes: 30,
            rating: nil,
            feedback: nil,
            destLat: nil,
            destLng: nil,
            originLat: nil,
            originLng: nil
        )
    }
}

enum MoneyFormatter {
    static func pkr(_ value: Double) -> String {
        let formatter = NumberFormatter()
        formatter.numberStyle = .decimal
        formatter.minimumFractionDigits = 2
        formatter.maximumFractionDigits = 2
        formatter.locale = Locale(identifier: "en_PK")
        let number = formatter.string(from: NSNumber(value: value)) ?? String(format: "%.2f", value)
        return "Rs. \(number)"
    }
}

// MARK: - Feedback, audit, notifications

struct DeliveryFeedback: Codable, Identifiable, Equatable {
    var id: String
    var orderId: String
    var customerEmail: String
    var rating: Int
    var comment: String
    var riderEmail: String?
    var createdAt: Date
}

struct AuditEntry: Codable, Identifiable, Equatable {
    var id: String
    var action: String
    var performedBy: String
    var details: String
    var timestamp: Date
}

struct AppNotification: Codable, Identifiable, Equatable {
    var id: String
    var title: String
    var message: String
    var timestamp: Date
    var targetRole: String
    var isRead: Bool
}

struct SavedAddress: Codable, Identifiable, Equatable {
    var id: String
    var label: String
    var address: String
    var latitude: Double
    var longitude: Double
    var isPrimary: Bool
}

// MARK: - Live config from system_config

struct FuelRates: Codable, Equatable {
    var petrol: Double
    var diesel: Double
    var highOctane: Double
    var lpg: Double
    var updatedAt: Date?

    static let fallback = FuelRates(
        petrol: ZyphuelConfig.defaultPetrolRate,
        diesel: ZyphuelConfig.defaultDieselRate,
        highOctane: ZyphuelConfig.defaultHighOctaneRate,
        lpg: ZyphuelConfig.defaultLpgRate,
        updatedAt: nil
    )
}

struct AppVersionInfo: Codable, Equatable {
    var latestVersionCode: Int
    var latestVersionName: String
    var downloadURL: String?
    var mandatory: Bool

    static let placeholder = AppVersionInfo(
        latestVersionCode: ZyphuelConfig.buildNumber,
        latestVersionName: ZyphuelConfig.marketingVersion,
        downloadURL: nil,
        mandatory: true
    )

    /// True when the published build (code or name) is ahead of the running app.
    var isOutdated: Bool {
        if latestVersionCode > ZyphuelConfig.buildNumber { return true }
        return Self.isVersion(latestVersionName, newerThan: ZyphuelConfig.marketingVersion)
    }

    /// Compares dotted numeric version strings such as "2.6.4.0.0.40" vs "2.6.4.0.0.39".
    /// Missing trailing segments count as zero, so a blank published name is never "newer".
    static func isVersion(_ candidate: String, newerThan reference: String) -> Bool {
        let candidateParts = candidate.split(separator: ".").map { Int($0) ?? 0 }
        let referenceParts = reference.split(separator: ".").map { Int($0) ?? 0 }
        for index in 0..<max(candidateParts.count, referenceParts.count) {
            let lhs = index < candidateParts.count ? candidateParts[index] : 0
            let rhs = index < referenceParts.count ? referenceParts[index] : 0
            if lhs != rhs { return lhs > rhs }
        }
        return false
    }
}

struct EmailGatewayConfig: Codable, Equatable {
    var webhookURL: String?
    var senderEmail: String?
    /// Shared with Android in `system_config/email_gateway`. iOS itself delivers through the
    /// HTTPS relay and the Firestore mail trigger, but it keeps the same credential record so
    /// an owner rotation made on Android reaches every client.
    var appPassword: String? = nil
    var isConfigured: Bool { (webhookURL?.isEmpty == false) }
}

// MARK: - Service catalog

enum ServiceAvailability: String, Codable, CaseIterable {
    case available = "Available Now"
    case busy = "High Demand"
    case comingSoon = "Coming Soon"
    case closed = "Closed"
    case emergencyOnly = "Emergency Only"
}

struct ServiceItem: Identifiable, Codable, Hashable {
    let id: String
    let categoryId: String
    let name: String
    let detail: String
    let group: String?
    let isActive: Bool
    var basePrice: Double
    let unit: String
    let eta: String
    let badge: String?
    let isEmergency: Bool
}

struct ServiceCategory: Identifiable, Codable, Hashable {
    let id: String
    let name: String
    let summary: String
    let symbolName: String
    let sortOrder: Int
    let availability: ServiceAvailability
    let isActive: Bool
    var items: [ServiceItem]
}

/// Mirrors `CategoryCatalogSeed` on Android. Live admin-managed catalog documents in
/// Firestore take precedence; this seed keeps the iOS app usable offline and on first run.
enum ServiceCatalog {

    /// Live catalog — fuel prices are updated at runtime by FuelPriceSyncManager.
    private(set) static var all: [ServiceCategory] = [
        fuel,
        fleet
    ]

    /// The 7 featured categories shown by default on the Android home screen.
    static var featured: [ServiceCategory] { Array(all.prefix(7)) }

    static var activeItems: [ServiceItem] {
        all.flatMap { category in
            guard category.isActive else { return [] }
            return category.items.filter { $0.isActive }
        }
    }

    static func category(id: String) -> ServiceCategory? {
        all.first { $0.id == id }
    }

    /// Updates fuel prices in the live catalog from the latest API data.
    /// Called by FuelPriceSyncManager after a successful fetch.
    static func updateFuelPrices(petrol: Double, diesel: Double, highOctane: Double) {
        guard petrol > 0, diesel > 0 else { return }
        for catIdx in all.indices where all[catIdx].id == "fuel_energy" {
            for itemIdx in all[catIdx].items.indices {
                let itemId = all[catIdx].items[itemIdx].id
                switch itemId {
                case "petrol_regular":
                    all[catIdx].items[itemIdx].basePrice = petrol
                case "petrol_octane":
                    all[catIdx].items[itemIdx].basePrice = highOctane > 0 ? highOctane : petrol + 30
                case "diesel_regular", "diesel_generator":
                    all[catIdx].items[itemIdx].basePrice = diesel
                default: break
                }
            }
        }
    }

    /// Referenced from the home screen's primary "Order Now" action.
    static let fuel = ServiceCategory(
        id: "fuel_energy",
        name: "Fuel & Energy",
        summary: "Super Euro-V Petrol, High-Speed Diesel & High-Octane 97 (Max 15L • Rs. 300–400 tiered fee)",
        symbolName: "fuelpump.fill",
        sortOrder: 1,
        availability: .available,
        isActive: true,
        items: [
            ServiceItem(id: "petrol_regular", categoryId: "fuel_energy", name: "Super Euro-V Petrol",
                        detail: "Certified Euro-V motor gasoline • 5L to 15L max • Rs. 300–400 tiered delivery",
                        group: "PETROL", isActive: true, basePrice: 315.00, unit: "L",
                        eta: "Direct Dispatch", badge: "CURRENT LIVE", isEmergency: false),
            ServiceItem(id: "petrol_octane", categoryId: "fuel_energy", name: "High-Octane (RON 97)",
                        detail: "HOBC 97-Octane for luxury, turbo & performance vehicles • 5L to 15L max",
                        group: "PETROL", isActive: true, basePrice: 385.00, unit: "L",
                        eta: "Direct Dispatch", badge: "CURRENT LIVE", isEmergency: false),
            ServiceItem(id: "diesel_regular", categoryId: "fuel_energy", name: "High-Speed Euro-V Diesel",
                        detail: "Euro-V diesel for SUVs, pickups & commercial vehicles • 5L to 15L max",
                        group: "DIESEL", isActive: true, basePrice: 341.00, unit: "L",
                        eta: "Direct Dispatch", badge: "CURRENT LIVE", isEmergency: false),
            ServiceItem(id: "diesel_generator", categoryId: "fuel_energy", name: "Generator Diesel",
                        detail: "Backup Euro-V diesel for home and commercial generators • max 15L",
                        group: "DIESEL", isActive: true, basePrice: 341.00, unit: "L",
                        eta: "Scheduled Dispatch", badge: "CURRENT LIVE", isEmergency: false),

        ]
    )
}


    private static func item(
        _ id: String, _ category: String, _ name: String, _ price: Double,
        _ unit: String, _ eta: String, _ group: String, badge: String? = nil
    ) -> ServiceItem {
        ServiceItem(id: id, categoryId: category, name: name, detail: "\(name) • Lahore doorstep service",
                    group: group, isActive: true, basePrice: price, unit: unit,
                    eta: eta, badge: badge, isEmergency: false)
    }

    private static func emergency(
        _ id: String, _ name: String, _ price: Double, _ unit: String,
        _ eta: String, _ badge: String?, category: String = "roadside_assistance"
    ) -> ServiceItem {
        ServiceItem(id: id, categoryId: category, name: name, detail: "\(name) • 24/7 emergency dispatch",
                    group: "EMERGENCY", isActive: true, basePrice: price, unit: unit,
                    eta: eta, badge: badge, isEmergency: true)
    }
}
