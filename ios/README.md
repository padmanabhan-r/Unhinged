# Unhinged - The Workout Tracker for iOS

Work on the iOS app happens on this `ios` branch, starting after the #BuildHybridAI 2026 submission. `main` is the
submitted build and stays as it is until the winners are announced.

## The plan

- **Native Swift and SwiftUI**, beside the web and Android apps in this repository, sharing their test lines and rules.
- **Firebase AI Logic for iOS** for every model call. On the device: Apple's Foundation Models (Apple Intelligence
  devices, iOS/iPadOS 26 or later). In the cloud: the same Gemini model as the other apps. firebase-ios-sdk 13 removed
  its hybrid API, so the switch between device and cloud is written in the app, the way notes about the body are kept on the device today.
- **App Check** with App Attest, and the same Firebase project as the web and Android apps.
- **Sign in with Apple** next to Google sign-in, as the App Store requires when another sign-in is offered.
- Released through TestFlight first, then the App Store.

## Status

Not started.
