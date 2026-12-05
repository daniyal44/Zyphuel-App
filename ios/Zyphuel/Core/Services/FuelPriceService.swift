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

// MARK: - Fuel Price Service

/// Single-source fuel price fetcher using authorized Zyphuel website.
/// Fetches live prices from https://zyphuel.netlify.app/order
/// Prices are final customer retail prices inclusive of service margin.
/// Prohibited sources (Fuel Track Mate, PSO, Shell) are permanently removed.
actor FuelPriceService {

    static let shared = FuelPriceService()

    static let authorizedUrl = URL(string: "https://zyphuel.netlify.app/order")!
    static let liveJsonUrl = URL(string: "https://zyphuel.netlify.app/fuelPricesLive.json")!

    // Final customer prices displayed on the authorized website
    // (base 312/331/345 + website's Rs. 5.00/L markup).
    private let verifiedPetrolPrice = 317.0
    private let verifiedDieselPrice = 336.0
    private let verifiedHighOctanePrice = 350.0
    private let websiteMarkup = 5.0

    // MARK: - Public API

    /// Fetches live rates from the authorized Zyphuel website.
    /// JSON base rates + website markup first; `/order` visible (already final)
    /// prices second; verified constants only when both fail.
    func fetchAuthorizedPrices() async -> FuelPriceFetchResult {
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
            source: "Website: zyphuel.netlify.app/order (last verified)",
            effectiveDate: "04 December 2026 (Verified)",
            isLive: false
        )
    }

    /// Reads the website's published JSON base rates and applies the website's
    /// Rs. 5.00/L markup once. Returns nil on any failure.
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

            let petrol = petrolBase + websiteMarkup
            let diesel = dieselBase + websiteMarkup
            let octane = octaneBase + websiteMarkup
            guard petrol >= 150, petrol <= 600,
                  diesel >= 150, diesel <= 600,
                  octane >= 150, octane <= 600 else {
                return nil
            }

            let updated = (root["lastUpdated"] as? String).flatMap { $0.isEmpty ? nil : $0 }
            return FuelPriceFetchResult(
                petrol: petrol,
                diesel: diesel,
                highOctane: octane,
                source: "Website live JSON (+Rs.5/L)",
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
