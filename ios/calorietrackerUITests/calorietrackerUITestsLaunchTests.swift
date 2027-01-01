import XCTest

final class calorietrackerUITestsLaunchTests: XCTestCase {
    override func setUpWithError() throws {
        continueAfterFailure = false
    }

    @MainActor
    func testLaunchShowsMainNavigationAndHome() throws {
        let app = XCUIApplication()
        app.launchArguments = [
            "--ui-testing", "--ui-testing-reset", "--ui-testing-onboarded",
            "-AppleLanguages", "(en)", "-AppleLocale", "en_US",
            "-WorkoutVectorsBaseURL", "none",
            // The floating voice mascot is hidden by default; this test checks it.
            "-hideVoiceShortcut", "NO",
        ]
        app.launch()

        XCTAssertTrue(app.buttons["home.add"].waitForExistence(timeout: 15), app.debugDescription)
        // The lean default bar: Workouts stays hidden until it is turned on in Settings > Tab Bar.
        for tab in ["Home", "Flare", "Progress", "Coach", "Settings"] {
            XCTAssertTrue(app.tabBars.buttons[tab].exists, "Missing tab: \(tab)")
        }
        XCTAssertFalse(app.tabBars.buttons["Workouts"].exists)
        XCTAssertTrue(app.tabBars.buttons["Home"].isSelected)
        XCTAssertTrue(app.buttons["voiceAssistantButton"].isHittable)
        XCTAssertFalse(app.buttons["nav.camera"].exists)
        XCTAssertTrue(app.buttons["home.week.today"].exists)
        XCTAssertTrue(app.tabBars.firstMatch.exists)
        XCTAssertFalse(app.buttons["Get Started"].exists)

        let attachment = XCTAttachment(screenshot: app.screenshot())
        attachment.name = "Home navigation"
        attachment.lifetime = .keepAlways
        add(attachment)

        for tab in ["Flare", "Progress", "Coach", "Settings", "Home"] {
            let button = app.tabBars.buttons[tab]
            button.tap()
            XCTAssertTrue(button.isSelected, "Did not select \(tab) from the tab bar")
        }
        XCTAssertTrue(app.buttons["home.add"].exists)
    }
}
