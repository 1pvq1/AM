import AVFoundation
import Foundation
import Speech

struct Event: Encodable {
    let version = 1
    let type: String
    var elapsedMillis: Int? = nil
    var pcm: String? = nil
    var text: String? = nil
    var languageTag: String? = nil
    var confidence: Float? = nil
    var problem: String? = nil
}

final class Recognition {
    var started = ProcessInfo.processInfo.systemUptime
    let encoder = JSONEncoder()
    var engine: AVAudioEngine?
    var audioRequest: SFSpeechAudioBufferRecognitionRequest?
    var recognizer: SFSpeechRecognizer?
    var task: SFSpeechRecognitionTask?
    var finished = false

    func emit(_ event: Event) {
        guard let data = try? encoder.encode(event) else { exit(1) }
        FileHandle.standardOutput.write(data + Data([10]))
    }

    func end(_ event: Event) -> Never {
        engine?.stop()
        task?.cancel()
        emit(event)
        exit(0)
    }

    func fail(_ problem: String) -> Never { end(Event(type: "error", problem: problem)) }

    var elapsed: Int { Int((ProcessInfo.processInfo.systemUptime - started) * 1_000) }

    func authorize(_ prompt: Bool, then confirmed: @escaping () -> Void) {
        switch SFSpeechRecognizer.authorizationStatus() {
        case .authorized:
            confirmed()
        case .notDetermined where prompt:
            SFSpeechRecognizer.requestAuthorization { status in
                DispatchQueue.main.async {
                    guard status == .authorized else { self.fail("PERMISSION") }
                    confirmed()
                }
            }
        default:
            fail("PERMISSION")
        }
    }

    func recognize(locale: String, file: String?, prompt: Bool) {
        guard let recognizer = SFSpeechRecognizer(locale: locale == "-" ? .current : Locale(identifier: locale)),
              recognizer.supportsOnDeviceRecognition,
              recognizer.isAvailable else { fail("UNAVAILABLE") }
        self.recognizer = recognizer
        if let file {
            guard FileManager.default.isReadableFile(atPath: file) else { fail("INPUT") }
            started = ProcessInfo.processInfo.systemUptime
            begin(SFSpeechURLRecognitionRequest(url: URL(fileURLWithPath: file)), recognizer)
        } else {
            authorizeMic(recognizer, prompt: prompt)
        }
    }

    func authorizeMic(_ recognizer: SFSpeechRecognizer?, prompt: Bool) {
        let capture = AVCaptureDevice.authorizationStatus(for: .audio)
        if capture == .authorized {
            microphone(recognizer)
        } else if capture == .notDetermined && prompt {
            AVCaptureDevice.requestAccess(for: .audio) { granted in
                DispatchQueue.main.async {
                    guard granted else { self.fail("PERMISSION") }
                    self.microphone(recognizer)
                }
            }
        } else {
            fail("PERMISSION")
        }
    }

    func microphone(_ recognizer: SFSpeechRecognizer?) {
        let engine = AVAudioEngine()
        let request = recognizer.map { _ in SFSpeechAudioBufferRecognitionRequest() }
        let input = engine.inputNode
        let format = input.outputFormat(forBus: 0)
        guard format.sampleRate > 0, format.channelCount > 0,
              let mono = AVAudioFormat(commonFormat: .pcmFormatInt16, sampleRate: 16000, channels: 1, interleaved: false),
              let converter = AVAudioConverter(from: format, to: mono),
              let output = AVAudioPCMBuffer(pcmFormat: mono, frameCapacity: 16384) else { fail("INPUT") }
        started = ProcessInfo.processInfo.systemUptime
        input.installTap(onBus: 0, bufferSize: 1024, format: format) { buffer, _ in
            request?.append(buffer)
            var provided = false
            var error: NSError?
            converter.convert(to: output, error: &error) { _, status in
                if provided {
                    status.pointee = .noDataNow
                    return nil
                }
                provided = true
                status.pointee = .haveData
                return buffer
            }
            guard error == nil, let channel = output.int16ChannelData?[0], output.frameLength > 0 else { return }
            let data = Data(bytes: channel, count: Int(output.frameLength) * 2)
            let time = self.elapsed
            DispatchQueue.main.async {
                if !self.finished {
                    self.emit(Event(type: "pcm", elapsedMillis: time, pcm: data.base64EncodedString()))
                }
            }
        }
        self.engine = engine
        audioRequest = request
        do { try engine.start() } catch { fail("INPUT") }
        if let request, let recognizer {
            begin(request, recognizer)
        } else {
            emit(Event(type: "ready"))
            waitForFinish()
        }
    }

    func begin(_ request: SFSpeechRecognitionRequest, _ recognizer: SFSpeechRecognizer) {
        request.shouldReportPartialResults = true
        request.requiresOnDeviceRecognition = true
        emit(Event(type: "ready"))
        task = recognizer.recognitionTask(with: request) { result, error in
            DispatchQueue.main.async {
                if let result {
                    let transcription = result.bestTranscription
                    let confidence = transcription.segments.map(\.confidence).filter { $0 > 0 }
                    let event = Event(type: result.isFinal ? "final" : "partial", elapsedMillis: self.elapsed,
                                      text: transcription.formattedString, languageTag: recognizer.locale.identifier,
                                      confidence: confidence.isEmpty ? nil : confidence.reduce(0, +) / Float(confidence.count))
                    if result.isFinal { self.end(event) }
                    if !transcription.formattedString.isEmpty { self.emit(event) }
                }
                if error != nil { self.fail("RECOGNITION") }
            }
        }
        waitForFinish()
    }

    func waitForFinish() {
        DispatchQueue.global(qos: .utility).async {
            let command = readLine()
            DispatchQueue.main.async {
                guard command == "finish" else { self.fail("INPUT") }
                self.finished = true
                self.engine?.stop()
                if self.task == nil { self.end(Event(type: "recorded")) }
                self.audioRequest?.endAudio()
                self.task?.finish()
                self.emit(Event(type: "finalizing"))
                DispatchQueue.main.asyncAfter(deadline: .now() + 8) { self.fail("TIMEOUT") }
            }
        }
    }
}

let args = CommandLine.arguments
let speech = Recognition()
guard (args.count == 4 && ["mic", "record"].contains(args[1])) || (args.count == 5 && args[1] == "file") else {
    speech.fail("INPUT")
}
let prompt = args[3] == "prompt"
if args[1] == "record" {
    speech.authorizeMic(nil, prompt: prompt)
} else {
    speech.authorize(prompt) {
        speech.recognize(locale: args[2], file: args[1] == "file" ? args[4] : nil, prompt: prompt)
    }
}
dispatchMain()
