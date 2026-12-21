# Ironclax OS Firestore Security Specification

## 1. Master Data Invariants
1. **Strict Ownership Boundary:** Every document in `/users/{userId}`, `/users/{userId}/private/{docId}`, `/users/{userId}/devices/{deviceId}`, and `/users/{userId}/selfImprovement/{docId}` belongs strictly to the authenticated Firebase user whose `request.auth.uid == userId`.
2. **Identity Integrity:** `incoming().ownerId` must equal `request.auth.uid` on every `create` and remain immutable (`incoming().ownerId == existing().ownerId`) on every `update`.
3. **PII Isolation:** Account email addresses and provider identifiers reside exclusively in `/users/{userId}/private/profile` and are readable and writable only by `userId`.
4. **Master Gate Parent Link:** Subcollection documents (`devices`, `selfImprovement`, `private`) verify `exists(/databases/$(database)/documents/users/$(userId))` or parent ownership (`userId == request.auth.uid`) so orphaned subcollection writes cannot bypass user lifecycle bounds.
5. **Bounded Inputs & Anti-Shadow Keys:** Every document enforces `.keys().hasAll(...)` and `.keys().hasOnly(...)` on create, `.diff(existing()).affectedKeys().hasOnly(...)` on update, regex-validated document IDs (`^[a-zA-Z0-9_-]+$`, `<= 128`), and explicit `.size()` bounds on every string and array field.

## 2. The "Dirty Dozen" Attack Payloads (All Must Return PERMISSION_DENIED)
1. **Unauthenticated Device Write:** `auth = null` creating `/users/userA/devices/pixel8` -> Denied (`request.auth != null` fails).
2. **Cross-Tenant Device Read:** `auth.uid = userB` reading `/users/userA/devices/pixel8` -> Denied (`isOwner` fails).
3. **Cross-Tenant Device Spoof Create:** `auth.uid = userB` creating `/users/userA/devices/pixel8` with `ownerId: "userB"` -> Denied (`isOwner(userId)` fails).
4. **OwnerId Hijack Inside Own Subcollection:** `auth.uid = userA` creating `/users/userA/devices/pixel8` with `ownerId: "userB"` -> Denied (`incoming().ownerId == request.auth.uid` fails).
5. **Immutable OwnerId Mutation on Update:** `auth.uid = userA` updating `/users/userA/devices/pixel8` to change `ownerId` -> Denied (`affectedKeys().hasOnly(...)` & `ownerId` immutability fail).
6. **Self-Assigned Privilege / Shadow Role Field:** `auth.uid = userA` writing `{ ownerId: "userA", isAdmin: true, role: "superadmin" }` to `/users/userA` -> Denied (`keys().hasOnly(...)` rejects shadow fields).
7. **ID Poisoning Injection:** `auth.uid = userA` creating `/users/userA/devices/../../admins/evil` or a 300-char ID -> Denied (`isValidId` rejects).
8. **Cross-Tenant PII Leak:** `auth.uid = userB` reading `/users/userA/private/profile` -> Denied (`isOwner` fails).
9. **Blanket Collection Group / List Query:** `auth.uid = userB` querying `/users/userA/devices` -> Denied (`list` checks `isOwner(userId)` and `resource.data.ownerId == request.auth.uid`).
10. **Unbounded Array Exhaustion (Denial of Wallet):** `auth.uid = userA` writing 500 strings in `allowedPackages` -> Denied (`allowedPackages.size() <= 120` fails).
11. **Oversized String Exhaustion:** `auth.uid = userA` writing a 50,000-character string into `whyIStarted` or `kioskTitle` -> Denied (`.size() <= 2000` / `<= 80` fails).
12. **Type-Confusion Injection:** `auth.uid = userA` setting `blockedAttemptsToday: "hacked"` or `habits: "not-a-list"` -> Denied (`is int` / `is list` type checks fail).
