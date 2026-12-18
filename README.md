# Libresposed
<img align="left" src="play-store-images/ic_launcher-playstore.png" width="140" />

Historically, setting a custom MAC address on Android was very easy for rooted users. Starting with Android 12, however, Google's implementation of MAC address randomization has made it impossible, as the MAC address is always changed when the network state is altered. If you have encountered this problem, then you need Libresposed! Libresposed is an Xposed module based on MACsposed before it went proprietary (1.2.0+) that blocks the MAC address randomizer on Android 12 through 17 and allows you to once again make use of your favorite tools for setting your MAC address. Simply install Libresposed, enable it, and go back to randomizing your MAC address using your favorite tools for doing so!

Libresposed will [always be free software](https://www.gnu.org/philosophy/free-sw.html) and will not require a weird 10$ lifetime license (or the subscription flavors ranging from 1$ to 5$) to unlock it's functionality unlike MACsposed where it went the proprietary route starting in 1.2.0.


**⚠️ WARNING:** Libresposed is intended for rooted devices running Android 12 through 17 and requires an Xposed framework that supports the modern libxposed API 101 or newer, such as [Vector](https://github.com/JingMatrix/Vector). Legacy Xposed frameworks and LSPosed builds that only support API 100 will not load it. Additionally, this module cannot be guaranteed to work on all devices. In the worst case, it can cause a bootloop. Use at your own risk.

<p align="center">
  <a href="https://github.com/matu6968/libresposed/releases">
    <img src="play-store-images/badge_github.png" height="80" />
  </a>
</p>

To use Libresposed:
1. Install Vector. This requires your device to be rooted with Magisk or KernelSU. Installation instructions for Vector are available [here](https://github.com/JingMatrix/Vector#installation).
2. Install Libresposed.
3. Activate the Libresposed module in the Vector user interface.

<p align="center">
  <img src="play-store-images/screenshots/1.png" width="300" />
  <img src="play-store-images/screenshots/2.png" width="300" />
</p>

4. Reboot your device and sign in.

<p align="center">
  <img src="play-store-images/screenshots/3.png" width="300" />
</p>

5. Open the quick settings panel. The Libresposed tile will appear.

<p align="center">
  <img src="play-store-images/screenshots/4.png" width="300" />
</p>

6. Toggle the Libresposed tile on or off to enable or disable it.
7. Use your favorite tool for setting a custom MAC address!

<p align="center">
  <img src="play-store-images/screenshots/5.png" width="300" />
  <img src="play-store-images/screenshots/6.png" width="300" />
</p>

Additionally, since 1.2.0 you can now change the MAC address without any external apps. Here is how to use it:

1. Open Libresposed.
2. Enable "Override MAC Randomization". This will enable the custom MAC address section.

<p align="center">
  <img src="play-store-images/screenshots/7.png" width="300" />
</p>

3. Enter your desired MAC address, or pick a random one by clicking "Generate Random MAC Address".

<p align="center">
  <img src="play-store-images/screenshots/8.png" width="300" />
</p>

4. Click the "Set MAC Address" button.


## Building

To build the app, you need JDK 17 or newer and the Android SDK (with Android Studio or the command-line tools). The libxposed `api` and `service` libraries (API 101) are pulled from Maven Central, so no extra setup is needed.

Build the APKs with:

```bash
./gradlew assembleRelease
```

or run the full build, including lint, with:

```bash
./gradlew build
```

## Troubleshooting 

### Unable to access root after install? 

Get the uid of Libresposed, with:

```bash
pm list packages -U | grep libresposed
```

then, if using Magisk, modify the policy list with:

```bash
magisk --sqlite "REPLACE INTO policies (uid,policy,until,logging,notification) VALUES(<UID>,2,0,1,1);"
```

and force-stop Libresposed. 
