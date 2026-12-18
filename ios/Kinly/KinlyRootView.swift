import SwiftUI
import UIKit
import UniformTypeIdentifiers

enum PrimaryDestination: String, CaseIterable, Identifiable {
    case home = "Home"
    case safety = "Safety"
    case history = "History"
    case settings = "Settings"

    var id: Self { self }

    var symbol: String {
        switch self {
        case .home: "house.fill"
        case .safety: "shield.checkered"
        case .history: "clock.arrow.circlepath"
        case .settings: "gearshape.fill"
        }
    }
}

struct KinlyRootView: View {
    @ObservedObject var statusModel: BackendStatusModel
    @ObservedObject var authModel: AuthModel
    @ObservedObject var circleModel: CircleModel
    @ObservedObject var sharingModel: SharingModel
    @State private var selection = PrimaryDestination.home

    var body: some View {
        TabView(selection: $selection) {
            NavigationStack {
                HomeView(statusModel: statusModel, authModel: authModel, circleModel: circleModel)
                    .kinlyNavigationTitle()
            }
            .tabItem {
                Label(PrimaryDestination.home.rawValue, systemImage: PrimaryDestination.home.symbol)
            }
            .tag(PrimaryDestination.home)

            ForEach(PrimaryDestination.allCases.filter { $0 != .home && $0 != .settings }) { destination in
                NavigationStack {
                    UnavailableDestinationView(
                        title: destination.rawValue,
                        symbol: destination.symbol
                    )
                    .kinlyNavigationTitle()
                }
                .tabItem {
                    Label(destination.rawValue, systemImage: destination.symbol)
                }
                .tag(destination)
            }

            NavigationStack {
                CircleManagementView(model: circleModel, sharingModel: sharingModel)
                    .kinlyNavigationTitle()
            }
            .tabItem {
                Label(PrimaryDestination.settings.rawValue, systemImage: PrimaryDestination.settings.symbol)
            }
            .tag(PrimaryDestination.settings)
        }
        .tint(.kinlyOcean700)
        .task(id: selectedCircle?.id) {
            if let selectedCircle { await sharingModel.load(selectedCircle) }
            else { sharingModel.clear() }
        }
        .onChange(of: authModel.state) { _, state in
            if case .signedIn = state { return }
            sharingModel.clear()
        }
    }

    private var selectedCircle: CircleSummary? {
        guard case let .ready(circles, selectedID) = circleModel.state,
              let selectedID else { return nil }
        return circles.first { $0.id == selectedID }
    }
}

private struct HomeView: View {
    @ObservedObject var statusModel: BackendStatusModel
    @ObservedObject var authModel: AuthModel
    @ObservedObject var circleModel: CircleModel

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 24) {
                VStack(alignment: .leading, spacing: 8) {
                    Text("Home")
                        .font(.title.bold())
                        .foregroundStyle(Color.kinlyOcean900)
                        .accessibilityAddTraits(.isHeader)
                        .accessibilityIdentifier("home_heading")
                    Text(
                        "Your circle, at a glance"
                    )
                    .font(.body)
                    .foregroundStyle(Color.kinlyInk600)
                }

                OceanSkyMapSurface()

                Button { } label: {
                    Label("Send a gentle check-in", systemImage: "paperplane.fill")
                        .frame(maxWidth: .infinity, minHeight: 44)
                }
                .buttonStyle(.borderedProminent)
                .tint(Color.kinlySky500)
                .foregroundStyle(Color.kinlyOcean900)
                .accessibilityHint("No check-in is sent in this build")
                .accessibilityIdentifier("home_check_in_button")

                NavigationLink {
                    UnavailableDestinationView(
                        title: "Places",
                        symbol: "mappin.and.ellipse"
                    )
                    .navigationTitle("Places")
                    .navigationBarTitleDisplayMode(.inline)
                } label: {
                    Label("Open Places", systemImage: "mappin.and.ellipse")
                        .frame(maxWidth: .infinity, minHeight: 44)
                }
                .buttonStyle(.bordered)
                .tint(.kinlyOcean700)
                .accessibilityHint("Opens the unavailable Places screen")
                .accessibilityIdentifier("home_places_button")

                AuthStatusCard(authModel: authModel)

                if case .signedIn = authModel.state {
                    CircleContextCard(model: circleModel)
                    ForegroundLocationCard()
                }

                BackendStatusCard(statusModel: statusModel)

                Divider()
                    .overlay(Color.kinlyBorder)

                Text(
                    "Foreground location sharing is consent-led. Background collection and live maps are not enabled in this build."
                )
                .font(.subheadline)
                .foregroundStyle(Color.kinlyInk600)
                .accessibilityIdentifier("home_privacy_note")
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(24)
        }
        .background(Color.kinlySky50)
        .task {
            await statusModel.refresh()
            await authModel.restore()
            if case .signedIn = authModel.state { await circleModel.refresh() }
        }
        .onChange(of: authModel.state) { _, state in
            if case .signedIn = state {
                Task { await circleModel.refresh() }
            } else {
                circleModel.clear()
            }
        }
    }
}

private struct OceanSkyMapSurface: View {
    var body: some View {
        VStack(spacing: 8) {
            Image(systemName: "mappin.and.ellipse")
                .font(.system(size: 36))
                .foregroundStyle(Color.kinlyOcean700)
            Text("Map unavailable in this build")
                .font(.headline)
                .foregroundStyle(Color.kinlyOcean900)
            Text("Live maps and member coordinates are not enabled yet.")
                .font(.subheadline)
                .multilineTextAlignment(.center)
                .foregroundStyle(Color.kinlyInk600)
        }
        .frame(maxWidth: .infinity, minHeight: 250)
        .background(Color.kinlySky100)
        .clipShape(RoundedRectangle(cornerRadius: 24, style: .continuous))
        .overlay { RoundedRectangle(cornerRadius: 24).stroke(Color.kinlyBorder, lineWidth: 1) }
        .accessibilityElement(children: .combine)
        .accessibilityLabel("Map area unavailable")
        .accessibilityValue("Synthetic preview only; no live map or member coordinates")
        .accessibilityIdentifier("home_map_surface")
    }
}

struct ForegroundLocationCard: View {
    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            Text("Foreground location")
                .font(.title2.weight(.semibold))
                .foregroundStyle(Color.kinlyOcean900)
            Text("Choose a sharing mode before Kinly requests foreground location access.")
                .foregroundStyle(Color.kinlyInk600)
            Text("No background collection or map is active.")
                .foregroundStyle(Color.kinlyInk600)
        }
        .padding(20)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(Color.kinlySky100)
        .clipShape(RoundedRectangle(cornerRadius: 20, style: .continuous))
        .overlay { RoundedRectangle(cornerRadius: 20).stroke(Color.kinlyBorder, lineWidth: 1) }
        .accessibilityElement(children: .combine)
        .accessibilityLabel("Foreground location sharing status")
        .accessibilityValue("Ready when you choose to share")
        .accessibilityIdentifier("foreground_location_card")
    }
}

struct CircleContextCard: View {
    @ObservedObject var model: CircleModel

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            Text("Circle context")
                .font(.title2.weight(.semibold))
                .foregroundStyle(Color.kinlyOcean900)
            content
        }
        .padding(20)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(Color.kinlySky100)
        .clipShape(RoundedRectangle(cornerRadius: 20, style: .continuous))
        .overlay { RoundedRectangle(cornerRadius: 20).stroke(Color.kinlyBorder, lineWidth: 1) }
        .accessibilityElement(children: .contain)
        .accessibilityLabel("Current circle context")
        .accessibilityValue(accessibilityValue)
        .accessibilityIdentifier("circle_context_card")
    }

    @ViewBuilder private var content: some View {
        switch model.state {
        case .signedOut: Text("Sign in to use private circles.").foregroundStyle(Color.kinlyInk600)
        case .loading: ProgressView("Loading circles")
        case .empty: Text("No circles yet. Create one from Settings.").foregroundStyle(Color.kinlyInk600)
        case let .ready(circles, selectedID):
            Button(selectedID == nil ? "All circles · selected" : "All circles") { model.select(nil) }
                .buttonStyle(.borderedProminent).tint(.kinlyOcean700).frame(minHeight: 44)
            ForEach(circles) { circle in
                Button(selectedID == circle.id ? "\(circle.name) · selected" : circle.name) {
                    model.select(circle.id)
                }
                .buttonStyle(.bordered).tint(.kinlyOcean700).frame(minHeight: 44)
            }
        case .offline: retry("Circles are unavailable while offline.")
        case .unavailable: retry("Circles are temporarily unavailable.")
        case .sessionEnded: Text("Your session ended. Sign in again.").foregroundStyle(Color.kinlyDanger600)
        case let .invalid(message): retry(message)
        }
    }

    @ViewBuilder private func retry(_ message: String) -> some View {
        Text(message).foregroundStyle(Color.kinlyInk600)
        Button("Retry circles") { Task { await model.refresh() } }
            .buttonStyle(.borderedProminent).tint(.kinlyOcean700).frame(minHeight: 44)
    }

    private var accessibilityValue: String {
        switch model.state {
        case let .ready(circles, selectedID): circles.first(where: { $0.id == selectedID })?.name ?? "All circles"
        case .empty: "No circles"
        case .loading: "Loading circles"
        case .offline: "Circles unavailable offline"
        case .unavailable: "Circles unavailable"
        case .sessionEnded: "Session ended"
        case let .invalid(message): message
        case .signedOut: "Signed out"
        }
    }
}

struct CircleManagementView: View {
    @ObservedObject var model: CircleModel
    @ObservedObject var sharingModel: SharingModel
    @State private var newName = ""
    @State private var incomingSecret = ""
    @State private var pendingAction: CircleSummary?

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 16) {
                Text("Private circles")
                    .font(.title.bold()).foregroundStyle(Color.kinlyOcean900)
                    .accessibilityAddTraits(.isHeader)
                Text("Membership does not enable location sharing.")
                    .foregroundStyle(Color.kinlyInk600)
                TextField("Circle name", text: $newName)
                    .textFieldStyle(.roundedBorder)
                    .onChange(of: newName) { _, value in if value.count > 80 { newName = String(value.prefix(80)) } }
                    .accessibilityHint("Up to 80 characters")
                Text("\(newName.count) of 80 characters")
                    .font(.caption).foregroundStyle(Color.kinlyInk600)
                Button("Create private circle") {
                    let name = newName
                    newName = ""
                    Task { await model.create(name) }
                }
                .buttonStyle(.borderedProminent).tint(.kinlyOcean700)
                .frame(maxWidth: .infinity, minHeight: 44)
                .disabled(newName.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
                SecureField("Invitation secret", text: $incomingSecret)
                    .textFieldStyle(.roundedBorder)
                    .textInputAutocapitalization(.never)
                    .autocorrectionDisabled()
                    .onChange(of: incomingSecret) { _, value in
                        if value.count > 64 { incomingSecret = String(value.prefix(64)) }
                    }
                Text("Review before joining. Joining never enables location sharing.")
                    .font(.caption).foregroundStyle(Color.kinlyInk600)
                Button("Review invitation") { Task { await model.reviewInvitation(incomingSecret) } }
                    .buttonStyle(.borderedProminent).tint(.kinlyOcean700)
                    .frame(maxWidth: .infinity, minHeight: 44)
                    .disabled(incomingSecret.count < 40)
                stateContent
                SharingControlsView(model: sharingModel)
                MembershipPanel(model: model)
            }
            .padding(24)
            .frame(maxWidth: .infinity, alignment: .leading)
        }
        .background(Color.kinlySky50)
        .confirmationDialog(
            pendingAction?.role == .owner ? "Delete circle?" : "Leave circle?",
            isPresented: Binding(
                get: { pendingAction != nil },
                set: { if !$0 { pendingAction = nil } }
            ),
            titleVisibility: .visible
        ) {
            if let circle = pendingAction {
                Button(circle.role == .owner ? "Delete circle" : "Leave circle", role: .destructive) {
                    pendingAction = nil
                    Task {
                        if circle.role == .owner { await model.delete(circle) }
                        else { await model.leave(circle) }
                    }
                }
                Button("Cancel", role: .cancel) { pendingAction = nil }
            }
        } message: {
            if pendingAction?.role == .owner {
                Text("Everyone will immediately lose access to this circle. This does not delete personal account data.")
            } else {
                Text("You will immediately lose access to this circle.")
            }
        }
    }

    @ViewBuilder private var stateContent: some View {
        switch model.state {
        case .signedOut: Text("Sign in to manage private circles.").foregroundStyle(Color.kinlyInk600)
        case .loading: ProgressView("Loading circles")
        case .empty: Text("No circles yet.").foregroundStyle(Color.kinlyInk600)
        case let .ready(circles, selectedID):
            ForEach(circles) { circle in
                CircleManagementCard(
                    circle: circle,
                    selected: selectedID == circle.id,
                    model: model,
                    destructiveAction: { pendingAction = circle },
                    manageAction: { Task { await model.manage(circle) } }
                )
            }
        case .offline: retry("Circles are unavailable while offline.")
        case .unavailable: retry("Circles are temporarily unavailable.")
        case .sessionEnded: Text("Your session ended. Sign in again.").foregroundStyle(Color.kinlyDanger600)
        case let .invalid(message): retry(message)
        }
    }

    @ViewBuilder private func retry(_ message: String) -> some View {
        Text(message).foregroundStyle(Color.kinlyInk600)
        Button("Retry circles") { Task { await model.refresh() } }
            .buttonStyle(.borderedProminent).tint(.kinlyOcean700).frame(minHeight: 44)
    }
}

private struct SharingControlsView: View {
    @ObservedObject var model: SharingModel
    @State private var precision = SharingPrecision.approximate
    @State private var duration = SharingDuration.ongoing
    @State private var confirming = false

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            Text("Your sharing choice")
                .font(.title2.bold()).foregroundStyle(Color.kinlyOcean900)
                .accessibilityAddTraits(.isHeader)
            Text("Only you can change this choice. Circle administrators cannot override it.")
                .foregroundStyle(Color.kinlyInk600)
            Text("Location collection is not active. No location permission is requested in this build.")
                .foregroundStyle(Color.kinlyInk600)
            content
        }
        .padding(20)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(Color.kinlySky100)
        .clipShape(RoundedRectangle(cornerRadius: 16))
        .overlay { RoundedRectangle(cornerRadius: 16).stroke(Color.kinlyBorder) }
        .accessibilityElement(children: .contain)
        .accessibilityIdentifier("sharing_controls")
        .confirmationDialog("Confirm sharing choice", isPresented: $confirming, titleVisibility: .visible) {
            Button("Confirm choice") {
                Task { await model.activate(precision: precision, duration: duration) }
            }
            Button("Cancel", role: .cancel) {}
        } message: {
            Text(confirmationMessage)
        }
    }

    @ViewBuilder private var content: some View {
        switch model.state {
        case .idle:
            Text("Select a circle to choose sharing.").foregroundStyle(Color.kinlyInk600)
        case .loading:
            ProgressView("Loading sharing choice")
        case let .ready(circle, grant, message):
            Text(grant.state == "ACTIVE" ? "Active: \(grant.precision?.label ?? "")" : "Paused")
                .font(.headline)
                .foregroundStyle(grant.state == "ACTIVE" ? Color.kinlyFresh600 : Color.kinlyOcean900)
            if let expiresAt = grant.expiresAt {
                Text("Ends at \(expiresAt) (\(grant.expiryTimezone ?? "UTC"))")
                    .foregroundStyle(Color.kinlyInk600)
            }
            if let message { Text(message).foregroundStyle(Color.kinlyFresh600) }
            Picker("Precision", selection: $precision) {
                ForEach(SharingPrecision.allCases, id: \.self) { Text($0.label).tag($0) }
            }
            .pickerStyle(.segmented)
            Picker("Duration", selection: $duration) {
                ForEach(SharingDuration.allCases) { Text($0.label).tag($0) }
            }
            .pickerStyle(.menu)
            Text("Confirmed audience").font(.headline).foregroundStyle(Color.kinlyOcean900)
            if grant.authorizedAudience.isEmpty {
                Text("No other adults confirmed yet.").foregroundStyle(Color.kinlyInk600)
            }
            ForEach(grant.authorizedAudience) { Text($0.label).foregroundStyle(Color.kinlyInk600) }
            if !grant.excludedMembers.isEmpty {
                Text("Excluded until you confirm again").font(.headline).foregroundStyle(Color.kinlyOcean900)
                ForEach(grant.excludedMembers) { Text($0.label).foregroundStyle(Color.kinlyInk600) }
            }
            Button(grant.state == "ACTIVE" ? "Review and save sharing" : "Review and start sharing") {
                confirming = true
            }
            .buttonStyle(.borderedProminent).tint(.kinlyOcean700)
            .frame(maxWidth: .infinity, minHeight: 44)
            if grant.state == "ACTIVE" {
                Button("Pause sharing now", role: .destructive) { Task { await model.pause() } }
                    .frame(maxWidth: .infinity, minHeight: 44)
            }
            Text("New members stay excluded until you confirm again for \(circle.name).")
                .font(.caption).foregroundStyle(Color.kinlyInk600)
        case let .offline(circle): retry("Sharing controls for \(circle.name) are unavailable while offline.", circle)
        case let .unavailable(circle): retry("Sharing controls are temporarily unavailable.", circle)
        case .sessionEnded:
            Text("Your session ended. Sign in again.").foregroundStyle(Color.kinlyDanger600)
        case .membershipLost:
            Text("You no longer have access to this circle.").foregroundStyle(Color.kinlyDanger600)
        case let .invalid(circle, message): retry(message, circle)
        }
    }

    @ViewBuilder private func retry(_ message: String, _ circle: CircleSummary) -> some View {
        Text(message).foregroundStyle(Color.kinlyInk600)
        Button("Retry sharing controls") { Task { await model.load(circle) } }
            .buttonStyle(.borderedProminent).tint(.kinlyOcean700).frame(minHeight: 44)
    }

    private var confirmationMessage: String {
        guard case let .ready(circle, grant, _) = model.state else { return "Review your sharing choice." }
        let audience = (grant.authorizedAudience + grant.excludedMembers).map(\.label).joined(separator: ", ")
        return "\(precision.label) sharing will be visible to current confirmed adults in \(circle.name): "
            + "\(audience.isEmpty ? "no other members yet" : audience). New members stay excluded until you confirm again. "
            + "This build does not collect location or request location permission."
    }
}

private struct CircleManagementCard: View {
    let circle: CircleSummary
    let selected: Bool
    @ObservedObject var model: CircleModel
    let destructiveAction: () -> Void
    let manageAction: () -> Void
    @State private var name: String

    init(circle: CircleSummary, selected: Bool, model: CircleModel,
         destructiveAction: @escaping () -> Void, manageAction: @escaping () -> Void) {
        self.circle = circle
        self.selected = selected
        self.model = model
        self.destructiveAction = destructiveAction
        self.manageAction = manageAction
        _name = State(initialValue: circle.name)
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            Text(circle.role.label).font(.subheadline).foregroundStyle(Color.kinlyInk600)
            if circle.role == .owner {
                TextField("Circle name", text: $name).textFieldStyle(.roundedBorder)
                    .onChange(of: name) { _, value in if value.count > 80 { name = String(value.prefix(80)) } }
                Button("Save name") { Task { await model.rename(circle, to: name) } }
                    .buttonStyle(.bordered).tint(.kinlyOcean700).frame(minHeight: 44)
                    .disabled(name.trimmingCharacters(in: .whitespacesAndNewlines) == circle.name || name.isEmpty)
            } else {
                Text(circle.name).font(.title3.weight(.semibold)).foregroundStyle(Color.kinlyOcean900)
            }
            Button(selected ? "Selected circle" : "Select circle") { model.select(circle.id) }
                .buttonStyle(.borderedProminent).tint(.kinlyOcean700).frame(minHeight: 44)
            Button("Manage members", action: manageAction)
                .buttonStyle(.bordered).tint(.kinlyOcean700).frame(minHeight: 44)
            Button(circle.role == .owner ? "Delete circle" : "Leave circle", role: .destructive) {
                destructiveAction()
            }
            .frame(minHeight: 44)
        }
        .padding(20)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(.white)
        .clipShape(RoundedRectangle(cornerRadius: 16))
        .overlay { RoundedRectangle(cornerRadius: 16).stroke(Color.kinlyBorder, lineWidth: 1) }
        .accessibilityElement(children: .contain)
        .accessibilityLabel("\(circle.name), \(circle.role.label)")
    }
}

private struct MembershipPanel: View {
    enum PendingAction: Identifiable {
        case remove(CircleMember, CircleSummary)
        case transfer(CircleMember, CircleSummary)
        var id: String {
            switch self {
            case let .remove(member, _): "remove-\(member.id)"
            case let .transfer(member, _): "transfer-\(member.id)"
            }
        }
    }

    @ObservedObject var model: CircleModel
    @State private var email = ""
    @State private var pendingAction: PendingAction?

    var body: some View {
        if case .idle = model.membershipState {
            EmptyView()
        } else {
            VStack(alignment: .leading, spacing: 12) {
                content
            }
            .padding(20)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(Color.kinlySky100)
            .clipShape(RoundedRectangle(cornerRadius: 16))
            .overlay { RoundedRectangle(cornerRadius: 16).stroke(Color.kinlyBorder) }
            .confirmationDialog(
                confirmationTitle,
                isPresented: Binding(get: { pendingAction != nil }, set: { if !$0 { pendingAction = nil } }),
                titleVisibility: .visible
            ) {
                if let action = pendingAction {
                    Button(confirmationButton, role: .destructive) {
                        pendingAction = nil
                        Task {
                            switch action {
                            case let .remove(member, circle): await model.remove(member, from: circle)
                            case let .transfer(member, circle): await model.transfer(to: member, in: circle)
                            }
                        }
                    }
                    Button("Cancel", role: .cancel) { pendingAction = nil }
                }
            } message: { Text(confirmationMessage) }
        }
    }

    @ViewBuilder private var content: some View {
        switch model.membershipState {
        case .idle: EmptyView()
        case let .loading(circle): ProgressView("Loading \(circle.name) members")
        case let .error(message):
            Text(message).foregroundStyle(Color.kinlyDanger600)
            Button("Close") { model.closeMembership() }.frame(minHeight: 44)
        case let .ready(circle, members, invitations, secret, review, message):
            Text("\(circle.name) members").font(.title2.bold()).foregroundStyle(Color.kinlyOcean900)
                .accessibilityAddTraits(.isHeader)
            Text("Membership does not enable location sharing.").foregroundStyle(Color.kinlyInk600)
            if let message { Text(message).foregroundStyle(Color.kinlyFresh600) }
            if let secret {
                Text("The invitation secret is available once. Copy it now; Kinly has not delivered it.")
                    .foregroundStyle(Color.kinlyInk600)
                Button("Copy invitation secret") {
                    UIPasteboard.general.setItems(
                        [[UTType.utf8PlainText.identifier: secret]],
                        options: [.localOnly: true, .expirationDate: Date().addingTimeInterval(600)]
                    )
                    model.hideInvitationSecret()
                }
                .buttonStyle(.borderedProminent).tint(.kinlyOcean700).frame(minHeight: 44)
            }
            if let review {
                Text("Invitation to \(review.circleName)").font(.headline).foregroundStyle(Color.kinlyOcean900)
                Text("Invited by \(review.inviterDisplayName ?? "a circle manager"). You will join as Member. Joining does not enable location sharing.")
                    .foregroundStyle(Color.kinlyInk600)
                Button("Accept invitation") { Task { await model.acceptReviewedInvitation() } }
                    .buttonStyle(.borderedProminent).tint(.kinlyOcean700).frame(minHeight: 44)
                Button("Decline invitation", role: .destructive) { Task { await model.declineReviewedInvitation() } }
                    .frame(minHeight: 44)
            }
            if circle.role != .member {
                TextField("Verified email", text: $email).textFieldStyle(.roundedBorder)
                    .textInputAutocapitalization(.never).autocorrectionDisabled()
                    .onChange(of: email) { _, value in if value.count > 320 { email = String(value.prefix(320)) } }
                Button("Create invitation") {
                    let recipient = email; email = ""
                    Task { await model.invite(circle, email: recipient) }
                }
                .buttonStyle(.borderedProminent).tint(.kinlyOcean700).frame(minHeight: 44)
                .disabled(!email.contains("@"))
            }
            ForEach(members) { member in memberRow(member, circle: circle) }
            ForEach(invitations) { invitation in
                VStack(alignment: .leading, spacing: 6) {
                    Text("\(invitation.intendedEmail) · \(invitation.state.lowercased())")
                        .foregroundStyle(Color.kinlyInk600)
                    if invitation.state == "PENDING" {
                        Button("Cancel invitation", role: .destructive) {
                            Task { await model.cancel(invitation, in: circle) }
                        }.frame(minHeight: 44)
                    }
                }
            }
            Button("Close member management") { model.closeMembership() }
                .buttonStyle(.bordered).tint(.kinlyOcean700).frame(minHeight: 44)
        }
    }

    @ViewBuilder private func memberRow(_ member: CircleMember, circle: CircleSummary) -> some View {
        VStack(alignment: .leading, spacing: 6) {
            Text(member.displayName ?? member.verifiedEmail).font(.headline).foregroundStyle(Color.kinlyOcean900)
            Text("\(member.verifiedEmail) · \(member.role.label)").foregroundStyle(Color.kinlyInk600)
            let ownerCanManage = circle.role == .owner && member.role != .owner
            let adminCanRemove = circle.role == .administrator && member.role == .member
            if ownerCanManage {
                Button(member.role == .member ? "Make administrator" : "Make member") {
                    Task { await model.changeRole(member, in: circle, to: member.role == .member ? .administrator : .member) }
                }.frame(minHeight: 44)
                Button("Transfer ownership") { pendingAction = .transfer(member, circle) }.frame(minHeight: 44)
            }
            if ownerCanManage || adminCanRemove {
                Button("Remove member", role: .destructive) { pendingAction = .remove(member, circle) }
                    .frame(minHeight: 44)
            }
        }
        .accessibilityElement(children: .contain)
        .accessibilityLabel("\(member.displayName ?? member.verifiedEmail), \(member.role.label)")
    }

    private var confirmationTitle: String {
        if case .some(.transfer(_, _)) = pendingAction { "Transfer ownership?" } else { "Remove member?" }
    }
    private var confirmationButton: String {
        if case .some(.transfer(_, _)) = pendingAction { "Transfer ownership" } else { "Remove member" }
    }
    private var confirmationMessage: String {
        if case .some(.transfer(_, _)) = pendingAction {
            "They will become owner and you will become an administrator."
        } else {
            "This person will immediately lose future circle access."
        }
    }
}

struct AuthStatusCard: View {
    @ObservedObject var authModel: AuthModel

    var body: some View {
        VStack(alignment: .leading, spacing: 16) {
            Text("Your Kinly account")
                .font(.title2.weight(.semibold))
                .foregroundStyle(Color.kinlyOcean900)

            statusContent
        }
        .padding(20)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(background)
        .clipShape(RoundedRectangle(cornerRadius: 20, style: .continuous))
        .overlay {
            RoundedRectangle(cornerRadius: 20, style: .continuous)
                .stroke(Color.kinlyBorder, lineWidth: 1)
        }
        .accessibilityElement(children: .contain)
        .accessibilityLabel("Kinly sign-in status")
        .accessibilityValue(authModel.state.accessibilityValue)
        .accessibilityIdentifier("auth_status_card")
    }

    @ViewBuilder
    private var statusContent: some View {
        switch authModel.state {
        case .checking:
            HStack(spacing: 12) {
                ProgressView()
                    .tint(.kinlyOcean700)
                    .accessibilityLabel("Checking sign-in")
                authText(title: "Checking sign-in", detail: "This usually takes only a moment.")
            }
        case .notConfigured:
            authText(title: "Sign-in unavailable", detail: "This local build has no identity provider configured.")
        case .signedOut:
            authText(title: "Signed out", detail: "Sign in to confirm your minimal Kinly profile.")
            Button("Sign in") { authModel.signIn() }
                .buttonStyle(.borderedProminent)
                .tint(.kinlyOcean700)
                .frame(minHeight: 44)
                .accessibilityIdentifier("sign_in_button")
        case .openingBrowser:
            authText(title: "Opening sign-in", detail: "Complete sign-in in the system browser, then return to Kinly.")
        case let .signedIn(name):
            authText(title: "Signed in", detail: "Profile confirmed for \(name).")
            Button("Sign out") { authModel.logout() }
                .buttonStyle(.bordered)
                .tint(.kinlyOcean700)
                .frame(minHeight: 44)
                .accessibilityIdentifier("sign_out_button")
        case .cancelled:
            authText(title: "Sign-in cancelled", detail: "No session was created.")
            retryButton
        case .expired:
            authText(title: "Session expired", detail: "Sign in again to confirm access.")
            retryButton
        case .revoked:
            authText(title: "Session revoked", detail: "This device session was revoked. Sign in again to continue.")
            retryButton
        case .offline:
            authText(title: "You appear to be offline", detail: "Connect to the internet and try again.")
            retryButton
        case .unavailable:
            authText(title: "Sign-in unavailable", detail: "Kinly could not confirm the identity service.")
            retryButton
        case .failed:
            authText(title: "Sign-in failed", detail: "Kinly could not complete sign-in. Try again.")
            retryButton
        }
    }

    private var retryButton: some View {
        Button("Try again") { authModel.signIn() }
            .buttonStyle(.borderedProminent)
            .tint(.kinlyOcean700)
            .frame(minHeight: 44)
            .accessibilityIdentifier("sign_in_retry_button")
    }

    private func authText(title: String, detail: String) -> some View {
        VStack(alignment: .leading, spacing: 4) {
            Text(title)
                .font(.headline)
                .foregroundStyle(Color.kinlyOcean900)
            Text(detail)
                .font(.subheadline)
                .foregroundStyle(Color.kinlyInk600)
        }
    }

    private var background: Color {
        switch authModel.state {
        case .signedIn: .kinlyFresh100
        case .unavailable, .failed, .expired, .revoked: .kinlyDanger100
        default: .kinlySky100
        }
    }
}

struct BackendStatusCard: View {
    @ObservedObject var statusModel: BackendStatusModel

    var body: some View {
        VStack(alignment: .leading, spacing: 16) {
            Text("Development service")
                .font(.title2.weight(.semibold))
                .foregroundStyle(Color.kinlyOcean900)

            statusContent

            if statusModel.status == .unavailable {
                Button {
                    Task { await statusModel.refresh() }
                } label: {
                    Label("Retry", systemImage: "arrow.clockwise")
                        .frame(maxWidth: .infinity, minHeight: 44)
                }
                .buttonStyle(.borderedProminent)
                .tint(.kinlyOcean700)
                .accessibilityHint("Checks the development service again")
            }
        }
        .padding(20)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(statusBackground)
        .clipShape(RoundedRectangle(cornerRadius: 20, style: .continuous))
        .overlay {
            RoundedRectangle(cornerRadius: 20, style: .continuous)
                .stroke(Color.kinlyBorder, lineWidth: 1)
        }
        .accessibilityElement(children: .contain)
        .accessibilityLabel("Kinly service status")
        .accessibilityValue(statusModel.status.accessibilityValue)
        .accessibilityIdentifier("backend_status_card")
    }

    @ViewBuilder
    private var statusContent: some View {
        switch statusModel.status {
        case .checking:
            HStack(spacing: 12) {
                ProgressView()
                    .tint(.kinlyOcean700)
                    .accessibilityLabel("Checking service")
                statusText(
                    title: "Checking availability",
                    detail: "This usually takes only a moment."
                )
            }
        case .available:
            HStack(spacing: 12) {
                Image(systemName: "checkmark.circle.fill")
                    .font(.title)
                    .foregroundStyle(Color.kinlyFresh600)
                    .accessibilityHidden(true)
                statusText(
                    title: "Available",
                    detail: "The development backend reports that it is ready."
                )
            }
        case .unavailable:
            HStack(spacing: 12) {
                Image(systemName: "icloud.slash.fill")
                    .font(.title)
                    .foregroundStyle(Color.kinlyDanger600)
                    .accessibilityHidden(true)
                statusText(
                    title: "Unavailable",
                    detail: "Kinly could not confirm that the development backend is ready."
                )
            }
        }
    }

    private func statusText(title: String, detail: String) -> some View {
        VStack(alignment: .leading, spacing: 4) {
            Text(title)
                .font(.headline)
                .foregroundStyle(Color.kinlyOcean900)
            Text(detail)
                .font(.subheadline)
                .foregroundStyle(Color.kinlyInk600)
        }
    }

    private var statusBackground: Color {
        switch statusModel.status {
        case .checking: .kinlySky100
        case .available: .kinlyFresh100
        case .unavailable: .kinlyDanger100
        }
    }
}

struct UnavailableDestinationView: View {
    let title: String
    let symbol: String

    var body: some View {
        VStack(spacing: 16) {
            Image(systemName: symbol)
                .font(.system(size: 44))
                .foregroundStyle(Color.kinlyOcean700)
                .accessibilityHidden(true)
            Text(title)
                .font(.title2.bold())
                .foregroundStyle(Color.kinlyOcean900)
            Text(
                "Not available in this build. This area will be added through a separately approved feature."
            )
            .multilineTextAlignment(.center)
            .foregroundStyle(Color.kinlyInk600)
        }
        .padding(32)
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .background(Color.kinlySky50)
        .accessibilityElement(children: .combine)
        .accessibilityIdentifier("unavailable_\(title.lowercased())")
    }
}

extension View {
    func kinlyNavigationTitle() -> some View {
        navigationTitle("Kinly")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .topBarLeading) {
                    Image(systemName: "shield.fill")
                        .foregroundStyle(Color.kinlyOcean700)
                        .accessibilityHidden(true)
                }
            }
    }
}

extension Color {
    static let kinlyOcean900 = Color(hex: 0x0B2E59)
    static let kinlyOcean700 = Color(hex: 0x0756A3)
    static let kinlySky500 = Color(hex: 0x25A9E8)
    static let kinlySky50 = Color(hex: 0xF3FAFE)
    static let kinlySky100 = Color(hex: 0xDDF3FF)
    static let kinlyInk600 = Color(hex: 0x52657A)
    static let kinlyBorder = Color(hex: 0xD7E3EC)
    static let kinlyFresh600 = Color(hex: 0x159A73)
    static let kinlyFresh100 = Color(hex: 0xDCF7EC)
    static let kinlyStale600 = Color(hex: 0xB7791F)
    static let kinlyStale100 = Color(hex: 0xFFF1CF)
    static let kinlyDanger600 = Color(hex: 0xD93F32)
    static let kinlyDanger100 = Color(hex: 0xFDE5E1)

    private init(hex: UInt, opacity: Double = 1) {
        self.init(.sRGB, red: Double((hex >> 16) & 0xFF) / 255,
                  green: Double((hex >> 8) & 0xFF) / 255,
                  blue: Double(hex & 0xFF) / 255, opacity: opacity)
    }
}
