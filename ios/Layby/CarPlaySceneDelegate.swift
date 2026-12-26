import CarPlay
import UIKit

/// Layby on the CarPlay screen: an audio app (Saved, Top stations, Genres, Search by voice is CarPlay's own).
/// CarPlay draws everything from these templates, so it is safe to use while driving.
final class CarPlaySceneDelegate: UIResponder, CPTemplateApplicationSceneDelegate {
    private var ic: CPInterfaceController?
    private let saved = CPListTemplate(title: tr("Favourites"), sections: [])
    private let top = CPListTemplate(title: tr("Top in %1$s", RadioAPI.countryName(RadioAPI.homeCountry)), sections: [])
    private var observers: [NSObjectProtocol] = []

    func templateApplicationScene(_ scene: CPTemplateApplicationScene, didConnect interfaceController: CPInterfaceController) {
        ic = interfaceController
        saved.tabImage = UIImage(systemName: "star.fill")
        top.tabImage = UIImage(systemName: "chart.bar.fill")
        let genres = CPListTemplate(title: tr("All genres"), sections: [CPListSection(items: RadioAPI.genres.map { genreItem($0) })])
        genres.tabImage = UIImage(systemName: "music.note.list")
        saved.emptyViewTitleVariants = [tr("Favourites")]
        saved.emptyViewSubtitleVariants = [tr("Stations you play show up here.")]
        let tabs = CPTabBarTemplate(templates: [saved, top, genres])
        interfaceController.setRootTemplate(tabs, animated: false, completion: nil)

        CPNowPlayingTemplate.shared.isUpNextButtonEnabled = false
        observers.append(NotificationCenter.default.addObserver(forName: .laybySavedChanged, object: nil, queue: .main) { [weak self] _ in
            MainActor.assumeIsolated { self?.reloadSaved() }
        })
        reloadSaved()
        Task { @MainActor [weak self] in
            let list = await RadioAPI.top(country: RadioAPI.homeCountry)
            guard let self else { return }
            self.top.updateSections([CPListSection(items: list.map { self.item($0) })])
        }
    }

    func templateApplicationScene(_ scene: CPTemplateApplicationScene, didDisconnectInterfaceController interfaceController: CPInterfaceController) {
        observers.forEach { NotificationCenter.default.removeObserver($0) }
        observers.removeAll()
        ic = nil
    }

    @MainActor private func reloadSaved() {
        saved.updateSections([CPListSection(items: Saved.shared.stations.map { item($0) })])
    }

    @MainActor private func item(_ st: Station) -> CPListItem {
        let i = CPListItem(text: st.name, detailText: st.subtitle)
        i.handler = { [weak self] _, done in
            MainActor.assumeIsolated {
                Player.shared.play(st)
                self?.ic?.pushTemplate(CPNowPlayingTemplate.shared, animated: true, completion: nil)
            }
            done()
        }
        Task { @MainActor in if let img = await Images.load(st.favicon) { i.setImage(img) } }
        return i
    }

    @MainActor private func genreItem(_ g: String) -> CPListItem {
        let i = CPListItem(text: g.prefix(1).uppercased() + g.dropFirst(), detailText: nil)
        i.accessoryType = .disclosureIndicator
        i.handler = { [weak self] _, done in
            MainActor.assumeIsolated {
                let t = CPListTemplate(title: i.text ?? g, sections: [])
                self?.ic?.pushTemplate(t, animated: true, completion: nil)
                Task { @MainActor in
                    let list = await RadioAPI.genre(g, country: RadioAPI.homeCountry)
                    var more: [Station] = []
                    if list.count < 10 { more = await RadioAPI.genre(g) }
                    t.updateSections([CPListSection(items: (list + more).prefix(40).map { self?.item($0) }.compactMap { $0 })])
                }
            }
            done()
        }
        return i
    }
}
