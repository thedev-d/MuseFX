# MuseFX (High-Res Audio Player)

A high-resolution desktop audio player built with **JavaFX** and **VLCJ**, featuring a dual-engine crossfade architecture, 10-band graphic equalizer, frosted glassmorphism UI with dynamic album-art theming, and a collapsible retro ASCII visualizer.

<!-- Uncomment after adding a screenshot to your repo:
![MuseFX Screenshot](assets/screenshot.png)
-->

---

## Features

- **Dual-Engine Crossfade Playback:** Runs two synchronized `AudioPlayerComponent` instances (`playerA` and `playerB`) to execute smooth 5-second audio crossfades on a background thread without blocking the UI.
- **High-Res Audio & Live Telemetry:** Plays `.flac`, `.mp3`, `.wav`, and `.m4a` files while displaying real-time sample rate (`kHz`) and channel (`Stereo`, `Mono`, or multi-channel) readouts.
- **10-Band Graphic Equalizer:** Includes a preamp slider (`-20 dB` to `+20 dB`), 10 frequency bands (`60 Hz` to `16 kHz`), built-in VLCJ presets, and persistent custom preset saving/deletion.
- **Collapsible ASCII Visualizer:** A multi-line, terminal-style harmonic amplitude matrix that reacts to playback and pauses its animation timeline when collapsed to save CPU.
- **Frosted Glassmorphism & Dynamic Theming:** Extracts dominant colors from the active track's album art to drive an animated, blurred ambient background. Also includes 5 manual themes (*Midnight Purple*, *Cyberpunk*, *Deep Ocean*, *Dark Forest*, *Crimson Blood*) and 4 switchable fonts (*Consolas*, *Arial*, *Verdana*, *Times New Roman*).
- **Smart Library & Search:** Recursively scans music folders, parses metadata (with filename fallbacks), remembers your last opened directory on startup, and filters tracks live by title, artist, or album.
- **Global Media Hotkeys:** System-wide media key support via `JNativeHook` so playback responds even when the window is minimized or unfocused.

---

## Prerequisites

Before installing and running from the command line, ensure you have:
1. **Git**
2. **Java Development Kit (JDK) 17 or higher (64-bit)**
3. **Apache Maven**
4. **VLC Media Player (64-bit)** installed on your system

> **Important:** Your JDK and VLC architectures **must match** (both 64-bit). Mixing 32-bit VLC with a 64-bit JDK will cause playback initialization to fail silently.

Verify your environment in the terminal:
```bash
java -version
mvn -version
```

---

## Installation & Running (CLI)

1. **Clone the repository:**
   ```bash
   git clone [https://github.com/](https://github.com/)<your-username>/<your-repo-name>.git
   cd <your-repo-name>
   ```

2. **Install dependencies and compile:**
   ```bash
   mvn clean install
   ```

3. **Run the application:**
   ```bash
   mvn clean compile exec:java
   ```

4. **Or build and run the standalone shaded JAR:**
   ```bash
   mvn clean package
   java -jar target/MuseFX-1.0.0.jar
   ```

---

## Building a Standalone Windows Installer (`.exe`)

To package MuseFX into a standalone Windows installer with bundled VLC binaries (so end-users don't need Java or VLC installed):

1. **Build the shaded JAR:**
   ```bash
   mvn clean package
   ```

2. **Stage the JAR:**
   ```bash
   mkdir build_stage
   copy target\MuseFX-1.0.0.jar build_stage\
   ```

3. **Bundle 64-bit Portable VLC:**
   - Download the **Windows 64-bit ZIP (portable)** version of VLC from VideoLAN and extract it.
   - Copy `libvlc.dll`, `libvlccore.dll`, and the `plugins\` folder into `build_stage\vlc\`:
     ```bash
     mkdir build_stage\vlc
     copy <path-to-extracted-vlc>\libvlc.dll build_stage\vlc\
     copy <path-to-extracted-vlc>\libvlccore.dll build_stage\vlc\
     xcopy /E /I <path-to-extracted-vlc>\plugins build_stage\vlc\plugins
     ```

4. **Generate the `.exe` installer with `jpackage`:**
   ```bash
   jpackage --type exe ^
     --name "MuseFX" ^
     --app-version "1.0.0" ^
     --input build_stage/ ^
     --main-jar MuseFX-1.0.0.jar ^
     --main-class Launcher ^
     --win-shortcut ^
     --win-menu ^
     --win-dir-chooser
   ```

---

## Keyboard Shortcuts

### In-App Shortcuts

| Shortcut | Action |
| :--- | :--- |
| `Space` | Play / Pause *(when search bar is unfocused)* |
| `Ctrl + O` | Open a single audio file |
| `Ctrl + Shift + O` | Add a music folder to the library |
| `Ctrl + E` | Open the 10-band Graphic Equalizer |
| `Ctrl + Q` | Exit the application |

### Global Media Keys (System-Wide)

Powered by `JNativeHook`, these hardware media keys (including laptop `Fn` media keys and headphone/Bluetooth controls) work even when MuseFX is minimized or unfocused:

| Key | Action |
| :--- | :--- |
| `Media Play/Pause` | Toggle Play / Pause |
| `Media Next` | Next Track *(hook ready)* |
| `Media Previous` | Previous Track *(hook ready)* |

### Mouse Controls
- **Double-click** any track in the playlist to play it immediately.
- Click **`Visualizer [▲]` / `Visualizer [▼]`** in the left panel to collapse or expand the ASCII matrix.

---

## Tech Stack

- **Language:** Java (JDK 17+)
- **UI Framework:** JavaFX 19 + Custom Frosted Glassmorphism CSS
- **Audio Engine:** [VLCJ](https://github.com/caprica/vlcj) (`libvlc`)
- **Global Hotkeys:** [JNativeHook](https://github.com/kwhat/jnativehook)
- **Build System:** Apache Maven (Exec + Shade plugins)

---

## Project Structure

```text
MuseFX/
├── src/
│   ├── Launcher.java   # Application entry point for shaded JAR & jpackage
│   ├── Main.java       # Core UI, dual-engine audio player, EQ, visualizer, and hotkeys
│   └── style.css       # Frosted glassmorphism styling and UI themes
├── pom.xml             # Maven configuration, dependencies, and build plugins
├── .gitignore
└── README.md
```

---

## Troubleshooting

- **App launches, but no audio plays / crashes on track load:** Verify that you have the **64-bit** version of VLC installed (not 32-bit) and that it matches your 64-bit JDK.
- **Missing styling (`Warning: Could not load style.css`):** Run `mvn clean compile` so Maven copies `src/style.css` into `target/classes/`.