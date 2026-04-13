AfetLink: Zero-Knowledge Mesh Network for Disaster Relief
📖 Overview
AfetLink is a decentralized, offline-first emergency communication platform designed for disaster zones where cellular networks and internet infrastructure have completely collapsed (e.g., earthquakes, floods).

It utilizes a peer-to-peer (P2P) mesh network to transmit SOS signals and aid requests. By implementing a "Zero-Knowledge Envelope" architecture. 

Once any device in the mesh network detects an active internet connection, it automatically syncs the securely accumulated envelopes to the central government/NGO server.

🏗️ System Architecture: The "Blind Forwarder" Pattern
To protect battery life, optimize CPU usage, and ensure data privacy, the network operates on an Envelope / Payload strategy:

Secure at Source: When a victim submits an aid request, the Android app encrypts the sensitive data (Payload) using AES-128.

C++ NDK Vault: The encryption key is strictly hidden inside compiled C++ machine code (native-lib.so via JNI), making it highly resistant to reverse engineering.

The Envelope: The encrypted payload is wrapped in an AidRequestEntity (The Envelope) that only exposes non-sensitive metadata:

requestId (For Deduplication / Echo Prevention)

timestamp (For TTL and Expiration)

encryptedPayload (The AES-locked data)

Viral Spread: Nearby devices receive this envelope via Bluetooth/Wi-Fi Direct. They check their local SQLite/Room database. If the requestId is new, they save it and broadcast it to surrounding devices. They never decrypt it.

Central Decryption: Only the Spring Boot backend possesses the master key to decrypt the envelope, read the JSON, and map the victim's location.

🛠️ Tech Stack
Mobile (Android)
Language: Java & C++ (JNI/NDK)

Local Database: Room Persistence Library (SQLite)

Mesh Networking: Google Nearby Connections API (P2P_CLUSTER Strategy)

Background Sync: Android WorkManager (Expedited, APPEND_OR_REPLACE policy)

Networking: Retrofit2 & Gson

Security: AES-128 (Base64 NO_WRAP), NDK C++ Key Storage

Backend (Central Server)
Framework: Spring Boot (Java)

Database: PostgreSQL / MySQL (via Hibernate/JPA)

Security: Java Cryptography Architecture (JCA) for AES-128 Decryption

Architecture: RESTful API (@RestController)

✅ Current Features (v1.0 - Core Mesh Setup)
[x] Role-Based Authentication: Distinct registration and login flows for Victims and Organizations.

[x] NDK Security Layer: AES-128 key securely injected via C++ JNI.

[x] Offline Aid Request Creation: Captures GPS coordinates, urgency, and required packages without internet.

[x] Zero-Knowledge Mesh Routing: Devices connect, share, and disconnect autonomously using Google Nearby API without inspecting packet contents.

[x] Echo Prevention (Deduplication): Prevents infinite network loops by validating requestIds against the local Room DB.

[x] Expedited Auto-Sync: A highly optimized SyncWorker instantly detects internet restoration and offloads local envelopes to the backend.

[x] Server-Side Decryption: Spring Boot successfully receives AidRequestEnvelope DTOs, decrypts the Base64 payload (ignoring MIME characters), and saves the mapped entity.

🚀 Next Steps (Roadmap)
[ ] Batch Upload Optimization: Refactoring SyncWorker and Backend Controllers to send/receive a single List<AidRequestEnvelope> array, reducing HTTP overhead and resolving concurrency/data-race scenarios during heavy network loads.

[ ] Map UI for Organizations: Visualizing decrypted coordinates on a dashboard for rescue teams.

[ ] TTL (Time-To-Live) Garbage Collection: Automatically purging envelopes older than 72 hours from local mobile databases.

💻 Local Setup & Installation
Android
Open the project in Android Studio.

Ensure you have installed NDK (Side by side) (v25.x recommended) and CMake via the SDK Manager.

Build the project (Build > Make Project) to compile the C++ libraries.

Run on a physical device (Emulators do not support Bluetooth P2P well).

Spring Boot Backend
Ensure Java 17+ and Maven are installed.

Update your application.properties with your local database credentials.

Run the application: mvn spring-boot:run.

The server will start on port 8080.
