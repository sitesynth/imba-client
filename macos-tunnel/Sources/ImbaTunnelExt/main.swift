import Foundation
import NetworkExtension

// Entry point of the system extension: hands the process to NetworkExtension, which instantiates the
// class named in Info.plist (NEProviderClasses) when the host app starts the VPN.
autoreleasepool {
    NEProvider.startSystemExtensionMode()
}
dispatchMain()
