import Flutter
import Foundation

final class LegacyHttpBridge: NSObject, URLSessionDelegate {
  private func isPrivateLanHost(_ host: String) -> Bool {
    let h = host.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
    if h == "localhost" || h.hasPrefix("127.") || h.hasPrefix("192.168.") || h.hasPrefix("10.") {
      return true
    }
    if h.hasPrefix("172.") {
      let parts = h.split(separator: ".")
      if parts.count > 1, let second = Int(parts[1]) {
        return (16...31).contains(second)
      }
    }
    return false
  }

  func handle(_ call: FlutterMethodCall, result: @escaping FlutterResult) {
    guard call.method == "request",
          let args = call.arguments as? [String: Any],
          let urlString = args["url"] as? String,
          let url = URL(string: urlString),
          let host = url.host else {
      result(FlutterMethodNotImplemented)
      return
    }

    guard isPrivateLanHost(host) else {
      result(FlutterError(code: "NOT_LAN", message: "Legacy TLS is strictly restricted to private LAN routers.", details: nil))
      return
    }

    let method = (args["method"] as? String) ?? "GET"
    let headers = (args["headers"] as? [String: String]) ?? [:]
    let body = (args["body"] as? String) ?? ""
    let timeoutMs = (args["timeoutMs"] as? Int) ?? 12000

    DispatchQueue.global(qos: .userInitiated).async {
      // 1) Prefer OpenSSL for true TLS 1.0/1.1 + weak RSA/CBC/3DES on Huawei HG531 V1
      if OpenSSLBridge.isOpenSSLAvailable() {
        do {
          let dict = try OpenSSLBridge.performLegacyRequest(
            withMethod: method,
            url: urlString,
            headers: headers,
            body: body,
            timeoutMs: timeoutMs
          )
          DispatchQueue.main.async { result(dict) }
          return
        } catch {
          // Fall back to URLSession below if OpenSSL fails on a modern TLS router
        }
      }

      // 2) Fallback: URLSession (self-signed cert accepted strictly for local LAN host)
      let config = URLSessionConfiguration.ephemeral
      config.timeoutIntervalForRequest = TimeInterval(timeoutMs) / 1000.0
      let session = URLSession(configuration: config, delegate: self, delegateQueue: nil)
      var req = URLRequest(url: url)
      req.httpMethod = method
      for (k, v) in headers { req.setValue(v, forHTTPHeaderField: k) }
      if method.uppercased() == "POST" && !body.isEmpty {
        req.httpBody = body.data(using: .utf8)
      }
      session.dataTask(with: req) { data, response, err in
        if let err = err {
          DispatchQueue.main.async {
            result(FlutterError(code: "LEGACY_TLS_ERR", message: err.localizedDescription, details: nil))
          }
          return
        }
        let httpResp = response as? HTTPURLResponse
        let bodyStr = data.flatMap { String(data: $0, encoding: .utf8) ?? String(data: $0, encoding: .isoLatin1) } ?? ""
        var hdrs: [String: String] = [:]
        httpResp?.allHeaderFields.forEach { k, v in hdrs["\(k)".lowercased()] = "\(v)" }
        DispatchQueue.main.async {
          result([
            "statusCode": httpResp?.statusCode ?? 0,
            "body": bodyStr,
            "headers": hdrs,
            "engine": "iOS-URLSession",
            "tlsVersion": "TLS 1.2+",
            "cipherSuite": "Standard"
          ])
        }
      }.resume()
    }
  }

  func urlSession(_ session: URLSession, didReceive challenge: URLAuthenticationChallenge, completionHandler: @escaping (URLSession.AuthChallengeDisposition, URLCredential?) -> Void) {
    if challenge.protectionSpace.authenticationMethod == NSURLAuthenticationMethodServerTrust,
       isPrivateLanHost(challenge.protectionSpace.host),
       let trust = challenge.protectionSpace.serverTrust {
      completionHandler(.useCredential, URLCredential(trust: trust))
    } else {
      completionHandler(.performDefaultHandling, nil)
    }
  }
}
