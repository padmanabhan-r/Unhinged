# Devlog

- **Project:** Unhinged
- **Event:** #BuildHybridAI 2026 (Google / Firebase, on Devpost)
- **Team:** padmanabhan-r (solo)
- **What it does:** Planned: a training log where you type or say what you did in your own words and get it back as structured sets, with tomorrow's session suggested each evening.
- **Problem:** People with no structured workout routine do not fit trackers that assume a programme and a form.
- **Status:** idea
- **Live app:** not deployed
- **Demo:** not recorded
- **Repo:** private
- **Stack:** none yet
- **Hosting:** not deployed
- **Auth:** none
- **External services:** none
- **AI models (product):** none
- **Platforms:** planned: Web (Chrome) and Android
- **Firebase AI Logic features used:** none yet
- **On-device and cloud models:** none yet
- **Started:** 2026-11-18T09:49:15+05:30
- **Last updated:** 2026-11-18T09:57:00+05:30

## Log

### 2026-11-18 - d185ba1
Set up the repository for the hackathon. Read the event's overview, official rules, resources, schedule, FAQ,
updates and discussions, the Firebase AI Logic hybrid inference docs and SDK release notes, and the winners of
earlier on-device AI challenges run by the same sponsor. Added the Apache-2.0 licence, a `.gitignore`, a
placeholder README (`LICENSE`, `.gitignore`, `README.md`). No app code yet.

- **Decision:** Apache-2.0, because the rules prefer it and need the licence to be detected on the repository page.
- **Decision:** target Web (Chrome) and Android. Those are the devices on hand, and the rules give multi-platform
  apps strong consideration.
- **Decision:** native Android and a web app on the JavaScript SDK, not a cross-platform framework. The docs show
  hybrid inference only in the Web, Android and Apple SDKs.
- **Decision:** stay on the no-cost plan. The pricing page says linking a billing account makes all Gemini
  Developer API usage pay-as-you-go.
- **Decision:** publish the Android build on Google Play so judges can install it, with a build file on a release
  as the fallback if store review is not through in time.
- **Decision:** an earlier workout-logging prototype of mine is the leading idea candidate. No code from it will
  be reused; if the idea is chosen it is built from scratch here.
- **Next:** check that Chrome on the Mac and the Android phone both serve a prompt on-device; shortlist ideas and
  lock one by 20 Nov; deploy a skeleton with App Check and one prompt through Firebase AI Logic.

### 2026-11-18 - notes
Locked the idea: Unhinged, built from scratch in this repository. The council of alternative ideas was skipped.

- **Decision:** the name stays Unhinged.
- **Decision:** the design starts from a blank page. The earlier prototype's interface is not reused.
- **Decision:** two priorities above the rest: the Android app live on Google Play, and an interface that is
  polished and fluid on every screen.
- **Next:** design direction, then the device check and the skeleton.
