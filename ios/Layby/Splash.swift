import SwiftUI

/// The opening of Layby on the phone: popcorn falling slowly, as in Layby for Android's welcome, and the
/// popcorn bucket popping in. About two seconds, then the app; tapping skips it.
struct Splash: View {
    var done: () -> Void
    @State private var pop = false
    @State private var title = false
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    var body: some View {
        ZStack {
            Color("LaunchBackground").ignoresSafeArea()
            if !reduceMotion { FallingPopcorn().ignoresSafeArea() }
            VStack(spacing: 18) {
                Image("Popcorn")
                    .resizable().scaledToFit()
                    .frame(width: 150)
                    .scaleEffect(pop ? 1 : 0.4)
                    .rotationEffect(.degrees(pop ? 0 : -14))
                    .opacity(pop ? 1 : 0)
                Text("Layby")
                    .font(.system(size: 40, weight: .heavy, design: .rounded))
                    .foregroundStyle(Color("Gold"))
                    .opacity(title ? 1 : 0)
                    .offset(y: title ? 0 : 12)
            }
        }
        .contentShape(Rectangle())
        .onTapGesture { done() }
        .task {
            withAnimation(.spring(response: 0.55, dampingFraction: 0.55)) { pop = true }
            withAnimation(.easeOut(duration: 0.5).delay(0.35)) { title = true }
            try? await Task.sleep(for: .seconds(reduceMotion ? 0.8 : 2.0))
            done()
        }
    }
}

/// Little clusters of cream and yellow puffs, turning as they fall (drawn, no images).
struct FallingPopcorn: View {
    private struct Kernel { let x: Double; let y: Double; let speed: Double; let size: Double; let angle: Double; let spin: Double; let warm: Bool }
    private let kernels: [Kernel] = {
        var g = SystemRandomNumberGenerator()
        return (0..<26).map { _ in
            Kernel(x: .random(in: 0...1, using: &g), y: .random(in: 0...1, using: &g), speed: .random(in: 30...80, using: &g),
                   size: .random(in: 7...15, using: &g), angle: .random(in: 0...360, using: &g),
                   spin: .random(in: -45...45, using: &g), warm: .random(using: &g))
        }
    }()
    @State private var start = Date()

    var body: some View {
        TimelineView(.animation) { tl in
            Canvas { ctx, size in
                let t = tl.date.timeIntervalSince(start)
                for k in kernels {
                    let span = size.height + k.size * 4
                    let y = (k.y * span + k.speed * t).truncatingRemainder(dividingBy: span) - k.size * 2
                    var c = ctx
                    c.translateBy(x: k.x * size.width, y: y)
                    c.rotate(by: .degrees(k.angle + k.spin * t))
                    let s = k.size
                    let soft = k.warm ? Color(red: 1, green: 0.79, blue: 0.29).opacity(0.33) : Color(red: 0.96, green: 0.92, blue: 0.83).opacity(0.33)
                    let core = k.warm ? Color(red: 1, green: 0.89, blue: 0.63).opacity(0.53) : Color.white.opacity(0.53)
                    for (dx, dy, r) in [(-0.55, 0.0, 0.7), (0.55, -0.15, 0.75), (0.0, -0.6, 0.65)] {
                        c.fill(Path(ellipseIn: CGRect(x: (dx - r) * s, y: (dy - r) * s, width: 2 * r * s, height: 2 * r * s)), with: .color(soft))
                    }
                    c.fill(Path(ellipseIn: CGRect(x: -0.45 * s, y: (0.15 - 0.45) * s, width: 0.9 * s, height: 0.9 * s)), with: .color(core))
                }
            }
        }
    }
}
