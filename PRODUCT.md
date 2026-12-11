# Product

<!-- impeccable:product-schema 1 -->

## Platform

android

## Users
Mostly one person: the owner of a self-hosted BigShelf server, using the Android app on their own phone to look through, find and tidy their photo library. Others rarely use the Android app; the web app (`core/frontend`) is where admin and heavier tools live.

## Product Purpose
BigShelf is a private, self-hosted photo library with on-server vision: faces, people, places, events, bursts, duplicates, taste scores and AI-image detection. The Android app is the pocket view of that library. Success is that opening it, finding the photo you want and clearing out what you don't takes as little effort as a phone-native gallery, with the server's understanding of the photos doing the work.

## Positioning
Your own server, not a cloud: the library is private and the analysis (people, taste ranking, duplicates, bursts) runs on hardware the owner controls. The app can lean on that analysis (grouping, ranking, suggestions) in ways a plain gallery can't.

## Operating Context
One-handed phone use in short sessions: scrolling back through recent photos, showing someone a photo, looking for a specific shot (a person, a place, a trip), and tidying in spare minutes (Bin, Archive, Swipe, Duplicates, Rating). Uploads come from the system photo picker.

## Capabilities and Constraints
- Main jobs on Android, in order: browse and relive (timeline, feed, viewer), find a photo (search by person, place, thing, colour; albums; events), tidy up (Bin, Archive, Swipe, Duplicates, Rating, Organize).
- Upload and sharing exist but are secondary on Android.
- Jetpack Compose app; talks to the same API as the web app. Released automatically from `main` by GitHub Actions.
- Shared design contract with the web app lives in `../DESIGN.md`; Android changes to shared screens either land in web too or are logged there under Known drift.
- Matches is web-only by decision (2026-11-27).

## Brand Commitments
Name: BigShelf (wordmark "bigshelf" in lower case). The user opened the visual rules (colours, type, shapes) to change for this redesign on 2026-12-12; the product stays dark.

## Evidence on Hand
No testimonials, metrics or user research. The user's own library is the only real content; design checks use a local mock API with stand-in images.

## Product Principles
1. The photos are the interface: chrome recedes, images lead.
2. One hand, one thumb: the actions that matter sit in the bottom half.
3. Let the server's understanding show (people, places, bursts, best shots) instead of asking the user to organise by hand.
4. Tidying is reversible: undo over confirm.
5. Calm and fast: no decoration that competes with photos, feedback within 100 ms.

## Accessibility & Inclusion
Touch targets at least 48dp; text contrast 4.5:1; nothing under 12sp; TalkBack labels on icon-only controls; respect reduced motion.
