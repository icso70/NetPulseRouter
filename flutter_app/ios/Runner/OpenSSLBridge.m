#import "OpenSSLBridge.h"
#import <arpa/inet.h>
#import <netdb.h>
#import <sys/socket.h>
#import <sys/time.h>
#import <unistd.h>

#if __has_include(<OpenSSL/ssl.h>)
#define HAS_OPENSSL_TLS 1
#import <OpenSSL/err.h>
#import <OpenSSL/ssl.h>
#elif __has_include(<openssl/ssl.h>)
#define HAS_OPENSSL_TLS 1
#import <openssl/err.h>
#import <openssl/ssl.h>
#else
#define HAS_OPENSSL_TLS 0
#endif

@implementation OpenSSLBridge

+ (BOOL)isOpenSSLAvailable {
    return HAS_OPENSSL_TLS == 1;
}

+ (nullable NSDictionary<NSString *, id> *)performLegacyRequestWithMethod:(NSString *)method
                                                                     url:(NSString *)urlString
                                                                 headers:(NSDictionary<NSString *, NSString *> *)headers
                                                                    body:(NSString *)body
                                                               timeoutMs:(NSInteger)timeoutMs
                                                                   error:(NSError **)error {
#if !HAS_OPENSSL_TLS
    if (error) {
        *error = [NSError errorWithDomain:@"NetPulseOpenSSL"
                                     code:-1
                                 userInfo:@{NSLocalizedDescriptionKey: @"OpenSSL pod not linked."}];
    }
    return nil;
#else
    NSURLComponents *comp = [NSURLComponents componentsWithString:urlString];
    NSString *host = comp.host;
    if (!host || host.length == 0) {
        if (error) {
            *error = [NSError errorWithDomain:@"NetPulseOpenSSL" code:-2 userInfo:@{NSLocalizedDescriptionKey: @"Invalid host"}];
        }
        return nil;
    }
    int port = comp.port ? [comp.port intValue] : 443;
    NSString *path = comp.percentEncodedPath.length > 0 ? comp.percentEncodedPath : @"/";
    if (comp.percentEncodedQuery.length > 0) {
        path = [NSString stringWithFormat:@"%@?%@", path, comp.percentEncodedQuery];
    }

    // Create TCP socket
    struct addrinfo hints = {0};
    hints.ai_family = AF_UNSPEC;
    hints.ai_socktype = SOCK_STREAM;
    struct addrinfo *res = NULL;
    NSString *portStr = [NSString stringWithFormat:@"%d", port];
    if (getaddrinfo([host UTF8String], [portStr UTF8String], &hints, &res) != 0 || !res) {
        if (error) {
            *error = [NSError errorWithDomain:@"NetPulseOpenSSL" code:-3 userInfo:@{NSLocalizedDescriptionKey: @"DNS/host resolution failed"}];
        }
        return nil;
    }

    int fd = socket(res->ai_family, res->ai_socktype, res->ai_protocol);
    if (fd < 0) {
        freeaddrinfo(res);
        return nil;
    }

    struct timeval tv;
    tv.tv_sec = timeoutMs / 1000;
    tv.tv_usec = (timeoutMs % 1000) * 1000;
    setsockopt(fd, SOL_SOCKET, SO_RCVTIMEO, &tv, sizeof(tv));
    setsockopt(fd, SOL_SOCKET, SO_SNDTIMEO, &tv, sizeof(tv));

    if (connect(fd, res->ai_addr, res->ai_addrlen) < 0) {
        close(fd);
        freeaddrinfo(res);
        if (error) {
            *error = [NSError errorWithDomain:@"NetPulseOpenSSL" code:-4 userInfo:@{NSLocalizedDescriptionKey: @"TCP connect failed"}];
        }
        return nil;
    }
    freeaddrinfo(res);

    // Initialize OpenSSL with legacy TLS 1.0/1.1 + SECLEVEL=0 + unsafe legacy renegotiation (local LAN only)
    SSL_CTX *ctx = SSL_CTX_new(TLS_client_method());
    if (!ctx) {
        close(fd);
        return nil;
    }
    SSL_CTX_set_verify(ctx, SSL_VERIFY_NONE, NULL);
    SSL_CTX_set_min_proto_version(ctx, TLS1_VERSION);
    SSL_CTX_set_options(ctx, SSL_OP_LEGACY_SERVER_CONNECT);
    SSL_CTX_set_cipher_list(ctx, "ALL:@SECLEVEL=0");

    SSL *ssl = SSL_new(ctx);
    SSL_set_fd(ssl, fd);
    // RFC 6066 forbids IP literals in SNI; old Huawei HG531 V1 routers can abort handshakes if sent one!
    struct in_addr ipv4Addr;
    struct in6_addr ipv6Addr;
    const char *cHost = [host UTF8String];
    if (inet_pton(AF_INET, cHost, &ipv4Addr) != 1 && inet_pton(AF_INET6, cHost, &ipv6Addr) != 1) {
        SSL_set_tlsext_host_name(ssl, cHost);
    }

    if (SSL_connect(ssl) != 1) {
        char errBuf[256] = {0};
        ERR_error_string_n(ERR_get_error(), errBuf, sizeof(errBuf));
        SSL_free(ssl);
        SSL_CTX_free(ctx);
        close(fd);
        if (error) {
            *error = [NSError errorWithDomain:@"NetPulseOpenSSL"
                                         code:-5
                                     userInfo:@{NSLocalizedDescriptionKey: [NSString stringWithUTF8String:errBuf]}];
        }
        return nil;
    }

    NSString *tlsVersion = [NSString stringWithUTF8String:(SSL_get_version(ssl) ?: "TLSv1")];
    NSString *cipher = [NSString stringWithUTF8String:(SSL_get_cipher_name(ssl) ?: "legacy")];

    NSData *bodyData = [body dataUsingEncoding:NSUTF8StringEncoding] ?: [NSData data];
    NSMutableString *req = [NSMutableString stringWithFormat:@"%@ %@ HTTP/1.1\r\nHost: %@\r\nConnection: close\r\n", method, path, host];
    for (NSString *k in headers) {
        [req appendFormat:@"%@: %@\r\n", k, headers[k]];
    }
    if (bodyData.length > 0 && headers[@"Content-Length"] == nil) {
        [req appendFormat:@"Content-Length: %lu\r\n", (unsigned long)bodyData.length];
    }
    [req appendString:@"\r\n"];

    NSData *reqHead = [req dataUsingEncoding:NSUTF8StringEncoding];
    NSMutableData *fullReq = [NSMutableData dataWithData:reqHead];
    [fullReq appendData:bodyData];

    const uint8_t *writePtr = fullReq.bytes;
    NSInteger remaining = fullReq.length;
    while (remaining > 0) {
        int written = SSL_write(ssl, writePtr, (int)remaining);
        if (written <= 0) break;
        writePtr += written;
        remaining -= written;
    }

    NSMutableData *rawResp = [NSMutableData data];
    uint8_t buf[4096];
    int n = 0;
    while ((n = SSL_read(ssl, buf, sizeof(buf))) > 0) {
        [rawResp appendBytes:buf length:n];
        if (rawResp.length > 2 * 1024 * 1024) break;
    }

    SSL_shutdown(ssl);
    SSL_free(ssl);
    SSL_CTX_free(ctx);
    close(fd);

    NSString *rawStr = [[NSString alloc] initWithData:rawResp encoding:NSUTF8StringEncoding];
    if (!rawStr) {
        rawStr = [[NSString alloc] initWithData:rawResp encoding:NSISOLatin1StringEncoding] ?: @"";
    }
    NSRange sep = [rawStr rangeOfString:@"\r\n\r\n"];
    NSString *headStr = sep.location != NSNotFound ? [rawStr substringToIndex:sep.location] : rawStr;
    NSString *respBody = sep.location != NSNotFound ? [rawStr substringFromIndex:sep.location + 4] : @"";

    NSArray<NSString *> *lines = [headStr componentsSeparatedByString:@"\r\n"];
    NSInteger statusCode = 200;
    if (lines.count > 0) {
        NSArray<NSString *> *parts = [lines[0] componentsSeparatedByString:@" "];
        if (parts.count >= 2) statusCode = [parts[1] integerValue];
    }
    NSMutableDictionary<NSString *, NSString *> *respHeaders = [NSMutableDictionary dictionary];
    for (NSUInteger i = 1; i < lines.count; i++) {
        NSRange colon = [lines[i] rangeOfString:@":"];
        if (colon.location != NSNotFound) {
            NSString *k = [[lines[i] substringToIndex:colon.location] stringByTrimmingCharactersInSet:[NSCharacterSet whitespaceCharacterSet]].lowercaseString;
            NSString *v = [[lines[i] substringFromIndex:colon.location + 1] stringByTrimmingCharactersInSet:[NSCharacterSet whitespaceCharacterSet]];
            if (respHeaders[k]) {
                respHeaders[k] = [NSString stringWithFormat:@"%@, %@", respHeaders[k], v];
            } else {
                respHeaders[k] = v;
            }
        }
    }

    return @{
        @"statusCode": @(statusCode),
        @"body": respBody,
        @"headers": respHeaders,
        @"engine": @"iOS-OpenSSL-Legacy",
        @"tlsVersion": tlsVersion,
        @"cipherSuite": cipher,
    };
#endif
}

@end
