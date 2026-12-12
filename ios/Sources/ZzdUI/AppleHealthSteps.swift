#if os(iOS)
  import Foundation
  import HealthKit
  import ZzdCore

  @MainActor final class AppleHealthSteps {
    static let goal = 10_000
    private let store = HKHealthStore()
    private let stepCount = HKQuantityType(.stepCount)

    func authorize() async throws {
      try await store.requestAuthorization(toShare: [], read: [stepCount])
    }

    static func displayWindow(_ checkins: JSON) throws -> JSON {
      let iso = ISO8601DateFormatter()
      iso.formatOptions = [.withInternetDateTime, .withFractionalSeconds]
      let zoneID = checkins["assignmentClock"].s("zoneId", "Asia/Shanghai")
      guard let zone = TimeZone(identifier: zoneID),
        let deadline = iso.date(from: checkins.s("deadline")),
        let now = iso.date(from: checkins.s("serverTime")), !checkins.s("date").isEmpty
      else { throw ClientError.invalidResponse }
      var calendar = Calendar(identifier: .gregorian)
      calendar.timeZone = zone
      let start = calendar.startOfDay(for: deadline)
      guard start < now else { return .null }
      return .body(["date": checkins.s("date"), "startAt": iso.string(from: start),
        "throughAt": iso.string(from: now)])
    }

    func read(_ window: JSON, forAssessment: Bool = true) async throws -> Int? {
      let formatter = ISO8601DateFormatter()
      formatter.formatOptions = [.withInternetDateTime, .withFractionalSeconds]
      guard let start = formatter.date(from: window.s("startAt")),
        let end = formatter.date(from: window.s("throughAt")), start < end
      else { throw ClientError.invalidResponse }
      if #available(iOS 27.0, *),
        let earliest = try await store.earliestAuthorizedSampleDate(for: [stepCount])[stepCount],
        earliest > start
      { return nil }
      guard let total = try await sum(from: start, to: end, options: [.strictStartDate, .strictEndDate])
      else { return nil } // HealthKit returns no samples for denied read access as well.
      if forAssessment, window.s("throughAt") == window.s("deadline"), total < Self.goal {
        // A sample straddles a boundary and could change the outcome.
        guard let includingBoundary = try await sum(from: start, to: end, options: []),
          includingBoundary < Self.goal else { return nil }
      }
      return total
    }

    private func sum(from start: Date, to end: Date, options: HKQueryOptions) async throws -> Int? {
      let samples = HKQuery.predicateForSamples(withStart: start, end: end, options: options)
      return try await withCheckedThrowingContinuation { continuation in
        let query = HKStatisticsQuery(quantityType: stepCount, quantitySamplePredicate: samples,
          options: .cumulativeSum) { _, result, error in
          if (error as? HKError)?.code == .errorNoData {
            continuation.resume(returning: nil)
          } else if let error {
            continuation.resume(throwing: error)
          } else {
            let total = result?.sumQuantity()?.doubleValue(for: .count())
            continuation.resume(returning: total.flatMap {
              $0.isFinite && (0...1_000_000).contains($0) ? Int($0) : nil
            })
          }
        }
        store.execute(query)
      }
    }
  }
#endif
