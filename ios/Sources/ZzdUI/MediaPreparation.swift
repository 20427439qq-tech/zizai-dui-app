@preconcurrency import AVFoundation
import Foundation
import PhotosUI
import SwiftUI
import UniformTypeIdentifiers
import ZzdCore

#if canImport(UIKit)
  import UIKit
  import ImageIO
#endif

struct PreparedMedia: Sendable {
  let url: URL
  let name: String
  let mime: String
  let temporary: Bool
}
// The exporter is confined to one export operation. AVFoundation's cancellation
// entry point may be called concurrently with its completion handler.
private final class ExportOperation: @unchecked Sendable {
  let exporter: AVAssetExportSession
  private let lock = NSLock()
  private var cancelled = false
  private var started = false
  init(_ exporter: AVAssetExportSession) { self.exporter = exporter }
  func run() async throws {
    try await withTaskCancellationHandler {
      try Task.checkCancellation()
      try await withCheckedThrowingContinuation { (c: CheckedContinuation<Void, Error>) in
        lock.lock()
        defer { lock.unlock() }
        guard !cancelled else {
          c.resume(throwing: CancellationError())
          return
        }
        started = true
        exporter.exportAsynchronously { [self] in
          if exporter.status == .cancelled {
            c.resume(throwing: CancellationError())
          } else if exporter.status == .completed {
            c.resume()
          } else {
            c.resume(
              throwing: exporter.error
                ?? NSError(
                  domain: "media", code: 3, userInfo: [NSLocalizedDescriptionKey: "视频压缩未完成，原件仍保留"]))
          }
        }
      }
    } onCancel: { [self] in
      lock.lock()
      defer { lock.unlock() }
      cancelled = true
      if started { exporter.cancelExport() }
    }
  }
}
enum MediaPreparation {
  static func prepare(_ input: URL, homeworkType: String? = nil) async throws -> PreparedMedia {
    let values = try input.resourceValues(forKeys: [.fileSizeKey, .contentTypeKey])
    let type = UTType(filenameExtension: input.pathExtension) ?? values.contentType ?? .data
    if homeworkType == "video_diary", type.conforms(to: .movie) {
      return try await HomeworkMediaEncoding.encode(input, video: true)
    }
    if homeworkType == "chant_audio", type.conforms(to: .audio) {
      return try await HomeworkMediaEncoding.encode(input, video: false)
    }
    guard let bytes = values.fileSize, bytes > 0,
          type.conforms(to: .movie) || (homeworkType != nil && type.conforms(to: .image))
            || bytes <= HomeworkMediaEncoding.maximumBytes else {
      throw NSError(
        domain: "media", code: 1, userInfo: [NSLocalizedDescriptionKey: "单份文件须为1字节至512 MiB"])
    }
    let stem = input.deletingPathExtension().lastPathComponent
    if type.conforms(to: .movie) {
      let asset = AVURLAsset(url: input)
      var exceededUploadLimit = false
      for preset in [AVAssetExportPreset1280x720, AVAssetExportPreset960x540] {
        guard let export = AVAssetExportSession(asset: asset, presetName: preset),
          export.supportedFileTypes.contains(.mp4) else { continue }
        let target = FileManager.default.temporaryDirectory.appendingPathComponent(
          UUID().uuidString + ".mp4")
        export.outputURL = target
        export.outputFileType = .mp4
        export.shouldOptimizeForNetworkUse = true
        var keep = false
        defer { if !keep { try? FileManager.default.removeItem(at: target) } }
        try await ExportOperation(export).run()
        try Task.checkCancellation()
        let count = try target.resourceValues(forKeys: [.fileSizeKey]).fileSize ?? 0
        if count > HomeworkMediaEncoding.maximumBytes {
          exceededUploadLimit = true
          continue
        }
        guard count > 0 else { throw ClientError.notReady("视频压缩结果为空，请重新选择") }
        keep = true
        return PreparedMedia(url: target, name: stem + ".mp4", mime: "video/mp4", temporary: true)
      }
      throw ClientError.notReady(exceededUploadLimit
        ? "压缩后的视频仍超过512 MiB，请缩短视频后上传"
        : "视频暂不能转换为MP4，请选择其他文件")
    }
    #if canImport(UIKit)
      if type.conforms(to: .image) {
        let edge = homeworkType.map { ["scripture_copy", "work_plan", "steps"].contains($0) ? 1920 : 1280 } ?? 1920
        let quality = homeworkType == nil ? 0.8 : 0.76
        let result = try await Task.detached {
          // ImageIO thumbnail decoding avoids loading full-resolution HEIC into memory.
          guard let source = CGImageSourceCreateWithURL(input as CFURL, nil),
            let image = CGImageSourceCreateThumbnailAtIndex(
              source, 0,
              [
                kCGImageSourceCreateThumbnailFromImageAlways: true,
                kCGImageSourceThumbnailMaxPixelSize: edge,
                kCGImageSourceCreateThumbnailWithTransform: true,
              ] as CFDictionary),
            let data = UIImage(cgImage: image).jpegData(compressionQuality: quality)
          else {
            throw NSError(
              domain: "media", code: 4, userInfo: [NSLocalizedDescriptionKey: "照片转换失败，原件仍保留"])
          }
          let target = FileManager.default.temporaryDirectory.appendingPathComponent(
            UUID().uuidString + ".jpg")
          try data.write(to: target, options: [.atomic, .completeFileProtection])
          return PreparedMedia(
            url: target, name: stem + ".jpg", mime: "image/jpeg", temporary: true)
        }.value
        do {
          try Task.checkCancellation()
          guard (1...HomeworkMediaEncoding.maximumBytes).contains(try result.url.resourceValues(forKeys: [.fileSizeKey]).fileSize ?? 0) else { throw ClientError.notReady("压缩后的照片超过512 MiB") }
          return result
        } catch {
          try? FileManager.default.removeItem(at: result.url)
          throw error
        }
      }
    #endif
    return PreparedMedia(
      url: input, name: input.lastPathComponent,
      mime: type.preferredMIMEType ?? "application/octet-stream", temporary: false)
  }
}

struct PickedMedia: Transferable {
  let url: URL
  static var transferRepresentation: some TransferRepresentation {
    FileRepresentation(importedContentType: .data) { received in
      let folder = FileManager.default.temporaryDirectory.appendingPathComponent(
        "zzd-picked-" + UUID().uuidString)
      try FileManager.default.createDirectory(
        at: folder, withIntermediateDirectories: true, attributes: [.posixPermissions: 0o700])
      let copy = folder.appendingPathComponent(received.file.lastPathComponent)
      try FileManager.default.copyItem(at: received.file, to: copy)
      return Self(url: copy)
    }
  }
}
struct NativePhotoPicker: View {
  let limit: Int
  var filter: PHPickerFilter? = .any(of: [.images, .videos])
  var kind = "素材"
  let done: ([URL]) -> Void
  @Environment(\.dismiss) private var dismiss
  @State private var systemPicker = false
  @State private var opened = false
  @State private var selection: [PhotosPickerItem] = []
  @State private var urls: [URL] = []
  @State private var preview: URL?
  @State private var showPreview = false
  @State private var delivered = false
  @State private var busy = false
  @State private var error = ""
  var body: some View {
    NavigationStack {
      VStack(spacing: 16) {
        Button { systemPicker = true } label: {
          Label(urls.isEmpty ? "打开系统图库" : "重新选择", systemImage: "photo.on.rectangle").frame(
            maxWidth: .infinity, minHeight: 48)
        }.disabled(busy)
        if urls.isEmpty && !busy {
          Text("从系统图库选择照片或视频后，可在这里预览并确认。")
            .font(.system(size: 14)).foregroundStyle(.secondary)
        }
        if busy { ProgressView("正在读取所选素材…") }
        if !error.isEmpty { Failure(message: error) }
        ScrollView {
          LazyVGrid(columns: Array(repeating: GridItem(.flexible()), count: 3), spacing: 10) {
            ForEach(urls, id: \.self) { url in
              VStack(spacing: 6) {
                Button {
                  preview = url
                  showPreview = true
                } label: {
                  #if os(iOS)
                    if let image = UIImage(contentsOfFile: url.path) {
                      Image(uiImage: image).resizable().scaledToFit().frame(height: 96).frame(
                        maxWidth: .infinity)
                    } else {
                      Image(systemName: "play.rectangle").font(.system(size: 32)).frame(height: 96)
                        .frame(maxWidth: .infinity)
                    }
                  #else
                    Text(url.lastPathComponent).lineLimit(2)
                  #endif
                }
                Text(url.lastPathComponent).font(.system(size: 13)).lineLimit(2)
                Button("移除") {
                  urls.removeAll { $0 == url }
                  cleanPickedFile(url)
                }.font(.system(size: 14)).frame(minHeight: 44)
              }
            }
          }
        }
        Text("已选 \(urls.count)/\(limit)").font(.system(size: 14))
        Button("确定（\(urls.count)）") {
          delivered = true
          done(urls)
        }.frame(maxWidth: .infinity, minHeight: 48).disabled(busy || urls.isEmpty)
      }.padding(16).navigationTitle("选择" + kind).compactTitle()
        .toolbar { Button("取消") { dismiss() }.disabled(busy) }
        .photosPicker(
          isPresented: $systemPicker, selection: $selection, maxSelectionCount: limit,
          matching: filter, preferredItemEncoding: .current
        )
        .onAppear {
          if !opened { opened = true; systemPicker = true }
        }
        .onChange(of: systemPicker) { _, presented in
          if !presented && selection.isEmpty && urls.isEmpty && !busy { dismiss() }
        }
        .onChange(of: selection) { _, items in
          Task { @MainActor in
            busy = true
            defer { busy = false }
            var next: [URL] = []
            do {
              for item in items {
                try Task.checkCancellation()
                guard let media = try await item.loadTransferable(type: PickedMedia.self) else {
                  throw NSError(
                    domain: "media", code: 5, userInfo: [NSLocalizedDescriptionKey: "无法读取所选素材"])
                }
                next.append(media.url)
              }
              urls.forEach(cleanPickedFile)
              urls = next
              error = ""
            } catch {
              next.forEach(cleanPickedFile)
              self.error = error.localizedDescription
            }
          }
        }
        #if os(iOS)
          .sheet(isPresented: $showPreview) {
            if let preview {
              NavigationStack {
                FileQuickLook(url: preview).navigationTitle("预览").navigationBarTitleDisplayMode(
                  .inline)
              }
            }
          }
        #endif
    }.interactiveDismissDisabled(busy).onDisappear {
      if !delivered && !systemPicker && !showPreview && !busy { urls.forEach(cleanPickedFile) }
    }
  }
}

func cleanPickedFile(_ url: URL) {
  let folder = url.deletingLastPathComponent()
  if folder.lastPathComponent.hasPrefix("zzd-picked-"),
    folder.deletingLastPathComponent().standardizedFileURL
      == FileManager.default.temporaryDirectory.standardizedFileURL
  {
    try? FileManager.default.removeItem(at: folder)
  }
}
