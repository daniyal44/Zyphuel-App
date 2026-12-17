import SwiftUI

/// Admin console. Mirrors the Android dashboard tabs: overview, orders, riders,
/// customers, live rates, analytics and the email gateway. Tabs are ordered by
/// operational priority.
struct AdminDashboardView: View {
    private enum Tab: String, CaseIterable, Identifiable {
        case overview = "Overview"
        case orders = "Orders"
        case riders = "Riders"
        case customers = "Customers"
        case rates = "Rates"
        case analytics = "Analytics"
        case email = "Email"
        var id: String { rawValue }
    }

    @EnvironmentObject private var appState: AppState
    @EnvironmentObject private var config: SystemConfigService
    @State private var tab: Tab = .overview

    private var downloadIcon: Image {
        if let uiImage = UIImage(contentsOfFile: Bundle.main.path(forResource: "newVersionDownloadIcon", ofType: "png") ?? "") {
            return Image(uiImage: uiImage)
        } else {
            return Image(systemName: "arrow.down.circle.fill")
        }
    }

    var body: some View {
        NavigationStack {
            VStack(spacing: 0) {
                tabBar
                Divider()
                ScrollView {
                    Group {
                        switch tab {
                        case .overview: AdminOverviewTab()
                        case .orders: AdminOrdersTab()
                        case .riders: AdminRidersTab()
                        case .customers: AdminCustomersTab()
                        case .rates: AdminRatesTab()
                        case .email: AdminEmailTab()
                        case .analytics: AdminAnalyticsTab()
                        }
                    }
                    .padding(16)
                    .padding(.bottom, 24)
                }
                .background(ZyphuelColor.background)
            }
            .background(ZyphuelColor.background.ignoresSafeArea())
            .navigationTitle("Admin Dashboard")
            .navigationBarTitleDisplayMode(.inline)
            .zyphuelNavBar()
            .toolbar {
                ToolbarItem(placement: .topBarTrailing) {
                    HStack(spacing: 12) {
                        Menu {
                            Button("Refresh data") { Task { await appState.refreshProfile() } }
                            Button("Log out", role: .destructive) { appState.signOut() }
                        } label: {
                            Image(systemName: "ellipsis.circle")
                                .font(.system(size: 18))
                                .foregroundStyle(ZyphuelColor.textPrimary)
                        }
                        Button {
                            if let url = URL(string: ZyphuelConfig.websiteURL.absoluteString) {
                                UIApplication.shared.open(url)
                            }
                        } label: {
                            downloadIcon
                                .foregroundStyle(.red)
                        }
                        .disabled(Bundle.main.path(forResource: "newVersionDownloadIcon", ofType: "png") == nil)
                    }
                }
            }
            .task {
                appState.users.observeRiders()
                appState.users.observeCustomers()
                appState.orders.observeAllOrders()
            }
            .refreshable { await appState.refreshProfile() }
        }
    }

    private var tabBar: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 8) {
                ForEach(Tab.allCases) { item in
                    Button {
                        withAnimation(.easeInOut(duration: 0.15)) { tab = item }
                    } label: {
                        Text(item.rawValue)
                            .font(.system(size: 12, weight: .semibold))
                            .foregroundStyle(tab == item ? .white : ZyphuelColor.textPrimary)
                            .padding(.horizontal, 13)
                            .padding(.vertical, 8)
                            .background(Capsule().fill(tab == item ? ZyphuelColor.brand : Color.white))
                            .overlay(Capsule().stroke(ZyphuelColor.border, lineWidth: tab == item ? 0 : 1))
                    }
                    .buttonStyle(.plain)
                }
            }
            .padding(.horizontal, 16)
            .padding(.vertical, 10)
        }
        .background(ZyphuelColor.surface)
    }
}

// MARK: - Overview

private struct AdminOverviewTab: View {
    @EnvironmentObject private var appState: AppState
    @EnvironmentObject private var config: SystemConfigService

    private var allOrders: [FuelOrder] { appState.orders.orders }
    private var revenue: Double {
        allOrders.filter { $0.status == .completed }.reduce(0) { $0 + $1.totalPrice }
    }
    private var pendingCount: Int { allOrders.filter { $0.status == .pending }.count }

    var body: some View {
        VStack(spacing: 14) {
            appVersionAlertBanner

            HStack(spacing: 10) {
                StatTile(title: "Total orders", value: "\\(allOrders.count)", caption: "all time")
                StatTile(title: "Pending", value: "\\(pendingCount)", caption: "awaiting dispatch",
                         tint: ZyphuelColor.warning)
            }
            HStack(spacing: 10) {
                StatTile(title: "Completed", value: "\\(allOrders.filter { $0.status == .completed }.count)",
                         caption: "delivered", tint: ZyphuelColor.success)
                StatTile(title: "COD collected", value: MoneyFormatter.pkr(revenue), caption: "completed",
                         tint: ZyphuelColor.ocean)
            }

            VStack(alignment: .leading, spacing: 10) {
                SectionHeader(title: "Riders", subtitle: "\\(appState.users.riders.count) registered")
                HStack(spacing: 10) {
                    StatTile(title: "Verified", value: "\\(appState.users.riders.filter(\\.isVerified).count)",
                             caption: "can deliver", tint: ZyphuelColor.success)
                    StatTile(title: "Pending", value: "\\(appState.users.riders.filter { !$0.isVerified }.count)",
                             caption: "need review", tint: ZyphuelColor.warning)
                }
            }

            OperatingHoursBanner(status: config.deliveryStatus)

            VStack(alignment: .leading, spacing: 8) {
                SectionHeader(title: "Operational rules", subtitle: "Enforced on both platforms")
                Text("Max \\(PricingEngine.maxLiters)L per fuel order • Rs. 300–400 tiered delivery • OGRA retail pump prices • COD only")
                    .font(.system(size: 11))
                    .foregroundStyle(ZyphuelColor.textSecondary)
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            .zyphuelCard()
        }
    }

    /// Always-on app-version alert (matches Android's `admin_app_version_alert_banner`).
    /// Shown by default at the top of the Overview tab, not behind a toggle.
    private var appVersionAlertBanner: some View {
        let outdated = config.appVersion.isOutdated
        let accent = outdated ? ZyphuelColor.warning : ZyphuelColor.success
        return HStack(spacing: 10) {
            Image(systemName: outdated ? "arrow.down.circle.fill" : "checkmark.seal.fill")
                .font(.system(size: 20, weight: .semibold))
                .foregroundStyle(accent)
                .frame(width: 32, height: 32)
                .background(Circle().fill(accent.opacity(0.14)))

            VStack(alignment: .leading, spacing: 2) {
                Text(outdated ? "App version alert — update available" : "App version alert is ON")
                    .font(.system(size: 12, weight: .bold))
                    .foregroundStyle(accent)
                Text("Published \\(config.appVersion.latestVersionName) (build \\(config.appVersion.latestVersionCode)) • this build \\(ZyphuelConfig.buildNumber). Users on older builds are alerted automatically.")
                    .font(.system(size: 10))
                    .foregroundStyle(ZyphuelColor.textSecondary)
                    .fixedSize(horizontal: false, vertical: true)
            }

            Spacer(minLength: 4)

            BadgePill(
                text: outdated ? "UPDATE LIVE" : "CURRENT",
                color: accent,
                filled: true
            )
        }
        .padding(12)
        .background(RoundedRectangle(cornerRadius: 14).fill(accent.opacity(0.10)))
        .overlay(RoundedRectangle(cornerRadius: 14).stroke(accent.opacity(0.35), lineWidth: 1))
        .accessibilityIdentifier("admin_app_version_alert_banner")
    }
}

// MARK: - Orders

private struct AdminOrdersTab: View {
    private enum Filter: String, CaseIterable, Identifiable {
        case all = "All", pending = "Pending", active = "Active"
        case completed = "Completed", cancelled = "Cancelled"
        var id: String { rawValue }
    }

    @EnvironmentObject private var appState: AppState
    @State private var filter: Filter = .all
    @State private var declineTarget: FuelOrder?
    @State private var declineReason = "Out of delivery coverage"
    @State private var busyOrderID: String?

    private let declineReasons = [
        "Out of delivery coverage",
        "Depot fuel stock limit",
        "Customer cancellation request",
        "Phone unreachable"
    ]

    private var filtered: [FuelOrder] {
        appState.orders.orders.filter { order in
            switch filter {
            case .all: return true
            case .pending: return order.status == .pending
            case .active: return order.status == .assigned || order.status == .delivering
            case .completed: return order.status == .completed
            case .cancelled: return order.status == .cancelled
            }
        }
    }

    var body: some View {
        VStack(spacing: 12) {
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 8) {
                    ForEach(Filter.allCases) { option in
                        Button {
                            filter = option
                        } label: {
                            Text(option.rawValue)
                                .font(.system(size: 12, weight: .semibold))
                                .foregroundStyle(filter == option ? .white : ZyphuelColor.textPrimary)
                                .padding(.horizontal, 12)
                                .padding(.vertical, 7)
                                .background(Capsule().fill(filter == option ? ZyphuelColor.brand : Color.white))
                                .overlay(Capsule().stroke(ZyphuelColor.border, lineWidth: filter == option ? 0 : 1))
                        }
                        .buttonStyle(.plain)
                    }
                }
            }

            if filtered.isEmpty {
                EmptyStateView(icon: "shippingbox", title: "No orders here",
                               message: "New COD orders appear as soon as a customer checks out.")
            } else {
                ForEach(filtered) { order in
                    AdminOrderCard(
                        order: order,
                        isBusy: busyOrderID == order.id,
                        onAccept: { Task { await accept(order) } },
                        onStart: { Task { await transition(order, .delivering) } },
                        onComplete: { Task { await transition(order, .completed) } },
                        onDecline: { declineTarget = order },
                        onDelete: { Task { await delete(order) } }
                    )
                }
            }
        }
        .confirmationDialog(
            "Cancel order",
            isPresented: Binding(
                get: { declineTarget != nil },
                set: { if !$0 { declineTarget = nil } }
            ),
            titleVisibility: .visible
        ) {
            ForEach(declineReasons, id: \\.self) { reason in
                Button(reason, role: .destructive) {
                    guard let order = declineTarget else { return }
                    declineTarget = nil
                    Task { await decline(order, reason: reason) }
                }
            }
            Button("Keep order", role: .cancel) { declineTarget = nil }
        } message: {
            Text("The customer receives a cancellation email with the selected reason.")
        }
    }

    private func accept(_ order: FuelOrder) async {
        busyOrderID = order.id
        defer { busyOrderID = nil }
        // Prefer an on-duty verified rider; otherwise the admin self-delivers, exactly
        // like the Android "Admin Direct Delivery" fallback.
        if let rider = appState.users.riders.first(where: { $0.isActiveRider }) {
            await appState.orders.assignRider(order: order, rider: rider)
        } else if let admin = appState.currentUser {
            await appState.orders.assignRider(order: order, rider: admin)
        }
    }

    private func transition(_ order: FuelOrder, _ status: OrderStatus) async {
        busyOrderID = order.id
        defer { busyOrderID = nil }
        _ = await appState.orders.advance(order: order, to: status, isAdmin: true)
    }

    private func decline(_ order: FuelOrder, reason: String) async {
        busyOrderID = order.id
        defer { busyOrderID = nil }
        await appState.orders.decline(order: order, reason: reason,
                                      by: appState.currentUser?.email ?? "")
        await appState.users.writeAudit(
            action: "order_declined",
            performedBy: appState.currentUser?.email ?? "admin",
            details: "Order \\(order.id) cancelled: \\(reason)"
        )
    }

    private func delete(_ order: FuelOrder) async {
        busyOrderID = order.id
        defer { busyOrderID = nil }
        await appState.orders.deleteCancelled(order: order)
    }
}

private struct AdminOrderCard: View {
    let order: FuelOrder
    let isBusy: Bool
    let onAccept: () -> Void
    let onStart: () -> Void
    let onComplete: () -> Void
    let onDecline: () -> Void
    let onDelete: () -> Void

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack {
                Text(order.serviceType)
                    .font(.system(size: 14, weight: .bold))
                Spacer()
                StatusBadge(status: order.status)
            }

            Text(order.deliveryAddress)
                .font(.system(size: 11))
                .foregroundStyle(ZyphuelColor.textSecondary)

            HStack(spacing: 12) {
                Label("\\(order.quantityLiters)L", systemImage: "drop.fill")
                Label(order.totalPriceLabel, systemImage: "banknote")
                if let rider = order.riderName, !rider.isEmpty {
                    Label(rider, systemImage: "person.fill")
                }
            }
            .font(.system(size: 11))
            .foregroundStyle(ZyphuelColor.textSecondary)

            HStack(spacing: 8) {
                if order.status == .pending {
                    actionButton("Accept", color: ZyphuelColor.brand, action: onAccept)
                }
                if order.status == .assigned {
                    actionButton("Start Delivery 🚚", color: ZyphuelColor.brand, action: onStart)
                }
                if order.status == .delivering {
                    actionButton("Mark Delivered ✅", color: ZyphuelColor.success, action: onComplete)
                }
                if order.status.isCurrent {
                    actionButton("Decline ❌", color: ZyphuelColor.danger, action: onDecline)
                }
                if order.status == .cancelled {
                    actionButton("Delete", color: ZyphuelColor.danger, action: onDelete)
                }
            }
            .disabled(isBusy)
        }
        .zyphuelCard(padding: 14)
    }

    private func actionButton(_ title: String, color: Color, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            if isBusy {
                ProgressView().tint(color)
                    .frame(maxWidth: .infinity)
                    .padding(.vertical, 9)
            } else {
                Text(title)
                    .font(.system(size: 11, weight: .semibold))
                    .foregroundStyle(color)
                    .frame(maxWidth: .infinity)
                    .padding(.vertical, 9)
                    .background(Capsule().fill(color.opacity(0.1)))
            }
        }
        .buttonStyle(.plain)
    }
}

// MARK: - Riders

private struct AdminRidersTab: View {
    @EnvironmentObject private var appState: AppState
    @State private var errorMessage: String?

    var body: some View {
        VStack(spacing: 12) {
            if appState.users.riders.isEmpty {
                EmptyStateView(icon: "scooter", title: "No riders yet",
                               message: "Rider sign-ups appear here for verification.")
            } else {
                ForEach(appState.users.riders) { rider in
                    VStack(alignment: .leading, spacing: 9) {
                        HStack(spacing: 10) {
                            ZStack {
                                Circle().fill(ZyphuelColor.brand.opacity(0.1))
                                Text(rider.displayInitials)
                                    .font(.system(size: 13, weight: .bold))
                                    .foregroundStyle(ZyphuelColor.brand)
                            }
                            .frame(width: 38, height: 38)

                            VStack(alignment: .leading, spacing: 2) {
                                Text(rider.name.isEmpty ? rider.email : rider.name)
                                    .font(.system(size: 13, weight: .semibold))
                                Text(rider.email)
                                    .font(.system(size: 10))
                                    .foregroundStyle(ZyphuelColor.textSecondary)
                            }
                            Spacer()
                            BadgePill(
                                text: rider.isVerified ? "VERIFIED" : "PENDING",
                                color: rider.isVerified ? ZyphuelColor.success : ZyphuelColor.warning,
                                filled: true
                            )
                        }

                        Text(rider.role.rawValue)
                            .font(.system(size: 10))
                            .foregroundStyle(ZyphuelColor.textSecondary)

                        HStack(spacing: 8) {
                            Button {
                                Task { await appState.users.verifyRider(rider: rider, approve: true) }
                            } label: {
                                Text("Approve")
                                    .font(.system(size: 11, weight: .semibold))
                                    .foregroundStyle(.white)
                                    .frame(maxWidth: .infinity)
                                    .padding(.vertical, 8)
                                    .background(Capsule().fill(ZyphuelColor.success))
                            }
                            Button {
                                Task { await appState.users.verifyRider(rider: rider, approve: false) }
                            } label: {
                                Text("Reject")
                                    .font(.system(size: 11, weight: .semibold))
                                    .foregroundStyle(.white)
                                    .frame(maxWidth: .infinity)
                                    .padding(.vertical, 8)
                                    .background(Capsule().fill(ZyphuelColor.danger))
                            }
                        }
                    }
                    .zyphuelCard(padding: 13, cornerRadius: 16)
                }
            }
        }
    }
}

// MARK: - Customers

private struct AdminCustomersTab: View {
    @EnvironmentObject private var appState: AppState

    var body: some View {
        VStack(spacing: 12) {
            if appState.users.customers.isEmpty {
                EmptyStateView(icon: "person.crop.circle", title: "No customers yet",
                               message: "Customer sign-ups appear here for review.")
            } else {
                ForEach(appState.users.customers) { customer in
                    VStack(alignment: .leading, spacing: 9) {
                        HStack(spacing: 10) {
                            ZStack {
                                Circle().fill(ZyphuelColor.brand.opacity(0.1))
                                Text(customer.displayInitials)
                                    .font(.system(size: 13, weight: .bold))
                                    .foregroundStyle(ZyphuelColor.brand)
                            }
                            .frame(width: 38, height: 38)

                            VStack(alignment: .leading, spacing: 2) {
                                Text(customer.name.isEmpty ? customer.email : customer.name)
                                    .font(.system(size: 13, weight: .semibold))
                                Text(customer.email)
                                    .font(.system(size: 10))
                                    .foregroundStyle(ZyphuelColor.textSecondary)
                            }
                            Spacer()
                            if customer.isVerified {
                                BadgePill(text: "VERIFIED", color: ZyphuelColor.success, filled: true)
                            } else {
                                BadgePill(text: "PENDING", color: ZyphuelColor.warning, filled: true)
                            }
                        }

                        Text(customer.role.rawValue)
                            .font(.system(size: 10))
                            .foregroundStyle(ZyphuelColor.textSecondary)
                    }
                    .zyphuelCard(padding: 13, cornerRadius: 16)
                }
            }
        }
    }
}

// MARK: - Rates

private struct AdminRatesTab: View {
    @EnvironmentObject private var appState: AppState
    @EnvironmentObject private var config: SystemConfigService

    var body: some View {
        VStack(spacing: 12) {
            SectionHeader(title: "Live OGRA rates", subtitle: "From public retail pumps")
            VStack(spacing: 8) {
                RateRow(name: "Super Euro-V Petrol", rate: config.rates.petrol, badge: "LIVE")
                RateRow(name: "High-Speed Diesel", rate: config.rates.diesel, badge: "LIVE")
                RateRow(name: "High-Octane 97", rate: config.rates.highOctane, badge: "LIVE")
            }
            .zyphuelCard()

            SectionHeader(title: "Alert rules", subtitle: "Daily price syncing")
            Text("Rates refresh from public sources several times per day. Manual edits are allowed only temporarily before the next snapshot arrives.")
                .font(.system(size: 11))
                .foregroundStyle(ZyphuelColor.textSecondary)
                .zyphuelCard()
        }
    }
}

// MARK: - Analytics

private struct AdminAnalyticsTab: View {
    @EnvironmentObject private var appState: AppState

    var body: some View {
        VStack(spacing: 12) {
            SectionHeader(title: "Event counts", subtitle: "Live counts from Firestore")
            VStack(spacing: 10) {
                AnalyticsRow(title: "Orders placed", value: "\\(appState.orders.orders.count)", accent: ZyphuelColor.brand)
                AnalyticsRow(title: "Completed", value: "\\(appState.orders.orders.filter { $0.status == .completed }.count)", accent: ZyphuelColor.success)
                AnalyticsRow(title: "Pending", value: "\\(appState.orders.orders.filter { $0.status == .pending }.count)", accent: ZyphuelColor.warning)
                AnalyticsRow(title: "Cancelled", value: "\\(appState.orders.orders.filter { $0.status == .cancelled }.count)", accent: ZyphuelColor.danger)
            }
            .zyphuelCard()
        }
    }
}

// MARK: - Email

private struct AdminEmailTab: View {
    @EnvironmentObject private var appState: AppState
    @EnvironmentObject private var config: SystemConfigService
    @State private var status: EmailGatewayStatus = .idle

    var body: some View {
        VStack(spacing: 12) {
            SectionHeader(title: "Email Gateway", subtitle: "Transactional emails")

            switch status {
            case .idle:
                VStack(spacing: 8) {
                    HStack {
                        Image(systemName: "envelope.badge.exclamationmark")
                            .font(.system(size: 16))
                            .foregroundStyle(ZyphuelColor.warning)
                        VStack(alignment: .leading, spacing: 2) {
                            Text("Email Gateway not tested yet")
                                .font(.system(size: 13, weight: .semibold))
                            Text("Send a test email to confirm SMTP + webhook delivery.")
                                .font(.system(size: 11))
                                .foregroundStyle(ZyphuelColor.textSecondary)
                        }
                        Spacer()
                    }
                }
                .zyphuelCard()

            case .testing:
                VStack(spacing: 8) {
                    HStack {
                        ProgressView()
                            .tint(ZyphuelColor.brand)
                        Text("Sending test email…")
                            .font(.system(size: 12, weight: .semibold))
                    }
                }
                .zyphuelCard()

            case .ok:
                VStack(spacing: 8) {
                    HStack {
                        Image(systemName: "checkmark.circle.fill")
                            .font(.system(size: 16))
                            .foregroundStyle(ZyphuelColor.success)
                        VStack(alignment: .leading, spacing: 2) {
                            Text("Email Gateway working")
                                .font(.system(size: 13, weight: .semibold))
                            Text("Last check OK.")
                                .font(.system(size: 11))
                                .foregroundStyle(ZyphuelColor.textSecondary)
                        }
                        Spacer()
                    }
                }
                .zyphuelCard()

            case .error(let message):
                VStack(spacing: 8) {
                    HStack {
                        Image(systemName: "exclamationmark.triangle.fill")
                            .font(.system(size: 16))
                            .foregroundStyle(ZyphuelColor.danger)
                        VStack(alignment: .leading, spacing: 2) {
                            Text("Email Gateway error")
                                .font(.system(size: 13, weight: .semibold))
                            Text(message)
                                .font(.system(size: 11))
                                .foregroundStyle(ZyphuelColor.textSecondary)
                        }
                        Spacer()
                    }
                }
                .zyphuelCard()
            }

            Button {
                Task { await testEmailGateway() }
            } label: {
                HStack {
                    if status == .testing {
                        ProgressView()
                            .tint(.white)
                    } else {
                        Image(systemName: "paperplane.fill")
                    }
                    Text(status == .testing ? "Sending…" : "Send test email")
                        .font(.system(size: 13, weight: .semibold))
                }
            }
            .buttonStyle(PrimaryButtonStyle())
        }
    }

    private func testEmailGateway() async {
        status = .testing
        do {
            try await appState.auth.sendTestEmail()
            status = .ok
        } catch {
            status = .error(error.localizedDescription)
        }
    }
}

// MARK: - Shared components

struct StatTile: View {
    let title: String
    let value: String
    let caption: String
    var tint: Color = ZyphuelColor.brand

    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            HStack(spacing: 6) {
                Image(systemName: iconName)
                    .font(.system(size: 15))
                    .foregroundStyle(tint)
                Text(title)
                    .font(.system(size: 12, weight: .medium))
            }
            Text(value)
                .font(.system(size: 20, weight: .bold))
                .foregroundStyle(tint)
            Text(caption)
                .font(.system(size: 10))
                .foregroundStyle(ZyphuelColor.textSecondary)
        }
        .zyphuelCard()
    }

    private var iconName: String {
        switch title {
        case "Total orders": return "shippingbox"
        case "Pending": return "clock"
        case "Completed": return "checkmark.circle"
        case "COD collected": return "banknote"
        default: return "number"
        }
    }
}

struct RateRow: View {
    let name: String
    let rate: MoneyAmount
    let badge: String

    var body: some View {
        VStack(alignment: .leading, spacing: 2) {
            HStack {
                Text(name)
                    .font(.system(size: 13, weight: .medium))
                Spacer()
                BadgePill(text: badge, color: ZyphuelColor.success, filled: true)
            }
            Text(MoneyFormatter.pkr(rate.value) + "/L")
                .font(.system(size: 12))
                .foregroundStyle(ZyphuelColor.textSecondary)
        }
        .padding(.vertical, 4)
    }
}

struct SectionHeader: View {
    let title: String
    let subtitle: String

    var body: some View {
        VStack(alignment: .leading, spacing: 2) {
            Text(title)
                .font(.system(size: 13, weight: .bold))
            Text(subtitle)
                .font(.system(size: 10))
                .foregroundStyle(ZyphuelColor.textSecondary)
        }
    }
}

struct AnalyticsRow: View {
    let title: String
    let value: String
    let accent: Color

    var body: some View {
        HStack {
            VStack(alignment: .leading, spacing: 2) {
                Text(title)
                    .font(.system(size: 12, weight: .medium))
                Text(value)
                    .font(.system(size: 16, weight: .bold))
                    .foregroundStyle(accent)
            }
            Spacer()
        }
        .padding(.vertical, 2)
    }
}
