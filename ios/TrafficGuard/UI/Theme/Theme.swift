import SwiftUI

public enum AppTheme {
    public static let brandDarkBg = Color(red: 15/255, green: 23/255, blue: 42/255) // #0F172A
    public static let brandDarkElevated = Color(red: 39/255, green: 52/255, blue: 73/255) // #273449
    public static let brandDarkShadow = Color(red: 10/255, green: 15/255, blue: 28/255) // #0A0F1C
    
    public static let brandLightBg = Color.white
    public static let brandLightElevated = Color(red: 240/255, green: 242/255, blue: 245/255)
    public static let brandLightShadow = Color(red: 209/255, green: 217/255, blue: 230/255) // #D1D9E6
}

public struct NeumorphicModifier: ViewModifier {
    public var isDark: Bool
    public var cornerRadius: CGFloat
    public var blur: CGFloat
    public var offset: CGFloat

    public func body(content: Content) -> some View {
        let bgColor = isDark ? AppTheme.brandDarkBg : AppTheme.brandLightBg
        let lightShadow = isDark ? AppTheme.brandDarkElevated : Color.white
        let darkShadow = isDark ? AppTheme.brandDarkShadow : AppTheme.brandLightShadow

        content
            .background(bgColor)
            .cornerRadius(cornerRadius)
            .shadow(color: lightShadow.opacity(0.5), radius: blur, x: -offset, y: -offset)
            .shadow(color: darkShadow.opacity(0.8), radius: blur, x: offset, y: offset)
    }
}

public extension View {
    func neumorphic(
        isDark: Bool = true,
        cornerRadius: CGFloat = 16,
        blur: CGFloat = 8,
        offset: CGFloat = 4
    ) -> some View {
        self.modifier(
            NeumorphicModifier(
                isDark: isDark,
                cornerRadius: cornerRadius,
                blur: blur,
                offset: offset
            )
        )
    }
    
    func neumorphicCard(isDark: Bool = true) -> some View {
        self.neumorphic(isDark: isDark, cornerRadius: 16, blur: 8, offset: 4)
    }
}
