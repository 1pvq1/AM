#pragma once

#import <Foundation/Foundation.h>
#include <atomic>
#include <cstdint>
#include <cstdio>

struct Failure {
    NSString *code;
    NSString *message;
};

struct MtpProtocol {
    FILE *output;
    std::atomic<long long> cancelled{0};

    // Emits a single bounded JSON protocol frame on the dedicated output stream.
    void emit(NSDictionary *message) const;
};

// Reads and validates fields before passing them to a native filesystem or MTP operation.
NSString *field(NSDictionary *request, NSString *key);
uint32_t number(NSDictionary *request, NSString *key);
NSString *safeName(NSDictionary *request);
NSString *text(const char *value);
