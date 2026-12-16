import XCTest
@testable import App

/// Files in the app (decision 353): the message, the names, preview or share menu, and who may send.
final class FileHandoffTests: XCTestCase {
    func testReadsAFileAndATooLargeOne() {
        let data = Data("a;b".utf8).base64EncodedString()
        XCTAssertEqual(
            HandedFile.parse(#"{"name":"leases.csv","type":"text/csv","data":"\#(data)"}"#),
            .file(name: "leases.csv", type: "text/csv", data: Data("a;b".utf8)))
        XCTAssertEqual(HandedFile.parse(#"{"name":"datev.zip","tooLarge":true}"#), .tooLarge(name: "datev.zip"))
        XCTAssertEqual(
            HandedFile.parse(#"{"name":"x","data":""}"#), .file(name: "x", type: "", data: Data()))
    }

    func testIgnoresAnythingElse() {
        XCTAssertNil(HandedFile.parse("not json"))
        XCTAssertNil(HandedFile.parse(#"{"type":"text/csv","data":""}"#))
        XCTAssertNil(HandedFile.parse(#"{"name":"a.pdf","data":"%%%"}"#))
        XCTAssertNil(HandedFile.parse(["name": "a.pdf"]))
    }

    func testPreviewsPdfsAndPicturesOnly() {
        XCTAssertTrue(FileHandoffRules.preview(type: "application/pdf", name: "x"))
        XCTAssertTrue(FileHandoffRules.preview(type: "image/jpeg", name: "x"))
        XCTAssertTrue(FileHandoffRules.preview(type: "", name: "Abrechnung.PDF"))
        XCTAssertFalse(FileHandoffRules.preview(type: "text/csv", name: "leases.csv"))
        XCTAssertFalse(FileHandoffRules.preview(type: "", name: "datev.zip"))
    }

    func testKeepsNamesInsideTheFolder() {
        XCTAssertEqual(FileHandoffRules.safeName("../../etc/passwd.pdf", type: ""), "passwd.pdf")
        XCTAssertEqual(FileHandoffRules.safeName("a\\b\\c.csv", type: ""), "c.csv")
        XCTAssertEqual(FileHandoffRules.safeName("..", type: ""), "file")
        XCTAssertEqual(FileHandoffRules.safeName("", type: "application/pdf"), "file.pdf")
        XCTAssertEqual(FileHandoffRules.safeName("Fotos Keller-12", type: "image/jpeg"), "Fotos Keller-12.jpeg")
        XCTAssertEqual(FileHandoffRules.safeName("a:b\u{0}.csv", type: ""), "ab.csv")
    }

    func testOnlyTheGivenOriginsMaySend() {
        let allowed = ["https://nas.local:8443", "http://localhost:8000", "capacitor://localhost"]
        XCTAssertTrue(FileHandoffRules.accepts(scheme: "https", host: "nas.local", port: 8443, allowed: allowed))
        XCTAssertTrue(FileHandoffRules.accepts(scheme: "http", host: "localhost", port: 8000, allowed: allowed))
        XCTAssertTrue(FileHandoffRules.accepts(scheme: "capacitor", host: "localhost", port: 0, allowed: allowed))
        XCTAssertFalse(FileHandoffRules.accepts(scheme: "https", host: "nas.local", port: 0, allowed: allowed))
        XCTAssertFalse(FileHandoffRules.accepts(scheme: "https", host: "evil.example", port: 8443, allowed: allowed))
        XCTAssertFalse(FileHandoffRules.accepts(scheme: "http", host: "localhost", port: 8000, allowed: []))
    }
}
