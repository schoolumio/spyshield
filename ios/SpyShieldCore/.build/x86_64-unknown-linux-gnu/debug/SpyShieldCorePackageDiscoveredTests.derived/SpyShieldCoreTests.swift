import XCTest
@testable import SpyShieldCoreTests

fileprivate extension DetectionEngineTests {
    @available(*, deprecated, message: "Not actually deprecated. Marked as deprecated to allow inclusion of deprecated tests (which test deprecated functionality) without warnings")
    static nonisolated(unsafe) let __allTests__DetectionEngineTests = [
        ("testActiveCallIsUnknownYellow", testActiveCallIsUnknownYellow),
        ("testCaptureStopResolvesAndFallsBackToSuspicious", testCaptureStopResolvesAndFallsBackToSuspicious),
        ("testDisabledByUserDoesNotDegrade", testDisabledByUserDoesNotDegrade),
        ("testEveryClassificationHasAnExplanationWithLimits", testEveryClassificationHasAnExplanationWithLimits),
        ("testFreshEngineIsClearGreenWithNoEvents", testFreshEngineIsClearGreenWithNoEvents),
        ("testGrowingSetEmitsAgainRepeatsDoNot", testGrowingSetEmitsAgainRepeatsDoNot),
        ("testGuardRejectsInventedClaims", testGuardRejectsInventedClaims),
        ("testImpossibleFeaturesNeverClaimedOnIOS", testImpossibleFeaturesNeverClaimedOnIOS),
        ("testIndicatorOutsideCallIsIgnored", testIndicatorOutsideCallIsIgnored),
        ("testIndicatorsExpire", testIndicatorsExpire),
        ("testNoSequenceOfNonOSSignalsEverConfirms", testNoSequenceOfNonOSSignalsEverConfirms),
        ("testOSCaptureIsConfirmedRedHigh", testOSCaptureIsConfirmedRedHigh),
        ("testRepeatedCaptureReportsDoNotDuplicate", testRepeatedCaptureReportsDoNotDuplicate),
        ("testRevokedPermissionIsUnknownAndRestoreResolves", testRevokedPermissionIsUnknownAndRestoreResolves),
        ("testSameCategoryFromTwoAppsCountsOnce", testSameCategoryFromTwoAppsCountsOnce),
        ("testSensitivityThresholds", testSensitivityThresholds),
        ("testTwoDistinctIndicatorsInCallAreSuspicious", testTwoDistinctIndicatorsInCallAreSuspicious),
        ("testUnknownCallTypeWording", testUnknownCallTypeWording),
        ("testUnsupportedOSAloneDoesNotLeaveClear", testUnsupportedOSAloneDoesNotLeaveClear)
    ]
}
@available(*, deprecated, message: "Not actually deprecated. Marked as deprecated to allow inclusion of deprecated tests (which test deprecated functionality) without warnings")
func __SpyShieldCoreTests__allTests() -> [XCTestCaseEntry] {
    return [
        testCase(DetectionEngineTests.__allTests__DetectionEngineTests)
    ]
}