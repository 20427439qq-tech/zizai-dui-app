#if os(iOS)
import Foundation
import UIKit
import CryptoKit

/// One background session, file-backed requests, stable task identities across process recreation.
public final class BackgroundUploads:NSObject,URLSessionDataDelegate,URLSessionTaskDelegate,@unchecked Sendable {
 public static let shared=BackgroundUploads()
 public static let identifier="cn.goodsilk.zzdoa.background-upload.v1"
 private let lock=NSLock()
 private var waiters:[Int:[CheckedContinuation<(Data,HTTPURLResponse),Error>]]=[:]
 private var buffers:[Int:Data]=[:]
 private var completion:(()->Void)?
 private lazy var session:URLSession={
  let c=URLSessionConfiguration.background(withIdentifier:Self.identifier)
  c.isDiscretionary=false;c.sessionSendsLaunchEvents=true;c.waitsForConnectivity=true
  c.httpMaximumConnectionsPerHost=3;c.timeoutIntervalForResource=7*24*3600
  c.httpCookieStorage=nil;c.httpShouldSetCookies=false;c.urlCredentialStorage=nil;c.urlCache=nil
  return URLSession(configuration:c,delegate:self,delegateQueue:nil)
 }()
 public func restoreEvents(identifier:String,completion:@escaping()->Void){guard identifier==Self.identifier else{completion();return};lock.lock();self.completion=completion;lock.unlock();session.getAllTasks{_ in}}
 public func cancelAll(){session.getAllTasks{$0.forEach{$0.cancel()}}}
 public func send(_ request:URLRequest,file:URL)async throws->(Data,HTTPURLResponse){
  guard request.url?.host==APIClient.origin.host,request.url?.scheme=="https",request.httpMethod=="PUT",request.url?.path.contains("/transfer/parts/")==true else{throw ClientError.invalidPath}
  let key=SHA256.hash(data:Data(((request.url?.absoluteString ?? "")+(request.value(forHTTPHeaderField:"Cookie") ?? "")).utf8)).map{String(format:"%02x",$0)}.joined()
  let existing=await withCheckedContinuation{continuation in session.getAllTasks{continuation.resume(returning:$0)}}.filter{$0.taskDescription==key&&$0.state != .completed&&$0.state != .canceling}.first
  return try await withCheckedThrowingContinuation{continuation in
   lock.lock();let task=(existing?.state == .running || existing?.state == .suspended) ? existing! : session.uploadTask(with:request,fromFile:file);task.taskDescription=key;waiters[task.taskIdentifier,default:[]].append(continuation);lock.unlock();task.resume()
  }
 }
 public func urlSession(_ session:URLSession,dataTask:URLSessionDataTask,didReceive data:Data){lock.lock();defer{lock.unlock()};if (buffers[dataTask.taskIdentifier]?.count ?? 0)+data.count>1_048_576{dataTask.cancel();return};buffers[dataTask.taskIdentifier,default:Data()].append(data)}
 public func urlSession(_ session:URLSession,task:URLSessionTask,didCompleteWithError error:Error?){lock.lock();let callbacks=waiters.removeValue(forKey:task.taskIdentifier) ?? [];let data=buffers.removeValue(forKey:task.taskIdentifier) ?? Data();lock.unlock();for callback in callbacks{if let error{callback.resume(throwing:error)}else if let response=task.response as? HTTPURLResponse{callback.resume(returning:(data,response))}else{callback.resume(throwing:ClientError.invalidResponse)}}}
 public func urlSessionDidFinishEvents(forBackgroundURLSession session:URLSession){lock.lock();let callback=completion;completion=nil;lock.unlock();if let callback{DispatchQueue.main.async(execute:callback)}}
}
#endif
