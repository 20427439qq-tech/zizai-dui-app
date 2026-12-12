@preconcurrency import AVFoundation
import Foundation
import ZzdCore

enum HomeworkMediaEncoding {
  static let maximumBytes = 512 * 1024 * 1024

  static func prepareLegacyDraft(_ draft: UploadDraft, store: DraftStore) async throws -> UploadDraft {
    guard draft.submissionId == nil, ["video_diary", "chant_audio"].contains(draft.type) else { return draft }
    var updated = draft
    for file in draft.files where file.homeworkPrepared != true {
      try Task.checkCancellation()
      let source = try store.fileURL(file, draft: updated)
      let prepared = try await encode(source, video: draft.type == "video_diary", originalName: file.name)
      defer { if prepared.temporary { try? FileManager.default.removeItem(at: prepared.url) } }
      updated = try store.add(source: prepared.url, name: prepared.name, contentType: prepared.mime,
                              to: updated, homeworkPrepared: true, replacingID: file.id)
    }
    return updated
  }

  static func encode(_ source: URL, video: Bool, originalName: String? = nil) async throws -> PreparedMedia {
    let asset = AVURLAsset(url: source)
    let audioTrack = try await asset.loadTracks(withMediaType: .audio).first
    guard audioTrack != nil else { throw ClientError.notReady("无法读取声轨，请选择带声音的兼容媒体文件") }
    let audioFormat = try await audioTrack?.load(.formatDescriptions).first
    let preserveAudio = audioFormat.map { CMFormatDescriptionGetMediaSubType($0) == kAudioFormatMPEG4AAC } ?? false
    let ext = video ? "mp4" : "m4a"
    let mime = video ? "video/mp4" : "audio/mp4"
    let filename = URL(fileURLWithPath: originalName ?? source.lastPathComponent)
    let bytes = try source.resourceValues(forKeys: [.fileSizeKey]).fileSize ?? 0
    if !video && preserveAudio && filename.pathExtension.lowercased() == ext && (1...maximumBytes).contains(bytes) {
      return PreparedMedia(url: source, name: filename.lastPathComponent, mime: mime, temporary: false)
    }
    let target = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString + "." + ext)
    do {
      let reader = try AVAssetReader(asset: asset)
      let writer = try AVAssetWriter(outputURL: target, fileType: video ? .mp4 : .m4a)
      writer.shouldOptimizeForNetworkUse = true
      var tracks: [(AVAssetReaderOutput, AVAssetWriterInput)] = []
      if video {
        guard let track = try await asset.loadTracks(withMediaType: .video).first else {
          throw ClientError.notReady("没有可用的画面")
        }
        let duration = try await asset.load(.duration)
        let (size, preferred, rate) = try await track.load(.naturalSize, .preferredTransform, .nominalFrameRate)
        let frame = CGRect(origin: .zero, size: size).applying(preferred).standardized
        guard frame.width > 0, frame.height > 0, duration.seconds.isFinite, duration.seconds > 0 else {
          throw ClientError.notReady("视频的时长或画面尺寸无效")
        }
        let scale = min(1, 854 / max(frame.width, frame.height), 480 / min(frame.width, frame.height))
        let width = max(2, Int(frame.width * scale) / 2 * 2)
        let height = max(2, Int(frame.height * scale) / 2 * 2)
        let layer = AVMutableVideoCompositionLayerInstruction(assetTrack: track)
        let transform = preferred.concatenating(.init(translationX: -frame.minX, y: -frame.minY))
          .concatenating(.init(scaleX: scale, y: scale))
        layer.setTransform(transform, at: .zero)
        let instruction = AVMutableVideoCompositionInstruction()
        instruction.timeRange = CMTimeRange(start: .zero, duration: duration)
        instruction.layerInstructions = [layer]
        let composition = AVMutableVideoComposition()
        composition.instructions = [instruction]
        composition.renderSize = CGSize(width: width, height: height)
        let frameRate = rate.isFinite ? min(24, max(1, Int(rate.rounded()))) : 24
        composition.frameDuration = CMTime(value: 1, timescale: CMTimeScale(frameRate))
        let output = AVAssetReaderVideoCompositionOutput(videoTracks: [track], videoSettings: [
          kCVPixelBufferPixelFormatTypeKey as String: kCVPixelFormatType_420YpCbCr8BiPlanarVideoRange,
        ])
        output.videoComposition = composition
        let input = AVAssetWriterInput(mediaType: .video, outputSettings: [
          AVVideoCodecKey: AVVideoCodecType.h264,
          AVVideoWidthKey: width,
          AVVideoHeightKey: height,
          AVVideoCompressionPropertiesKey: [
            AVVideoAverageBitRateKey: 650_000,
            AVVideoExpectedSourceFrameRateKey: frameRate,
            AVVideoMaxKeyFrameIntervalKey: frameRate * 2,
          ],
        ])
        tracks.append((output, input))
      }
      if let audioTrack {
        let format = audioFormat.flatMap { CMAudioFormatDescriptionGetStreamBasicDescription($0)?.pointee }
        let copy = preserveAudio && (format?.mChannelsPerFrame ?? 0) <= 2 &&
          (video || (1...maximumBytes).contains(bytes))
        let output = AVAssetReaderTrackOutput(track: audioTrack, outputSettings: copy ? nil : [AVFormatIDKey: kAudioFormatLinearPCM])
        let input = AVAssetWriterInput(mediaType: .audio, outputSettings: copy ? nil : [
          AVFormatIDKey: kAudioFormatMPEG4AAC,
          AVSampleRateKey: 44_100,
          AVNumberOfChannelsKey: video ? min(2, max(1, Int(format?.mChannelsPerFrame ?? 1))) : 1,
          AVEncoderBitRateKey: video ? 128_000 : 96_000,
        ], sourceFormatHint: copy ? audioFormat : nil)
        tracks.append((output, input))
      }
      for (output, input) in tracks {
        guard reader.canAdd(output), writer.canAdd(input) else { throw ClientError.notReady("此媒体格式暂无法压缩") }
        output.alwaysCopiesSampleData = false
        reader.add(output)
        writer.add(input)
      }
      guard reader.startReading(), writer.startWriting() else {
        throw reader.error ?? writer.error ?? ClientError.notReady("无法开始本地压缩")
      }
      writer.startSession(atSourceTime: .zero)
      do {
        var unfinished = Set(tracks.indices)
        var sampleCounts = Array(repeating: 0, count: tracks.count)
        while !unfinished.isEmpty {
          try Task.checkCancellation()
          if reader.status == .failed { throw reader.error ?? ClientError.notReady("读取媒体失败") }
          if writer.status == .failed { throw writer.error ?? ClientError.notReady("写入压缩文件失败") }
          var progressed = false
          for i in unfinished.sorted() {
            let (output, input) = tracks[i]
            guard input.isReadyForMoreMediaData else { continue }
            if let sample = output.copyNextSampleBuffer() {
              guard input.append(sample) else { throw writer.error ?? ClientError.notReady("写入压缩文件失败") }
              sampleCounts[i] += CMSampleBufferGetNumSamples(sample)
            } else {
              input.markAsFinished()
              unfinished.remove(i)
            }
            progressed = true
          }
          if !progressed { try await Task.sleep(for: .milliseconds(5)) }
        }
        guard reader.status == .completed else { throw reader.error ?? ClientError.notReady("未读完整段媒体") }
        guard sampleCounts.allSatisfy({ $0 > 0 }) else { throw ClientError.notReady("压缩结果缺少画面或声音") }
        await writer.finishWriting()
        try Task.checkCancellation()
        guard writer.status == .completed else { throw writer.error ?? ClientError.notReady("未生成完整压缩文件") }
      } catch {
        reader.cancelReading()
        writer.cancelWriting()
        throw error
      }
      let count = try target.resourceValues(forKeys: [.fileSizeKey]).fileSize ?? 0
      guard (1...maximumBytes).contains(count) else { throw ClientError.notReady("压缩后的附件为空或超过512 MiB") }
      return PreparedMedia(url: target, name: filename.deletingPathExtension().lastPathComponent + "." + ext, mime: mime, temporary: true)
    } catch {
      try? FileManager.default.removeItem(at: target)
      throw error
    }
  }
}
