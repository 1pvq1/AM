#pragma once

#import "Protocol.h"
#include <libmtp.h>

class MtpSession {
public:
    // Releases the phone even when the helper exits while idle.
    ~MtpSession();
    // Dispatches one command at a time against the active USB session.
    id handle(NSDictionary *request, const MtpProtocol &protocol);

private:
    LIBMTP_mtpdevice_t *device = nullptr;

    // Owns the single open native device handle.
    void close();
    id discover();
    id open(NSString *identifier);
    NSArray *children(uint32_t storage, uint32_t parent);
    NSDictionary *makeFolder(NSDictionary *request);
    id copy(NSDictionary *request, const MtpProtocol &protocol, bool upload);
    void ensureFree(uint32_t storage, uint32_t parent, NSString *name);
    Failure error(NSString *fallback);
};
