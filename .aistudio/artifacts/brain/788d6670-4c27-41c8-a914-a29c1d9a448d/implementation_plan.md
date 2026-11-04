# OxygenOS 15 Work Profile Stealth, Badge Removal & Launcher Position Lock

This update upgrades Hollow's **Hide App** module and **LSPosed System Stealth Engine** for Android 15 (OxygenOS 15 / ColorOS 15) so you can hide or disguise Island / Work Profile apps, strip the "Work" briefcase badge from app icons, suppress the OxygenOS Launcher Work tab/folders, and preserve exact Home Screen / folder icon coordinates when apps are disabled and re-enabled.

## User Review & Critical Decisions

> [!IMPORTANT]
> Review the proposed capabilities below and click **Proceed** (or share any tweaks) to start building.

- **Confirmed Direction**: Hide Work Profile (Island) apps from the system launcher or disguise them with custom names/icons, and eliminate the Work briefcase badge that currently appears on Work apps.
- **OxygenOS 15 Work Tab & Folder Control**: Provide instant toggles inside the **Hide App** screen to hide the OxygenOS swipe-up Work tab / Classic Work folders and strip the Work briefcase overlay badge.
- **Launcher Icon Position Lock**: Prevent OxygenOS Launcher from deleting icon coordinates (`screen`, `cellX`, `cellY`, and folder `container`) when an app is disabled, frozen in Island, or hidden—so re-enabling puts the app right back in its original spot.

---

## 1. Overview & Core Concept

- **What It Does**:
  1. **Work Profile (Island) App Discovery & Stealth**: Detects apps installed inside Android Work Profiles (User 10 / 999 via `LauncherApps` & Root multi-user package discovery) alongside main profile apps so any Work app can be hidden or disguised (e.g., as Calculator, Notes, or a custom icon/label).
  2. **Work Briefcase Badge Stripper**: Hooks Android's badge rendering pipeline (`PackageManager.getUserBadgedIcon`, `getUserBadgedDrawableForDensity`, and `LauncherActivityInfo.getBadgedIcon`) so Work Profile apps render with clean, normal icons (or disguised icons) with zero briefcase badge.
  3. **OxygenOS 15 Work Tab & Work Folder Hider**: Hooks `LauncherApps.getProfiles()`, `UserManager.isManagedProfile()`, and multi-user `LauncherApps.getActivityList()` inside `system_server` and `com.android.launcher` / `net.oneplus.launcher` to suppress the swipe-up Work drawer tab and auto-generated Work folders.
  4. **Home Screen & Folder Position Lock**: Hooks `LauncherApps.Callback` (`onPackageRemoved`, `onPackagesUnavailable`, `onPackagesSuspended`) and backs up/restores OxygenOS `launcher.db` (`favorites` / `singledesktopitems` tables) so disabling and re-enabling an app returns it to its exact folder and grid coordinates.
- **Target Audience / Persona**: OxygenOS 15 power users running Island / Shelter Work Profiles who want complete visual stealth without Work badges, forced Work tabs, or scrambled home screen layouts.
- **Key Value**: Seamless multi-user app stealth and icon disguise with native OxygenOS 15 launcher layout preservation.

---

## 2. User Experience & Visual Design

- **Key User Flows**:
  1. **Open "Hide App" from Dashboard**:
     - At the top of the **Hide App** screen, a dedicated **OxygenOS & Work Profile Stealth** card provides quick switches:
       - **Hide Work Profile Tab & Folders**: Suppresses the swipe-up Work tab and Classic mode Work folders in OxygenOS Launcher.
       - **Remove Work Icon Badge**: Strips the briefcase badge from all Work Profile apps across the launcher, recents, and system dialogs.
       - **Lock Icon Positions on Disable/Enable**: Keeps apps in their original home screen grid slot or folder when frozen/disabled and re-enabled.
  2. **Hide or Disguise Any Work App**:
     - Work Profile apps appear in the app list with a subtle `WORK` pill tag so you can distinguish them from main profile apps.
     - Tapping any Work app opens the Stealth sheet where you can choose **Hidden**, **Disguised** (Calculator, Notes, Weather, Cloned App, or Custom Photo), and toggle **Remove Work Badge**.
  3. **Apply & Instant Refresh**:
     - Saving a rule or toggling a switch syncs rules to LSPosed (`com.hollow.app`) and refreshes the OxygenOS Launcher without losing icon positions.

- **Visual Identity & Theme**:
  - *Aesthetic Direction*: Native Android 15 dark obsidian surface hierarchy matching Hollow's minimal theme.
  - *Color Palette & Mood*: `MaterialTheme.colorScheme.surface`, `surfaceContainerHigh`, and subtle `outlineVariant` borders with crisp primary accents.
  - *Typography & Hierarchy*: `JakartaFontFamily` bold headers (`15.sp`–`18.sp`), clean `11.sp`–`12.sp` subtitles, and monospace package/user badges.
  - *Component Styling & Layout*: Material 3 `Card` containers with `18.dp`–`20.dp` rounded corners, `FilterChip` filter pills (`All`, `Hidden / Disguised`, `Work Profile`), and smooth switch controls.

---

## 3. Key Product Decisions & Trade-Offs

- **Decision 1: Dual-Layer Work Badge & Tab Suppression (LSPosed Hook + Multi-User Rule Sync)**
  - *Chosen Approach*: Hook both `LauncherApps` / `UserManager` profile enumeration and `PackageManager` / `LauncherActivityInfo` icon badging methods.
  - *Why*: If a user hides the entire Work tab, Work apps are completely invisible; if a user wants a Work app visible on the home screen (or disguised as another app), stripping the badge in `getBadgedIcon` / `getUserBadgedIcon` ensures the telltale Work briefcase overlay never appears.
  - *Alternatives Considered*: Disabling the entire Work profile via `pm`—rejected because that freezes background notifications and prevents using Work apps when needed.

- **Decision 2: Non-Destructive Launcher Refresh & Position Lock**
  - *Chosen Approach*: Intercept `onPackageRemoved` / `onPackagesUnavailable` callbacks for hidden/disabled packages in the launcher hook AND snapshot/restore OxygenOS `launcher.db` coordinates before/after package state changes, while avoiding destructive deletion of layout tables during launcher cache refresh.
  - *Why*: OxygenOS 15 deletes an app's home screen/folder record the moment Android reports the package as unavailable or disabled. Blocking that removal signal for managed packages keeps the icon anchored in its original folder and grid cell.

---

## 4. Technical Architecture & Data Strategy *(Technical Reference)*

- **Architecture & Component Diagram**:
```
┌─────────────────────────────────────────────────────────────────────────┐
│                        Hide App Screen (Compose UI)                     │
│  ┌───────────────────────────────────┐ ┌──────────────────────────────┐ │
│  │ OxygenOS & Work Profile Controls  │ │ Per-App Stealth Sheet        │ │
│  │ • Hide Work Tab / Folders         │ │ • Visibility (Hide/Disguise) │ │
│  │ • Remove Work Briefcase Badge     │ │ • Custom Name & Decoy Icon   │ │
│  │ • Lock Icon Grid/Folder Position  │ │ • Work Profile Badge Toggle  │ │
│  └─────────────────┬─────────────────┘ └──────────────┬───────────────┘ │
└────────────────────┼──────────────────────────────────┼─────────────────┘
                     ▼                                  ▼
┌─────────────────────────────────────────────────────────────────────────┐
│            AppHiderViewModel & IsolationConfigRepository                │
│  • Multi-user package discovery (LauncherApps + Root user scan)         │
│  • Syncs StealthTable + WorkProfileRules to SharedPreferences/Provider  │
└────────────────────┬──────────────────────────────────┬─────────────────┘
                     ▼                                  ▼
┌──────────────────────────────────────┐ ┌────────────────────────────────┐
│   SystemStealthHook (LSPosed Core)   │ │ MountManager (Root Helper)     │
│  • LauncherApps.getProfiles() filter │ │ • Preserves launcher.db layout │
│  • getBadgedIcon / getUserBadgedIcon │ │ • Clears icon bitmap cache only│
│    strips Work briefcase overlay     │ │ • Restores saved cellX/cellY/  │
│  • Blocks PackageUpdatedTask removal │ │   folder container on enable   │
│    so disabled apps keep grid slot   │ │                                │
└──────────────────────────────────────┘ └────────────────────────────────┘
```

- **Data Model & State**:
  - `AppSettings`: Add `hideWorkProfileInLauncher: Boolean`, `removeWorkProfileBadge: Boolean`, and `preserveLauncherIconPositions: Boolean`.
  - `InstalledAppInfo`: Add `isWorkProfileApp: Boolean` and `userId: Int` so Work Profile (Island) apps are automatically detected and badged in Hollow's management list.
  - `IsolationRuleManager`: Ensure `MODULE_PKG` matches `"com.hollow.app"` so `XSharedPreferences` and `IsoVaultConfigProvider` IPC sync seamlessly with LSPosed on Android 15.

- **Interactive Component & State Mapping**:
  - Toggling **Hide Work Tab & Folders**, **Remove Work Icon Badge**, or **Lock Icon Positions** updates `SettingsRepository`, publishes rules to `IsolationRuleManager`, and triggers a non-destructive launcher reload.
  - Selecting a Work Profile app in **Hide App** allows full hiding or icon/label disguise across all Android `UserHandle` profiles.
