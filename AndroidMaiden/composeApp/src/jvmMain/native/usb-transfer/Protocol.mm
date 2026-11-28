#import "Protocol.h"
#include <cstring>

void MtpProtocol::emit(NSDictionary *message) const {
    NSData *data = [NSJSONSerialization dataWithJSONObject:message options:0 error:nil];
    if (data == nil) return;
    fwrite(data.bytes, 1, data.length, output);
    fputc('\n', output);
    fflush(output);
}

NSString *field(NSDictionary *request, NSString *key) {
    id value = request[key];
    if (![value isKindOfClass:NSString.class] || [value UTF8String] == nullptr ||
        strlen([value UTF8String]) != [value lengthOfBytesUsingEncoding:NSUTF8StringEncoding]) {
        throw Failure{@"REQUEST", @"Invalid request field."};
    }
    return value;
}

uint32_t number(NSDictionary *request, NSString *key) {
    id value = request[key];
    if (![value isKindOfClass:NSNumber.class] || [value unsignedLongLongValue] > UINT32_MAX) {
        throw Failure{@"REQUEST", @"Invalid MTP handle."};
    }
    return [value unsignedIntValue];
}

NSString *safeName(NSDictionary *request) {
    NSString *name = field(request, @"name");
    if (name.length == 0 || [name isEqualToString:@"."] || [name isEqualToString:@".."] ||
        [name rangeOfCharacterFromSet:[NSCharacterSet characterSetWithCharactersInString:@"/\\"]].location != NSNotFound) {
        throw Failure{@"REQUEST", @"Invalid file or folder name."};
    }
    return name;
}

NSString *text(const char *value) {
    return value == nullptr ? @"" : [NSString stringWithUTF8String:value] ?: @"";
}
