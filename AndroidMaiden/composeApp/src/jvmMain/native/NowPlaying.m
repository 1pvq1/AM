// Keep MediaPlayer in the app process so Now Playing identifies the installed bundle.
#import <AppKit/AppKit.h>
#import <MediaPlayer/MediaPlayer.h>
#import <jni.h>

#define JNI(name) Java_com_example_androidmaiden_presentation_ui_screens_music_MacNowPlaying_##name
static JavaVM *vm;
static jobject listener;
static jmethodID callback;
static NSMutableArray *observers;
static NSMutableArray *handlers;
static NSMutableDictionary *metadata;

// MediaPlayer may call handlers on private queues. All shared references live on AppKit's queue.
static JNIEnv *environment(void) {
    JNIEnv *env = NULL;
    if ((*vm)->GetEnv(vm, (void **)&env, JNI_VERSION_1_8) == JNI_EDETACHED)
        (*vm)->AttachCurrentThreadAsDaemon(vm, (void **)&env, NULL);
    return env;
}

static void sendEvent(NSString *action, jlong value) {
    JNIEnv *env = environment();
    if (!listener || !env) return;
    jstring name = (*env)->NewStringUTF(env, action.UTF8String);
    (*env)->CallVoidMethod(env, listener, callback, name, value);
    (*env)->DeleteLocalRef(env, name);
    if ((*env)->ExceptionCheck(env)) {
        (*env)->ExceptionDescribe(env);
        (*env)->ExceptionClear(env);
    }
}

static void observe(NSNotificationCenter *center, NSString *name, NSString *action) {
    id token = [center addObserverForName:name object:nil queue:NSOperationQueue.mainQueue
        usingBlock:^(NSNotification *note) { sendEvent(action, 0); }];
    [observers addObject:@[center, token]];
}

static void addCommand(MPRemoteCommand *command, NSString *action) {
    id token = [command addTargetWithHandler:^MPRemoteCommandHandlerStatus(MPRemoteCommandEvent *event) {
        jlong ms = 0;
        if ([event isKindOfClass:MPChangePlaybackPositionCommandEvent.class])
            ms = (jlong)(((MPChangePlaybackPositionCommandEvent *)event).positionTime * 1000);
        dispatch_async(dispatch_get_main_queue(), ^{
            if (metadata) sendEvent(action, ms);
        });
        return MPRemoteCommandHandlerStatusSuccess;
    }];
    [handlers addObject:@[command, token]];
}

static void clearPlayback(void) {
    if (!metadata) return;
    for (NSArray *pair in handlers) [(MPRemoteCommand *)pair[0] removeTarget:pair[1]];
    handlers = nil;
    metadata = nil;
    MPNowPlayingInfoCenter *center = MPNowPlayingInfoCenter.defaultCenter;
    center.playbackState = MPNowPlayingPlaybackStateStopped;
    center.nowPlayingInfo = nil;
}

static NSString *stringValue(JNIEnv *env, jstring value) {
    if (!value) return @"";
    const jchar *chars = (*env)->GetStringChars(env, value, NULL);
    NSString *result = [NSString stringWithCharacters:chars length:(*env)->GetStringLength(env, value)];
    (*env)->ReleaseStringChars(env, value, chars);
    return result;
}

JNIEXPORT void JNICALL JNI(listen)(JNIEnv *env, jobject self) {
    (*env)->GetJavaVM(env, &vm);
    jobject target = (*env)->NewGlobalRef(env, self);
    jmethodID method = (*env)->GetMethodID(env, (*env)->GetObjectClass(env, self), "onEvent", "(Ljava/lang/String;J)V");
    dispatch_async(dispatch_get_main_queue(), ^{
        listener = target;
        callback = method;
        observers = [NSMutableArray array];
        observe(NSNotificationCenter.defaultCenter, NSApplicationDidResignActiveNotification, @"inactive");
        observe(NSNotificationCenter.defaultCenter, NSApplicationDidBecomeActiveNotification, @"active");
        NSNotificationCenter *workspace = NSWorkspace.sharedWorkspace.notificationCenter;
        observe(workspace, NSWorkspaceSessionDidResignActiveNotification, @"inactive");
        observe(workspace, NSWorkspaceScreensDidSleepNotification, @"inactive");
        observe(workspace, NSWorkspaceScreensDidWakeNotification, @"wake");
        observe(workspace, NSWorkspaceSessionDidBecomeActiveNotification, @"wake");
        sendEvent(NSApp.active ? @"active" : @"inactive", 0);
    });
}

JNIEXPORT void JNICALL JNI(publish)(JNIEnv *env, jobject self, jstring title, jstring artist, jstring album,
        jbyteArray cover, jlong duration, jlong position, jboolean playing, jint index, jint count) {
    NSString *name = stringValue(env, title);
    NSString *by = stringValue(env, artist);
    NSString *record = stringValue(env, album);
    NSMutableData *data = nil;
    if (cover) {
        jsize length = (*env)->GetArrayLength(env, cover);
        data = [NSMutableData dataWithLength:length];
        (*env)->GetByteArrayRegion(env, cover, 0, length, data.mutableBytes);
    }
    const BOOL hasTitle = title != NULL;
    dispatch_async(dispatch_get_main_queue(), ^{
        MPRemoteCommandCenter *commands = MPRemoteCommandCenter.sharedCommandCenter;
        const BOOL previous = index > 0;
        const BOOL next = index + 1 < count;
        // Control Center can cache the first command set across track changes.
        // Re-register on queue boundaries, leaving normal time updates alone.
        if (handlers && (commands.previousTrackCommand.enabled != previous ||
                         commands.nextTrackCommand.enabled != next ||
                         commands.changePlaybackPositionCommand.enabled != (duration > 0))) {
            for (NSArray *pair in handlers) [(MPRemoteCommand *)pair[0] removeTarget:pair[1]];
            handlers = nil;
        }
        if (!handlers) {
            commands.previousTrackCommand.enabled = previous;
            commands.nextTrackCommand.enabled = next;
            commands.changePlaybackPositionCommand.enabled = duration > 0;
            handlers = [NSMutableArray array];
            addCommand(commands.playCommand, @"play");
            addCommand(commands.pauseCommand, @"pause");
            addCommand(commands.togglePlayPauseCommand, @"toggle");
            if (previous) addCommand(commands.previousTrackCommand, @"previous");
            if (next) addCommand(commands.nextTrackCommand, @"next");
            if (duration > 0) addCommand(commands.changePlaybackPositionCommand, @"seek");
        }
        if (hasTitle) {
            metadata = [@{ MPMediaItemPropertyTitle: name, MPMediaItemPropertyArtist: by,
                            MPMediaItemPropertyAlbumTitle: record } mutableCopy];
            NSImage *image = data ? [[NSImage alloc] initWithData:data] : nil;
            if (image && image.size.width > 0 && image.size.height > 0) {
                metadata[MPMediaItemPropertyArtwork] = [[MPMediaItemArtwork alloc]
                    initWithBoundsSize:image.size requestHandler:^NSImage *(CGSize size) { return image; }];
            }
        }
        metadata[MPNowPlayingInfoPropertyPlaybackQueueIndex] = @(index);
        metadata[MPNowPlayingInfoPropertyPlaybackQueueCount] = @(count);
        metadata[MPMediaItemPropertyPlaybackDuration] = @(duration / 1000.0);
        metadata[MPNowPlayingInfoPropertyElapsedPlaybackTime] = @(position / 1000.0);
        metadata[MPNowPlayingInfoPropertyPlaybackRate] = @(playing ? 1.0 : 0.0);
        MPNowPlayingInfoCenter *center = MPNowPlayingInfoCenter.defaultCenter;
        center.nowPlayingInfo = [metadata copy];
        center.playbackState = playing ? MPNowPlayingPlaybackStatePlaying : MPNowPlayingPlaybackStatePaused;
    });
}

JNIEXPORT void JNICALL JNI(clear)(JNIEnv *env, jobject self, jboolean dispose) {
    dispatch_async(dispatch_get_main_queue(), ^{
        clearPlayback();
        if (!dispose) return;
        for (NSArray *pair in observers) [(NSNotificationCenter *)pair[0] removeObserver:pair[1]];
        observers = nil;
        JNIEnv *mainEnv = environment();
        if (mainEnv && listener) (*mainEnv)->DeleteGlobalRef(mainEnv, listener);
        listener = NULL;
    });
}
