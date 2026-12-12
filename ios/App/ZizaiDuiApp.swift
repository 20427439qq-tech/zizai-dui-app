import SwiftUI
import ZzdUI
import ZzdCore
import UIKit
class UploadAppDelegate:NSObject,UIApplicationDelegate {
 func application(_ application:UIApplication,handleEventsForBackgroundURLSession identifier:String,completionHandler:@escaping()->Void){BackgroundUploads.shared.restoreEvents(identifier:identifier,completion:completionHandler)}
}
@main
struct ZizaiDuiApp: App {
 @UIApplicationDelegateAdaptor(UploadAppDelegate.self) var delegate
 var body: some Scene { WindowGroup { RootView() } }
}
