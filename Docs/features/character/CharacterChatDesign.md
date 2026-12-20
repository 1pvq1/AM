# 🗨️ Character Chat Interface Design

The Character Chat Interface is a central feature of **AndroidMaiden**, providing an interactive and immersive experience with an AI-powered character.

## 🏗️ Architecture Overview

The chat system follows the **MVVM (Model-View-ViewModel)** pattern, leveraged by **Compose Multiplatform** for a unified UI across Android, Desktop, and iOS.

```mermaid
graph TD
    UI[CharacterInteractionPage] --> VM[CharacterInteractionViewModel]
    VM --> State[ChatState]
    VM --> LLM[LLM Service / Gemini API]
    LLM --> Platform[Android / JVM / iOS]
    
    subgraph View Modes
    Regular[RegularChatView - Bubble Style]
    Virtual[VirtualChatView - Immersive Style]
    end
    
    UI --> Regular
    UI --> Virtual
```

## Shared composer

Regular and Virtual use the same draft, voice session and attachment tray. Dictation inserts text at the selection. Recording produces an attachment. Both wait for Send. Starting playback releases the microphone first. See [voice checks](../../qa/VoiceInput_QA.md).

Each revision points to an ordered attachment set. Edits and regenerations preserve the files. The selected path determines which files go to inference. Starting a new context excludes earlier media. Changing models can disable Send while keeping files available. A configured network provider receives prepared files and included history on explicit submission.

Open a thumbnail to inspect an image, select a text excerpt or choose an audio action. **Transcribe**, **Translate** and **Ask about audio** prepare editable instructions. The user's own message stays separate. **Send** submits the recording with both fields. While the file is being prepared, **Send** queues one request. Stop, removal, editing or a model switch cancels the queued submission.

During inference, the pending reply shows dispatch, actual model loading, processing and live audio progress. Manual scrolling pauses automatic following. **Follow current** resumes it. Use **View segments** to inspect the timestamps after completion, interruption or restart. **Regenerate** processes the recording again, while subsequent questions use the saved response. See [limits and platform support](../../qa/LocalVoiceMultimodal.md).

## 🎨 UI Design & Modes

The interface supports two distinct interaction styles to cater to different user preferences:

### 1. Regular View (Standard Chat)
- **Visuals:** Traditional chat bubbles with avatars.
- **Interaction:** Scrollable history (`LazyColumn`) with a focus on text clarity.
- **Use Case:** Detailed information exchange and history browsing.

### 2. Virtual View (Immersive)
- **Visuals:** Full-screen character illustration (`CharacterIllustrationBox`) with semi-transparent overlays.
- **Interaction:** Minimalist input field; the character's response is displayed in a prominent top-aligned card.
- **Use Case:** Storytelling, roleplay, and casual interaction.

### Avatar framing and gestures

The **Avatar framing** menu offers **Full body**, **Waist up**, and **Avatar** with a fine zoom slider. Each style uses its registered artwork coordinates. Framing stays with the current Virtual Chat scene or ThemeMatching preview.

Turn on **Model-driven actions** in Virtual Chat’s avatar menu to let LM Studio or a supported on-device model request a visual gesture. The app advertises the gestures playable in the active style. A response can start with a standalone cue such as `[[avatar:greet]]`, then continue with the greeting. The emoji aliases are 👋 for Wave, 🙇 for Bow, and 😊 for React inside the cue. Ordinary emoji in the reply stay visible.

LM Studio can also use `perform_character_action`. The two paths share one accepted gesture per turn. The app removes cue headers from visible and saved replies, and checks the active conversation, model, and avatar scene before playing a gesture.

## 🧠 LLM Integration Logic

The core AI logic is powered by Google's **Gemini API**.

- **Multi-Model Support:** Configurable in settings (Gemini 1.5 Pro, Flash, etc.).
- **Platform Strategy:**
    - **Android:** Direct integration with `com.google.ai.client.generativeai`.
    - **Multi-platform:** `expect/actual` pattern for API validation and content generation.

## 🛠️ Data Models

```kotlin
data class ChatMessage(
    val message: String,
    val sender: Sender,
    val timestamp: Long = Clock.System.now().toEpochMilliseconds()
)

enum class Sender { 
    USER, 
    CHARACTER 
}

enum class ChatViewMode { 
    REGULAR, 
    VIRTUAL 
}
```

## 📈 Feature Roadmap for Chat

- [x] **v0.1.0:** Basic UI, View Mode switching, Android Gemini connection.
- [ ] **v0.2.0:** Response streaming implementation in `commonMain`.
- [ ] **v0.3.0:** "Memory System" - persistent conversation context.
- [ ] **v0.5.0:** Voice Interaction (STT/TTS) and character emotion-based expressions.

---
*Last Updated: Feb 2025*
