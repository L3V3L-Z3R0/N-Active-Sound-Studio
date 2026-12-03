# Install N Active Sound Studio on the Grandeur

The English 0.11.0 release targets the **2020 Hyundai Grandeur IGPE 3.0 LPI** with Gen5W head unit `96560G8JA0` and software `IGPE21.KOR.S5W_M.V039.001.260902`. The 600 cars in the package are sound profiles you can select in the app. The download link becomes available when the `v0.11.0-en` release is published. [English release](https://github.com/L3V3L-Z3R0/N-Active-Sound-Studio/releases/tag/v0.11.0-en)

Use `N-Active-Sound-Studio-0.11.0-Grandeur-Full-EN.zip` for a fresh installation or to switch from the official Korean release. Both editions use the same package name, signing certificate and two data packs. Installing one over the other keeps your settings and presets. An older privately signed development build needs an update signed with its original key. The separate N Performance power control also requires both apps to have matching signatures. N Active Sound Studio has its own power button.

## USB installation with NEMESIS Manager

1. Extract the full English release ZIP on your computer. Copy `N-Active-Sound-Studio-0.11.0-Grandeur-EN-Nemesis.zip` to the root of the USB drive. Leave this inner ZIP intact.
2. Create an `ActiveSound` folder at the root of the drive. Copy the extracted `packs` folder into it. The two files should now be under `ActiveSound/packs/`.
3. With the car parked, connect the drive. Open the installed NEMESIS Manager and install the file ending in `-Nemesis.zip`.
4. Open N Active Sound Studio and open **Sound storage** and choose USB storage. Once verification finishes, select a car and tap **Turn sound on**. Keep the drive connected during playback.

## Internal storage installation with ADB

Internal storage leaves the USB port available for CarPlay. Install Python 3.9 or later and Android SDK Platform-Tools on the computer. [Download Android Platform-Tools](https://developer.android.com/tools/releases/platform-tools)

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

The release has been tested on a computer with recorded Grandeur driving inputs. Installation of this public signing certificate on a physical head unit and listening through the speakers are still awaiting confirmation.
