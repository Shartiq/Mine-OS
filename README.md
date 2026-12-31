# Mine-OS · Pixel PC 0.93.1

Build a PC in Minecraft, install an operating system and share a desktop with other players. A MineID follows you between computers in the same world. Hardware, removable drives and installed software belong to the PC.

![Mine-OS desktop preview](docs/desktop.png)

[Installation](#installation) · [First boot](#first-boot) · [Music](#music) · [Cinema](#projector-cinema) · [Minecord](#minecord) · [Economy](#economy) · [Dime](#dime-casino) · [Development](#development)

## What's new in 0.93.1

This release combines projector cinema with the updated Orbit power supplies and 19 retail packs. Install the same 0.93.1 build on the server and all clients.

## What's new in 0.93.0

Build a cinema and watch a web page together. One player opens the page, everyone near the screen sees and hears it.

1. Hold cinema screen panels and Shift + right-click two opposite corners on a wall. The rectangle fills from your inventory, up to 64×36 blocks.
2. Place speakers around the seats. Without speakers the sound comes from the screen.
3. Look at the screen and place the projector on a floor, a table or a ceiling. It connects the screen in front of the lens and free speakers nearby.
4. Right-click the projector, turn it on, type an address or a search and press **Open**. Only you see the page.
5. Press **Show to everyone**. Close the window and take a seat. The page goes on.

Opening pages needs Rinku 3.0.4. Viewers do not need it. Players who come later join at the current moment. The remote opens the panel from your seat. You can hand the show over, share the control and set your own volume. See [Projector cinema](#projector-cinema) for rights, server limits and sites that do not play.

## What's new in 0.92.5

Retail packs now display scaled component meshes and large model labels. Run `python -B tools/power_supplies.py` before regenerating packaging so both Orbit models are current.

## What's new in 0.92.4

Orbit 450 W and 750 W power supplies have distinct Blockbench meshes, rear mounting panels and wattage markings inside the case. Edit the meshes in `models/blockbench/components/power` and bake them with `python -B tools/power_supplies.py --export` using Pillow 13. Omitting `--export` regenerates both source models.

## What's new in 0.92.3

All 19 retail packs show a miniature component and its model, capacity or wattage. Edit the free meshes in `models/blockbench/packaging` and run `python -B tools/packaging_mesh.py --export` with Pillow 13 to bake the embedded textures and meshes. Running without `--export` rebuilds the Blockbench sources and overwrites manual changes.

## What's new in 0.92.2

Hover over a connected lead on the left of the cable editor to trace both ends. A dashed section runs behind the motherboard tray. Colored collars on the four PSU sockets match the plugs on the board, graphics card and drive bay. The removable glass on the Prism follows the sloping edges of the window.

## What's new in 0.92.1

Choose Front or Behind board for the next cable. Click a lead on the left and click the highlighted socket, or drag the lead onto it. To reroute an existing connection, select the route and reconnect the same lead. Click a connected socket to unplug it. The tie icon fastens the cable. Quick assembly runs missing leads behind the board.

## What's new in 0.92.0

- Buy parts at the ATM. Use a boxed board, processor, memory module, graphics card, fan or power supply three times to open the box, remove the antistatic bag and lift the protective cover.
- New builds include 300 W. Older builds retain 750 W of built-in capacity. After installing the board, open **PSU / POST** to mount an Orbit 450 W (65 Ɛ) or 750 W (130 Ɛ). Fasten four screws and reconnect power. The monitor shows startup and peak watts. P06 blocks startup, while P07 warns of shutdown under load.
- Connect the bench monitor to test the wiring and fans. One beep means success. Two point to power or the board, three to RAM, four to graphics and five to the CPU or cooling.
- Open Task Manager in Mine-OS and click RGB, the percentage or the effect to cycle color, brightness and animation. Increase brightness from zero to enable the fan rings.
- Open the emerald on the bench for service jobs. Diagnose or reconnect a lead on the customer's test machine. For a build order, bring a working PC with thermal paste, at least 16 GB of memory and no SSD. Confirm delivery only if you want to give up the tower and its parts. Successful jobs pay 1, 3 or 24 emeralds respectively, followed by a 30-second cooldown.

## What's new in 0.91.0

The bench now shows live fault codes. For a single DIMM, use slot 1 (M01). Close the marked clips (M02). If the cooler tilts (C01), tighten the highlighted screw across the cooler. In the wiring view, follow the highlighted connector until the check reads OK. These checks run during assembly, before power-on.

## What's new in 0.90.0

The assembly bench starts in manual mode. Use the toolbar to switch between hand, screwdriver and electric driver, clean a paste dot with the brush, open the syringe or inspect the case with the light. Cleaning does not refill the syringe. Choose the electric driver to seat a screw with one click.

Quick mode follows the same fastening steps automatically after you choose a part. It leaves paste optional. Choose Auto-wire to route missing cables behind the board. Existing routes are preserved. Right-click to stop an unfinished fitting. The case panel slides into place when you take the PC.

## What's new in 0.89.0

After mounting the GPU and CPU cooler, open Cables. Drag each plug to its matching header. The case supplies power until TH-07. SATA runs to the drive bay, M.2 needs no cable, and SYS_FAN serves the case fan hub. Older assemblies retain their connections.

Choose Front or Behind board before dragging. Click the tie beside a connected plug to secure it, or click the header to disconnect. Loose front cables obstruct the intake. The assembly preview and placed tower show the saved paths.

## What's new in 0.88.0

Choose a case fan and an F slot on the bench. Select intake or exhaust before tightening the four screws. Changing direction resets the screw turns. Remove and refit a mounted fan to flip it. Front and bottom default to intake, rear and top to exhaust, including on older builds. Cooling depends on fan capacity, airflow balance, placement, speed and dust.

## What's new in 0.87.0

After mounting the motherboard, click **M.2** at the assembly bench. Choose an SSD, insert its contacts, press down the free end and tighten the screw. Click the mounted SSD to remove it. This optional slot uses the existing drive bay when the tower is placed.

The thermal paste syringe has a slimmer round barrel, a tapered tip and a smaller in-hand model.

## What's new in 0.86.0

At the assembly bench, select a graphics card, remove both highlighted slot covers and press the PCIe connector to seat the card. Tighten both screws with three clicks or scroll steps each. Cancel to keep the card in your inventory. Undo returns the mounted card and restores the covers.

## What's new in 0.85.0

Right-click the CPU at the assembly bench with a syringe in your inventory. Choose any of the nine points. Click again to undo a selection, then press **Apply paste**. Green outlines mark existing drops. Right-click the CPU again to add more before attaching the cooler.

The syringe holds 16 doses. Each selected point costs one dose in survival. Four corner drops give full coverage for four builds. The preview estimates final coverage. Watch the drops spread as you tighten the cooler. Incomplete coverage increases CPU temperature under load. Without a bench, using a syringe on an exposed CPU automatically fills up to four corner points.

## What's new in 0.84.0

Select a part and press **Install**, or drag it onto its mount. The camera moves in for fitting. Drag the background to adjust the angle. Right-click or press **Cancel** to leave the part in your inventory. Completed parts stay on the bench.

- **Board and CPU cooler** — hover over each corner screw and scroll three notches or click three times. Green heads are tight.
- **CPU** — lift the lever on the right, click the chip to align the gold corners, click again to seat it, then close the lever.
- **RAM** — open both clips, press the middle of the slot and lock both ends. Repeat for each module.

## What's new in 0.83.0

Install a CPU on the assembly bench with a thermal paste syringe in your inventory. Right-click the highlighted CPU or press **Apply paste**. Select the desired points and confirm. Fit the cooler under **Fans**. You can skip the paste and install the cooler directly. BIOS reports missing paste. The CPU runs hotter, throttles at 85 °C and shuts down at 100 °C. Removing the cooler clears the paste, so apply a fresh dose to restore normal cooling.

Power off the tower and Shift + right-click its side panel with an empty hand. Use a vanilla brush to remove dust. To replace paste, right-click with an empty hand to remove the cooler, then use the syringe and the fan. Shift + right-click the same side to close. Use another face to eject a disk.

Dust appears on the vents and fans at 15%, 40% and 70% of one powered hour. The BIOS shows paste wear over two powered hours. Classic has a removable steel panel, Shadow and Prism have glass.

## What's new in 0.80.0

Open Tuning in the tower BIOS to adjust CPU and case fan duty at 40, 60 and 75 °C. Each group uses linear interpolation between points. CPU and GPU boost range from stock to +30% in 5% steps and accelerate their respective portions of application launch time. Higher clocks raise temperatures under load. Load defaults restores stock clocks and automatic cooling.

Power on an assembled tower and open its monitor. Press F6 or Delete during POST to enter BIOS while the Orbit logo is visible. Without a keypress, Mine-OS starts automatically. A power switch, fan spin-up and short POST beep replace the original chime. The fan loop fades in after spin-up. Its pitch and volume follow the RPM of the CPU cooler and installed case fans. It stops when the PC switches off. F6 also opens it from the desktop. Use the arrow keys or mouse to select a fan group and speed. Choose Auto or 25–100% for the CPU cooler and case fans. Settings persist per placed tower. Run the optional 60-second stress test to check cooling. At 85 °C app launches slow down. At 100 °C the tower turns off until it cools to 60 °C. Enter resumes boot or returns to the desktop.

## What's new in 0.76.2

HyperBlock now has a continuous curved shell, a round wheel and bevelled thumb buttons.

## What's new in 0.76.1

All three standalone monitors now use 16:9 panels with matching desktop previews and a lower webcam mount.

## What's new in 0.76.0

MinePhone SE, 12 and 17 Pro bring Minecord calls, messaging, alarms, wallpapers and a portrait app launcher to handheld devices. Right-click a phone to open it. This release includes the PC and peripheral rendering improvements from 0.75.2 through 0.75.5.

## What's new in 0.75.5

Reduced the geometry of all three mice and microphones, including mounted and angled variants.

## What's new in 0.75.4

All five fans now use lighter hub and mounting geometry in close-ups, the workshop and inventory.

## What's new in 0.75.3

Removed the floating cyan power indicator below all three PC cases.

## What's new in 0.75.2

Installed fans, motherboards and memory now use simpler geometry at a distance. Close inspection and the assembly editor retain full detail.

## What's new in 0.75.1

PC Assembly now opens on the workbench with a brief zoom. Choose a compatible card on the left and click Install or drag it to a highlighted socket. Select Fans to access case cooling during assembly. The workshop uses JetBrains Mono Medium and Bold under the SIL Open Font License (see JetBrainsMono-OFL.txt).

## What's new in 0.74.0

Buy the television (225 Ɛ) and remote (15 Ɛ) at the ATM. Tune into village news, weather, cartoons or a live Minecord broadcast. Connect a nearby console for Ore Snake or Crystal Drop. TVs support redstone power, signal loss and screen glow.

Minecord adds picture-in-picture calls and an optional green background for OBS. A host must confirm before broadcasting their in-game camera to TV viewers. This release also includes private drive and mail fixes, a data notice and PC power chimes.

## What's new in 0.73.0

Orbit Mini, Plus and Pro boards and the 8, 16 and 32 GB Pulse DIMMs now have distinct Blockbench models. M1, M2 and M3 processors have one, two or three gold marks. Existing assembled PCs keep working. When rebuilding a PC on the bench, fit a fan to the CPU socket before collecting it.


Right-click the PC assembly bench to open **PC Assembly 2.0**. Drag inside the viewport to rotate the case, scroll to zoom or use Reset. The inventory lists PC parts first when they fit. Drag a part onto the highlighted connector. Closing the screen leaves the build on the bench.

Five 120 mm fan models are available at the ATM and in Creative. Frostik P12 costs 8 Ɛ, Hush Wings 3 costs 18 Ɛ, Noctis N12 costs 24 Ɛ, Lumi Li SL Arc costs 45 Ɛ and Cosair QL Pearl costs 55 Ɛ. Classic Tower supports two mounts (rear exhaust and front intake), Shadow Glass three and Prism V10 five. Drop a fan onto a numbered mount or the matching slot under the case. Click an occupied slot to recover the fan. Install one fan on the CPU before taking a new build. Case mounts start empty and are optional. Drag up or down to tilt the case.

## Hardware from 0.71.5

Shadow Glass has two front fan mounts, a rear mount, a CPU cooler and a horizontal graphics card. The right-hand tray of an assembled Shadow Glass or Prism V10 shows the installed HDD or SSD. Power down and sneak-right-click with an empty hand to remove it.

Prism V10 has two bottom fan mounts below the GPU, two top mounts toward the front, a rear mount and an air cooler on the CPU. Installed fans spin when the PC is on. Cooling is cosmetic.

The creative tab lists monitors and mice from budget to premium and drives by type and capacity.

An empty chassis no longer powers monitors. Assemble a motherboard, CPU, RAM and GPU at the bench before switching it on. The open case shows the same components on the bench and after placement. Existing PCs rebuild their previews from saved parts.

Malyxon's 28 Blockbench models are part of Mine-OS. The ATM stocks 50 items. Prices below are in Emers.

| Hardware | Basic | Standard | Pro |
| --- | --- | --- | --- |
| Keyboard | XP · 10 | EN · 20 | Black Gold 75 · 70 |
| Mouse | Wired · 5 | HyperBlock · 20 | X2 · 60 |
| Microphone | Desk Mic · 20 | VoxBlock Desk · 50 | VoxBlock RGB · 140 |
| Case | Classic Tower · 30 | Shadow Glass · 50 | Prism V10 · 160 |
| Monitor | CraftJitsu LCD · 45 | MG Display · 95 | Mine-OS Display · 210 |

Mix keyboards and mice on any monitor or mat. Breaking a mixed setup returns the exact parts. Buy and mount the keyboard, mouse and mat separately. Existing saves keep standard attachments. Cases fit the same components and preserve the assembled hardware. Performance depends on the installed parts.

Minecord uses the best microphone within three blocks. Desk Mic simulates low fidelity, VoxBlock Desk uses 12-bit audio and VoxBlock RGB passes through the original 16-bit voice signal. ArcPad is a decorative controller. BlockVault Blue 500 GB and DeepByte Orca 3 TB join the existing drives.

## What's new in 0.69.0

Only the ATM and assembly bench can be crafted. Buy the other items in the **Mine-OS** tab at the ATM. Store prices are final. Keep purchases enabled for Survival progression.

The ATM now shows a 3% withdrawal fee instead of the old 25% markup. Review the resource subtotal, fee and total before confirming. Selling items remains free of fees.

## What's new in 0.68.1

Place the mat and right-click it with the other two parts in either order. The three items share one block and drop separately. A webcam can stay attached.

## What's new in 0.68.0

Malyxon's Blockbench keyboard, mouse and desk mat are separate items. Older keyboard kits become keyboards. Place each on its own or right-click the monitor to attach it. Sneak and right-click the part with an empty hand to detach it. Breaking the monitor drops each fitted desk accessory separately.

## What's new in 0.67.2

Open the **Mine-OS** tab in Creative inventory using the computer icon. Computers, furniture, parts, drives and accessories are grouped together. The regular item search also includes them.

## What's new in 0.67.0

Steamine blocks overlapping purchases of the same license across sessions. First boot shows full theme names and compact settings labels. The browser bookmarks heading follows the game language. See the new Survival starter checklist and offline backup instructions below.

## What's new in 0.66.0

Minecord now checks microphone range at the workstation. For desktop calls, place a studio microphone within three blocks of the monitor. MineBooks use their built-in microphone when no studio mic is nearby. The built-in mic filters the voice signal.

The Go, One and Pro cameras use effective resolutions of 32×18, 64×36 and 128×72 respectively. Their server frame intervals are 5, 4 and 3 ticks. The server voice and camera settings still apply.

## Server controls and recovery in 0.65.0

- Administrators can manage six services per world using /mineos.
- New installations can customize appearance, notifications and sound during first login. Settings → Setup reopens the wizard.
- Mineium offers Retry and Home when external browsing is unavailable. Internal sites remain accessible without Rinku.
- If a remote drive stops confirming changes for 400 client ticks, it switches to read-only mode. Copy any unsaved text before reconnecting and verify the server copy. No automatic replay is attempted.
- An unreadable desktop preferences file is backed up alongside the original before the next save. Check config/mineium.txt if Mineium reports broken bookmarks.

## ATM and slots in 0.64.0

The ATM now sells resources for Emers in Survival. Dime Slots supports three, four or five reels. Choose the width above the payout table before starting a spin or an auto series. Existing three-reel history remains readable.

## Desktop in 0.63.0

- **Notifications** — press Ctrl+J or click the bell. Toggle Unread, mark all read, dismiss a row with × or select it to open its source. The last 32 messages stay in the current desktop session.
- **Gallery** — in Explorer, use the picture icon next to Search. Choose a local folder or select individual PNG or JPEG files. Browse with the wheel or arrow keys and select Set wallpaper to crop a copy for the desktop. Guest sessions cannot open local pictures.
- **Theme store** — open Settings and preview nine free combinations of wallpaper, taskbar and accent. Select Apply or press Enter to save. OS default selects the original preset. Cancel or Escape leaves the desktop unchanged.

## MineBook in 0.62.0

MineBook Go, One and Pro are portable workstations with built-in webcams. Place a folded laptop, right-click to open the lid and right-click again to start it. Shift-right-click with an empty hand to power down, then repeat to close the lid. With the lid closed, the same action ejects the removable drive.

Sustained load heats the laptop. Watch for a warning at 85 °C. At 100 °C the laptop shuts down and must cool to 65 °C before restarting.

## Poker and slots in 0.61.0

Open **Mineium → Dime → Poker → Poker stats**. Switch between practice chips and private Emer hands. The server keeps separate cumulative totals and the 50 most recent completed hands for each mode per MineID. The new archive starts with this version. Earlier Emer results remain in the existing Dime profile.

- **Overview** tracks wins, losses and draws by net result. VPIP is the fraction of hands where you voluntarily called or raised before the flop. Preflop raise frequency counts each hand once. Showdown wins include split pots.
- **History** opens a hand at settlement. Use the street tabs and scroll through the actions. Amounts are chips or Emers added on each action. Refunds are credited separately. Results show each seat's contribution and payout. Opponents' cards appear only if revealed at showdown.
- **Records** shows streaks, largest contributions and payouts, best net result, biggest loss, largest table pot and best showdown hand.

Private hands continue on the server, so the review is available between hands. Practice pauses while you browse.

In **Slots**, select **Auto** and choose 10, 25 or 50 spins at the current fixed stake. Each spin waits for the previous result and reels. Stop or Escape cancels future spins. Leaving the game, losing focus, insufficient funds and invalid responses also stop the series. A submitted spin still settles.

## Poker bots in 0.60.0

In **Mineium → Dime → Poker**, open **Bots** above the practice table. Choose Easy, Normal or Hard and return to play. The selection is saved locally per account and applies to the next bot decision. Normal is the default.

Nova favors large raises, Atlas plays conservatively and Jade bluffs more often in late position. The server samples possible hands using only the bot's cards and the public board. Higher levels sample more hands and give more weight to pot odds, position and raises. The results identify bots that bluffed during the hand. Private Emer rooms remain player-only.

## Mineium and Crash in 0.59.0

- After a Crash cashout, compare the paid multiplier with the rocket's final stop. The flight history shows the final stop for new rounds. Older cashouts keep the recorded multiplier.
- Click your MineMail avatar in Mineium to view your address and edit the profile. The nine-dot button opens a scrollable grid of services. Press Escape or click outside to close it.
- Use **MineDisk** to access shared files in Explorer with MineCloud connected. Open **MineMaps** or type `mine://minemaps` for a north-up surface view of loaded terrain. Zoom with the mouse wheel or the −/+ buttons.

## Private poker in 0.58.0

Open **Mineium → Dime → Poker → Private rooms** with a verified Dime account. Create a table for two to four MineIDs and click the code in the header to copy it. Send the ten-character code privately. Friends can paste the code and select Join. Choose 10, 100 or 1,000 in-game Emers per hand. Each seat gets 1,000 chips, worth 0.01, 0.10 or 1 Emer each. Blinds are 5/10 chips.

- Everyone confirms the entry for each hand. A roster change clears readiness. The server reserves all entries together from Dime when everyone is ready. Finish Crash or Blackjack first. Other Dime transactions pause during the hand.
- Each turn lasts 30 seconds. An absent player checks when possible and otherwise folds. Reopen Private rooms under the same MineID to reconnect. Leaving the page does not pause the table. Idle lobby seats expire after two minutes.
- At the end, the server returns remaining chips and awards pots to Dime in one transaction. The journal shows the net change. Find Poker in Profile for statistics. Unfinished hands are void on server restart and all reserved entries return on the next bank load.

## Practice mode in 0.57.0

**Texas Hold'em** is now the sixth game in Mineium → Dime → Poker. Play a four-seat training tournament against three computer opponents. The server deals the cards, checks each move and settles split and side pots. Dime's sound and animation preferences apply.

Start with 1,000 practice chips per seat and 5/10 blinds. Use the raise bar or the −/+ buttons to choose the total for the current street, then select Raise. All-in commits the remaining stack. The dealer rotates each hand. Win all 4,000 chips or bust to start a fresh tournament. The R button resyncs the table.

Practice chips have no connection to Emer balances or wallet statistics. The server keeps up to 256 recent practice tables in memory. Leaving the page pauses play until you return. Restarting the server clears practice games.

## Desktop tools in 0.56.0

- Open Task Manager with **Ctrl+Shift+Esc** or right-click the taskbar. Inspect virtual RAM use and estimated CPU and GPU load, switch apps or confirm closing one. The graphs describe the Minecraft PC.
- Right-click the desktop, shortcuts, Explorer entries or the recycle bin for context actions. Navigate with the arrow keys, Enter and Escape.
- Right-click the desktop and select **Personalization → Import image**. Choose a local PNG or JPEG up to 16 MiB, 8192 pixels per side and 24 megapixels. Mine-OS crops to the center and saves a local 848×480 copy per desktop theme. Select **My photo** to reuse it. Guest sessions use built-in backgrounds.

## Previous update in 0.55.0

Edit text with the mouse and keyboard in [Notes](#editing-notes) and [find files](#finding-files) by name or contents in Explorer.

[Select and move groups of desktop items](#selecting-desktop-items) or [share a MineCloud file](#minedisk-file-sharing) with another player by MineID or MineMail address.

### Other features to try

| Try this | Where to start |
| --- | --- |
| Share an editable song | MineStudio → Projects → Copy code |
| Publish a recording for other players | MineStudio → Projects → Publish to Minetify |
| Change the background detail in a call | Minecord → Voice channel → Standard |
| Customize a mailbox or manage subscriptions | Mineium → MineMail |
| Sign in to the exchange with your mailbox | Mineium → BiMine → Continue with MineMail |
| Review a session or transfer Emers back to the bank | Dime → Profile or Wallet |

## Installation

Use **Minecraft Java 26.1.2**, **Java 25** and Fabric. The build uses Fabric Loader 0.20.1 and Fabric API 0.155.4+26.1.2.

1. Back up your world before upgrading. Include the entire `mineid` folder. Keep a copy of your client configuration for local notes, projects and media.
2. Put `pixelpc-0.93.1.jar` and the matching Fabric API in the profile's `mods` folder. Move older Pixel PC JARs out of that folder or change their extension to `.disabled`. Keep only one active Pixel PC JAR.
3. In multiplayer, install the same mod version on the server and every client.
4. For external websites, install [Rinku 3.0.4](https://modrinth.com/mod/rinku/version/I7CTzo4b) on the client. Allow Chromium to download on first use. The dedicated server, built-in Mineium pages and viewers of a projector show do not require Rinku.
5. The first time you start a projector show or come near one, the game downloads a video module of about 32 MB. Later shows use the saved copy.

## Offline backup and recovery

Close the game and stop the server first. With Python 3.11 or later, run the following commands from the repository. Replace the example paths with your own. Use a new destination for every run.

    python tools/save_recovery.py backup "instance/saves/My World" "backups/before-update" --client "instance"
    python tools/save_recovery.py restore "backups/before-update" "restored-copy"

The backup contains the full world except its session lock, Mine-OS client settings, local projects and Minetify media. Omit --client for a server-only backup. Keep it private because it contains account and personal data. The tool checks SHA-256 digests and refuses to overwrite existing folders. To roll back, use the matching old mod version and load the restored world folder as a separate save. Use the restored config and minetify folders in a separate client instance.

Run python src/test/recovery.py with both the legacy 0.61.0 and current JARs in dist to check the mod data formats.

## Server controls

Use /mineos give Trader 512.25 to credit 512.25 Emers to an existing MineID, even offline. Replace Trader with the MineID login. Only administrators and the console can issue grants. Enter a positive amount with up to two decimal places. Check the confirmation or MineBank history before repeating the command.

Administrators and the console can run /mineos to inspect this world's settings. Run /mineos voice false to disable calls or replace voice with another key. Use true to enable it again. Changes are saved in mine-os.properties inside the world folder. Run /mineos reload after editing the file. Invalid values leave the running settings unchanged. On a first load error the six features stay off until the file is fixed.

All six switches default to true.

| Key | Effect when disabled |
| --- | --- |
| guest | Block new guest logins |
| local | Block new offline logins. MineID login stays available |
| voice | End current calls and prevent new joins |
| camera | Stop outgoing video and block camera starts |
| speakers | Stop nearby music broadcasts. Local playback still works |
| purchases | Reject ATM purchases. Players can still sell resources |

## First boot

On a new client installation, the first non-guest login offers a three-step setup for appearance, notifications and sound. Close the computer to resume later. Finish applies your draft. Skip or Escape keeps your existing preferences. Use Settings → Setup to run it again. Older preference files bypass the wizard automatically.

![Workstation layout](docs/setup.png)

For a quick test, place the standalone `pixelpc:computer` and right-click it. This retro machine has limited hardware. Use a tower for apps that need a newer OS.

### Survival starter workstation

Craft an ATM and a PC assembly bench. Both use a standard crafting table. For a MinePhone, put iron ingots in the corners, a glass pane at the top, redstone on both sides and quartz at the bottom. Put a copper ingot (SE), gold ingot (12) or diamond (17 Pro) in the center.

| Block | Top row | Middle row | Bottom row |
| --- | --- | --- | --- |
| ATM | Iron ingot, glass pane, iron ingot | Redstone, emerald, redstone | Iron ingot, hopper, iron ingot |
| Assembly bench | Iron ingot, copper ingot, iron ingot | Redstone, crafting table, redstone | Iron ingot, empty, iron ingot |

Sign in or register at the ATM. Sell resources for Emers, then open **Mine-OS**. A retro computer costs 125 Ɛ. For a modular workstation, buy the following for 768 Ɛ in total.

- Tower, Mini board, M1, 8 GB RAM, G4, Frostik P12 and 500 GB HDD for 368 Ɛ
- Mine-OS Display, EN keyboard, Mouse X2, mat, chair and three desk sections for 400 Ɛ

Open the bench and drag the tower, Mini board, M1, CPU fan, RAM and G4 into place in that order. Select **Take PC**. Insert the HDD after placement with the power off. This build supports Lite and Standard. After installing Lite, restart and check that the OS selection persists.

For a modular workstation, place three desk sections in a row, a monitor in the middle and a tower immediately to its right. Right-click the monitor with each accessory. Place the chair in front, leave room for the backrest and right-click to sit. Right-click the tower to toggle power, then right-click the monitor. Press Shift to stand up.

| Creative test command | Item |
| --- | --- |
| `/give @s pixelpc:desk 4` | Three sections and an optional corner |
| `/give @s pixelpc:monitor` | Display |
| `/give @s pixelpc:tower` | Tower |
| `/give @s pixelpc:keyboard` | Keyboard |
| `/give @s pixelpc:mouse` | Mouse |
| `/give @s pixelpc:desk_mat` | Desk mat |
| `/give @s pixelpc:chair` | Chair |
| `/give @s pixelpc:assembly_bench` | PC assembly bench |
| `/give @s pixelpc:webcam` | In-game camera |
| `/give @s pixelpc:atm` | MineBank ATM |

### Hardware and operating systems

Right-click the assembly bench to open the 3D view. Start with the tower, add a Mini, Plus or Pro motherboard, an M1, M2 or M3 CPU, optional thermal paste, a CPU fan, Pulse RAM and an MCI Aero, RTX Dual or RTX Trio GPU. Select **Take PC** to collect the finished build. Drag an assembled PC back onto the empty bench to upgrade it. Use **Undo** to recover parts in reverse order.

- Mini accepts one 8 or 16 GB module. Plus accepts two modules up to 16 GB each. Pro accepts one or two 8, 16 or 32 GB modules.
- The drive bay accepts one HDD (500 GB or 3 TB, plus legacy 128 and 512 GB drives) or SSD (256 GB or 1 TB). Power down before changing drives. Right-click the powered-off machine with the drive to insert it.
- CPU, RAM, GPU and disk affect performance and app compatibility. An SSD speeds up startup and file copies. The launch indicator shows the slowest stage. Press Esc to cancel a pending launch.

| Edition | Hardware requirements |
| --- | --- |
| Lite | 4 GB RAM |
| Standard | 8 GB RAM |
| Pro | M2, 16 GB RAM, Prism G8 and SSD |

Removing the SSD from a Pro machine makes it fall back to Standard. Reinstall the SSD to boot Pro again. Mineium needs Standard or Pro and 8 GB RAM.

## Accounts and desktop

Register a MineID with a name of 3–16 Latin letters, digits or underscores. Choose an in-game PIN of 4–8 digits. Use a unique PIN because it is sent to the Minecraft server. Account names are case-insensitive. **Start → MineID** manages the avatar, PIN and remembered devices. Use **Switch** before handing the PC to another player.

Local sign-in uses the workstation's profile. Guest mode provides temporary notes, Explorer and Calculator. A local profile does not grant access to another player's MineID.

[Registration preview](docs/mineid.png) · [Lock screen](docs/lock.png) · [Desktop settings](docs/settings.png)

| Shortcut | Action |
| --- | --- |
| Ctrl+Space | Toggle Start |
| Ctrl+K | Search |
| Ctrl+E | Open Explorer |
| Ctrl+D | Show the desktop or restore windows |
| Ctrl+W | Close the active window |
| Ctrl+L | Lock the desktop and end the call |
| Ctrl+J | View recent notifications |
| Ctrl+S | Save the current note or studio project |
| Alt+L | Focus the Mineium address bar |

Drag a title bar to move a window. Double-click it to maximize or restore. Resize from the lower-right grip and press Esc to cancel a drag. Click the clock for the calendar or the speaker to adjust volume. **Start → Settings** controls wallpaper, accent color, taskbar appearance and animations.

### Selecting desktop items

Drag from empty space to select shortcuts, files and folders. The counter shows how many items intersect the rectangle. Release the mouse and drag a selected item to move the group together. Green destinations are available. A collision or an off-grid move leaves the entire layout unchanged. Group moves only rearrange desktop icons. Press Esc during a drag to cancel or click empty space to clear the selection.

### Editing notes

Click to position the caret or drag to select text. Shift+arrows extend the selection. Ctrl+arrows move by word. Home and End follow wrapped lines. Add Ctrl to jump to either end of a document. Use Ctrl+A, Ctrl+X, Ctrl+C and Ctrl+V to edit the selection. With nothing selected, Ctrl+C still copies the whole note. Ctrl+Z undoes up to 64 edits. Ctrl+Y or Ctrl+Shift+Z redoes them. Switching documents resets this history. Ctrl+S saves immediately.

### Files and storage

Use Explorer's drive selector to switch between shared, personal, removable and cloud storage. Copy a file with Ctrl+C, change the destination and press Ctrl+V. Use Ctrl+X to move supported items. A duplicate filename cancels the paste. Moving the physical drive lets another PC access files stored on it.

Delete sends an item to the recycle bin after confirmation. Restore with Enter. If the original folder is gone, the item returns to the root. Deleted items still occupy space until the bin is emptied. The shared PC bin is visible to its users. Writing requires permission.

MineCloud follows your MineID within the world. Copy files back from the cloud to download them on another computer. Free includes 5 GB. Basic offers 50 GB for 5 Ɛ, Plus 200 GB for 15 Ɛ and Premium 1 TB for 40 Ɛ. Upgrades charge the difference.

### Finding files

In Explorer, press Ctrl+F or click the magnifying glass. Search the current drive by name, by text, or both. Results include nested folders and skip the recycle bin. The sort button cycles through A–Z, Z–A and longest text first. Hover over a match to see its parent path. Click a row or press Enter to open it. The arrow button or Ctrl+Enter reveals it in its folder. Esc returns to the previous view.

### MineDisk file sharing

1. Sign in with MineID, open Explorer with Ctrl+E and use the lower-left drive selector to reach MineCloud. Copy a text file there first if it is on another drive.
2. Select the file once, click **MineDisk → Share file**, enter a MineID or a full MineMail address and choose **Grant access**.
3. On another account, open MineCloud and navigate to the destination folder. Select **MineDisk → Shared with me → Save copy**. Refresh the list for new shares. The copy uses the recipient's quota and cannot overwrite an existing file.
4. In **Sent**, click **Revoke** and confirm. Future downloads stop. Copies already saved stay with the recipient. Recipients can also remove incoming grants.

Only the named account can download the shared version. Changes to the name or contents require sharing the new version. Items in the recycle bin are unavailable. Each account can have 64 incoming and 64 outgoing grants. The server stores permissions in the world's `mineid/minedisk.properties` file.

## Mineium and MineMail

Open a built-in site from the home page or type its address. F5 reloads the page. Use the star to toggle a bookmark and **List** to browse saved links.

- **`mine://minemail`** creates one in-game address per MineID per world. Choose a 3–20 character name such as `alex` for `alex@minemail`. Edit your display name, avatar and color without changing your address. Browse newsletters and spam, and unsubscribe by source. Mail stays inside the game.
- **`mine://bimine`** offers MineMail sign-in or MineID registration. If you need a mailbox, create one and return to BiMine.
- **`mine://dime`** uses MineMail verification. Request a code, open its message and select **Insert code in Dime**. Codes last five minutes with five attempts. Wait 30 seconds before requesting another. Request a new code after a server restart if registration was incomplete.

## Music

### MineStudio

Open **Steamine → Store → Programs**. Buy MineStudio for 1,500 Ɛ from the Steamine wallet, then install it from the library. The license follows the account. Installation is per PC. Use Lite or newer, M1, 4 GB RAM and G4 or better.

Start with the demo beat. Space plays or stops the loop. Set the tempo from 60 to 200 BPM. The upper four tracks use the drum grid and the lower four use the piano roll. Select a track to change its instrument and volume. M mutes it and S solos it. Work across four bars and copy a bar to the next one.

Open **Projects** with Ctrl+O. Each MineID and PC pair holds up to 32 local projects. Changes save automatically. Ctrl+S saves immediately. The last active project reopens on launch. The first launch imports the previous draft and leaves the original `.mstudio` in `config/minestudio`.

| Goal | Steps |
| --- | --- |
| Preview a project | Select it with the mouse, arrows or wheel. Press Space to preview, Enter to open or Esc to return. |
| Make a variation | Choose Copy and give the project a name up to 24 characters long. The last project cannot be deleted. |
| Share editable music | Press Ctrl+C in Projects and send the complete `MS1:` code. The recipient presses Ctrl+V and names the independent copy. The code contains no MineID. |
| Export audio | WAV writes one loop with the current volume, mute and solo settings to `config/minestudio/exports` as 16-bit mono at 16 kHz. Repeated filenames get a number. |
| Publish a track | Confirm a title in Publish to Minetify. The server credits the signed-in account. Listeners receive the recording while the author keeps the notes and project code. |

### Minetify and speakers

The world catalog holds up to 32 tracks and four per author. To publish again, use another title or remove the previous release. Sign in with another MineID to check playback.

Open **Folder** to add local music. MP3 playback uses JavaZoom JLayer 1.0.1. On Windows x64, **Get FFmpeg** enables additional formats. For radio, add a line such as `Station | https://example.org/live.mp3` to `minetify/radio.txt`. Use trusted direct HTTPS MP3 streams without redirects. HLS playlists and web players are unsupported.

[Desktop speakers](docs/speakers.png) · [Accessories](docs/accessories.png)

## Projector cinema

### Build the room

| Block or item | Recipe | Use |
| --- | --- | --- |
| Cinema Screen Panel ×12 | 5 sticks, 3 white wool, black dye | Neighboring panels on one wall join into one picture. |
| Cinema Projector | 4 iron ingots, daylight detector, amethyst shard, redstone lamp, redstone, comparator | Stands on a floor or a table or hangs from a ceiling. |
| Projector Remote | 3 iron ingots, redstone torch, comparator | Opens the panel from up to 64 blocks. |
| Tower Speaker | 6 planks, 2 note blocks, copper ingot | Two blocks high, for the left and right side. |
| Center Speaker | 6 planks, 2 note blocks, copper ingot | Below or above the screen, for voices. |
| Surround Speaker ×2 | 4 planks, note block, copper ingot | On the side or rear walls. |
| Subwoofer | 4 planks, 4 copper ingots, note block | Bass. |

- The screen area is always a rectangle. If the panels form another shape, the projector uses the largest full rectangle in it. Pages are 16:9, so 16×9 panels leave no bars. For other proportions choose **Whole**, **Fill** or **Stretch**.
- Hold Shift while breaking a panel to take down the whole screen.
- Shift + right-click the projector with an empty hand to turn it. After rebuilding, press **Set up automatically** on the Screen tab.
- Shift + right-click with the remote links a projector, a screen or a speaker. Click a connected speaker again to disconnect it. A projector takes up to 16 speakers within 64 blocks.
- Each speaker gets a channel from its model and its place. Change the channel and level on the Sound tab. Page sound is stereo. **Surround sound from stereo** also feeds the side speakers. Walls muffle the sound and closed rooms add a light echo.

### Run a show

Right-click the projector, its screen or a connected speaker to open the panel.

| Control | Effect |
| --- | --- |
| Show to everyone | Starts the show. The first time you confirm a notice about what viewers see. |
| Stop the show | The red button at the top. Your page stays open for you. |
| Hide picture | Viewers see a notice and hear nothing until you press **Show picture**. |
| Picture | Brightness, quality from 480p to 1440p or Auto, fit and beam. |
| Screen, Sound | Connected screen and speakers, cinema volume, bass and surround level. |
| Access | Rights, guests, shared control and handover. |
| Status | Bitrate, encoder, delay and viewers. |
| Just for you | Your own volume and mute, picture off, beams, headphone sound, graphics card use and screen distance. Applies to this computer only. |

The show goes on when you close the panel or walk away. It ends when you leave the server, turn the projector off or remove the projector or its screen. After a lost connection the page waits three minutes and the show starts again when you are back near the projector. A private page without playing media closes after five minutes.

Auto picks up to 1080p for the connections and computers involved. 1440p needs `max-height=1440` on the server. Video is H.264 when the host's graphics card can encode it. Otherwise it is VP9 on the processor with up to 720p at 30 fps. Sound is Opus.

### Rights and privacy

- The player who places the projector owns it. **Only me**, **Guests** (up to 32) or **Everyone** decides who may change settings and start or stop shows. Only the owner changes access. Server operators may do both. These rights do not protect the blocks from being broken.
- **Shared control** is off at the start of every show. When it is on, players with access click and type in your browser, and websites see your internet address. They cannot use Ctrl shortcuts or open devices in your home network.
- **Hand over the show** opens the same address at the same time in another player's browser. That player needs access and Rinku and confirms the offer within 40 seconds. Your logins do not move with it.
- Only this page is captured, never your desktop, other programs or Mineium. The page has a temporary profile. Cookies and logins are gone when the page closes. Camera, microphone, location, downloads and file uploads are refused.
- While a password, one-time code or bank card field has the focus, viewers see a notice instead of the picture. The sound goes on. This depends on the site marking its fields correctly. Viewers see everything else you type.
- The Minecraft server passes the encoded picture and sound to players nearby. It does not decode or store them.

### Server limits

The server writes `config/mine-os-cinema-server.properties` on its first start. Restart it after a change. A local world uses the same file on the player's computer.

| Setting | Default | Range | Meaning |
| --- | ---: | --- | --- |
| `enabled` | `true` | `true`, `false` | Allows projector shows. |
| `max-height` | 1080 | 360–2160 | Largest picture height in lines. The panel offers up to 1440. |
| `max-fps` | 60 | 5–60 | Largest frame rate. |
| `max-kbps` | 8000 | 300–30000 | Largest video bitrate of one show in kbit/s. |
| `video-range` | 64 | 8–160 | Distance from the screen for the picture, in blocks. |
| `audio-range` | 48 | 8–128 | Distance from the speakers for the sound, in blocks. |
| `max-shows` | 8 | 0–64 | Shows at the same time on the whole server. |

The host uploads one stream. The server sends a copy to every viewer, so its traffic is about the bitrate multiplied by the number of viewers. Personal settings are in `config/mine-os-cinema.properties`.

### Known limits

- This Chromium has no H.264 or AAC. Sites that offer only those formats, such as Twitch, do not play. Sites with VP9, AV1 and Opus, such as YouTube, do.
- Services with DRM do not work. The mod does not try to get around that.
- The profile is temporary, so YouTube asks about cookies each time you open it. The video waits for your answer.
- The delay from the page to a viewer's screen was about 0.4 seconds with all games on one computer. The internet adds to that.
- The first 60 to 80 ms of a sound after silence can be missing.

## Minecord

Join the same voice channel as a friend. Hold the talk control to send audio from your system microphone for up to 30 seconds per press. Audio travels through the game server. Mute stops outgoing speech. Deafen also silences incoming call audio. Use Leave to disconnect.

With a webcam installed, enable **Camera** in the voice channel. Viewers can watch without owning a webcam. The stream shows the in-game character and background. The character looks toward the cursor in the video without rotating the player in the world. Moving outside the window returns the gaze to neutral.

| Camera mode | Background tile | Target at 20 ticks/s |
| --- | --- | --- |
| Standard | 2×2 | 6.67 fps |
| Detail | 1×1 | 6.67 fps |
| Eco | 4×4 | 4 fps |

Click the mode in the header to cycle quality. All modes transmit 128×72 frames. Allow a moment for the background to update. In 0.61.0, minimizing Minecord stops the video. Picture-in-picture and persistent voice while minimized are planned in CAM-05.

[Call preview](docs/minecord.png) · [Webcam placement](docs/webcam.png)

## Economy

**Emers (EMR, Ɛ)** are the in-game currency. MineCoin (MTC) is a separate asset on BiMine. The exchange and games use fictional values inside the Minecraft world. There are no real-money deposits or cash withdrawals.

| Account | How it works |
| --- | --- |
| MineBank | Earn, transfer, save and review the last 50 transactions. |
| Steamine | Open the account menu to fund the store wallet. Games and programs spend this balance. |
| BiMine | Transfer EMR to and from MineBank, trade assets and review positions. |
| Dime | Deposit or withdraw through the casino wallet. Transfers appear in both journals. |

### MineBank and the ATM

Use **Sell** for inventory items and **Mine-OS** for hardware. Use **Withdraw** in Survival to spend MineBank Emers on resources. Choose an item and quantity, review the total and confirm. The ATM adds 3% to the sale value of the whole order, rounding the fee up once to the nearest 0.01 Ɛ. A diamond costs 8 Ɛ plus 0.24 Ɛ in fees, for a total of 8.24 Ɛ. Ore blocks, raw metals and ancient debris are sale-only. The full order must fit into the hotbar or main inventory. The MineBank ledger shows the item, quantity and signed amount.

Use **Start → MineBank** with a MineID. Issue a card, review purchases or transfer to another MineID by name. Flexible savings allow withdrawals. A term deposit locks at least 1 Ɛ for 24 hours. Claim it after maturity.

Open **Careers → All jobs** to choose a shift. Deliver parcels through a maze, switch on lamps, repeat a melody, match artifacts, solve a sliding puzzle, copy pixel art or sort packages. Each profession tracks its own progress and pay.

In Survival, right-click an ATM and sign in. Select a supported item and review the quote before selling. The ATM checks the main inventory and hotbar. Example unit prices include coal at 0.15 Ɛ, iron ingots at 0.60 Ɛ, emeralds at 2 Ɛ, diamonds at 8 Ɛ and ancient debris at 25 Ɛ.

### Steamine and Deep Dig

Add Deep Dig to your library and install it on the current computer. Click ore to mine, upgrade the pickaxe and buy equipment for passive production. New layers unlock as you progress. The first mine requires 100,000 lifetime coins to advance. Offline production counts up to eight hours. Save the local game data before changing devices.

### BiMine

Choose a coin in Market, then open Trade. Hover over the chart for historical prices. The 25%, 50% and MAX buttons fill the order amount. Review the current quote before confirming. The wallet shows the cost of open positions and profit or loss. Prices and available inventory are shared within the world.

| Asset | Symbol | Opening price in EMR | Initial supply |
| --- | --- | ---: | ---: |
| MineCoin | MTC | 458.62 | 10 |
| EtherOre | ETR | 13.98 | 180 |
| BiMine Block | BMB | 4.36 | 350 |
| SolOre | SOL | 0.56 | 1,800 |
| DogeBlock | DOG | 0.01 | 50,000 |

## Dime Casino

Open Dime in Mineium and verify the account through MineMail. Click **+** beside the balance to open the wallet. Choose Deposit or Withdraw, enter the amount and confirm. **Withdraw all** prepares the full amount for confirmation. If the transfer exceeds MineBank's 99,999,999.99 Ɛ balance limit, enter a smaller amount. Refresh with R after a connection issue before retrying.

For the five Emer games, the server settles rounds. Enter a stake from 0.01 Ɛ. All-in fills the available balance. It does not start a round. Finish an active Crash or Blackjack round before transferring funds.

| Game | How to play |
| --- | --- |
| Poker | Join a private Emer table or play Texas Hold'em with three bots and free practice chips. Call, check, fold, raise to a street total or go all-in. The best five cards from two private cards and five community cards win at showdown. |
| Slots | The longest run from the left on the center line pays once, including the stake. Partial runs of 2, 3 or 4 pay ×2, ×5 or ×15. Full lines in lantern, leaf, bolt, crystal and crown order pay ×5/8/12/20/30 on 3 reels, ×20/30/45/70/110 on 4 and ×75/125/175/275/425 on 5. Theoretical RTP is 92% for each width. |
| Crash | Cash out before the flight ends. The multiplier reaches ×1000 after 42 seconds if the round lasts that long. Closing the window does not pause it. |
| Plinko | Choose a risk level and 8, 10 or 12 rows. Review the bin multipliers before dropping the ball. |
| Blackjack | Hit, stand or double when eligible. The dealer stands on 17. Return to the table to resume an unfinished hand. |
| Roulette | Set the chip value and place chips on numbers, boundaries or outside fields. Hover to inspect coverage. Winning payouts are added together. |

European roulette has 37 pockets from 0 to 36. A single number pays ×36, a split ×18, three numbers ×12, four ×9, six ×6, a dozen or column ×3 and an even-money field ×2. Zero is excluded from outside bets. The table shows up to 12 recent results from the last 50 wallet entries.

**Profile** shows results by game, records and the last 50 sessions. A break of 30 minutes between completed rounds starts a new session. Net profit equals payouts minus stakes. Deposits and withdrawals are excluded. Older saves can import only the entries still present in the previous 50-entry journal.

The win banner shows net profit. The counter credits the full payout, including the returned stake. Toggle animation and sound independently in Dime settings.

## Development

Build on Windows with PowerShell 7, Python and a JDK 25 installation in `JAVA_HOME`. Run from the repository root.

```powershell
./build.ps1
python src/test/workstation.py
./src/test/apps.ps1
```

The build downloads dependencies into `.tools`, discovers app packages and writes `dist/pixelpc-0.93.1.jar`. Generated assets are already in `src/main/resources`. To regenerate them, run `python tools/components.py` to recreate the board and memory sources, then `python generate.py` and `java DisplayTextures.java`. The nested JLayer JAR includes its LGPL license and sources. The nested JARs of JavaCPP 1.5.13 and its FFmpeg 8.0.1 bindings by [Bytedeco](https://github.com/bytedeco/javacpp-presets/tree/1.5.13/ffmpeg) include the Apache License 2.0.

The mod itself contains no native FFmpeg code. The projector cinema downloads the libraries for the player's platform once from Maven Central (about 32 MB on Windows), checks them against the SHA-256 hashes in `MediaRuntime` and unpacks them into `mine-os-media` in the game folder. These builds are licensed under the [LGPL 3.0 or later](https://www.gnu.org/licenses/lgpl-3.0.html) and were configured without the GPL and nonfree parts. The [FFmpeg 8.0.1 sources](https://ffmpeg.org/releases/ffmpeg-8.0.1.tar.xz) and the Bytedeco build scripts linked above are public.

To add an app, put `App.java` in its own folder under `src/main/java/pixelpc/client/apps/`. Rebuild and run the app tests. To check community ownership and persistence separately, run the following commands with JDK 25 on your path.

```powershell
javac -d build/tests src/main/java/pixelpc/Rooms.java src/test/java/pixelpc/RoomsTest.java
java -ea -cp build/tests pixelpc.RoomsTest
```

The projector cinema has its own test in hidden Minecraft clients. Build first. The given folder needs Fabric for 26.1.2 and Rinku with its downloaded Chromium.

```powershell
./src/test/cinema.ps1 -Minecraft D:\path\to\.minecraft -Role solo
```

| Role | What it checks |
| --- | --- |
| `solo` | One player with picture, input and speed. This is the default. |
| `server` | Three games on one computer: a world, a host with the browser and a guest who joins late. |
| `ui` | The control panel with real clicks, and a screenshot of every page. `-Case small` uses a small window. |
| `look` | Screenshots of the room and the equipment. |
| `dedicated` | A dedicated server that restarts in the middle, a host with the browser and a guest. Needs `-AcceptEula`, which means that you agree to the [Minecraft EULA](https://aka.ms/MinecraftEULA). |
| `two` | Three games: a viewer between two cinemas of two other players, limits and rights. |
| `web` | Wikipedia, YouTube and an unreachable address without sound, and screens of three sizes. Needs the internet. |
| `sync` | Timing of picture and sound from the browser. |
| `probe` | Opening and closing browser pages under different settings. |

Results are in `build/cinema/<role>`. `-Timeout` sets the limit in seconds, 300 by default. The games are capped at 30 frames per second and run at low priority. Add `-MaxFps 260` to measure speed. `./src/test/apps.ps1` covers the cinema rules without the game. `python tools/cinema.py` recreates the cinema textures, models and recipes.

[Project guide](docs/00%20%D0%A1%D1%82%D0%B0%D1%80%D1%82.md) · [Task board](docs/%D0%97%D0%B0%D0%B4%D0%B0%D1%87%D0%B8/%D0%94%D0%BE%D1%81%D0%BA%D0%B0%20%D0%B7%D0%B0%D0%B4%D0%B0%D1%87.md) · [Adding an app](docs/%D0%9A%D0%BE%D0%BC%D0%B0%D0%BD%D0%B4%D0%B0/%D0%9A%D0%B0%D0%BA%20%D0%B4%D0%BE%D0%B1%D0%B0%D0%B2%D0%B8%D1%82%D1%8C%20%D0%BF%D1%80%D0%B8%D0%BB%D0%BE%D0%B6%D0%B5%D0%BD%D0%B8%D0%B5.md)

The linked team notes include earlier Russian documentation. The interface includes English, Russian and Ukrainian translations.
