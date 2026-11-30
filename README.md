# Ravens Chat

Ravens Chat is a Java Swing desktop app. Team Chat sends to everyone online,
and selecting a connected user opens a one-to-one conversation. The host
publishes both types of messages to Kafka and delivers them to clients after
consuming them from the `ravens-chat` topic.

## Build with Maven

Install JDK 25 and Apache Maven. From the project folder, run:

```powershell
mvn package dependency:copy-dependencies "-DincludeScope=runtime"
```

This runs the tests, builds the desktop JAR, and copies runtime dependencies
for the server.

## Host the room

Start an Apache Kafka 4.1.2 broker using the
[Kafka quickstart](https://kafka.apache.org/41/getting-started/quickstart/).
The default broker address is `localhost:9092`. On Windows, run the Kafka
scripts from the extracted distribution's `bin\windows` folder.

In a separate PowerShell window in the project folder, start one chat server:

```powershell
.\Start-Server.ps1
```

Wait for the server to report its listening port. Use `-Port` to change
port 5001 and `-KafkaBroker` to point to another broker. Keep both Kafka and
the chat server running. The server creates its topic on startup. If port
5001 is already occupied, check whether your chat server is already running.

## Join on a desktop

Open `RavensChat.exe` from the complete Windows app folder, or run the
Maven-built desktop JAR with Java 25:

```powershell
java -jar target/chatroom-1.0-SNAPSHOT.jar
```

After sign-in, the app connects automatically to `localhost:5001`. Teammates
on the same network can pass the host's IPv4 address and port at startup:

```powershell
java -jar target/chatroom-1.0-SNAPSHOT.jar 192.168.1.25 5001
```

Replace the example IP with the host's address. The Windows executable
accepts the same arguments. The host's chat port must be reachable from
teammates' computers. Campus or guest Wi-Fi may isolate devices.

Use the app on a trusted local network. Usernames are assigned per connection
and conversation history is shown only while the app is open.

## Package the Windows app

After the Maven build, run these commands from the project folder with
`jpackage` from JDK 25:

```powershell
New-Item -ItemType Directory -Force target/app-input
Copy-Item target/chatroom-1.0-SNAPSHOT.jar target/app-input/
jpackage --type app-image --name RavensChat --input target/app-input --main-jar chatroom-1.0-SNAPSHOT.jar --dest target/dist --add-modules java.desktop
```

Share the entire `target/dist/RavensChat` folder. The app includes its
Java runtime. Only the host needs to run the chat server and Kafka.
