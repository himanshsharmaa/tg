import SwiftUI

public struct NeumorphicButtonStyle: ButtonStyle {
    public var isDark: Bool
    
    public init(isDark: Bool = true) {
        self.isDark = isDark
    }

    public func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .padding()
            .scaleEffect(configuration.isPressed ? 0.95 : 1.0)
            .neumorphic(
                isDark: isDark,
                cornerRadius: 12,
                blur: configuration.isPressed ? 4 : 8,
                offset: configuration.isPressed ? 2 : 4
            )
            .animation(.easeOut(duration: 0.15), value: configuration.isPressed)
    }
}

public struct NeumorphicTextField: View {
    var placeholder: String
    @Binding var text: String
    var isDark: Bool = true

    public init(placeholder: String, text: Binding<String>, isDark: Bool = true) {
        self.placeholder = placeholder
        self._text = text
        self.isDark = isDark
    }

    public var body: some View {
        TextField(placeholder, text: $text)
            .padding()
            .foregroundColor(isDark ? .white : .black)
            .neumorphic(isDark: isDark, cornerRadius: 10, blur: 4, offset: 2)
            .padding(.horizontal)
    }
}
