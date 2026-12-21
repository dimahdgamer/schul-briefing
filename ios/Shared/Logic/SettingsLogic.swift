import Foundation

typealias SettingsPatch = [String: Any]
private let MERGED_KEYS = ["briefing_by_hour", "bus_by_hour"]

// Keep null values in the outgoing patch. They request removal of a single hour.
func mergePatch(_ base: SettingsPatch, _ patch: SettingsPatch) -> SettingsPatch {
    var merged = base
    for (key, value) in patch {
        if MERGED_KEYS.contains(key), let old = base[key] as? SettingsPatch,
           let changes = value as? SettingsPatch {
            merged[key] = old.merging(changes) { _, latest in latest }
        } else {
            merged[key] = value
        }
    }
    return merged
}

func applyLocally(_ settings: SettingsPatch, _ patch: SettingsPatch) -> SettingsPatch {
    var result = mergePatch(settings, patch)
    for key in MERGED_KEYS {
        guard let values = result[key] as? SettingsPatch else { continue }
        result[key] = values.filter { !($0.value is NSNull) }
    }
    return result
}

func applyLocally(_ settings: SettingsDto, _ patch: SettingsPatch) throws -> SettingsDto {
    let encoded = try JSONEncoder().encode(settings)
    guard let raw = try JSONSerialization.jsonObject(with: encoded) as? SettingsPatch else {
        throw URLError(.cannotParseResponse)
    }
    let changed = try JSONSerialization.data(withJSONObject: applyLocally(raw, patch))
    return try JSONDecoder().decode(SettingsDto.self, from: changed)
}

func busEntry(_ item: BusChoice, _ journeys: Bool, _ stop: BusStop, _ dest: BusStop) -> SettingsPatch {
    var entry: SettingsPatch = [
        "stop_id": stop.id, "stop_name": stop.name, "time": item.time,
        "line": journeys ? (item.legs.first?.line ?? "") : item.line,
        "direction": journeys ? (item.legs.first?.direction ?? "") : item.direction
    ]
    if journeys {
        entry["legs"] = item.legs.map { leg in
            ["line": leg.line, "direction": leg.direction, "from_id": leg.fromId, "from_name": leg.fromName,
             "to_name": leg.toName, "dep": leg.dep, "arr": leg.arr]
        }
        entry["dest_name"] = dest.name
    }
    return entry
}
