import UIKit

/// Draws a `ClinicianBrief` as one A4 page. Text that would run past the page is cut, never pushed
/// to a second page. Mirrors Android's ClinicianBriefPdf, which uses `PdfDocument`; here it is
/// `UIGraphicsPDFRenderer`.
enum ClinicianBriefPDF {
    private static let pageSize = CGSize(width: 595, height: 842)
    private static let margin: CGFloat = 40

    /// Writes the PDF to the temporary directory and returns its URL, ready for a share sheet.
    static func write(_ brief: ClinicianBrief, calendar: Calendar = .current) throws -> URL {
        let url = FileManager.default.temporaryDirectory.appendingPathComponent("clinician-brief.pdf")
        try data(for: brief, calendar: calendar).write(to: url, options: .atomic)
        return url
    }

    static func data(for brief: ClinicianBrief, calendar: Calendar = .current) -> Data {
        let renderer = UIGraphicsPDFRenderer(bounds: CGRect(origin: .zero, size: pageSize))
        return renderer.pdfData { context in
            context.beginPage()
            var page = Page()
            draw(brief, into: &page, calendar: calendar)
        }
    }

    private struct Page {
        var y: CGFloat = ClinicianBriefPDF.margin
        let width = ClinicianBriefPDF.pageSize.width - 2 * ClinicianBriefPDF.margin
        let limit = ClinicianBriefPDF.pageSize.height - ClinicianBriefPDF.margin

        mutating func text(_ value: String, size: CGFloat, bold: Bool = false, color: UIColor = .black, gap: CGFloat = 4) {
            let font = bold ? UIFont.boldSystemFont(ofSize: size) : UIFont.systemFont(ofSize: size)
            let attributes: [NSAttributedString.Key: Any] = [.font: font, .foregroundColor: color]
            let bounds = (value as NSString).boundingRect(
                with: CGSize(width: width, height: .greatestFiniteMagnitude),
                options: [.usesLineFragmentOrigin, .usesFontLeading],
                attributes: attributes,
                context: nil
            )
            let height = ceil(bounds.height)
            if y + height > limit { return }
            (value as NSString).draw(
                with: CGRect(x: ClinicianBriefPDF.margin, y: y, width: width, height: height),
                options: [.usesLineFragmentOrigin, .usesFontLeading],
                attributes: attributes,
                context: nil
            )
            y += height + gap
        }

        mutating func heading(_ value: String) {
            y += 8
            text(value, size: 13, bold: true, color: UIColor(red: 30 / 255, green: 60 / 255, blue: 110 / 255, alpha: 1), gap: 3)
            if let context = UIGraphicsGetCurrentContext() {
                context.setStrokeColor(UIColor(red: 200 / 255, green: 205 / 255, blue: 215 / 255, alpha: 1).cgColor)
                context.setLineWidth(1)
                context.move(to: CGPoint(x: ClinicianBriefPDF.margin, y: y))
                context.addLine(to: CGPoint(x: ClinicianBriefPDF.margin + width, y: y))
                context.strokePath()
            }
            y += 5
        }
    }

    private static func draw(_ brief: ClinicianBrief, into page: inout Page, calendar: Calendar) {
        func day(_ date: Date) -> String { ClinicianBrief.isoDay(date, calendar) }
        page.text("Clinician Visit Brief", size: 22, bold: true)
        page.text(
            "Generated \(day(brief.generatedAt)). Patient-reported and device data, de-identified.",
            size: 9.5, color: .darkGray, gap: 6
        )

        page.heading("Condition")
        page.text(brief.condition?.label ?? "Not selected", size: 11)
        page.text("Period: \(brief.periodText)", size: 10, color: .darkGray)

        page.heading("Top dietary triggers (food eaten 24-72 hours before flare days)")
        if brief.triggers.isEmpty {
            page.text("No food stands out in the data so far.", size: 11)
        } else {
            for (index, trigger) in brief.triggers.enumerated() {
                let ratio: String
                if let value = trigger.riskRatio {
                    ratio = value.isInfinite ? "only before flares" : String(format: "%.1fx", value)
                } else {
                    ratio = "n/a"
                }
                let adjusted = trigger.adjusted ? "  [Confounder adjusted]" : ""
                page.text(
                    "\(index + 1). \(trigger.name): \(Int(trigger.confidence))% confidence, risk ratio \(ratio) (\(trigger.verdict))\(adjusted)",
                    size: 11
                )
            }
        }

        page.heading("Sleep and HRV confounders")
        if brief.confounderNotes.isEmpty {
            page.text("No flare day was explained by poor sleep or an unexplained HRV drop.", size: 11)
        } else {
            for note in brief.confounderNotes { page.text("- \(note)", size: 10.5) }
        }

        page.heading("Validated scores")
        if let rapid = brief.rapid3 {
            page.text(
                "RAPID3 (LOINC \(ClinicalCodes.rapid3)): \(rapid.score) / 30, \(rapid.category.label), \(day(rapid.timestamp))",
                size: 11
            )
        } else {
            page.text("RAPID3 (LOINC \(ClinicalCodes.rapid3)): no result", size: 11)
        }
        if let promis = brief.promis {
            page.text("PROMIS-29 (LOINC \(ClinicalCodes.promisPanel), \(ClinicalCodes.promisPanelName)), \(day(promis.timestamp))", size: 11)
            for domain in Promis29.Domain.allCases {
                guard let t = promis.tScores[domain.rawValue] else { continue }
                let flag = brief.promisWorsened.contains(domain) ? "  (worse by 5 or more)" : ""
                page.text("   \(domain.label): T \(t)\(flag)", size: 10, gap: 1)
            }
            page.text("   Pain intensity: \(promis.painIntensity) / 10", size: 10)
            page.text("T-scores are an app estimate, not the official lookup tables. 50 is the population average.", size: 8.5, color: .darkGray)
        } else {
            page.text("PROMIS-29 (LOINC \(ClinicalCodes.promisPanel)): no result", size: 11)
        }

        page.heading("Biomarkers")
        if let crp = brief.latestCrp {
            page.text("CRP \(crp.value) mg/L on \(day(crp.at))", size: 11)
        } else {
            page.text("CRP: none logged", size: 11)
        }
        if let esr = brief.latestEsr {
            page.text("ESR \(Int(esr.value)) mm/hr on \(day(esr.at))", size: 11)
        } else {
            page.text("ESR: none logged", size: 11)
        }
        page.text(
            "Correlation in one person's data is not proof of cause. Decisions about diet and treatment belong to the patient and clinician.",
            size: 8.5, color: .darkGray
        )
    }
}
