import FirebaseCore
import FirebaseFirestore
import Foundation
import Network

/// Keeps fuel prices current and available offline.
///
/// Mirrors `AuthorizedFuelPriceService` + `FuelPriceWorker` on Android:
///  - the last *live* rates from `https://zyphuel.netlify.app/order` are persisted in
///    UserDefaults using the same keys as Android (`petrol`, `diesel`, `high_octane`, …);
///  - a 4-hour periodic sync refreshes them;
///  - `NWPathMonitor` triggers an immediate sync the moment connectivity returns;
///  - failed/offline fetches never overwrite a good cached rate.
@MainActor
final class FuelPriceSyncManager: ObservableObject {

    static let shared = FuelPriceSyncManager()

    /// Posted after a new rate set is stored. `object` is the `FuelRates` value.
    static let pricesDidUpdate = Notification.Name("ZyphuelFuelPricesDidUpdate")

    private enum Key {
        static let petrol = "petrol"
        static let diesel = "diesel"
        static let highOctane = "high_octane"
        static let lastUpdated = "price_last_updated"
        static let source = "price_source"
        static let isLive = "price_is_live"
        static let effectiveDate = "price_effective_date"
        static let cacheVersion = "price_cache_version"
    }

    private static let syncInterval: TimeInterval = 4 * 60 * 60
    private static let retryThrottle: TimeInterval = 60

    private let defaults = UserDefaults.standard
    private let monitor = NWPathMonitor()
    private let monitorQueue = DispatchQueue(label: "com.zyphuel.fuelprice.connectivity")
    private var hasStartedMonitor = false
    private var lastPathWasSatisfied = true
    private var syncTask: Task<Void, Never>?
    private var lastAttempt: Date?
    private var isSyncing = false

    @Published private(set) var cachedRates: FuelRates
    @Published private(set) var isLive: Bool
    @Published private(set) var lastSyncedAt: Date?
    /// e.g. "Market: PSO + Shell + PetrolRateToday + HamariWeb" — which publishers agreed.
    @Published private(set) var source: String
    /// The notified effective date for the displayed rates, when a publisher supplies one.
    @Published private(set) var effectiveDate: String?

    /// Publishers that agreed on the displayed rate, in vote order.
    var publishers: [String] {
        guard source.hasPrefix("Market: ") else { return [] }
        return source.dropFirst("Market: ".count)
            .components(separatedBy: " + ")
            .map { $0.trimmingCharacters(in: .whitespaces) }
            .filter { !$0.isEmpty }
    }

    /// True only when the rate came from the multi-publisher market vote.
    var isMarketConsensus: Bool { source.hasPrefix("Market: ") }

    private init() {
        if let cached = Self.loadCachedRates(from: defaults) {
            cachedRates = cached
            isLive = defaults.bool(forKey: Key.isLive)
            let millis = defaults.double(forKey: Key.lastUpdated)
            lastSyncedAt = millis > 0 ? Date(timeIntervalSince1970: millis / 1000) : nil
            source = defaults.string(forKey: Key.source) ?? "No live fetch yet"
            let savedDate = defaults.string(forKey: Key.effectiveDate) ?? ""
            effectiveDate = savedDate.isEmpty ? nil : savedDate
        } else {
            cachedRates = .fallback
            isLive = false
            lastSyncedAt = nil
            source = "No live fetch yet"
            effectiveDate = nil
        }
        defaults.set(1, forKey: Key.cacheVersion)
    }

    // MARK: - Lifecycle

    /// Starts the connectivity observer and a 4-hour refresh loop. Safe to call repeatedly.
    func startPeriodicSync() {
        startNetworkMonitor()
        guard syncTask == nil else { return }
        syncTask = Task { [weak self] in
            await self?.syncNow()
            while !Task.isCancelled {
                try? await Task<Never, Never>.sleep(
                    nanoseconds: UInt64(Self.syncInterval * 1_000_000_000)
                )
                await self?.syncNow()
            }
        }
    }

    func stopPeriodicSync() {
        syncTask?.cancel()
        syncTask = nil
    }

    // MARK: - Sync

    /// Fetches the authorized website and stores the result only when it is live.
    func syncNow(force: Bool = false) async {
        if isSyncing { return }
        if !force, let lastAttempt, Date().timeIntervalSince(lastAttempt) < Self.retryThrottle {
            return
        }
        isSyncing = true
        lastAttempt = Date()
        defer { isSyncing = false }

        let result = await FuelPriceService.shared.fetchAuthorizedPrices()
        guard result.isLive, result.isValid else {
            // Offline/parse failure: keep showing the persisted rates.
            return
        }
        store(
            petrol: result.petrol,
            diesel: result.diesel,
            highOctane: result.highOctane,
            source: result.source,
            effectiveDate: result.effectiveDate,
            isLive: true
        )
        pushToFirestore(result)
    }

    /// Adopts rates received from `system_config/fuel_rates` and persists them so they
    /// survive an offline relaunch.
    func cache(rates: FuelRates) {
        guard Self.isValid(rates.petrol), Self.isValid(rates.diesel),
              Self.isValid(rates.highOctane) else { return }
        store(
            petrol: rates.petrol,
            diesel: rates.diesel,
            highOctane: rates.highOctane,
            source: "Firestore system_config/fuel_rates",
            effectiveDate: rates.updatedAt.map { Self.dateFormatter.string(from: $0) },
            isLive: true
        )
    }

    private func store(
        petrol: Double,
        diesel: Double,
        highOctane: Double,
        source: String,
        effectiveDate: String?,
        isLive: Bool
    ) {
        let now = Date()
        let rates = FuelRates(
            petrol: petrol,
            diesel: diesel,
            highOctane: highOctane,
            lpg: cachedRates.lpg,
            updatedAt: now
        )

        defaults.set(petrol, forKey: Key.petrol)
        defaults.set(diesel, forKey: Key.diesel)
        defaults.set(highOctane, forKey: Key.highOctane)
        defaults.set(now.timeIntervalSince1970 * 1000, forKey: Key.lastUpdated)
        defaults.set(source, forKey: Key.source)
        defaults.set(isLive, forKey: Key.isLive)
        defaults.set(effectiveDate ?? "", forKey: Key.effectiveDate)

        cachedRates = rates
        self.isLive = isLive
        lastSyncedAt = now
        self.source = source
        self.effectiveDate = effectiveDate
        ServiceCatalog.updateFuelPrices(petrol: petrol, diesel: diesel, highOctane: highOctane)
        NotificationCenter.default.post(name: Self.pricesDidUpdate, object: rates)
    }

    private func pushToFirestore(_ result: FuelPriceFetchResult) {
        guard FirebaseApp.app() != nil else { return }
        Firestore.firestore()
            .collection(ZyphuelConfig.Collection.systemConfig)
            .document(ZyphuelConfig.ConfigDoc.fuelRates)
            .setData([
                "petrol": result.petrol,
                "diesel": result.diesel,
                "highOctane": result.highOctane,
                "updatedAt": FieldValue.serverTimestamp(),
                "source": result.source,
                "isLive": true,
                "effectiveDate": result.effectiveDate ?? ""
            ], merge: true) { error in
                if let error {
                    print("FuelPriceSyncManager: Firestore push failed — \(error.localizedDescription)")
                }
            }
    }

    // MARK: - Connectivity

    private func startNetworkMonitor() {
        guard !hasStartedMonitor else { return }
        hasStartedMonitor = true
        monitor.pathUpdateHandler = { [weak self] path in
            guard let self else { return }
            let satisfied = path.status == .satisfied
            Task { @MainActor in
                let restored = satisfied && !self.lastPathWasSatisfied
                self.lastPathWasSatisfied = satisfied
                if restored {
                    // Connection returned: sync immediately instead of waiting for the timer.
                    await self.syncNow(force: true)
                }
            }
        }
        monitor.start(queue: monitorQueue)
    }

    // MARK: - Cache helpers

    private static func loadCachedRates(from defaults: UserDefaults) -> FuelRates? {
        let petrol = defaults.double(forKey: Key.petrol)
        let diesel = defaults.double(forKey: Key.diesel)
        let highOctane = defaults.double(forKey: Key.highOctane)
        guard isValid(petrol), isValid(diesel), isValid(highOctane) else { return nil }
        let millis = defaults.double(forKey: Key.lastUpdated)
        return FuelRates(
            petrol: petrol,
            diesel: diesel,
            highOctane: highOctane,
            lpg: 0,
            updatedAt: millis > 0 ? Date(timeIntervalSince1970: millis / 1000) : nil
        )
    }

    private static func isValid(_ value: Double) -> Bool {
        value >= 150 && value <= 600
    }

    private static let dateFormatter: DateFormatter = {
        let formatter = DateFormatter()
        formatter.dateStyle = .medium
        formatter.timeStyle = .short
        return formatter
    }()
}
