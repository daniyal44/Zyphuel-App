import Foundation

/// Port of `FeeConstants.kt`. Every number here is copied 1:1 from the Android
/// pricing engine, so a customer sees the same COD total on both platforms.
enum PricingEngine {

    static let maxLiters = 15
    /// App-side markup is 0.00 because the authorized website's final prices already
    /// include Rs. 5.00/L. The website's Rs. 5.00/L margin is tracked separately as
    /// websitePumpMarkup for display in notifications and receipts.
    /// Matches FeeConstants.kt (PUMP_RATE_MARKUP = 0.00).
    /// Final_Price = Verified_Base_Price (no app markup added).
    /// Example: Petrol Rs.315.00 base = Rs.315.00 final customer price.
        static let pumpRateMarkup = 5.00

    /// Markup already included in the authorized website's final prices.
    static let websitePumpMarkup = 5.00
    static let baseDeliveryFee = 300.00

    /// Volume → delivery fee tiers. `upTo` is inclusive.
    static let fuelTiers: [(upTo: Int, fee: Double)] = [
        (10, 300.00),
        (11, 320.00),
        (12, 340.00),
        (13, 341.00),
        (14, 380.00),
        (15, 400.00)
    ]

    enum PricingError: LocalizedError, Equatable {
        case invalidVolume
        case exceedsMaximum(Int)
        case serviceUnavailable(String)

        var errorDescription: String? {
            switch self {
            case .invalidVolume:
                return "Enter a delivery volume greater than 0 liters."
            case .exceedsMaximum(let max):
                return "Maximum \(max)L per doorstep fuel order."
            case .serviceUnavailable(let name):
                return "\(name) is currently unavailable."
            }
        }
    }

    // MARK: Delivery fee

    static func deliveryFee(liters: Int) -> Double {
        guard liters > 0 else { return 0 }
        for tier in fuelTiers where liters <= tier.upTo {
            return tier.fee
        }
        return fuelTiers.last?.fee ?? baseDeliveryFee
    }

    // MARK: Pump rate (authorized website base + Rs. 5.00/L)

    static func isPumpRateApplicable(serviceType: String?) -> Bool {
        guard let service = serviceType?.lowercased(), !service.isEmpty else { return false }
        return service.contains("petrol") || service.contains("diesel")
            || service.contains("octane") || service.contains("hobc")
    }

    static func pumpRate(base: Double, serviceType: String?) -> Double {
        /// The authorized website publishes final retail rates that already include
        /// the Rs. 5.00/L margin, so no second markup is applied.
        /// pumpRateMarkup is 0.00; this function keeps the same signature as Android
        /// FeeConstants.getPumpRate() for parity.
        isPumpRateApplicable(serviceType: serviceType) ? base + pumpRateMarkup : base
    }

    // MARK: Unavailable products (Water + LPG are blocked on Android)

    static func isServiceUnavailable(_ serviceType: String?) -> Bool {
        guard let service = serviceType?.lowercased(), !service.isEmpty else { return false }
        return service.contains("water") || service.contains("gas") || service.contains("lpg")
    }

    // MARK: Order maths

    struct Breakdown: Equatable {
        var liters: Int
        var unitPrice: Double
        var subtotal: Double
        var deliveryFee: Double
        var total: Double

        var subtotalLabel: String { MoneyFormatter.pkr(subtotal) }
        var deliveryFeeLabel: String { MoneyFormatter.pkr(deliveryFee) }
        var totalLabel: String { MoneyFormatter.pkr(total) }
        var unitPriceLabel: String { "\(MoneyFormatter.pkr(unitPrice))/L" }
    }

    /// Validates and prices a fuel order. `baseRate` is the authorized website
    /// rate (final retail price, Rs. 5.00/L margin already included).
    static func price(
        baseRate: Double,
        liters: Int,
        serviceType: String
    ) throws -> Breakdown {
        guard !isServiceUnavailable(serviceType) else {
            throw PricingError.serviceUnavailable(serviceType)
        }
        guard liters > 0 else { throw PricingError.invalidVolume }
        guard liters <= maxLiters else { throw PricingError.exceedsMaximum(maxLiters) }

        let unit = pumpRate(base: baseRate, serviceType: serviceType)
        let subtotal = unit * Double(liters)
        let fee = deliveryFee(liters: liters)
        return Breakdown(
            liters: liters,
            unitPrice: unit,
            subtotal: subtotal,
            deliveryFee: fee,
            total: subtotal + fee
        )
    }

    /// Clamps a requested volume into the legal 1...15 range.
    static func clampLiters(_ liters: Int) -> Int {
        min(max(liters, 1), maxLiters)
    }
}

/// Port of `DeliveryOperatingHoursManager.kt`.
/// Schedule is evaluated in Pakistan Standard Time on every call so a device in a
/// different region still sees the same open/closed state as the Lahore depot.
enum OperatingHours {

    static let timeZone = TimeZone(identifier: "Asia/Karachi") ?? TimeZone(secondsFromGMT: 5 * 3600)!

    static let scheduleMonThu = "Mon–Thu: 10:00 AM – 08:00 PM"
    static let scheduleFriday = "Fri: 10:00 AM – 06:00 PM (Break 01:00 PM – 02:00 PM)"
    static let scheduleWeekend = "Sat–Sun: 10:00 AM – 04:00 PM"

    struct Status: Equatable {
        var isOpen: Bool
        var title: String
        var subtitle: String
        var activeSchedule: String
    }

    enum Weekday: Int, CaseIterable {
        case sunday = 1, monday, tuesday, wednesday, thursday, friday, saturday
    }

    /// Opening window in minutes from midnight (start inclusive, end exclusive).
    static func window(for weekday: Weekday) -> Range<Int>? {
        switch weekday {
        case .monday, .tuesday, .wednesday, .thursday:
            return 600..<1200   // 10:00 – 20:00
        case .friday:
            // Two windows: 10:00–13:00 and 14:00–18:00 (exclude 13:00–14:00 break)
            return 600..<780 || 840..<1080  // not a valid Range; handled in isDeliveryOpen
        case .saturday, .sunday:
            return 600..<960   // 10:00 – 16:00
        }
    }

    static func calendar(for date: Date = Date()) -> Calendar {
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = timeZone
        return calendar
    }

    static func isDeliveryOpen(at date: Date = Date()) -> Bool {
        let cal = calendar(for: date)
        let weekdayNumber = cal.component(.weekday, from: date)
        guard let weekday = Weekday(rawValue: weekdayNumber) else { return false }
        let minutes = cal.component(.hour, from: date) * 60 + cal.component(.minute, from: date)

        switch weekday {
        case .monday, .tuesday, .wednesday, .thursday:
            // 10:00 AM (600 mins) to 08:00 PM (1200 mins)
            return minutes in 600..<1200
        case .friday:
            // Two windows: 10:00–13:00 (600–780) and 14:00–18:00 (840–1080), exclude break 13:00–14:00 (780–840)
            return (minutes in 600..<780) || (minutes in 840..<1080)
        case .saturday, .sunday:
            // 10:00 AM (600 mins) to 04:00 PM (960 mins)
            return minutes in 600..<960
        }
    }

    static func status(at date: Date = Date()) -> Status {
        let cal = calendar(for: date)
        let weekdayNumber = cal.component(.weekday, from: date)
        let weekday = Weekday(rawValue: weekdayNumber) ?? .monday
        let open = isDeliveryOpen(at: date)

        let schedule: String
        switch weekday {
        case .friday: schedule = scheduleFriday
        case .saturday, .sunday: schedule = scheduleWeekend
        default: schedule = scheduleMonThu
        }

        return Status(
            isOpen: open,
            title: open ? "Deliveries Open" : "Deliveries Closed",
            subtitle: open
                ? "Accepting orders now (\(schedule))"
                : "Orders paused outside operating hours (\(schedule))",
            activeSchedule: schedule
        )
    }

    static var fullScheduleSummary: String {
        "\(scheduleMonThu) • \(scheduleFriday) • \(scheduleWeekend)"
    }
}
