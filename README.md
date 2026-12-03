AfetLink - Offline P2P Disaster Relief Network 🛟
AfetLink is a decentralized, offline-first Android application designed to maintain critical communication and broadcast aid requests during natural disasters when traditional cellular networks and internet infrastructure fail.

By leveraging the Google Nearby Connections API, AfetLink turns mobile devices into autonomous nodes, creating a resilient, self-healing Mesh Network over Bluetooth, BLE, and Wi-Fi Direct.

✨ Key Features
100% Offline Communication: Works without any active internet connection or cellular signal.

Decentralized Mesh Routing: Uses a P2P_CLUSTER topology. Every device acts as both a client and a router, relaying messages to extend the network's physical range.

Gossip Protocol (Viral Propagation): An emergency broadcast from a single node spreads exponentially across the entire mesh network in seconds.

Dead Wi-Fi Detection: Actively monitors network capabilities to prevent the device from getting trapped by routers that broadcast a Wi-Fi signal but have no actual internet uplink.

Auto-Syncing Offline Database: Stores all aid requests locally using Room (SQLite). Once an internet connection is restored, background workers (WorkManager) automatically sync the accumulated local data to the central server.

🏗️ Advanced Network Architecture (Under the Hood)
Building a stable P2P network requires handling complex edge cases and hardware limitations. This project implements several advanced distributed systems patterns:

Lexicographical Tie-Breaker (Collision Avoidance): In dense environments, devices discovering each other simultaneously can cause connection request collisions, crashing the Bluetooth socket (bt socket closed). We implemented a robust tie-breaker utilizing UUIDs and lexicographical comparison (compareTo). Only the device with the "higher" ID initiates the request, while the other gracefully accepts, reducing race conditions to zero.

Payload Deduplication (Echo Prevention): To prevent the network from flooding (Ping-Pong effect) during the Gossip Protocol, incoming JSON payloads are immediately checked against the local SQLite database. If a request is new, it is saved and broadcasted to neighbors. If it already exists, it is silently dropped.

Stateful Hardware Recovery & Ghost Connection Handling: Implements smart separation between onEndpointLost (often triggered by standard Android MAC randomization) and onDisconnected (actual tunnel collapse), preventing the accidental deletion of active sockets. Includes a hardware cool-down mechanism to recover from Android Bluetooth stack exhaustion.

Batch State Synchronization: When a new node joins the cluster, it automatically receives a compressed JSON payload containing the entire historical database of aid requests from its peers, ensuring immediate state consistency.

🛠️ Tech Stack
Language: Java

Network & P2P: Google Nearby Connections API

Local Database: Room Persistence Library (SQLite)

Background Processing: WorkManager

Data Serialization: GSON

UI Architecture: (In Progress) Material Design 3, RecyclerView

📱 Permissions Required
To function properly, AfetLink requires the following permissions based on the Android version:

BLUETOOTH_SCAN, BLUETOOTH_ADVERTISE, BLUETOOTH_CONNECT (Android 12+)

NEARBY_WIFI_DEVICES (Android 13+)

ACCESS_FINE_LOCATION (Required for BLE discovery)

🚀 Installation & Setup
Clone the repository:

Bash
git clone https://github.com/ihsandlkrn/AfetLink.git
Open the project in Android Studio.

Sync Gradle and ensure the minimum SDK is set to 24 (Android 7.0).

Run the app on at least two physical Android devices (Emulators do not fully support Nearby Connections hardware features).

🗺️ Roadmap / Future Work
[x] Establish a stable P2P Cluster Mesh Network.

[x] Implement Tie-Breaker and Deduplication algorithms.

[x] Configure Room Database and WorkManager for offline/online sync.

[ ] Build the UI: Implement a dynamic RecyclerView with Material Cards to display incoming aid requests in real-time. (Currently in progress)

[ ] Add map integration for location-based clustering.
