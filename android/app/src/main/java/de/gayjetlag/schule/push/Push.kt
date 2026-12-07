package de.gayjetlag.schule.push

// TODO(phase 8): FCM.
//  - FcmService : FirebaseMessagingService. Data-only messages {title, body, url, tag, ts}.
//  - Notifications: one channel per category, same tag replaces the old notification,
//    a tap opens MainActivity with the extra "url" (DeepLinks.EXTRA_URL), see nav/DeepLinks.kt.
//  - Register the token with POST /push/fcm/register {token} after login, unregister on logout.
//  - Call DeepLinks.onPush() when a message arrives while the app is open (refresh badge and view).
internal object Push
