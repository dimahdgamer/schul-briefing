import Foundation

// Preserve integers, nulls and booleans in heterogeneous request bodies.
enum JSONBody: Codable, Equatable, Sendable {
    case object([String: JSONBody]), array([JSONBody]), string(String)
    case integer(Int64), decimal(Double), boolean(Bool), null

    init(from decoder: Decoder) throws {
        let value = try decoder.singleValueContainer()
        if value.decodeNil() { self = .null }
        else if let flag = try? value.decode(Bool.self) { self = .boolean(flag) }
        else if let number = try? value.decode(Int64.self) { self = .integer(number) }
        else if let number = try? value.decode(Double.self) { self = .decimal(number) }
        else if let string = try? value.decode(String.self) { self = .string(string) }
        else if let array = try? value.decode([JSONBody].self) { self = .array(array) }
        else { self = .object(try value.decode([String: JSONBody].self)) }
    }

    func encode(to encoder: Encoder) throws {
        var container = encoder.singleValueContainer()
        switch self {
        case .null: try container.encodeNil()
        case .boolean(let value): try container.encode(value)
        case .integer(let value): try container.encode(value)
        case .decimal(let value): try container.encode(value)
        case .string(let value): try container.encode(value)
        case .array(let value): try container.encode(value)
        case .object(let value): try container.encode(value)
        }
    }
}

func jsonBody(_ values: [String: Any]) throws -> JSONBody {
    guard JSONSerialization.isValidJSONObject(values) else {
        throw EncodingError.invalidValue(values, .init(codingPath: [], debugDescription: "Invalid JSON request body"))
    }
    return try JSONDecoder().decode(JSONBody.self, from: JSONSerialization.data(withJSONObject: values))
}
