import SwiftUI

struct SecuritySettingsView: View {
    @EnvironmentObject private var appState: AppState
    @EnvironmentObject private var biometrics: BiometricLock
    @Environment(\.dismiss) private var dismiss

    @State private var currentPIN = ""
    @State private var newPIN = ""
    @State private var confirmPIN = ""
    @State private var hasPIN = false
    @State private var isWorking = false
    @State private var message: String?
    @State private var revokeTarget: SecurityDeviceRecord?

    private var uid: String { appState.auth.currentUID }

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(spacing: 14) {
                    biometricCard
                    pinCard
                    devicesCard
                    historyCard
                    revocationNotice
                }
                .padding(16)
                .padding(.bottom, 24)
            }
            .background(ZyphuelColor.background.ignoresSafeArea())
            .navigationTitle("Security & Sessions")
            .navigationBarTitleDisplayMode(.inline)
            .zyphuelNavBar()
            .toolbar {
                ToolbarItem(placement: .confirmationAction) {
                    Button("Done") { dismiss() }
                }
            }
            .onAppear { hasPIN = SecurityPINStore.isSet(for: uid) }
            .confirmationDialog(
                "Revoke this app session?",
                isPresented: Binding(
                    get: { revokeTarget != nil },
                    set: { if !$0 { revokeTarget = nil } }
                ),
                titleVisibility: .visible
            ) {
                Button("Revoke session", role: .destructive) {
                    guard let device = revokeTarget else { return }
                    revokeTarget = nil
                    Task { await appState.securitySessions.revoke(device) }
                }
                Button("Cancel", role: .cancel) { revokeTarget = nil }
            } message: {
                Text("This revokes Zyphuel's application session for that device. It does not revoke Firebase credentials or refresh tokens.")
            }
            .alert("Security", isPresented: Binding(
                get: { message != nil },
                set: { if !$0 { message = nil } }
            )) {
                Button("OK", role: .cancel) { message = nil }
            } message: {
                Text(message ?? "")
            }
        }
    }

    private var biometricCard: some View {
        VStack(alignment: .leading, spacing: 10) {
            SectionHeader(title: "Biometric protection", subtitle: biometrics.biometryLabel)
            securityActionRow(
                title: "App lock",
                detail: "Require Face ID / Touch ID after Zyphuel returns from the background.",
                value: biometrics.isEnabled ? "On" : "Off",
                testID: "security_biometric_lock"
            ) {
                Task { await toggleAppLock() }
            }
            Divider()
            securityActionRow(
                title: "Checkout confirmation",
                detail: "Verify biometrics before submitting a fuel order.",
                value: biometrics.isCheckoutEnabled ? "On" : "Off",
                testID: "security_biometric_checkout"
            ) {
                Task { await toggleCheckoutBiometrics() }
            }
            if let lastError = biometrics.lastError {
                Text(lastError)
                    .font(.system(size: 11))
                    .foregroundStyle(ZyphuelColor.danger)
            }
        }
        .zyphuelCard()
    }

    private var pinCard: some View {
        VStack(alignment: .leading, spacing: 10) {
            SectionHeader(
                title: hasPIN ? "Security PIN" : "Create a security PIN",
                subtitle: "6–8 digits • protected by PBKDF2 and stored in this device's Keychain"
            )

            if hasPIN {
                SecureField("Current PIN", text: $currentPIN)
                    .textContentType(.password)
                    .keyboardType(.numberPad)
                    .textFieldStyle(.roundedBorder)
                    .accessibilityIdentifier("security_current_pin")
                Button {
                    Task { await verifyPIN() }
                } label: {
                    Label("Verify PIN", systemImage: "checkmark.shield")
                        .font(.system(size: 12, weight: .semibold))
                }
                .buttonStyle(SecondaryButtonStyle())
                .accessibilityIdentifier("security_verify_pin")
            }

            SecureField(hasPIN ? "New PIN" : "New 6–8 digit PIN", text: $newPIN)
                .textContentType(.newPassword)
                .keyboardType(.numberPad)
                .textFieldStyle(.roundedBorder)
                .accessibilityIdentifier("security_new_pin")
            SecureField("Confirm PIN", text: $confirmPIN)
                .textContentType(.newPassword)
                .keyboardType(.numberPad)
                .textFieldStyle(.roundedBorder)
                .accessibilityIdentifier("security_confirm_pin")

            Button {
                Task { await savePIN() }
            } label: {
                if isWorking {
                    ProgressView().tint(.white)
                } else {
                    Text(hasPIN ? "Change PIN" : "Create PIN")
                }
            }
            .buttonStyle(PrimaryButtonStyle(enabled: !isWorking))
            .disabled(isWorking)
            .accessibilityIdentifier("security_save_pin")

            Text("Your PIN and PIN hash are not uploaded to Firebase.")
                .font(.system(size: 10))
                .foregroundStyle(ZyphuelColor.textSecondary)
        }
        .zyphuelCard()
    }

    private var devicesCard: some View {
        VStack(alignment: .leading, spacing: 10) {
            SectionHeader(title: "Devices & sessions", subtitle: "Owned records for your signed-in UID")
            if appState.securitySessions.devices.isEmpty {
                Text(appState.securitySessions.errorMessage ?? "No device session records yet.")
                    .font(.system(size: 12))
                    .foregroundStyle(ZyphuelColor.textSecondary)
            }
            ForEach(appState.securitySessions.devices) { device in
                VStack(alignment: .leading, spacing: 8) {
                    HStack(alignment: .top) {
                        Image(systemName: device.deviceId == appState.securitySessions.currentDeviceID
                              ? "iphone.gen3" : "laptopcomputer.and.iphone")
                            .foregroundStyle(ZyphuelColor.brand)
                        VStack(alignment: .leading, spacing: 3) {
                            Text(device.deviceName)
                                .font(.system(size: 13, weight: .semibold))
                                .foregroundStyle(ZyphuelColor.textPrimary)
                            Text("\(device.platform) • \(device.authMethod) • Last active \(dateLabel(device.lastActiveAt))")
                                .font(.system(size: 10))
                                .foregroundStyle(ZyphuelColor.textSecondary)
                            if device.deviceId == appState.securitySessions.currentDeviceID {
                                BadgePill(text: "THIS DEVICE", color: ZyphuelColor.brand)
                            }
                        }
                        Spacer(minLength: 0)
                    }
                    HStack(spacing: 8) {
                        Button(device.isTrusted ? "Trusted" : "Mark trusted") {
                            Task { await appState.securitySessions.setTrusted(!device.isTrusted, for: device) }
                        }
                        .font(.system(size: 10, weight: .semibold))
                        .foregroundStyle(device.isTrusted ? ZyphuelColor.success : ZyphuelColor.brand)
                        .disabled(device.revoked)
                        .accessibilityIdentifier("security_trust_\(device.id)")

                        Spacer()

                        if device.revoked {
                            Text("Revoked")
                                .font(.system(size: 10, weight: .semibold))
                                .foregroundStyle(ZyphuelColor.danger)
                        } else {
                            Button("Revoke session", role: .destructive) {
                                revokeTarget = device
                            }
                            .font(.system(size: 10, weight: .semibold))
                            .accessibilityIdentifier("security_revoke_\(device.id)")
                        }
                    }
                }
                .padding(.vertical, 7)
                if device.id != appState.securitySessions.devices.last?.id { Divider() }
            }
        }
        .zyphuelCard()
    }

    private var historyCard: some View {
        VStack(alignment: .leading, spacing: 10) {
            SectionHeader(title: "Login history", subtitle: "Most recent 50 successful sign-ins")
            if appState.securitySessions.loginHistory.isEmpty {
                Text("No login history has been recorded for this account yet.")
                    .font(.system(size: 12))
                    .foregroundStyle(ZyphuelColor.textSecondary)
            }
            ForEach(appState.securitySessions.loginHistory) { event in
                HStack(alignment: .top, spacing: 9) {
                    Image(systemName: event.success ? "checkmark.circle.fill" : "xmark.circle.fill")
                        .foregroundStyle(event.success ? ZyphuelColor.success : ZyphuelColor.danger)
                    VStack(alignment: .leading, spacing: 3) {
                        Text(event.success ? "Successful sign-in" : "Unsuccessful sign-in")
                            .font(.system(size: 12, weight: .semibold))
                        Text("\(event.deviceName) • \(event.platform) • \(event.authMethod)")
                            .font(.system(size: 10))
                            .foregroundStyle(ZyphuelColor.textSecondary)
                        Text(dateLabel(event.eventAt))
                            .font(.system(size: 10))
                            .foregroundStyle(ZyphuelColor.textSecondary)
                    }
                    Spacer(minLength: 0)
                }
                .padding(.vertical, 4)
            }
        }
        .zyphuelCard()
    }

    private var revocationNotice: some View {
        Label {
            Text("Session revocation is app-level only. This client cannot revoke Firebase refresh tokens or guarantee backend credential revocation.")
                .font(.system(size: 10))
                .fixedSize(horizontal: false, vertical: true)
        } icon: {
            Image(systemName: "info.circle.fill")
        }
        .foregroundStyle(ZyphuelColor.textSecondary)
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(12)
        .background(RoundedRectangle(cornerRadius: 12).fill(Color.white))
    }

    private func securityActionRow(
        title: String,
        detail: String,
        value: String,
        testID: String,
        action: @escaping () -> Void
    ) -> some View {
        Button(action: action) {
            HStack(alignment: .top, spacing: 10) {
                VStack(alignment: .leading, spacing: 3) {
                    Text(title)
                        .font(.system(size: 13, weight: .semibold))
                        .foregroundStyle(ZyphuelColor.textPrimary)
                    Text(detail)
                        .font(.system(size: 10))
                        .foregroundStyle(ZyphuelColor.textSecondary)
                        .fixedSize(horizontal: false, vertical: true)
                }
                Spacer(minLength: 8)
                Text(value)
                    .font(.system(size: 11, weight: .bold))
                    .foregroundStyle(ZyphuelColor.brand)
            }
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityIdentifier(testID)
    }

    private func toggleAppLock() async {
        if biometrics.isEnabled {
            biometrics.setEnabled(false)
            message = "Biometric app lock disabled."
        } else if await biometrics.enableLockWithBiometrics() {
            message = "Biometric app lock enabled. Zyphuel will lock whenever it enters the background."
        } else {
            message = biometrics.lastError ?? "Biometric opt-in was not completed."
        }
    }

    private func toggleCheckoutBiometrics() async {
        if biometrics.isCheckoutEnabled {
            biometrics.setCheckoutEnabled(false)
            message = "Biometric checkout confirmation disabled."
            return
        }
        guard biometrics.isBiometryAvailable else {
            message = "This device has no enrolled Face ID or Touch ID."
            return
        }
        guard await biometrics.authenticate(reason: "Enable biometric verification for fuel checkout") else {
            message = biometrics.lastError ?? "Biometric verification was not completed."
            return
        }
        biometrics.setCheckoutEnabled(true)
        message = "Biometric verification will be required before each order submission."
    }

    private func verifyPIN() async {
        guard !uid.isEmpty else { message = "Sign in again before managing your PIN."; return }
        isWorking = true
        defer { isWorking = false }
        let valid = await SecurityPINStore.verify(currentPIN, for: uid)
        message = valid ? "PIN verified." : "That PIN did not match."
    }

    private func savePIN() async {
        guard !uid.isEmpty else { message = "Sign in again before managing your PIN."; return }
        guard SecurityPINPolicy.isValid(newPIN) else {
            message = SecurityPINError.invalidPIN.localizedDescription
            return
        }
        guard newPIN == confirmPIN else { message = "The new PIN entries do not match."; return }
        isWorking = true
        defer { isWorking = false }
        if hasPIN, !(await SecurityPINStore.verify(currentPIN, for: uid)) {
            message = "Verify your current PIN before changing it."
            return
        }
        do {
            try await SecurityPINStore.save(newPIN, for: uid)
            hasPIN = true
            currentPIN = ""
            newPIN = ""
            confirmPIN = ""
            message = "PIN saved securely on this device."
        } catch {
            message = error.localizedDescription
        }
    }

    private func dateLabel(_ date: Date) -> String {
        guard date != .distantPast else { return "time unavailable" }
        return date.formatted(date: .abbreviated, time: .shortened)
    }
}
