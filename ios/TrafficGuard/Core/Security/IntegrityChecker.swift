import Foundation

public struct IntegrityChecker {
    public static func isJailbroken() -> Bool {
        #if targetEnvironment(simulator)
        return false
        #endif
        
        let pathList = [
            "/Applications/Cydia.app",
            "/Applications/Sileo.app",
            "/Library/MobileSubstrate/MobileSubstrate.dylib",
            "/bin/bash",
            "/usr/sbin/sshd",
            "/etc/apt",
            "/private/var/lib/apt/"
        ]
        
        for path in pathList {
            if FileManager.default.fileExists(atPath: path) {
                return true
            }
        }
        
        // Write Test
        do {
            let testContent = "sandbox_jailbreak_check"
            try testContent.write(toFile: "/private/jailbreak.txt", atomically: true, encoding: .utf8)
            try FileManager.default.removeItem(atPath: "/private/jailbreak.txt")
            return true // Jailbroken if app can write to system directories!
        } catch {
            return false // Safe sandboxed execution
        }
    }
    
    public static func isRunningInSimulator() -> Bool {
        #if targetEnvironment(simulator)
        return true
        #else
        return false
        #endif
    }
}
