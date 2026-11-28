#import "MtpSession.h"
#include <condition_variable>
#include <cstdlib>
#include <deque>
#include <mutex>
#include <thread>
#include <unistd.h>

// Reads commands while the sole MTP worker runs. Cancellation bypasses the command queue.
int main() {
    FILE *wire = fdopen(dup(STDOUT_FILENO), "w");
    if (wire == nullptr || dup2(STDERR_FILENO, STDOUT_FILENO) < 0) return 1;
    MtpProtocol protocol{wire};
    LIBMTP_Init();

    std::mutex lock;
    std::condition_variable ready;
    std::deque<NSDictionary *> requests;
    bool finished = false;

    std::thread reader([&] {
        char *line = nullptr;
        size_t capacity = 0;
        ssize_t size = 0;
        while ((size = getline(&line, &capacity, stdin)) > 0) {
            @autoreleasepool {
                if (size > 1024 * 1024) continue;
                NSData *bytes = [NSData dataWithBytes:line length:static_cast<NSUInteger>(size)];
                id data = [NSJSONSerialization JSONObjectWithData:bytes options:0 error:nil];
                if (![data isKindOfClass:NSDictionary.class] ||
                    ![data[@"id"] isKindOfClass:NSNumber.class]) continue;
                NSDictionary *request = data;
                if ([request[@"command"] isEqual:@"cancel"]) {
                    protocol.cancelled.store([request[@"id"] longLongValue]);
                    continue;
                }
                {
                    std::lock_guard guard(lock);
                    requests.push_back(request);
                }
                ready.notify_one();
            }
        }
        free(line);
        {
            std::lock_guard guard(lock);
            finished = true;
            protocol.cancelled.store(-1);
        }
        ready.notify_one();
    });

    MtpSession session;
    while (true) {
        @autoreleasepool {
            NSDictionary *request;
            {
                std::unique_lock guard(lock);
                ready.wait(guard, [&] { return finished || !requests.empty(); });
                if (finished) break;
                request = requests.front();
                requests.pop_front();
            }
            NSNumber *identifier = request[@"id"];
            try {
                if (protocol.cancelled.load() == identifier.longLongValue) {
                    throw Failure{@"CANCELLED", @"Copy cancelled."};
                }
                id result = session.handle(request, protocol);
                protocol.emit(@{@"id": identifier, @"event": @"result", @"value": result ?: NSNull.null});
            } catch (const Failure &failure) {
                protocol.emit(@{@"id": identifier, @"event": @"error", @"code": failure.code, @"message": failure.message});
            }
        }
    }
    reader.join();
    fclose(wire);
    return 0;
}
