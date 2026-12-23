import Foundation

@main
enum InstructionTextChecks {
    static func main() {
        // The first group was returned by MapKit for routes in Samarinda.
        let cases = [
            ("Take a right onto Jalan K.H. Fakhruddin", "Belok kanan ke Jalan K.H. Fakhruddin"),
            ("Turn left onto Jalan Slamet Riyadi", "Belok kiri ke Jalan Slamet Riyadi"),
            ("Turn right", "Belok kanan"),
            ("Take a left", "Belok kiri"),
            ("Start on Jalan Otto Iskandardinata", "Mulai di Jalan Otto Iskandardinata"),
            ("Proceed to the route", "Menuju rute"),
            ("Arrive at the destination", "Tiba di tujuan"),
            ("Take a right onto the path", "Belok kanan ke jalan setapak"),
            ("Take the stairs", "Lewati tangga"),
            ("Take the stairs and walk over the bridge", "Lewati tangga dan jembatan"),
            ("Take a slight right turn onto W.R. Soepratman", "Belok sedikit kanan ke W.R. Soepratman"),
            ("Walk over the bridge, Jalan Slamet Riyadi", "Lewati jembatan, Jalan Slamet Riyadi"),
            ("Cross Jalan R.E. Martadinata and continue straight", "Seberangi Jalan R.E. Martadinata, lalu terus lurus"),
            ("The destination is on your right", "Tujuan ada di sebelah kanan"),
            ("Make a U-turn", "Putar balik"),
            ("Continue onto Jalan Milono", "Terus lurus ke Jalan Milono"),
            ("At the end of the road, turn left onto Jalan Milono", "Di ujung jalan, belok kiri ke Jalan Milono"),
            ("At the roundabout, take the second exit onto Jalan Milono", "Di bundaran, ambil jalan keluar kedua ke Jalan Milono"),
            // Unknown or already Indonesian text must stay whole.
            ("Take the ferry onto Pulau Kaget", "Take the ferry onto Pulau Kaget"),
            ("Belok kiri ke Jalan Milono", "Belok kiri ke Jalan Milono"),
            ("", "")
        ]
        for (input, expected) in cases {
            let output = InstructionText.indonesian(input)
            precondition(output == expected, "\(input): \(output)")
        }
        precondition(InstructionText.turn("Belok kiri ke Jalan Slamet Riyadi") == -1)
        precondition(InstructionText.turn("Di ujung jalan, belok sedikit kanan") == 1)
        precondition(InstructionText.turn("Terus lurus ke Jalan Kanan") == nil && InstructionText.turn(nil) == nil)
        print("Instruction text checks passed")
    }
}
