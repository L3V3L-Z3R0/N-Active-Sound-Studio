# Install N Active Sound Studio on the Grandeur

The English 0.11.0 release targets the **2020 Hyundai Grandeur IGPE 3.0 LPI** with Gen5W head unit `96560G8JA0` and software `IGPE21.KOR.S5W_M.V039.001.260902`. The 600 cars in the package are sound profiles you can select in the app. [English release](https://github.com/L3V3L-Z3R0/N-Active-Sound-Studio/releases/tag/v0.11.0-en)

Use `N-Active-Sound-Studio-0.11.0-Grandeur-Full-EN.zip` for a fresh installation or to switch from the official Korean release. Both editions use the same package name, signing certificate and two data packs. Installing one over the other keeps your settings and presets. An older privately signed development build needs an update signed with its original key. The N Performance Dash power control also requires both apps to have matching signatures. N Active Sound Studio has its own power button.

## Install the app and both packs with ADB

Download the full ZIP under **Assets**. Once installation finishes, you can disconnect the computer and use the same port for CarPlay. Install Python 3.9 or later and Android SDK Platform-Tools on the computer. [Download Android Platform-Tools](https://developer.android.com/tools/releases/platform-tools)

Extract the full English release ZIP. Open a terminal in the folder containing `install_grandeur_en.py` and run the file check. You can do this with the car disconnected.

```sh
python3 install_grandeur_en.py --dry-run
```

Park the car, turn off ASD and REV, connect the head unit via ADB and run the installer.

```sh
python3 install_grandeur_en.py
```

On Windows, use `py -3` in place of `python3`. If adb is outside your PATH, pass its full path after `--adb`.

The installer checks the head-unit identity, firmware, signing certificate of an existing installation and available storage. It installs the two packs under `/storage/upgrade/active-sound/packs`. A first installation needs about 3.96 GiB free on that partition, including space reserved for updates. When the installer confirms the app has verified its packs, open N Active Sound Studio.

## First playback

With the engine idling, check that the app shows measured RPM, start at a low volume and turn the sound on. Switch it off and confirm the synthesized engine and exhaust stop. Factory navigation settings control the guidance channel. The app lets you adjust the engine and exhaust relative to each other.

The release has been tested on a computer with recorded Grandeur driving inputs. I haven’t verified installation or speaker playback on a car with this signed release.
