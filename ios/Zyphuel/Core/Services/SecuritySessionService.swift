import Combine
import FirebaseFirestore
import Foundation
import UIKit

/// Local numeric PIN policy. PINs are never sent to Firebase; only a PBKDF2 hash is kept
/// in the device-only Keychain, scoped to the signed-in Firebase UID.
enum SecurityPINPolicy {
    static func isValid(_ value: String) -> Bool {
        let bytes = Array(value.utf8)
        return (6...8).contains(bytes.count)
            && bytes.allSatisfy { (48...57).contains($0) }
            && Set(bytes).count > 1
    }
}

enum SecurityPINError: LocalizedError {
    case invalidPIN
    case storageFailure

    var errorDescription: String? {
        switch self {
        case .invalidPIN: return "Choose a 6–8 digit PIN with at least two different digits."
        case .storageFailure: return "The PIN could not be saved securely on this device."
        }
    }
}

struct SecurityDeviceRecord: Identifiable, Equatable {
    let id: String
    let ownerUid: String
    let deviceId: String
    let deviceName: String
    let platform: String
    let authMethod: String
    let revoked: Bool
    let isTrusted: Bool
    let lastActiveAt: Date
    let createdAt: Date

    static func documentID(ownerUID: String, deviceID: String) -> String {
        "\(ownerUID)_\(deviceID)"
    }

    init?(id: String, data: [String: Any]) {
        guard let ownerUid = data["ownerUid"] as? String,
              let deviceId = data["deviceId"] as? String else { return nil }
        self.id = id
        self.ownerUid = ownerUid
        self.deviceId = deviceId
        self.deviceName = data["deviceName"] as? String ?? "iPhone / iPad"
        self.platform = data["platform"] as? String ?? "iOS"
        self.authMethod = data["authMethod"] as? String ?? "unknown"
        self.revoked = data["revoked"] as? Bool ?? false
        self.isTrusted = data["isTrusted"] as? Bool ?? false
        self.lastActiveAt = FirestoreMapper.date(from: data["lastActiveAt"]) ?? .distantPast
        self.createdAt = FirestoreMapper.date(from: data["createdAt"]) ?? .distantPast
    }
}

struct SecurityLoginEvent: Identifiable, Equatable {
    let id: String
    let deviceId: String
    let deviceName: String
    let platform: String
    let authMethod: String
    let eventAt: Date
    let success: Bool

    init?(id: String, data: [String: Any]) {
        guard data["deviceId"] is String else { return nil }
        self.id = id
        self.deviceId = data["deviceId"] as? String ?? ""
        self.deviceName = data["deviceName"] as? String ?? "Unknown device"
        self.platform = data["platform"] as? String ?? "iOS"
        self.authMethod = data["authMethod"] as? String ?? "unknown"
        self.eventAt = FirestoreMapper.date(from: data["eventAt"]) ?? .distantPast
        self.success = data["success"] as? Bool ?? false
    }
}

@MainActor
final class SecuritySessionService: ObservableObject {
    @Published private(set) var devices: [SecurityDeviceRecord] = []
    @Published private(set) var loginHistory: [SecurityLoginEvent] = []
    @Published private(set) var currentUID: String?
    @Published private(set) var currentDeviceID: String?
    @Published var errorMessage: String?

    /// Invoked only when the active device record is explicitly revoked elsewhere or here.
    var onCurrentSessionRevoked: (() -> Void)?

    private lazy var db = Firestore.firestore()
    private var devicesListener: ListenerRegistration?
    private var historyListener: ListenerRegistration?
    private var currentSessionListener: ListenerRegistration?

    static let devicesCollection = "device_sessions"
    static let historyCollection = "login_history"

    private var deviceID: String {
        let key = "security.device_id"
        if let existing = KeychainStore.get(account: key), !existing.isEmpty { return existing }
        let generated = UIDevice.current.identifierForVendor?.uuidString ?? UUID().uuidString
        _ = KeychainStore.set(generated, account: key)
        return generated
    }

    var thisDeviceID: String { deviceID }

    func startSession(uid: String, authMethod: String, allowRevokedReset: Bool = false) async {
        guard !uid.isEmpty else { return }
        stopObserving()
        currentUID = uid
        currentDeviceID = deviceID
        let id = SecurityDeviceRecord.documentID(ownerUID: uid, deviceID: deviceID)
        let reference = db.collection(Self.devicesCollection).document(id)
        do {
            let previous = try await reference.getDocument()
            let wasRevoked = previous.data()?["revoked"] as? Bool ?? false
            guard !wasRevoked || allowRevokedReset else {
                onCurrentSessionRevoked?()
                return
            }
            let trusted = previous.data()?["isTrusted"] as? Bool ?? true
            var payload: [String: Any] = [
                "ownerUid": uid,
                "deviceId": deviceID,
                "deviceName": Self.deviceName,
                "platform": "iOS",
                "authMethod": authMethod,
                "revoked": false,
                "isTrusted": trusted,
                "lastActiveAt": FieldValue.serverTimestamp()
            ]
            if !previous.exists { payload["createdAt"] = FieldValue.serverTimestamp() }
            try await reference.setData(payload, merge: true)
            observe(uid: uid, sessionDocumentID: id)
            do {
                try await db.collection(Self.historyCollection).addDocument(data: [
                    "ownerUid": uid,
                    "deviceId": deviceID,
                    "deviceName": Self.deviceName,
                    "platform": "iOS",
                    "authMethod": authMethod,
                    "eventAt": FieldValue.serverTimestamp(),
                    "success": true
                ])
            } catch {
                errorMessage = error.localizedDescription
            }
        } catch {
            errorMessage = error.localizedDescription
        }
    }

    func recordActivity() {
        guard let uid = currentUID, let deviceID = currentDeviceID else { return }
        let id = SecurityDeviceRecord.documentID(ownerUID: uid, deviceID: deviceID)
        db.collection(Self.devicesCollection).document(id).setData([
            "ownerUid": uid,
            "deviceId": deviceID,
            "lastActiveAt": FieldValue.serverTimestamp()
        ], merge: true) { [weak self] error in
            if let error { Task { @MainActor in self?.errorMessage = error.localizedDescription } }
        }
    }

    func setTrusted(_ trusted: Bool, for device: SecurityDeviceRecord) async {
        guard device.ownerUid == currentUID else { return }
        do {
            try await db.collection(Self.devicesCollection).document(device.id).setData([
                "ownerUid": device.ownerUid,
                "deviceId": device.deviceId,
                "isTrusted": trusted,
                "lastActiveAt": FieldValue.serverTimestamp()
            ], merge: true)
        } catch {
            errorMessage = error.localizedDescription
        }
    }

    func revoke(_ device: SecurityDeviceRecord) async {
        guard device.ownerUid == currentUID else { return }
        do {
            try await db.collection(Self.devicesCollection).document(device.id).setData([
                "ownerUid": device.ownerUid,
                "deviceId": device.deviceId,
                "revoked": true,
                "isTrusted": false,
                "lastActiveAt": FieldValue.serverTimestamp()
            ], merge: true)
            if device.deviceId == currentDeviceID { onCurrentSessionRevoked?() }
        } catch {
            errorMessage = error.localizedDescription
        }
    }

    func endSession() {
        stopObserving()
        currentUID = nil
        currentDeviceID = nil
        devices = []
        loginHistory = []
    }

    private func observe(uid: String, sessionDocumentID: String) {
        devicesListener = db.collection(Self.devicesCollection)
            .whereField("ownerUid", isEqualTo: uid)
            .addSnapshotListener { [weak self] snapshot, error in
                if let error {
                    Task { @MainActor in self?.errorMessage = error.localizedDescription }
                    return
                }
                let records = snapshot?.documents.compactMap {
                    SecurityDeviceRecord(id: $0.documentID, data: $0.data())
                }.sorted { $0.lastActiveAt > $1.lastActiveAt } ?? []
                Task { @MainActor in self?.devices = records }
            }
        historyListener = db.collection(Self.historyCollection)
            .whereField("ownerUid", isEqualTo: uid)
            .addSnapshotListener { [weak self] snapshot, error in
                if let error {
                    Task { @MainActor in self?.errorMessage = error.localizedDescription }
                    return
                }
                let events = snapshot?.documents.compactMap {
                    SecurityLoginEvent(id: $0.documentID, data: $0.data())
                }.sorted { $0.eventAt > $1.eventAt }.prefix(50).map { $0 } ?? []
                Task { @MainActor in self?.loginHistory = events }
            }
        currentSessionListener = db.collection(Self.devicesCollection).document(sessionDocumentID)
            .addSnapshotListener { [weak self] snapshot, _ in
                guard snapshot?.data()?["revoked"] as? Bool == true else { return }
                Task { @MainActor in self?.onCurrentSessionRevoked?() }
            }
    }

    private func stopObserving() {
        devicesListener?.remove(); devicesListener = nil
        historyListener?.remove(); historyListener = nil
        currentSessionListener?.remove(); currentSessionListener = nil
    }

    private static var deviceName: String {
        let name = UIDevice.current.name.trimmingCharacters(in: .whitespacesAndNewlines)
        return SecurityValidator.sanitised(name.isEmpty ? "iOS device" : name, maxLength: 80)
    }
}

enum SecurityPINStore {
    private static func account(for uid: String) -> String { "security.pin.hash.\(uid)" }

    static func isSet(for uid: String) -> Bool {
        KeychainStore.get(account: account(for: uid)) != nil
    }

    static func save(_ pin: String, for uid: String) async throws {
        guard SecurityPINPolicy.isValid(pin), !uid.isEmpty else { throw SecurityPINError.invalidPIN }
        let encoded = try await Task.detached(priority: .userInitiated) {
            try PasswordHasher.hash(pin)
        }.value
        guard KeychainStore.set(encoded, account: account(for: uid)) else {
            throw SecurityPINError.storageFailure
        }
    }

    static func verify(_ pin: String, for uid: String) async -> Bool {
        guard SecurityPINPolicy.isValid(pin),
              let encoded = KeychainStore.get(account: account(for: uid)) else { return false }
        return await Task.detached(priority: .userInitiated) {
            PasswordHasher.verify(pin, against: encoded)
        }.value
    }
}
