import Foundation
import Security
import Shared

/// Guarda um texto no Keychain do aparelho: a sessão ou o login salvo.
final class KeychainStore: SessionStore {
    private let query: [String: Any]

    init(account: String = "session") {
        query = [
            kSecClass as String: kSecClassGenericPassword,
            kSecAttrService as String: "app.vaniala.achievements",
            kSecAttrAccount as String: account,
        ]
    }

    func read() -> String? {
        var search = query
        search[kSecReturnData as String] = true
        var result: AnyObject?
        guard SecItemCopyMatching(search as CFDictionary, &result) == errSecSuccess,
              let data = result as? Data else { return nil }
        return String(data: data, encoding: .utf8)
    }

    func write(value: String?) {
        SecItemDelete(query as CFDictionary)
        guard let value else { return }
        var item = query
        item[kSecValueData as String] = Data(value.utf8)
        item[kSecAttrAccessible as String] = kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly
        SecItemAdd(item as CFDictionary, nil)
    }
}
