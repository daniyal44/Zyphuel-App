import Combine
import FirebaseFirestore
import Foundation
import UserNotifications

// MARK: - Fuel Price Result

struct FuelPriceFetchResult: Codable {
    let petrol: Double
    let diesel: Double
    let highOctane: Double
    let source: String
    let effectiveDate: String?
    let isLive: Bool

    var isValid: Bool {
        petrol >= 150 && petrol <= 600 &&
        diesel >= 150 && diesel <= 600 &&
        highOctane >= 150 && highOctane <= 600
    }
}

// MARK: - Multi-source market rates

/// Multi-source Pakistani fuel price engine — mirrors `PakistanFuelPriceSources.kt`.
///
/// Reads the officially published retail rates from five independent publishers and
/// only accepts a value when the sources agree:
///  - **PSO** (`psopk.com/en/fuels/fuel-prices`) — server-rendered table with
///    `PREMIER EURO 5`, `HI-CETANE DIESEL EURO 5` and per-city `Octane Euro 5`.
///  - **Shell Pakistan** (`shell-station-price-board.model.json`) — AEM model JSON
///    carrying the price table as escaped HTML.
///  - **Attock Petroleum** (`locator-data/GasStations.js`) — per-station
///    `PMGPrice` / `HSDPrice` feed; the median station price is used.
///  - **PetrolRateToday.pk** — `data-price-state="YYYY-MM-DD/<petrol>"` plus diesel.
///  - **HamariWeb Finance** — petrol/diesel figures in the page summary.
///
/// Petrol and diesel are countrywide ceiling prices, so at least two publishers must
/// agree. Hi-Octane is quoted city by city, so PSO supplies the delivery city's rate.
enum PakistanFuelPriceSources {

    static let psoUrl = URL(string: "https://psopk.com/en/fuels/fuel-prices")!
    static let shellModelUrl = URL(
        string: "https://www.shell.com.pk/shell-stations/shell-station-price-board.model.json"
    )!
    static let aplDataUrl = URL(string: "https://www.apl.com.pk/locator-data/GasStations.js")!
    static let petrolRateTodayUrl = URL(string: "https://petrolratetoday.pk/")!
    static let hamariWebUrl = URL(
        string: "https://hamariweb.com/finance/petrol-prices-in-pakistan/"
    )!

    /// Depot city. PSO publishes Hi-Octane per city, so this row wins.
    static let deliveryCity = "Lahore"

    private static let minPetrolDieselSources = 2
    private static let minOctaneSources = 1
    private static let tolerance = 1.5
    private static let minPrice = 150.0
    private static let maxPrice = 600.0

    private static let browserUserAgent =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
        "(KHTML, like Gecko) Chrome/122.0.0.0 Safari/537.36"

    struct Quote {
        var source: String
        var petrol: Double?
        var diesel: Double?
        var highOctane: Double?
        var effectiveDate: String?
    }

    struct Consensus {
        var petrol: Double
        var diesel: Double
        var highOctane: Double?
        var agreeingPetrol: Int
        var agreeingDiesel: Int
        var agreeingOctane: Int
        var sources: [String]
        var effectiveDate: String?

        /// e.g. "Market: PSO + Shell + PetrolRateToday + HamariWeb".
        var sourceSummary: String { "Market: " + sources.joined(separator: " + ") }
    }

    private struct Agreed {
        var value: Double
        var sources: [String]
    }

    // MARK: - Fetch

    /// Fetches every publisher in parallel and returns the cross-checked rates, or
    /// nil when petrol/diesel cannot be agreed on by enough independent sources.
    static func fetchConsensus() async -> Consensus? {
        async let psoHtml = fetch(psoUrl, accept: "text/html,application/xhtml+xml,*/*")
        async let shellJson = fetch(shellModelUrl, accept: "application/json,text/plain,*/*")
        async let aplJs = fetch(aplDataUrl, accept: "application/javascript,text/javascript,*/*")
        async let prtHtml = fetch(petrolRateTodayUrl, accept: "text/html,*/*")
        async let hwHtml = fetch(hamariWebUrl, accept: "text/html,*/*")

        var quotes: [Quote] = []
        if let body = await psoHtml, let quote = parsePso(body) { quotes.append(quote) }
        if let body = await shellJson, let quote = parseShell(body) { quotes.append(quote) }
        if let body = await aplJs, let quote = parseApl(body) { quotes.append(quote) }
        if let body = await prtHtml, let quote = parsePetrolRateToday(body) { quotes.append(quote) }
        if let body = await hwHtml, let quote = parseHamariWeb(body) { quotes.append(quote) }

        guard !quotes.isEmpty else {
            print("PakistanFuelPriceSources: no publisher responded; keeping the offline cache")
            return nil
        }

        let petrol = agree(
            quotes.compactMap { quote in quote.petrol.map { (quote.source, $0) } },
            minSources: minPetrolDieselSources
        )
        let diesel = agree(
            quotes.compactMap { quote in quote.diesel.map { (quote.source, $0) } },
            minSources: minPetrolDieselSources
        )
        let octane = agree(
            quotes.compactMap { quote in quote.highOctane.map { (quote.source, $0) } },
            minSources: minOctaneSources
        )

        let summary = quotes.map { quote -> String in
            let petrolText = quote.petrol.map { String($0) } ?? "-"
            let dieselText = quote.diesel.map { String($0) } ?? "-"
            let octaneText = quote.highOctane.map { String($0) } ?? "-"
            return "\(quote.source)(p=\(petrolText),d=\(dieselText),o=\(octaneText))"
        }.joined(separator: "; ")
        print("PakistanFuelPriceSources quotes: \(summary)")

        guard let petrol = petrol, let diesel = diesel else {
            print("PakistanFuelPriceSources: no agreed national rates; keeping the offline cache")
            return nil
        }

        var sources = petrol.sources + diesel.sources
        if let octane = octane { sources += octane.sources }
        var seen = Set<String>()
        let uniqueSources = sources.filter { seen.insert($0).inserted }

        return Consensus(
            petrol: petrol.value,
            diesel: diesel.value,
            highOctane: octane?.value,
            agreeingPetrol: petrol.sources.count,
            agreeingDiesel: diesel.sources.count,
            agreeingOctane: octane?.sources.count ?? 0,
            sources: uniqueSources,
            effectiveDate: quotes.compactMap(\.effectiveDate).first
        )
    }

    private static func fetch(_ url: URL, accept: String) async -> String? {
        var request = URLRequest(url: url)
        request.setValue(browserUserAgent, forHTTPHeaderField: "User-Agent")
        request.setValue(accept, forHTTPHeaderField: "Accept")
        request.setValue("en-US,en;q=0.9", forHTTPHeaderField: "Accept-Language")
        request.timeoutInterval = 15
        do {
            let (data, response) = try await URLSession.shared.data(for: request)
            guard let http = response as? HTTPURLResponse, http.statusCode == 200,
                  let text = String(data: data, encoding: .utf8), !text.isEmpty else {
                return nil
            }
            return text
        } catch {
            print("PakistanFuelPriceSources: \(url.absoluteString) unreachable — \(error.localizedDescription)")
            return nil
        }
    }

    // MARK: - Consensus

    /// Picks the largest cluster of quotes within `tolerance` of each other and
    /// returns its median, so a single outlier can never move the displayed price.
    private static func agree(_ values: [(String, Double)], minSources: Int) -> Agreed? {
        guard !values.isEmpty else { return nil }
        var best: [(String, Double)] = []
        for (_, anchor) in values {
            let cluster = values.filter { abs($0.1 - anchor) <= tolerance }
            if cluster.count > best.count { best = cluster }
        }
        guard best.count >= minSources else { return nil }
        let sorted = best.map { $0.1 }.sorted()
        let middle = sorted.count / 2
        let median = sorted.count % 2 == 1
            ? sorted[middle]
            : (sorted[middle - 1] + sorted[middle]) / 2
        var seen = Set<String>()
        let sources = best.map { $0.0 }.filter { seen.insert($0).inserted }
        return Agreed(value: round2(median), sources: sources)
    }

    // MARK: - Parsers

    private static func parsePso(_ html: String) -> Quote? {
        let petrol = psoProduct(html, product: "PREMIER EURO 5")
        let diesel = psoProduct(html, product: "HI-CETANE DIESEL EURO 5")
        let octane = psoCityOctane(html, city: deliveryCity) ?? psoFirstCityOctane(html)
        guard petrol != nil || diesel != nil || octane != nil else { return nil }
        let date = capture(
            #"Effective\s*From:\s*([A-Za-z]{3,9}\s+\d{1,2},?\s+\d{4})"#,
            in: html
        )?.replacingOccurrences(
            of: #"\s+"#, with: " ", options: .regularExpression
        ).trimmingCharacters(in: .whitespacesAndNewlines)
        return Quote(
            source: "PSO",
            petrol: petrol,
            diesel: diesel,
            highOctane: octane,
            effectiveDate: date.map { "PSO effective \($0)" }
        )
    }

    private static func psoProduct(_ html: String, product: String) -> Double? {
        let pattern = #"<td[^>]*>\s*"# + NSRegularExpression.escapedPattern(for: product)
            + #"\s*</td>\s*<td[^>]*>\s*Rs\.?\s*([\d.]+)"#
        return sane(capture(pattern, in: html).flatMap(Double.init))
    }

    private static func psoCityOctane(_ html: String, city: String) -> Double? {
        let pattern = #"<td[^>]*>\s*Octane\s*Euro\s*5\s*\(\s*"#
            + NSRegularExpression.escapedPattern(for: city)
            + #"\s*\)\s*</td>\s*<td[^>]*>\s*([\d.]+)"#
        return sane(capture(pattern, in: html).flatMap(Double.init))
    }

    private static func psoFirstCityOctane(_ html: String) -> Double? {
        sane(capture(
            #"<td[^>]*>\s*Octane\s*Euro\s*5\s*\([^)]+\)\s*</td>\s*<td[^>]*>\s*([\d.]+)"#,
            in: html
        ).flatMap(Double.init))
    }

    /// Shell's AEM model JSON embeds the table as escaped HTML (`\u003Ctd\u003E…`).
    private static func parseShell(_ body: String) -> Quote? {
        // The AEM model JSON escapes the table once or twice (`\u003Ctd\u003E` or
        // `\\u003Ctd\\u003E`), so collapse any number of backslashes before the
        // escape sequence.
        let html = body
            .replacingOccurrences(of: #"\\+u003[cC]"#, with: "<", options: .regularExpression)
            .replacingOccurrences(of: #"\\+u003[eE]"#, with: ">", options: .regularExpression)
            .replacingOccurrences(of: #"\\+[rn]"#, with: " ", options: .regularExpression)
        let petrol = shellRow(html, product: "Super") ?? shellRow(html, product: "Super Petrol")
        let diesel = shellRow(html, product: "Diesel") ?? shellRow(html, product: "Hi-Speed Diesel")
        guard petrol != nil || diesel != nil else { return nil }
        return Quote(source: "Shell", petrol: petrol, diesel: diesel, highOctane: nil, effectiveDate: nil)
    }

    private static func shellRow(_ html: String, product: String) -> Double? {
        let pattern = #"<td[^>]*>\s*"# + NSRegularExpression.escapedPattern(for: product)
            + #"\s*</td>\s*<td[^>]*>\s*(?:Rs\.?\s*)?(\d{3}(?:\.\d{1,2})?)"#
        return sane(capture(pattern, in: html).flatMap(Double.init))
    }

    /// APL publishes one record per filling station; the median is used because
    /// station prices vary slightly by location.
    private static func parseApl(_ body: String) -> Quote? {
        guard let start = body.firstIndex(of: "["),
              let end = body.lastIndex(of: "]"), start < end else { return nil }
        let json = String(body[start...end])
        guard let data = json.data(using: .utf8),
              let stations = try? JSONSerialization.jsonObject(with: data) as? [[String: Any]] else {
            return nil
        }
        var pmg: [Double] = []
        var hsd: [Double] = []
        for station in stations {
            if let value = Double(station["PMGPrice"] as? String ?? ""),
               let valid = sane(value) {
                pmg.append(valid)
            }
            if let value = Double(station["HSDPrice"] as? String ?? ""),
               let valid = sane(value) {
                hsd.append(valid)
            }
        }
        guard !pmg.isEmpty || !hsd.isEmpty else { return nil }
        return Quote(source: "APL", petrol: median(pmg), diesel: median(hsd), highOctane: nil, effectiveDate: nil)
    }

    private static func parsePetrolRateToday(_ html: String) -> Quote? {
        let stateDate = capture(#"data-price-state="(\d{4}-\d{2}-\d{2})/"#, in: html)
        let petrol = sane(
            capture(#"data-price-state="\d{4}-\d{2}-\d{2}/([\d.]+)""#, in: html)
                .flatMap(Double.init)
        ) ?? sane(
            capture(#"Petrol price in Pakistan today is Rs\s*([\d.]+)"#, in: html)
                .flatMap(Double.init)
        )
        let diesel = sane(
            capture(#"High-Speed\s+Diesel.{0,300}?Rs\s*([\d.]+)\s*/\s*L"#, in: html)
                .flatMap(Double.init)
        ) ?? sane(
            capture(#"diesel\s*Rs\.?\s*([\d.]+)"#, in: html).flatMap(Double.init)
        )
        guard petrol != nil || diesel != nil else { return nil }
        return Quote(
            source: "PetrolRateToday",
            petrol: petrol,
            diesel: diesel,
            highOctane: nil,
            effectiveDate: stateDate.map { "Notified \($0)" }
        )
    }

    private static func parseHamariWeb(_ html: String) -> Quote? {
        let summary = capture(#"<meta\s+name="description"\s+content="([^"]+)""#, in: html)
        let text = summary ?? String(html.prefix(4000))
        let petrol = sane(
            capture(#"petrol price in pakistan is\s*(?:<b>)?\s*Rs\.?\s*([\d.]+)"#, in: text)
                .flatMap(Double.init)
        )
        let diesel = sane(
            capture(#"diesel\s*Rs\.?\s*([\d.]+)"#, in: text).flatMap(Double.init)
        )
        guard petrol != nil || diesel != nil else { return nil }
        return Quote(source: "HamariWeb", petrol: petrol, diesel: diesel, highOctane: nil, effectiveDate: nil)
    }

    // MARK: - Helpers

    private static func capture(_ pattern: String, in text: String, group: Int = 1) -> String? {
        guard let regex = try? NSRegularExpression(
            pattern: pattern,
            options: [.caseInsensitive, .dotMatchesLineSeparators]
        ) else { return nil }
        let range = NSRange(text.startIndex..<text.endIndex, in: text)
        guard let match = regex.firstMatch(in: text, options: [], range: range),
              match.numberOfRanges > group,
              let captured = Range(match.range(at: group), in: text) else { return nil }
        return String(text[captured])
    }

    private static func sane(_ value: Double?) -> Double? {
        guard let value, value >= minPrice, value <= maxPrice else { return nil }
        return value
    }

    private static func median(_ values: [Double]) -> Double? {
        guard !values.isEmpty else { return nil }
        let sorted = values.sorted()
        let middle = sorted.count / 2
        let value = sorted.count % 2 == 1
            ? sorted[middle]
            : (sorted[middle - 1] + sorted[middle]) / 2
        return round2(value)
    }

    private static func round2(_ value: Double) -> Double {
        (value * 100).rounded() / 100
    }
}

// MARK: - Fuel Price Service

/// Fuel price fetcher: cross-checked national market rates with an offline cache.
///
/// Primary source is `PakistanFuelPriceSources` (PSO, Shell, APL, PetrolRateToday,
/// HamariWeb). The Zyphuel website JSON and `/order` page remain as secondary
/// fallbacks, and the last verified constants only when everything is unreachable.
actor FuelPriceService {

    static let shared = FuelPriceService()

    static let authorizedUrl = URL(string: "https://zyphuel.netlify.app/order")!
    static let liveJsonUrl = URL(string: "https://zyphuel.netlify.app/fuelPricesLive.json")!

    // Last verified national retail rates (08-Dec-2026). Already final pump
    // prices, so no markup is added anywhere in the app.
    private let verifiedPetrolPrice = 315.0
    private let verifiedDieselPrice = 341.0
    private let verifiedHighOctanePrice = 385.0
    private let websiteMarkup = 5.0
    private let pumpRateMarkup = 0.0

    // MARK: - Public API

    /// Fetches the current national retail rates: the cross-checked market
    /// consensus first, then the website JSON, then the `/order` page, and the
    /// verified constants only when everything fails (`isLive = false`).
    func fetchAuthorizedPrices() async -> FuelPriceFetchResult {
        if let consensus = await PakistanFuelPriceSources.fetchConsensus() {
            let octaneText = consensus.highOctane.map { String($0) } ?? "-"
            print(
                "FuelPriceService market consensus: petrol=\(consensus.petrol) "
                + "(\(consensus.agreeingPetrol) sources), diesel=\(consensus.diesel) "
                + "(\(consensus.agreeingDiesel) sources), octane=\(octaneText) "
                + "(\(consensus.agreeingOctane) sources) [\(consensus.sourceSummary)]"
            )
            return FuelPriceFetchResult(
                petrol: consensus.petrol,
                diesel: consensus.diesel,
                highOctane: consensus.highOctane ?? verifiedHighOctanePrice,
                source: consensus.sourceSummary,
                effectiveDate: consensus.effectiveDate ?? "Live market rates",
                isLive: true
            )
        }

        if let live = await fetchLiveJsonPrices() {
            return live
        }

        var request = URLRequest(url: Self.authorizedUrl)
        request.setValue("Mozilla/5.0 (Zyphuel iOS Official)", forHTTPHeaderField: "User-Agent")
        request.setValue("text/html,application/xhtml+xml,*/*", forHTTPHeaderField: "Accept")
        request.timeoutInterval = 15

        do {
            let (data, response) = try await URLSession.shared.data(for: request)
            if let httpResponse = response as? HTTPURLResponse, httpResponse.statusCode == 200,
               let html = String(data: data, encoding: .utf8), !html.isEmpty {
                let petrol = extractPrice(from: html, pattern: #"Petrol.{0,200}?Rs\.?\s*(\d{2,4}(?:\.\d{1,2})?)(?:<[^>]+>)*\s*/\s*L"#)
                    ?? extractPrice(from: html, pattern: #"Petrol.{0,300}?Rs\.?\s*(\d{2,4}(?:\.\d{1,2})?)\s*/\s*L"#)
                let diesel = extractPrice(from: html, pattern: #"Diesel.{0,200}?Rs\.?\s*(\d{2,4}(?:\.\d{1,2})?)(?:<[^>]+>)*\s*/\s*L"#)
                    ?? extractPrice(from: html, pattern: #"Diesel.{0,300}?Rs\.?\s*(\d{2,4}(?:\.\d{1,2})?)\s*/\s*L"#)
                let octane = extractPrice(from: html, pattern: #"High-?Octane.{0,200}?Rs\.?\s*(\d{2,4}(?:\.\d{1,2})?)(?:<[^>]+>)*\s*/\s*L"#)
                    ?? extractPrice(from: html, pattern: #"High-?Octane.{0,300}?Rs\.?\s*(\d{2,4}(?:\.\d{1,2})?)\s*/\s*L"#)

                // A partial parse must never be treated as a live update; it could
                // overwrite a good offline cache with fallback constants.
                if let petrol, let diesel, let octane,
                   petrol >= 150 && petrol <= 600,
                   diesel >= 150 && diesel <= 600,
                   octane >= 150 && octane <= 600 {
                    let published = extractPublishedDate(from: html)
                    return FuelPriceFetchResult(
                        petrol: petrol,
                        diesel: diesel,
                        highOctane: octane,
                        source: "Website: zyphuel.netlify.app/order",
                        effectiveDate: published ?? "Live website rate",
                        isLive: true
                    )
                }
            }
        } catch {
            // Safe fallback to verified rates
        }

        return FuelPriceFetchResult(
            petrol: verifiedPetrolPrice,
            diesel: verifiedDieselPrice,
            highOctane: verifiedHighOctanePrice,
            source: "Last verified market rates (all sources unreachable)",
            effectiveDate: "Last verified national rates (08-Dec-2026)",
            isLive: false
        )
    }

    /// Reads the website's published JSON base rates. The website applies its own
    /// Rs. 5.00/L markup server-side, so the app does not add any markup. Returns
    /// nil on any failure.
    private func fetchLiveJsonPrices() async -> FuelPriceFetchResult? {
        var request = URLRequest(url: Self.liveJsonUrl)
        request.setValue("Mozilla/5.0 (Zyphuel iOS Official)", forHTTPHeaderField: "User-Agent")
        request.setValue("application/json", forHTTPHeaderField: "Accept")
        request.timeoutInterval = 15

        do {
            let (data, response) = try await URLSession.shared.data(for: request)
            guard let http = response as? HTTPURLResponse, http.statusCode == 200,
                  let root = try JSONSerialization.jsonObject(with: data) as? [String: Any],
                  let prices = root["prices"] as? [String: Any],
                  let petrolBase = (prices["petrol"] as? NSNumber)?.doubleValue,
                  let dieselBase = (prices["diesel"] as? NSNumber)?.doubleValue,
                  let octaneBase = (prices["highOctane"] as? NSNumber)?.doubleValue else {
                return nil
            }

            // The website applies its own Rs. 5.00/L markup server-side.
            // App-side pumpRateMarkup is 0.00 — final prices shown as-is.
            guard petrolBase >= 150, petrolBase <= 600,
                  dieselBase >= 150, dieselBase <= 600,
                  octaneBase >= 150, octaneBase <= 600 else {
                return nil
            }

            let updated = (root["lastUpdated"] as? String).flatMap { $0.isEmpty ? nil : $0 }
            return FuelPriceFetchResult(
                petrol: petrolBase,
                diesel: dieselBase,
                highOctane: octaneBase,
                source: "Website live JSON (base prices)",
                effectiveDate: updated.map { "Website updated \($0)" } ?? "Live website JSON",
                isLive: true
            )
        } catch {
            return nil
        }
    }

    private func extractPublishedDate(from html: String) -> String? {
        let pattern = #"Last updated:?.{0,200}?([0-9]{1,2}\s+[A-Za-z]+\s+[0-9]{4})"#
        guard let regex = try? NSRegularExpression(pattern: pattern, options: [.caseInsensitive, .dotMatchesLineSeparators]) else {
            return nil
        }
        let range = NSRange(html.startIndex..<html.endIndex, in: html)
        guard let match = regex.firstMatch(in: html, options: [], range: range),
              match.numberOfRanges > 1,
              let dateRange = Range(match.range(at: 1), in: html) else {
            return nil
        }
        return "Website updated \(String(html[dateRange]))"
    }

    private func extractPrice(from html: String, pattern: String) -> Double? {
        guard let regex = try? NSRegularExpression(pattern: pattern, options: [.caseInsensitive, .dotMatchesLineSeparators]) else {
            return nil
        }
        let range = NSRange(html.startIndex..<html.endIndex, in: html)
        guard let match = regex.firstMatch(in: html, options: [], range: range),
              match.numberOfRanges > 1,
              let priceRange = Range(match.range(at: 1), in: html) else {
            return nil
        }
        let priceStr = String(html[priceRange])
        return Double(priceStr)
    }
}
