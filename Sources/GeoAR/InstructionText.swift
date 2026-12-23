import Foundation

/// Apple Maps writes its instructions in English in Indonesia. This turns the known
/// sentence forms into Indonesian and leaves anything else as it was.
enum InstructionText {
    static func indonesian(_ text: String) -> String {
        let text = text.trimmingCharacters(in: .whitespacesAndNewlines)
        if let m = match(#"^At the end of the road, (.+)$"#, text), let rest = known(m[0]) {
            return "Di ujung jalan, \(lowerFirst(rest))"
        }
        if let m = match(#"^At the traffic lights?, (.+)$"#, text), let rest = known(m[0]) {
            return "Di lampu lalu lintas, \(lowerFirst(rest))"
        }
        return known(text) ?? text
    }

    /// Direction named by an Indonesian instruction: -1 for left, 1 for right, nil for neither.
    static func turn(_ text: String?) -> Double? {
        guard let text, let m = match(#"^(?:.+, )?belok(?: sedikit| tajam)? (kiri|kanan)(?: ke .+)?$"#, text) else { return nil }
        return m[0].lowercased() == "kiri" ? -1 : 1
    }

    private static func known(_ text: String) -> String? {
        if let m = match(#"^(.+?) (?:onto|on to) (.+)$"#, text) {
            let road = m[1].lowercased() == "the path" ? "jalan setapak" : m[1]
            return maneuver(m[0]).map { "\($0) ke \(road)" }
        }
        if let whole = maneuver(text) { return whole }
        if let m = match(#"^Start on (.+)$"#, text) { return "Mulai di \(m[0])" }
        if let m = match(#"^Continue (?:on|along) (.+)$"#, text) { return "Lanjut di \(m[0])" }
        if let m = match(#"^(?:Walk|Drive|Go) over the bridge, (.+)$"#, text) { return "Lewati jembatan, \(m[0])" }
        if let m = match(#"^Cross (.+) and continue straight$"#, text) { return "Seberangi \(m[0]), lalu terus lurus" }
        return nil
    }

    private static func maneuver(_ text: String) -> String? {
        if let m = match(#"^(?:Take|Make|Turn)(?: a)?( slight| sharp)? (left|right)(?: turn)?$"#, text) {
            let degree = ["slight": " sedikit", "sharp": " tajam"][m[0].trimmingCharacters(in: .whitespaces).lowercased()] ?? ""
            return "Belok\(degree) \(side(m[1]))"
        }
        if let m = match(#"^(?:Keep|Bear|Stay)(?: to the)? (left|right)$"#, text) { return "Ambil sisi \(side(m[0]))" }
        if match(#"^(?:Make|Take) a U-turn$"#, text) != nil { return "Putar balik" }
        if match(#"^(?:Continue|Continue straight|Go straight)$"#, text) != nil { return "Terus lurus" }
        if match(#"^Proceed to the route$"#, text) != nil { return "Menuju rute" }
        if match(#"^Arrive at (?:the|your) destination$"#, text) != nil { return "Tiba di tujuan" }
        if match(#"^Take the stairs$"#, text) != nil { return "Lewati tangga" }
        if match(#"^Take the stairs and walk over the bridge$"#, text) != nil { return "Lewati tangga dan jembatan" }
        if match(#"^(?:Walk|Drive|Go) over the bridge$"#, text) != nil { return "Lewati jembatan" }
        if let m = match(#"^(?:The|Your) destination is on your (left|right)$"#, text) { return "Tujuan ada di sebelah \(side(m[0]))" }
        if let m = match(#"^At the roundabout, take the (first|second|third|fourth|fifth) exit$"#, text),
           let exit = ["first": "pertama", "second": "kedua", "third": "ketiga", "fourth": "keempat", "fifth": "kelima"][m[0].lowercased()] {
            return "Di bundaran, ambil jalan keluar \(exit)"
        }
        return nil
    }

    private static func side(_ word: String) -> String { word.lowercased() == "left" ? "kiri" : "kanan" }

    private static func lowerFirst(_ text: String) -> String { text.prefix(1).lowercased() + text.dropFirst() }

    /// Captured groups, with "" for a group that took no part, or nil when the text differs.
    private static func match(_ pattern: String, _ text: String) -> [String]? {
        guard let regex = try? NSRegularExpression(pattern: pattern, options: .caseInsensitive),
              let result = regex.firstMatch(in: text, range: NSRange(text.startIndex..., in: text)) else { return nil }
        return (1..<max(1, result.numberOfRanges)).map { index in
            Range(result.range(at: index), in: text).map { String(text[$0]) } ?? ""
        }
    }
}
