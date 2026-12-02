import SwiftUI

public enum KlipTheme {
    // Deep charcoal surface hierarchy matching design/mac/
    public static let canvas = Color(red: 0.055, green: 0.067, blue: 0.059)        // #0E110F
    public static let sidebar = Color(red: 0.071, green: 0.086, blue: 0.075)       // #121613
    public static let card = Color(red: 0.102, green: 0.122, blue: 0.106)          // #1A1F1B
    public static let cardElevated = Color(red: 0.133, green: 0.157, blue: 0.137)  // #222823
    public static let border = Color.white.opacity(0.08)

    // Soft mint accent (#A9E9CC)
    public static let mint = Color(red: 0.663, green: 0.914, blue: 0.800)          // #A9E9CC
    public static let mintSubtle = Color(red: 0.663, green: 0.914, blue: 0.800).opacity(0.14)
    public static let mintBorder = Color(red: 0.663, green: 0.914, blue: 0.800).opacity(0.45)

    // Text hierarchy
    public static let textPrimary = Color.white
    public static let textSecondary = Color.white.opacity(0.62)
    public static let textMuted = Color.white.opacity(0.40)
    public static let textOnMint = Color(red: 0.055, green: 0.086, blue: 0.071)
}

public extension Color {
    init?(hexString: String) {
        let cleaned = hexString.trimmingCharacters(in: .whitespacesAndNewlines)
            .replacingOccurrences(of: "#", with: "")
        guard cleaned.count == 6 || cleaned.count == 8,
              let value = UInt64(cleaned, radix: 16) else {
            return nil
        }
        if cleaned.count == 6 {
            let r = Double((value >> 16) & 0xFF) / 255.0
            let g = Double((value >> 8) & 0xFF) / 255.0
            let b = Double(value & 0xFF) / 255.0
            self.init(red: r, green: g, blue: b)
        } else {
            let a = Double((value >> 24) & 0xFF) / 255.0
            let r = Double((value >> 16) & 0xFF) / 255.0
            let g = Double((value >> 8) & 0xFF) / 255.0
            let b = Double(value & 0xFF) / 255.0
            self.init(red: r, green: g, blue: b, opacity: a)
        }
    }
}
