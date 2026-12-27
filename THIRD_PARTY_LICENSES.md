# Third-Party Open-Source Licenses & Attribution

**Ironclax OS** itself is **proprietary software** (Copyright © 2026 `ogdrinkscoffee`, All Rights Reserved — see [`COPYRIGHT.md`](COPYRIGHT.md)).

The third-party libraries listed below remain under their respective upstream open-source licenses.

> Note: Exact license text files live inside each installed package under `node_modules/<pkg>/LICENSE*` (Web/Server) and Maven/Gradle caches (Android). Licenses marked *per upstream* were not re-queried from a network registry in this offline pass.

## 1. Web & Express Dependencies (`package.json`)

### Runtime Dependencies
| Package | Declared Version | Upstream License Family |
| :--- | :--- | :--- |
| `@firebase/eslint-plugin-security-rules` | `^0.0.2` | Apache-2.0 *(per upstream)* |
| `@google/genai` | `^3.6.1` | Apache-2.0 *(per upstream)* |
| `@marsidev/react-turnstile` | `^1.6.3` | MIT *(per upstream)* |
| `@tailwindcss/vite` | `^4.3.3` | MIT *(per upstream)* |
| `@types/qrcode` | `^1.5.6` | MIT *(per upstream)* |
| `@vitejs/plugin-react` | `^6.1.1` | MIT *(per upstream)* |
| `@yume-chan/adb` | `^2.6.4` | MIT *(per upstream)* |
| `@yume-chan/adb-credential-web` | `^2.1.0` | MIT *(per upstream)* |
| `@yume-chan/adb-daemon-webusb` | `^2.3.2` | MIT *(per upstream)* |
| `dotenv` | `^17.2.3` | BSD-2-Clause *(per upstream)* |
| `eslint` | `^10.17.0` | MIT *(per upstream)* |
| `express` | `^4.21.2` | MIT *(per upstream)* |
| `firebase` | `^13.5.1` | Apache-2.0 *(per upstream)* |
| `lucide-react` | `^0.546.0` | ISC *(per upstream)* |
| `motion` | `^12.23.24` | MIT *(per upstream)* |
| `qrcode` | `^1.5.4` | MIT *(per upstream)* |
| `react` | `^19.0.1` | MIT *(per upstream)* |
| `react-dom` | `^19.0.1` | MIT *(per upstream)* |
| `recharts` | `^3.11.0` | MIT *(per upstream)* |
| `vite` | `^8.3.0` | MIT *(per upstream)* |
| `zod` | `^4.6.7` | MIT *(per upstream)* |

### Development Dependencies
| Package | Declared Version | Upstream License Family |
| :--- | :--- | :--- |
| `@types/express` | `^4.17.21` | MIT *(per upstream)* |
| `@types/node` | `^22.14.0` | MIT *(per upstream)* |
| `@types/react` | `^19.3.0` | MIT *(per upstream)* |
| `@types/react-dom` | `^19.3.0` | MIT *(per upstream)* |
| `autoprefixer` | `^10.4.21` | MIT *(per upstream)* |
| `esbuild` | `^0.28.0` | MIT *(per upstream)* |
| `tailwindcss` | `^4.3.3` | MIT *(per upstream)* |
| `tsx` | `^4.21.0` | MIT *(per upstream)* |
| `typescript` | `^7.0.2` | Apache-2.0 *(per upstream)* |

## 2. Android Dependencies (`android-kiosk-launcher/app/build.gradle.kts`)

| Artifact | Declared Version | Upstream License Family |
| :--- | :--- | :--- |
| `androidx.core:core-ktx` | `1.13.1` | Apache-2.0 |
| `androidx.appcompat:appcompat` | `1.7.0` | Apache-2.0 |
| `com.google.android.material:material` | `1.12.0` | Apache-2.0 |
| `androidx.constraintlayout:constraintlayout` | `2.1.4` | Apache-2.0 |
| `androidx.recyclerview:recyclerview` | `1.3.2` | Apache-2.0 |
| `androidx.work:work-runtime-ktx` | `2.9.1` | Apache-2.0 |
| `com.google.firebase:firebase-bom` (`firebase-auth`, `firebase-firestore`) | `33.10.0` | Apache-2.0 |
| `androidx.credentials:credentials` | `1.3.0` | Apache-2.0 |
| `androidx.credentials:credentials-play-services-auth` | `1.3.0` | Apache-2.0 |
| `com.google.android.libraries.identity.googleid:googleid` | `1.1.1` | Apache-2.0 |
| `junit:junit` *(test)* | `4.13.2` | EPL-1.0 |
| `androidx.test:core` *(test)* | `1.6.1` | Apache-2.0 |
| `org.robolectric:robolectric` *(test)* | `4.14.1` | MIT |

## 3. Compliance Contact
For licensing or attribution inquiries, contact `omarelgeneady85@gmail.com`.
