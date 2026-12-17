import SwiftUI

/// Customer login / sign-up matching the current mockup layout.
/// Email and password with inline visibility toggle, Forgot Password link,
/// Log In button, OR CONTINUE WITH divider, Continue with Google button,
/// Biometric Login with the fingerprint icon, and a Register as Customer footer link.
struct CustomerLoginView: View {
    @EnvironmentObject private var appState: AppState
    @EnvironmentObject private var language: LanguageManager

    @State private var email = ""
    @State private var password = ""
    @State private var passwordVisible = false
    @State private var isSigningIn = false
    @State private var errorMessage: String?

    private var canSubmit: Bool {
        !email.isEmpty && !password.isEmpty
    }

    var body: some View {
        ScrollView {
            VStack(spacing: 18) {
                header

                formCard

                googleButton

                biometricRow

                footerLink
            }
            .padding(.horizontal, 18)
            .padding(.bottom, 28)
        }
        .background(ZyphuelColor.background.ignoresSafeArea())
        .scrollDismissesKeyboard(.interactively)
        .navigationBarHidden(true)
        .alert("Unable to continue", isPresented: Binding(
            get: { errorMessage != nil },
            set: { if !$0 { errorMessage = nil } }
        )) {
            Button("OK", role: .cancel) { errorMessage = nil }
        } message: {
            Text(errorMessage ?? "")
        }
        .task {
            errorMessage = nil
        }
    }

    // MARK: Header

    private var header: some View {
        VStack(spacing: 10) {
            Image(systemName: "fuelpump.fill")
                .font(.system(size: 30, weight: .semibold))
                .foregroundStyle(.white)
                .padding(16)
                .background(Circle().fill(.white.opacity(0.15)))

            Text("Zyphuel")
                .font(.system(size: 30, weight: .bold))
                .foregroundStyle(.white)
            Text("Doorstep fuel & auto care • Lahore")
                .font(.system(size: 13, weight: .medium))
                .foregroundStyle(.white.opacity(0.8))
        }
        .frame(maxWidth: .infinity)
        .padding(.top, 46)
        .padding(.bottom, 20)
        .background(
            LinearGradient(
                colors: [ZyphuelColor.navy, ZyphuelColor.brandDark, ZyphuelColor.ocean],
                startPoint: .topLeading, endPoint: .bottomTrailing
            )
            .ignoresSafeArea(edges: .top)
        )
    }

    // MARK: Form

    private var formCard: some View {
        VStack(spacing: 14) {
            Text("Customer Login Form")
                .font(.system(size: 22, weight: .bold))
                .foregroundStyle(ZyphuelColor.textPrimary)

            LabeledField(label: "Email", placeholder: "Email Address", text: $email,
                         keyboard: .emailAddress, autocapitalise: .never)

            LabeledField(label: "Password", placeholder: "Password", text: $password,
                         isSecure: true, autocapitalise: .never)

            HStack {
                Spacer()
                Button("Forgot Password?") { errorMessage = "Forgot password tapped — implement reset flow." }
                    .font(.system(size: 12, weight: .semibold))
                    .foregroundStyle(ZyphuelColor.brand)
            }

            Button {
                Task { await signIn() }
            } label: {
                if isSigningIn {
                    ProgressView().tint(.white)
                } else {
                    Text("Log In")
                }
            }
            .buttonStyle(PrimaryButtonStyle(enabled: canSubmit))
            .disabled(!canSubmit || isSigningIn)

            DividerWithLabel(label: "OR CONTINUE WITH")
        }
        .padding(18)
        .background(RoundedRectangle(cornerRadius: 20, style: .continuous).fill(Color.white))
        .shadow(color: .black.opacity(0.05), radius: 12, y: 4)
    }

    // MARK: Google

    private var googleButton: some View {
        VStack(spacing: 10) {
            HStack {
                Rectangle().fill(ZyphuelColor.border).frame(height: 1)
                Text("or").font(.system(size: 11)).foregroundStyle(ZyphuelColor.textSecondary)
                Rectangle().fill(ZyphuelColor.border).frame(height: 1)
            }

            Button {
                Task { await signInWithGoogle() }
            } label: {
                HStack(spacing: 9) {
                    Image(uiImage: UIImage(named: "googleIcon") ?? UIImage(systemName: "globe")!)
                        .font(.system(size: 15, weight: .semibold))
                    Text("Continue with Google")
                        .font(.system(size: 15, weight: .semibold))
                }
                .foregroundStyle(ZyphuelColor.textPrimary)
                .frame(maxWidth: .infinity)
                .padding(.vertical, 13)
                .background(
                    RoundedRectangle(cornerRadius: 14, style: .continuous)
                        .stroke(ZyphuelColor.border, lineWidth: 1.2)
                )
            }
            .disabled(!ZyphuelColor.background.isRepresentable || isSigningIn)
            .opacity(isSigningIn ? 0.5 : 1)
        }
        .padding(.horizontal, 18)
    }

    // MARK: Biometric

    private var biometricRow: some View {
        VStack(spacing: 10) {
            Button {
                errorMessage = "Biometric login tapped — implement biometric prompt."
            } label: {
                VStack(spacing: 8) {
                    Image(uiImage: UIImage(named: "biometricIcon") ?? UIImage(systemName: "fingerprint.fill")!)
                        .resizable()
                        .scaledToFit()
                        .foregroundStyle(ZyphuelColor.brand)
                        .frame(width: 44, height: 44)
                        .background(Circle().fill(ZyphuelColor.brand.opacity(0.12)))
                        .overlay(Circle().stroke(ZyphuelColor.brand, lineWidth: 1.5))
                }
            }
            .buttonStyle(.plain)

            Text("Biometric Login")
                .font(.system(size: 14, weight: .medium))
                .foregroundStyle(ZyphuelColor.brand)
        }
        .frame(maxWidth: .infinity)
        .padding(.vertical, 6)
    }

    // MARK: Footer

    private var footerLink: some View {
        VStack(spacing: 6) {
            Text("Zyphuel is an early-stage Lahore startup. Deliveries operate \\(OperatingHours.fullScheduleSummary).")
                .font(.system(size: 10))
                .foregroundStyle(ZyphuelColor.textSecondary)
                .multilineTextAlignment(.center)
            Text("Don't have an account? Register as Customer")
                .font(.system(size: 12, weight: .bold))
                .foregroundStyle(ZyphuelColor.brand)
                .multilineTextAlignment(.center)
        }
        .padding(.top, 4)
    }

    // MARK: Actions

    private func signIn() async {
        errorMessage = nil
        guard canSubmit else {
            errorMessage = "Please enter your email and password."
            return
        }
        isSigningIn = true
        defer { isSigningIn = false }
        do {
            try await appState.signIn(email: email, password: password)
        } catch {
            errorMessage = error.localizedDescription
        }
    }

    private func signInWithGoogle() async {
        isSigningIn = true
        defer { isSigningIn = false }
        do {
            try await appState.signInWithGoogle()
        } catch AuthError.cancelled {
            // User dismissed the Google sheet; nothing to report.
        } catch {
            errorMessage = error.localizedDescription
        }
    }
}

// MARK: - Shared form helpers

struct LabeledField: View {
    let label: String
    let placeholder: String
    @Binding var text: String
    var keyboard: UIKeyboardType = .default
    var autocapitalise: UITextAutocapitalizationType = .sentences
    var isSecure: Bool = false

    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            Text(label)
                .font(.system(size: 12, weight: .semibold))
                .foregroundStyle(ZyphuelColor.textSecondary)
            HStack(spacing: 8) {
                if isSecure {
                    SecureField(placeholder, text: $text)
                        .font(.system(size: 14))
                } else {
                    TextField(placeholder, text: $text)
                        .keyboardType(keyboard)
                        .textCapitalization(.never)
                        .font(.system(size: 14))
                }
                if isSecure {
                    Button {
                        text = text
                    } label: {
                        Image(systemName: "eye.fill")
                            .foregroundStyle(ZyphuelColor.brand)
                    }
                }
            }
            .padding(14)
            .background(RoundedRectangle(cornerRadius: 12).fill(Color.white))
            .overlay(
                RoundedRectangle(cornerRadius: 12)
                    .stroke(ZyphuelColor.border, lineWidth: 1)
            )
        }
    }
}

struct DividerWithLabel: View {
    let label: String

    var body: some View {
        HStack(spacing: 6) {
            Rectangle()
                .fill(ZyphuelColor.border)
                .frame(height: 1)
            Text(label)
                .font(.system(size: 11, weight: .bold))
                .foregroundStyle(ZyphuelColor.textSecondary)
            Rectangle()
                .fill(ZyphuelColor.border)
                .frame(height: 1)
        }
        .padding(.vertical, 6)
    }
}
