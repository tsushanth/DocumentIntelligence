import Combine
import SwiftUI

@main
struct DocuScanAIApp: App {
    
    @StateObject private var appState = AppState()
    
    var body: some Scene {
        WindowGroup {
            ContentView()
                .environmentObject(appState)
        }
    }
}

/// Global app state
@MainActor
class AppState: ObservableObject {
    @Published var isProUser: Bool = false
    @Published var showPaywall: Bool = false

    private var cancellables = Set<AnyCancellable>()

    init() {
        // Mirror the subscription tier reported by SubscriptionManager
        SubscriptionManager.shared.$subscriptionTier
            .map { $0 == .pro }
            .removeDuplicates()
            .receive(on: DispatchQueue.main)
            .sink { [weak self] isPro in
                self?.isProUser = isPro
            }
            .store(in: &cancellables)

        // Check subscription status on launch
        Task {
            await checkSubscription()
        }
    }

    func checkSubscription() async {
        await SubscriptionManager.shared.refreshCustomerInfo()
    }
}
