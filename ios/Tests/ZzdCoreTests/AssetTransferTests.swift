import XCTest
import CryptoKit
@testable import ZzdCore

private struct NoSessionVault:SessionVault {func read()throws->Data?{nil};func write(_ data:Data?)throws{}}
private actor TicketTransport:HTTPTransport {
    let bytes:Data
    let wrongHash:Bool
    init(_ bytes:Data,wrongHash:Bool=false){self.bytes=bytes;self.wrongHash=wrongHash}
    func send(_ request:URLRequest,file:URL?)async throws->(Data,HTTPURLResponse){
        let url=request.url!;let body:JSON
        if url.path.hasSuffix("/auth/me"){body = JSON.body(["memberId":"owner","name":"Synthetic","studentNo":"01","csrfToken":"test-csrf"]).adding(["isTest":.bool(true)])}
        else{body = .object(["downloadUrl":.string("https://goodsilk-zzd-archive.oss-cn-hangzhou.aliyuncs.com/test"),"byteSize":.integer(Int64(bytes.count)),"sha256":.string(wrongHash ? String(repeating:"a",count:64):SHA256.hash(data:bytes).map{String(format:"%02x",$0)}.joined())])}
        return (try JSONEncoder().encode(body),HTTPURLResponse(url:url,statusCode:200,httpVersion:nil,headerFields:nil)!)
    }
}
private struct BytesDownloader:AssetDownloader {
    let bytes:Data
    func download(_ url:URL)async throws->(URL,HTTPURLResponse){let f=FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString);try bytes.write(to:f);return(f,HTTPURLResponse(url:url,statusCode:200,httpVersion:nil,headerFields:nil)!)}
}
private actor BusyPhotoTransport:HTTPTransport {
 let bytes:Data,failures:[Int]
 var puts=0,creates=0,archived=false
 init(_ bytes:Data,failures:[Int]){self.bytes=bytes;self.failures=failures}
 func counts()->(Int,Int){(puts,creates)}
 func send(_ request:URLRequest,file:URL?)async throws->(Data,HTTPURLResponse){
  let url=request.url!;var code=200;let body:JSON
  if url.path.hasSuffix("/auth/me"){body=JSON.body(["memberId":"owner","name":"Synthetic","studentNo":"01","csrfToken":"test-csrf"]).adding(["isTest":.bool(true)])}
  else if request.httpMethod=="PUT"{puts+=1;if puts<=failures.count{code=failures[puts-1];body = .body(["code":"PHOTO_PROCESSOR_BUSY","message":"Synthetic busy"])}else{archived=true;body = .body(["status":"archived"])}}
  else if url.path.hasSuffix("/photos"){creates+=1;body = .body(["photoId":"11111111-1111-4111-a111-111111111111"])}
  else{body = .object(["status":.string(archived ? "archived" : "pending"),"byteSize":.integer(Int64(bytes.count)),"sha256":.string(SHA256.hash(data:bytes).map{String(format:"%02x",$0)}.joined())])}
  return(try JSONEncoder().encode(body),HTTPURLResponse(url:url,statusCode:code,httpVersion:nil,headerFields:nil)!)
 }
}
final class AssetTransferTests:XCTestCase {
    func testAlbumRetriesBusyProcessorWithSamePhotoAndOriginalBytes()async throws{
        let bytes=Data("synthetic original heic".utf8),transport=BusyPhotoTransport(Data("synthetic original heic".utf8),failures:[503,503])
        let api=APIClient(transport:transport,vault:NoSessionVault());_ = try await api.me()
        let url=FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString);try bytes.write(to:url);defer{try? FileManager.default.removeItem(at:url)}
        let file=DraftFile(id:UUID().uuidString.lowercased(),name:"photo.heic",contentType:"image/heic",byteSize:Int64(bytes.count),sha256:try DraftStore.hash(url),relativePath:"source")
        _ = try await AssetTransfer(api:api,retryWait:{_ in}).upload(file:file,url:url,scope:"/activities/11111111-1111-4111-a111-111111111111/photos",owner:"owner",photoDate:"2026-11-21")
        let counts=await transport.counts();XCTAssertEqual(counts.0,3);XCTAssertEqual(counts.1,1);XCTAssertEqual(try Data(contentsOf:url),bytes)
    }
    func testAlbumValidationErrorDoesNotRetryAndOriginalRemains()async throws{
        let bytes=Data("synthetic invalid image".utf8),transport=BusyPhotoTransport(Data("synthetic invalid image".utf8),failures:[422])
        let api=APIClient(transport:transport,vault:NoSessionVault());_ = try await api.me()
        let url=FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString);try bytes.write(to:url);defer{try? FileManager.default.removeItem(at:url)}
        let file=DraftFile(id:UUID().uuidString.lowercased(),name:"photo.heic",contentType:"image/heic",byteSize:Int64(bytes.count),sha256:try DraftStore.hash(url),relativePath:"source")
        do{_ = try await AssetTransfer(api:api,retryWait:{_ in XCTFail("Validation error retried")}).upload(file:file,url:url,scope:"/activities/11111111-1111-4111-a111-111111111111/photos",owner:"owner",photoDate:"2026-11-21");XCTFail("Invalid photo accepted")}catch let e as APIError{XCTAssertEqual(e.status,422)}
        let counts=await transport.counts();XCTAssertEqual(counts.0,1);XCTAssertEqual(counts.1,1);XCTAssertEqual(try Data(contentsOf:url),bytes)
    }
    func testAlbumDraftAllowsTwentyAndRejectsTwentyFirstWithoutLosingFiles()throws{
        let root=FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString);defer{try? FileManager.default.removeItem(at:root)}
        let store=DraftStore(root:root);var draft=try store.loadOrCreate(owner:"owner",date:"album",type:"activity")
        let source=root.appendingPathComponent("source.heic");try Data("synthetic original".utf8).write(to:source)
        for n in 1...20{draft=try store.add(source:source,name:"photo\(n).heic",contentType:"image/heic",to:draft)}
        XCTAssertEqual(draft.files.count,20);XCTAssertThrowsError(try store.add(source:source,name:"photo21.heic",contentType:"image/heic",to:draft));let restored=try store.loadOrCreate(owner:"owner",date:"album",type:"activity");XCTAssertEqual(restored.files,draft.files)
    }
    func testPreviewRequiresTicketHashAndCopiesVerifiedBytes()async throws{
        let bytes=Data("synthetic original".utf8)
        let api=APIClient(transport:TicketTransport(bytes),vault:NoSessionVault());_ = try await api.me()
        let transfer=AssetTransfer(api:api,downloader:BytesDownloader(bytes:bytes))
        let file=try await transfer.download(asset:.body(["originalName":"example.txt"]),path:"/attachments/example",owner:"owner",preview:true)
        defer{try? FileManager.default.removeItem(at:file.deletingLastPathComponent())}
        XCTAssertEqual(try Data(contentsOf:file),bytes)
        let badAPI=APIClient(transport:TicketTransport(bytes,wrongHash:true),vault:NoSessionVault());_ = try await badAPI.me()
        do{_ = try await AssetTransfer(api:badAPI,downloader:BytesDownloader(bytes:bytes)).download(asset:.null,path:"/attachments/example",owner:"owner",preview:true);XCTFail("Unverified download accepted")}
        catch ClientError.archiveUnverified{}catch{XCTFail("Unexpected error: \(error)")}
    }
    func testDownloadRejectsDifferentOwnerBeforeTransport()async throws{
        let api=APIClient(transport:TicketTransport(Data("x".utf8)),vault:NoSessionVault());_ = try await api.me()
        do{_ = try await AssetTransfer(api:api).download(asset:.null,path:"/attachments/example",owner:"other");XCTFail("Cross-owner download accepted")}
        catch ClientError.sessionChanged{}catch{XCTFail("Unexpected error: \(error)")}
    }
}
private actor FlakyAlbumTransport: HTTPTransport {
 let bytes: Data
 var metadataAttempts=0,statusAttempts=0,archived=false,failedInit=false,failedStatus=false
 init(_ bytes:Data){self.bytes=bytes}
 func counts()->(Int,Int){(metadataAttempts,statusAttempts)}
 func send(_ request:URLRequest,file:URL?)async throws->(Data,HTTPURLResponse){
  let url=request.url!;var status=200;let body:JSON
  if url.path.hasSuffix("/auth/me"){body = .body(["memberId":"owner","name":"Synthetic","studentNo":"01","csrfToken":"test-csrf"]).adding(["isTest":.bool(true)])}
  else if url.path.hasSuffix("/photos"){
   metadataAttempts+=1
   if !failedInit{failedInit=true;status=502;body = .body(["code":"HTTP_ERROR","message":"Synthetic restart"])}
   else{archived=false;body = .body(["photoId":"11111111-1111-4111-a111-111111111111"])}
  }else if request.httpMethod=="PUT"{archived=true;body = .body(["status":"archived"])}
  else{
   statusAttempts+=1
   if archived && !failedStatus{failedStatus=true;status=502;body = .body(["code":"HTTP_ERROR","message":"Synthetic restart"])}
   else{body = .object(["status":.string(archived ? "archived":"pending"),"byteSize":.integer(Int64(bytes.count)),"sha256":.string(SHA256.hash(data:bytes).map{String(format:"%02x",$0)}.joined())])}
  }
  return(try JSONEncoder().encode(body),HTTPURLResponse(url:url,statusCode:status,httpVersion:nil,headerFields:nil)!)
 }
}
extension AssetTransferTests {
 func testTwentyPhotoBatchRecoversInitializationAndArchiveStatus502()async throws{
  let bytes=Data("synthetic album original".utf8),transport=FlakyAlbumTransport(Data("synthetic album original".utf8));let api=APIClient(transport:transport,vault:NoSessionVault());_ = try await api.me()
  let url=FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString);try bytes.write(to:url);defer{try? FileManager.default.removeItem(at:url)}
  let transfer=AssetTransfer(api:api,retryWait:{_ in});var completed=0
  for n in 1...20{let file=DraftFile(id:UUID().uuidString.lowercased(),name:"photo\(n).heic",contentType:"image/heic",byteSize:Int64(bytes.count),sha256:try DraftStore.hash(url),relativePath:"source");let result=try await transfer.upload(file:file,url:url,scope:"/activities/11111111-1111-4111-a111-111111111111/photos",owner:"owner",photoDate:"2026-11-21");XCTAssertEqual(result.s("status"),"archived");completed+=1}
  XCTAssertEqual(completed,20);let counts=await transport.counts();XCTAssertEqual(counts.0,21);XCTAssertEqual(counts.1,41);XCTAssertEqual(try Data(contentsOf:url),bytes)
 }
}
private actor BusyPreviewTransport:HTTPTransport{
 let fallback:TicketTransport
 var attempts=0
 init(_ bytes:Data){fallback=TicketTransport(bytes)}
 func count()->Int{attempts}
 func send(_ request:URLRequest,file:URL?)async throws->(Data,HTTPURLResponse){if request.url!.path.hasSuffix("/preview-ticket"){attempts+=1;if attempts<3{return(try JSONEncoder().encode(JSON.body(["code":"PHOTO_PROCESSOR_BUSY","message":"Synthetic busy"])),HTTPURLResponse(url:request.url!,statusCode:503,httpVersion:nil,headerFields:nil)!)}};return try await fallback.send(request,file:file)}
}
extension AssetTransferTests{
 func testActivityPreviewRetriesBusyWithoutSkippingIntegrityChecks()async throws{let bytes=Data("verified thumbnail bytes".utf8),transport=BusyPreviewTransport(Data("verified thumbnail bytes".utf8));let api=APIClient(transport:transport,vault:NoSessionVault());_ = try await api.me();let local=try await AssetTransfer(api:api,downloader:BytesDownloader(bytes:bytes),retryWait:{_ in}).download(asset:.body(["originalName":"photo.heic"]),path:"/activities/fixture/photos/photo",owner:"owner",preview:true);defer{try? FileManager.default.removeItem(at:local.deletingLastPathComponent())};XCTAssertEqual(try Data(contentsOf:local),bytes);let count=await transport.count();XCTAssertEqual(count,3)}
}
