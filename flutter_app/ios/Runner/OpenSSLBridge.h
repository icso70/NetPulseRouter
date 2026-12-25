#import <Foundation/Foundation.h>

NS_ASSUME_NONNULL_BEGIN

@interface OpenSSLBridge : NSObject

+ (BOOL)isOpenSSLAvailable;

+ (nullable NSDictionary<NSString *, id> *)performLegacyRequestWithMethod:(NSString *)method
                                                                     url:(NSString *)urlString
                                                                 headers:(NSDictionary<NSString *, NSString *> *)headers
                                                                    body:(NSString *)body
                                                               timeoutMs:(NSInteger)timeoutMs
                                                                   error:(NSError **)error;

@end

NS_ASSUME_NONNULL_END
