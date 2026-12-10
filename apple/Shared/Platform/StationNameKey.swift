import Foundation

/// Genormaliseerde zendernaam (SPEC §1), identiek aan Android, Windows/webspeler en tools (agent *tables*):
/// 1. Unicode NFKD, combining marks weg, kleine letters;
/// 2. alles wat geen letter of cijfer is wordt een spatie; spaties samenvoegen, trimmen;
/// 3. losse woorden "radio", "fm", "online", "live", "the", "de", "het" weg als er daarna nog iets overblijft;
/// 4. zonder spaties aan elkaar.
/// "Qmusic Non-Stop" → "qmusicnonstop", "Radio 538" → "538", "NPO Radio 2" → "npo2".
enum StationNameKey {
    static let stopWords: Set<String> = ["radio", "fm", "online", "live", "the", "de", "het"]

    /// Stap 1: NFKD, combining marks (Mn, Mc, Me) weg, kleine letters
    static func fold(_ s: String) -> String {
        let scalars = s.decomposedStringWithCompatibilityMapping.unicodeScalars.filter { sc in
            switch sc.properties.generalCategory {
            case .nonspacingMark, .spacingMark, .enclosingMark: return false
            default: return true
            }
        }
        return String(String.UnicodeScalarView(scalars)).lowercased()
    }

    /// Letter of cijfer (Unicode-categorieën L* en Nd, zoals `normalize_station_name` in tools/station_names.py)
    static func isAlnum(_ sc: Unicode.Scalar) -> Bool {
        switch sc.properties.generalCategory {
        case .uppercaseLetter, .lowercaseLetter, .titlecaseLetter, .modifierLetter, .otherLetter, .decimalNumber:
            return true
        default:
            return false
        }
    }

    /// Stap 1 + 2: losse woorden
    static func words(_ name: String) -> [String] {
        var out: [String] = []
        var cur = String.UnicodeScalarView()
        for sc in fold(name).unicodeScalars {
            if isAlnum(sc) {
                cur.append(sc)
            } else if !cur.isEmpty {
                out.append(String(cur))
                cur = String.UnicodeScalarView()
            }
        }
        if !cur.isEmpty { out.append(String(cur)) }
        return out
    }

    /// De sleutel ("" als er geen letters of cijfers in de naam staan)
    static func make(_ name: String) -> String {
        let all = words(name)
        let kept = all.filter { !stopWords.contains($0) }
        return (kept.isEmpty ? all : kept).joined()
    }

    /// Oude sleutel (tabellen van vóór build 52): alleen letters en decimale cijfers, niets weggelaten
    static func legacy(_ name: String) -> String {
        let kept = fold(name).unicodeScalars.filter { sc in
            switch sc.properties.generalCategory {
            case .uppercaseLetter, .lowercaseLetter, .titlecaseLetter, .modifierLetter, .otherLetter, .decimalNumber:
                return true
            default:
                return false
            }
        }
        return String(String.UnicodeScalarView(kept))
    }
}
