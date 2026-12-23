import Foundation

@main
struct TripPlanChecks {
    static func main() throws {
        let a = SavedPlace(name: "A", latitude: -6.6, longitude: 106.8)
        let b = SavedPlace(name: "B", latitude: -6.61, longitude: 106.81)
        var plan = TripPlan(walking: true)
        precondition(plan.next == nil)
        precondition(plan.append(a) && !plan.append(a) && plan.append(b))
        plan.arrive(at: b)
        precondition(plan.next == a)
        plan.arrive(at: a)
        precondition(plan.next == b && plan.completed == 1)

        let data = try plan.exported()
        let copy = try TripPlan(imported: data)
        precondition(copy.stops == plan.stops && copy.walking && copy.completed == 0)
        plan.remove(at: IndexSet(integer: 0))
        precondition(plan.next == b && plan.completed == 0)

        // The sample from the Android README.
        let android = #"{"format":"mapar-journey-1","walking":false,"stops":[{"name":"Stop","lat":-6.6,"lon":106.8}]}"#
        let sample = try TripPlan(imported: Data(android.utf8))
        precondition(sample.stops.first?.name == "Stop")
        for bad in [#"{"format":"x","stops":[{"name":"S","lat":0,"lon":0}]}"#,
                    #"{"format":"mapar-journey-1","stops":[]}"#,
                    #"{"format":"mapar-journey-1","stops":[{"name":"S","lat":95,"lon":0}]}"#] {
            precondition((try? TripPlan(imported: Data(bad.utf8))) == nil)
        }
        print("Trip plan checks passed")
    }
}
