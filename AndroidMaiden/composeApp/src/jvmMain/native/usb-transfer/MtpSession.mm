#import "MtpSession.h"
#include <chrono>
#include <cstdlib>
#include <cstring>
#include <cerrno>
#include <fcntl.h>
#include <memory>
#include <sys/stat.h>
#include <unistd.h>

namespace {
struct RawDevices {
    LIBMTP_raw_device_t *items = nullptr;
    int count = 0;
    // Reads current MTP devices and owns the array allocated by libmtp.
    RawDevices() {
        auto result = LIBMTP_Detect_Raw_Devices(&items, &count);
        if (result != LIBMTP_ERROR_NONE && result != LIBMTP_ERROR_NO_DEVICE_ATTACHED) {
            free(items);
            throw Failure{@"DETECT", @"USB detection failed. Reconnect the phone and refresh."};
        }
    }
    ~RawDevices() { free(items); }
};

NSString *identifier(const LIBMTP_raw_device_t &raw) {
    return [NSString stringWithFormat:@"%u:%u", raw.bus_location, raw.devnum];
}

NSDictionary *entry(uint32_t storage, uint32_t handle, NSString *name, bool folder, uint64_t size) {
    return @{
        @"id": [NSString stringWithFormat:@"%u:%u", storage, handle],
        @"name": name,
        @"folder": @(folder),
        @"bytes": folder ? (id)NSNull.null : @(size)
    };
}

struct Progress {
    const MtpProtocol &protocol;
    long long request;
    std::chrono::steady_clock::time_point last{};
};

// Checks cancellation on every libmtp callback and coalesces progress messages.
int updateProgress(uint64_t bytes, uint64_t total, const void *context) {
    auto &progress = *static_cast<Progress *>(const_cast<void *>(context));
    auto cancelled = progress.protocol.cancelled.load();
    if (cancelled == -1 || cancelled == progress.request) return 1;
    auto now = std::chrono::steady_clock::now();
    if (bytes == total || now - progress.last >= std::chrono::milliseconds(120)) {
        @autoreleasepool {
            progress.protocol.emit(@{
                @"id": @(progress.request), @"event": @"progress",
                @"bytes": @(bytes), @"total": @(total)
            });
        }
        progress.last = now;
    }
    return 0;
}

struct FileDescriptor {
    int value;
    ~FileDescriptor() { if (value >= 0) ::close(value); }
};
}

MtpSession::~MtpSession() { close(); }

void MtpSession::close() {
    if (device != nullptr) {
        LIBMTP_Release_Device(device);
        device = nullptr;
    }
}

id MtpSession::handle(NSDictionary *request, const MtpProtocol &protocol) {
    NSString *command = field(request, @"command");
    if ([command isEqualToString:@"devices"]) return discover();
    if ([command isEqualToString:@"open"]) return open(field(request, @"device"));
    if ([command isEqualToString:@"close"]) {
        close();
        return NSNull.null;
    }
    if ([command isEqualToString:@"publish"]) {
        NSString *path = field(request, @"path");
        NSString *destination = field(request, @"destination");
        if (renamex_np(path.fileSystemRepresentation, destination.fileSystemRepresentation, RENAME_EXCL) != 0) {
            if (errno == EEXIST) throw Failure{@"CONFLICT", @"The destination now contains this name."};
            throw Failure{@"LOCAL_IO", @"Could not publish the completed file on the Mac."};
        }
        return NSNull.null;
    }
    if (device == nullptr) throw Failure{@"DISCONNECTED", @"The phone is disconnected. Refresh to reconnect."};

    if ([command isEqualToString:@"list"]) return children(number(request, @"storage"), number(request, @"parent"));
    if ([command isEqualToString:@"mkdir"]) return makeFolder(request);
    if ([command isEqualToString:@"upload"]) return copy(request, protocol, true);
    if ([command isEqualToString:@"download"]) return copy(request, protocol, false);
    throw Failure{@"REQUEST", @"Unknown USB operation."};
}

id MtpSession::discover() {
    RawDevices raw;
    NSMutableArray *results = [NSMutableArray array];
    for (int i = 0; i < raw.count; ++i) {
        const auto &item = raw.items[i];
        NSString *name = text(item.device_entry.product);
        [results addObject:@{@"id": identifier(item), @"name": name.length == 0 ? @"Android phone" : name}];
    }
    return results;
}

id MtpSession::open(NSString *selected) {
    close();
    RawDevices raw;
    bool found = false;
    for (int i = 0; i < raw.count; ++i) {
        if ([identifier(raw.items[i]) isEqualToString:selected]) {
            found = true;
            device = LIBMTP_Open_Raw_Device_Uncached(&raw.items[i]);
            break;
        }
    }
    if (!found) throw Failure{@"DISCONNECTED", @"The phone was unplugged. Refresh to reconnect."};
    if (device == nullptr) {
        throw Failure{@"CONNECT", @"Could not open the phone. Unlock it, select File transfer, and close other USB transfer apps."};
    }
    if (LIBMTP_Get_Storage(device, LIBMTP_STORAGE_SORTBY_NOTSORTED) != 0) {
        auto failure = error(@"Could not read Android storage. Unlock the phone and select File transfer.");
        close();
        throw failure;
    }

    NSMutableArray *result = [NSMutableArray array];
    for (auto storage = device->storage; storage != nullptr; storage = storage->next) {
        NSString *name = text(storage->StorageDescription);
        [result addObject:entry(storage->id, LIBMTP_FILES_AND_FOLDERS_ROOT,
                                name.length ? name : @"Android storage", true, 0)];
    }
    if (result.count == 0) close();
    return result;
}

NSArray *MtpSession::children(uint32_t storage, uint32_t parent) {
    LIBMTP_Clear_Errorstack(device);
    LIBMTP_file_t *item = LIBMTP_Get_Files_And_Folders(device, storage, parent);
    if (item == nullptr && LIBMTP_Get_Errorstack(device) != nullptr) {
        throw error(@"Could not read the folder.");
    }
    NSMutableArray *results = [NSMutableArray array];
    while (item != nullptr) {
        LIBMTP_file_t *next = item->next;
        NSString *name = text(item->filename);
        if (name.length != 0) {
            [results addObject:entry(storage, item->item_id, name,
                                    item->filetype == LIBMTP_FILETYPE_FOLDER, item->filesize)];
        }
        LIBMTP_destroy_file_t(item);
        item = next;
    }
    return results;
}

void MtpSession::ensureFree(uint32_t storage, uint32_t parent, NSString *name) {
    for (NSDictionary *item in children(storage, parent)) {
        if ([item[@"name"] caseInsensitiveCompare:name] == NSOrderedSame) {
            throw Failure{@"CONFLICT", @"The destination now contains this name."};
        }
    }
}

NSDictionary *MtpSession::makeFolder(NSDictionary *request) {
    uint32_t storage = number(request, @"storage");
    uint32_t parent = number(request, @"parent");
    NSString *name = safeName(request);
    ensureFree(storage, parent, name);
    std::unique_ptr<char, decltype(&free)> mutableName(strdup(name.UTF8String), free);
    uint32_t handle = LIBMTP_Create_Folder(device, mutableName.get(),
        parent == LIBMTP_FILES_AND_FOLDERS_ROOT ? 0 : parent, storage);
    if (handle == 0) {
        auto failure = error(@"Could not create the Android folder.");
        if ([failure.code isEqualToString:@"MTP"]) ensureFree(storage, parent, name);
        throw failure;
    }
    return entry(storage, handle, name, true, 0);
}

id MtpSession::copy(NSDictionary *request, const MtpProtocol &protocol, bool upload) {
    NSString *path = field(request, @"path");
    FileDescriptor fd{::open(path.fileSystemRepresentation, (upload ? O_RDONLY : O_WRONLY) | O_NOFOLLOW)};
    struct stat info{};
    if (fd.value < 0 || fstat(fd.value, &info) != 0 || !S_ISREG(info.st_mode)) {
        throw Failure{@"LOCAL_IO", @"Unable to open the Mac file."};
    }

    Progress progress{protocol, [request[@"id"] longLongValue]};
    LIBMTP_Clear_Errorstack(device);
    if (!upload) {
        int result = LIBMTP_Get_File_To_File_Descriptor(device, number(request, @"object"), fd.value,
                                                        updateProgress, &progress);
        if (result != 0) throw error(@"Could not copy the Android file.");
        return NSNull.null;
    }

    NSString *name = safeName(request);
    uint32_t storage = number(request, @"storage");
    uint32_t parent = number(request, @"parent");
    ensureFree(storage, parent, name);
    std::unique_ptr<LIBMTP_file_t, decltype(&LIBMTP_destroy_file_t)> file(
        LIBMTP_new_file_t(), LIBMTP_destroy_file_t);
    if (file == nullptr) throw Failure{@"COPY", @"Could not allocate file metadata."};
    file->filename = strdup(name.UTF8String);
    file->filesize = static_cast<uint64_t>(info.st_size);
    file->filetype = LIBMTP_FILETYPE_UNKNOWN;
    file->parent_id = parent == LIBMTP_FILES_AND_FOLDERS_ROOT ? 0 : parent;
    file->storage_id = storage;

    if (LIBMTP_Send_File_From_File_Descriptor(device, fd.value, file.get(), updateProgress, &progress) != 0) {
        auto failure = error(@"Could not copy the file to Android.");
        if (file->item_id != 0 && ([failure.code isEqualToString:@"DISCONNECTED"] ||
                                  LIBMTP_Delete_Object(device, file->item_id) != 0)) {
            failure.message = [failure.message stringByAppendingFormat:
                @" A partial copy named “%@” may remain on the phone.", name];
        } else if (file->item_id == 0 && [failure.code isEqualToString:@"MTP"]) {
            ensureFree(storage, parent, name);
        }
        throw failure;
    }
    return NSNull.null;
}

Failure MtpSession::error(NSString *fallback) {
    NSString *code = @"MTP";
    for (auto entry = LIBMTP_Get_Errorstack(device); entry != nullptr; entry = entry->next) {
        NSString *detail = text(entry->error_text);
        // libmtp records PTP transport I/O and timeout errors as formatted PTP-layer entries.
        bool transportError = [detail hasPrefix:@"PTP Layer error 02ff:"] ||
                              [detail hasPrefix:@"PTP Layer error 02fa:"];
        if (entry->errornumber == LIBMTP_ERROR_USB_LAYER || entry->errornumber == LIBMTP_ERROR_NO_DEVICE_ATTACHED ||
            transportError) {
            code = @"DISCONNECTED";
            fallback = @"The USB connection was lost. Reconnect the phone and refresh.";
            break;
        }
        if (entry->errornumber == LIBMTP_ERROR_STORAGE_FULL || [detail hasPrefix:@"PTP Layer error 200c:"]) {
            fallback = @"The Android storage is full.";
        }
        if (entry->errornumber == LIBMTP_ERROR_CANCELLED) {
            code = @"CANCELLED";
            fallback = @"Copy cancelled.";
        }
    }
    LIBMTP_Clear_Errorstack(device);
    return Failure{code, fallback};
}
