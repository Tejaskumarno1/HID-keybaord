# HID Keyboard App — UI Elements Documentation

This document provides a detailed breakdown of all user interface elements in the HID Keyboard application, including their placement, styling, typography, and dynamic behavior. The app uses Android's Material Design 3 (M3) theming, so most colors adapt automatically to the system's Light/Dark mode.

## 1. Global Application Canvas
- **Element:** Main `ScrollView` + `LinearLayout` container
- **Placement:** Wraps the entire screen to allow scrolling on small devices.
- **Background Color:** `?android:attr/colorBackground` (Typically `#F6F8FA` in light mode, dark gray/black in dark mode).
- **Padding:** 16dp around the edges.

## 2. Header Section
- **Placement:** Top center of the screen.
- **App Title:**
  - **Text:** "HID Keyboard"
  - **Color:** `?attr/colorOnBackground` (High contrast text against background)
  - **Typography:** 22sp, Bold
- **Subtitle:**
  - **Text:** "Wireless Keyboard Emulator"
  - **Color:** `?attr/colorSecondary` (Slightly muted text)
  - **Typography:** 14sp, Regular

## 3. Status Card
- **Placement:** Just below the header.
- **Container:** `MaterialCardView`
- **Styling:** 
  - Background: `?attr/colorSurface` (Card background color)
  - Border: 1dp stroke, Color: `#D0D7DE`
  - Corners: 12dp rounded
  - Elevation: 1dp drop shadow
- **Status Title (`status_text`):**
  - **Dynamic Text:** Shows current mode (e.g., "Bluetooth Mode", "WiFi Mode")
  - **Color:** `?attr/colorOnSurface` (Primary text color for cards)
  - **Typography:** 16sp, Bold
- **Connection Subtitle (`connection_status`):**
  - **Dynamic Text:** Shows instructions or connection state (e.g., "Select a paired device")
  - **Color:** `?attr/colorSecondary`
  - **Typography:** 13sp, Regular

## 4. Mode Selection Segmented Control
- **Placement:** Below the Status Card.
- **Container:** Horizontal `RadioGroup` with a light rounded background (`@drawable/bg_segmented_control`).
- **Tabs (WiFi, Bluetooth, USB):**
  - **Active/Selected Tab:**
    - Background: Solid White with a 2dp `#0061A4` (Blue) border and 8dp corners.
    - Text Color: `#0061A4` (Blue)
  - **Inactive/Unselected Tabs:**
    - Background: Transparent
    - Text Color: `#656D76` (Gray)
  - **Typography:** 14sp, Bold, centered.

## 5. Connection Settings Card
- **Placement:** Below the mode selection tabs. Content changes based on the selected mode.
- **Container:** `MaterialCardView` (matches Status Card styling).
- **WiFi Section (Dynamic):**
  - Input field for "Laptop IP Address". Outlined Material text field style.
- **Bluetooth Section (Dynamic):**
  - **Label:** "Paired Device", `?attr/colorOnSurface`, 14sp bold.
  - **Spinner (Dropdown):** Shows device names and dynamic icons (Laptop, Phone, Headset). Background is `@drawable/bg_input` with `?attr/colorSurface` dropdown background.
  - **Refresh Button:** Outlined `MaterialButton` with 8dp corners.
- **USB Section (Dynamic):**
  - **Warning Text:** "Requires ROOT access...", Color: `?attr/colorError` (Red), 14sp.
- **Main Connect Button (`btn_connect`):**
  - **Placement:** Bottom of the Connection Card.
  - **Styling:** Solid `MaterialButton`, standard primary color fill.
  - **Typography:** Text "CONNECT" (or dynamic state), White bold text, 56dp height, 8dp corners.

## 6. Typing Payload Card
- **Placement:** Below the Connection Card. This is the main interaction area.
- **Container:** `MaterialCardView` (matches standard card styling).
- **Header:**
  - **Title:** "Payload", `?attr/colorOnSurface`, 16sp bold.
  - **Character Count:** Dynamic (e.g., "0 chars"), `?attr/colorSecondary`, 13sp.
- **Text Input (`text_input`):**
  - **Styling:** Outlined `TextInputLayout` with hint "Paste your script here...". Multi-line box (min 4 lines, max 8 lines).
- **Typing Delay Controls:**
  - **Label:** "Typing Delay", `?attr/colorSecondary`, 13sp.
  - **Dynamic Value:** (e.g., "50ms"), `?attr/colorPrimary` (Theme Blue), 13sp bold.
  - **Slider:** Material `Slider` component (Range: 5 to 200, Step: 5).
- **Action Buttons (START, PAUSE, CLEAR):**
  - **START Button:** Solid `MaterialButton` (Primary color), 52dp height, 8dp corners.
  - **PAUSE Button:** Outlined `MaterialButton`, hidden by default.
  - **CLEAR Button:** Square 52dpx52dp Outlined `MaterialButton`. Icon: `ic_trash` tinted to `?attr/colorError` (Red).
- **Progress Indicator:**
  - Horizontal `ProgressBar`.
  - **Status Text:** Dynamic (e.g., "Ready", "14/100 ✓14 ✗0"), `?attr/colorSecondary`, 12sp centered.

## 7. Terminal Log Card
- **Placement:** Bottom of the screen.
- **Container:** `MaterialCardView` (matches standard card styling).
- **Header:**
  - **Title:** "Log", `?attr/colorOnSurface`, 16sp bold.
  - **Clear Button:** `TextButton` style (no background), Text: "Clear", Color: `?attr/colorError` (Red).
- **Log Display (`log_scroll_view` & `log_text`):**
  - **Container:** Fixed height (120dp) `ScrollView` with `@drawable/bg_input` background.
  - **Text:** `?attr/colorOnSurface`, Monospace font, 12sp. Automatically scrolls to the bottom on new entries.
