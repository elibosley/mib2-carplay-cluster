# iAP2 CarPlay route guidance: wire format as implemented by DiPlay

Source: https://github.com/shihabal3amri/DiPlay (GPL-3.0), read at commit
`bf1238ee49dde1f23dd0b8ced1f46893107095f8` (main, pushed 2026-12-04). I read the files with
`gh api .../contents/<path>` and did not clone or run anything.

Path shorthand used below:

- `P/` = `shared/src/main/java/com/shilapi/xcertplay/`
- `T/` = `shared/src/test/java/com/shilapi/xcertplay/`
- Permalink base: `https://github.com/shihabal3amri/DiPlay/blob/bf1238ee49dde1f23dd0b8ced1f46893107095f8/<path>#L<n>`

Labels: **[read]** means the fact is stated in DiPlay code, tests, docs or commit messages.
**[inferred]** means I worked it out or took it from general iAP2 knowledge. It is not in DiPlay.
All hex examples were computed with DiPlay's encoding rules and checked against DiPlay's own
test vectors where a test exists.

---

## 1. Framing

### 1.1 Control Session Message (CSM)

Every value is big-endian. There is no checksum at this layer. **[read]**

```
+------+------+-----------+-----------+-----------------------------+
| 0x40 | 0x40 | u16 len   | u16 msgId | parameters ...              |
+------+------+-----------+-----------+-----------------------------+
  len = the whole frame including the 6-byte header (6..0xFFFF)
```

- `P/iap2/wire/Iap2CsmFramer.kt:6`: "CSM is `0x4040 | u16 length | u16 messageId | body`, big-endian and without a checksum."
- `Iap2CsmFramer.kt:98-104`: `START = 0x4040`, `HEADER_BYTES = 6`, `MAX_FRAME_BYTES = 0xffff`.
- `Iap2CsmFramer.kt:110-121` (`encodeFrame`): writes 0x4040, then `frame.size` (the total length, header included), then the message ID, then the body.
- `Iap2CsmFramer.kt:155-163`: a complete frame must start with 0x4040, and its length field must equal its complete size.

### 1.2 Parameters

```
+-----------+-----------+-------------------+
| u16 len   | u16 id    | payload           |
+-----------+-----------+-------------------+
  len = 4 + payload length (the header is included)
```

- `P/iap2/wire/Iap2Wire.kt:6`: "An iAP2 CSM body parameter: `u16 length | u16 parameterId | payload`." `HEADER_BYTES = 4` (`:34`).
- `Iap2CsmFramer.kt:124-134` (`encodeParam`): the length written is `4 + payload.size`.
- `Iap2Wire.kt:94-115` (`parse`): rejects a length below 4, a length that runs past the end, or trailing bytes. Parameter IDs may repeat and their order is kept (`:38-43`).
- **Groups nest**: a group parameter's payload is itself a complete parameter list, encoded the same way (`P/iap2/body/Iap2BodyBuilder.kt:71-81`: the child list is encoded, then added as the group's payload). Child IDs are numbered from 0 inside each group. For example, group 30's children are 0..8 (`P/iap2/catalog/Iap2Endpoint.kt:137-152`).

### 1.3 Value encodings

From `P/iap2/wire/Iap2WireCodec.kt`. **[read]**

| Type | Encoding | Reference |
|---|---|---|
| void / none | empty payload (parameter len = 4) | `:13` |
| u8 / bool | 1 byte | `:15-25` |
| u16 / i16 | 2 bytes, big-endian | `:27-35` |
| u32 / i32 | 4 bytes, big-endian | `:37-49` |
| u64 | 8 bytes, big-endian | `:51-63` |
| utf8 string | UTF-8 bytes + one `0x00` terminator; an embedded NUL is forbidden | `:67-70`, decoder `:124-134` |
| string list | concatenated NUL-terminated strings | `:72-76` |
| u16 list | packed big-endian u16 values, no count prefix | `:78-87` |
| blob | raw bytes | `:65` |

The route decoder is more lenient. It reads up to the first NUL in the payload and trims whitespace
(`P/hud/BydHudRouteState.kt:250-255`, "iAP2 utf8 parameters are NUL-terminated.").

### 1.4 Link layer below the CSM

This is context only. A hook inside mm-ipod probably sees CSMs after the link layer has removed
this wrapper. **[read]**

- Link packet: `FF 5A | u16 len | u8 control | u8 seq | u8 ack | u8 sessionId | u8 headerChecksum`, then the payload, then a 1-byte payload checksum. The checksum is the two's-complement of the byte sum (`P/transport/Iap2LinkEngine.kt:534-555`, `:688-703`, `:667-675`).
- DiPlay's control session ID is 10 (`Iap2LinkEngine.kt:661`). This is DiPlay's own SYN configuration, not a fixed value.

---

## 2. IdentificationInformation (0x1D01)

### 2.1 RouteGuidanceDisplayComponent is parameter **30 (0x001E)**

The schema is at `P/iap2/catalog/Iap2Endpoint.kt:137-152`. The values DiPlay sends are at
`P/transport/Iap2IdentificationClient.kt:390-401`. **[read]**

| Sub-ID | Name (DiPlay schema) | Type | DiPlay value |
|---|---|---|---|
| 0 | Identifier | u16 (required) | **42** |
| 1 | Name | utf8 (required) | **"RouteGuidance"** |
| 2 | MaxCurrentRoadNameLength | u16 | **64** |
| 4 | MaxAfterManeuverRoadNameLength | u16 | **64** |
| 6 | MaxGuidanceManeuverStorageCapacity | u16 | **8** |
| 7 | MaxLaneGuidanceDescriptionLength | u16 | **64** |
| 8 | MaxLaneGuidanceStorageCapacity | u16 | **8** |

DiPlay never sends sub-IDs 3 and 5. **[inferred]** In Apple's spec these are
MaxDestinationNameLength (3) and MaxManeuverDescriptionLength (5). DiPlay does not name them.

The test checks the exact bytes. `T/transport/Iap2RouteGuidanceSubscriptionTest.kt:22-33` asserts:
sub 0 = `00 2A`, sub 1 = `"RouteGuidance\0"`, sub 6 = `00 08`, sub 7 = `00 40`, sub 8 = `00 08`.

**The complete parameter 30 is 58 bytes** (computed, consistent with the test above):

```
00 3a 00 1e                                   len=58, id=30 (RouteGuidanceDisplayComponent)
   00 06 00 00 00 2a                          id 0  Identifier = 42
   00 12 00 01 52 6f 75 74 65 47 75 69 64 61 6e 63 65 00
                                              id 1  Name = "RouteGuidance\0"
   00 06 00 02 00 40                          id 2  MaxCurrentRoadNameLength = 64
   00 06 00 04 00 40                          id 4  MaxAfterManeuverRoadNameLength = 64
   00 06 00 06 00 08                          id 6  MaxGuidanceManeuverStorageCapacity = 8
   00 06 00 07 00 40                          id 7  MaxLaneGuidanceDescriptionLength = 64
   00 06 00 08 00 08                          id 8  MaxLaneGuidanceStorageCapacity = 8
```

### 2.2 Where DiPlay places it

The order of `identificationInformation()` is at `Iap2IdentificationClient.kt:321-402`. **[read]**

0-5 identity strings, 6 MessagesSentByAccessory, 7 MessagesReceivedFromDevice,
8 powerProvidingCapability (u8: 2 wired, 0 wireless), 9 maximumCurrentDrawnFromDevice (u16 20),
10 EA protocol group, 12 currentLanguage, 13 supportedLanguages,
16 USBHostTransport (wired) or 17 BluetoothTransport + 24 WirelessCarPlayTransport (wireless),
optional 20/21 vehicle, optional 22 location, and then **30 RouteGuidanceDisplayComponent last**.

Group 30 is always included. It is not removed for the Bluetooth bootstrap link, which only
drops location and vehicle data (`:123-136`).

### 2.3 Message lists

Parameter 6 is MessagesSentByAccessory and parameter 7 is MessagesReceivedFromDevice. Both are
u16 lists (`Iap2Endpoint.kt:89-90`). The constants are at
`Iap2IdentificationClient.kt:412-443`. **[read]**

Route guidance entries:

- **Parameter 6 (sent by the accessory):** `0x5200` StartRouteGuidanceUpdates and `0x5203` StopRouteGuidanceUpdates (`:417-418`).
- **Parameter 7 (received from the device):** `0x5201` RouteGuidanceUpdate, `0x5202` RouteGuidanceManeuverUpdate, and `0x5204` LaneGuidanceInfoUpdate (`:436-438`).

The complete wired lists, with no location or vehicle data, in order:

```
param 6: aa01 aa03 5000 5002 5200 5203 ae00 ae02 4157 4159 4154 4156 ae03 4301
param 7: aa00 aa02 aa04 aa05 ea00 ea01 5001 5201 5202 5204 ae01 4158 4155 4300

00 20 00 06 aa 01 aa 03 50 00 50 02 52 00 52 03 ae 00 ae 02 41 57 41 59 41 54 41 56 ae 03 43 01
00 20 00 07 aa 00 aa 02 aa 04 aa 05 ea 00 ea 01 50 01 52 01 52 02 52 04 ae 01 41 58 41 55 43 00
```

Variants of these lists:

- **Location enabled:** adds `0xFFFB` to parameter 6 and `0xFFFA`/`0xFFFC` to parameter 7 (`:304-313`).
- **Vehicle status enabled:** adds `0xA101` to parameter 6 and `0xA100`/`0xA102` to parameter 7 (`:314-320`).
- **Wireless:** removes `0xAE03` from parameter 6 and adds `0x5703` (`:333-334`). Adds `0x4E0D`, `0x4E0E` and `0x5702` to parameter 7 (`:342`, `:453`).

---

## 3. StartRouteGuidanceUpdates (0x5200) and StopRouteGuidanceUpdates (0x5203)

### 3.1 Body

The builder is at `P/iap2/message/Iap2Messages.kt:290-294`. **[read]**

| ID | Type | DiPlay value | Name |
|---|---|---|---|
| 0 | u16 | **42** (equals the component Identifier) | **[inferred]** RouteGuidanceDisplayComponentIDs |
| 1 | void | present | **[inferred]** SourceName (asks the phone to include the nav app name) |
| 2 | void | present | **[inferred]** SourceSupportsRouteGuidance |

DiPlay gives these parameters no names. Its registry entry for 0x5200 has no schema
(`Iap2Endpoint.kt:436-441`). The names above come from Apple's iAP2 spec. They agree with
DiPlay reading the source name back from 0x5201 parameter 0x13.

The test checks the exact bytes. `T/transport/Iap2RouteGuidanceSubscriptionTest.kt:50-59` asserts
this payload:
`00 06 00 00 00 2a 00 04 00 01 00 04 00 02`.

Full frame:

```
40 40 00 14 52 00  00 06 00 00 00 2a  00 04 00 01  00 04 00 02
```

### 3.2 When DiPlay sends it

The sequence is the same for wired and wireless. **[read]**

1. The phone sends StartIdentification 0x1D00. DiPlay replies with IdentificationInformation 0x1D01. The phone sends IdentificationAccepted 0x1D02 (`Iap2IdentificationClient.kt:214-229`).
2. MFi authentication follows: 0xAA00 → 0xAA01, then 0xAA02 → 0xAA03, and the step returns on **AuthenticationSucceeded 0xAA05** (`P/mfi/Iap2MfiAuthenticationClient.kt:60-62`). The scripted phone in `T/transport/Iap2ControlClientTestHarness.kt:19-24` uses this exact order: 1D00, 1D02, AA00, AA05.
3. Right after 0xAA05:
   - Wired: PowerSourceUpdate 0xAE03, then the five subscriptions (`P/transport/Iap2WiredControlClient.kt:46-56`).
   - Wireless: the five subscriptions with no 0xAE03 (`P/transport/Iap2WirelessControlClient.kt:50-62`).
4. The five subscriptions go in this order (`Iap2Messages.kt:288-313`): 0x5000 StartNowPlayingUpdates, **0x5200 StartRouteGuidanceUpdates**, 0xAE00 StartPowerUpdates, 0x4157 StartCommunicationsUpdates, 0x4154 StartCallStateUpdates.
5. After that DiPlay waits for CarPlayAvailability 0x4300 and replies with 0x4301. 0x5200 is sent **before** any CarPlay session starts and does not depend on any navigation event.

Other points:

- DiPlay sends 0x5200 once per control session and never re-sends it.
- mib2q-carplay-rgi repeats it until the first route guidance message: a request sent while the
  iPhone restores a route can be accepted without a first update. `libcpnav` does the same. It also
  asks for parameter 3 (exit information), as both that project and MHI2-Carplay-Maps do, and uses
  component ID 16 as MHI2-Carplay-Maps does.
- **StopRouteGuidanceUpdates is 0x5203.** It is listed in parameter 6 and registered with no body (`Iap2Endpoint.kt:442-447`), but DiPlay never sends it. GitHub code search finds `STOP_ROUTE_GUIDANCE_UPDATES` and `0x5203` only in the catalog and the identification list.
- **[inferred]** By symmetry, 0x5203 probably carries the same parameter 0 u16 component ID. DiPlay does not show this.

---

## 4. Incoming updates

### 4.1 RouteGuidanceUpdate (0x5201), sent by the phone

The decoder is `P/hud/BydHudRouteState.kt:139-200`, plus
`P/hud/FceClusterOutput.kt:146-160` for state and source. **[read]**

| ID | Meaning (DiPlay's use) | Type / width as DiPlay reads it | Reference |
|---|---|---|---|
| 0x01 | RouteGuidanceState | u8 | `BydHudRouteState.kt:162`, `FceClusterOutput.kt:155` |
| 0x03 | Current road name | utf8, NUL-terminated | `BydHudRouteState.kt:163` |
| 0x05 | Estimated arrival, **Unix epoch seconds**; 0 means absent | u64 BE (needs ≥ 8 bytes) | `:164`; used as `*1000` ms in `P/hud/BydHudArrival.kt:48` |
| 0x06 | Time remaining to destination, seconds | u64 BE | `:165-168` |
| 0x07 | Distance remaining to destination, metres | u32 BE | `:169` |
| 0x0A | **Distance to next maneuver, metres** | u32 BE | `:170-172` |
| 0x0D | Current maneuver list: indexes into the 0x5202 maneuvers; DiPlay uses the **first** entry as the active maneuver | u16 list (can be empty) | `:173-176`, `:193-197` |
| 0x13 | Source name: the nav app's display name, e.g. "Google Maps", "Waze" | utf8; `""` means navigation ended | `FceClusterOutput.kt:156`, `:134`; `T/hud/RouteGuidanceTallyTest.kt:15-18,41` |

RouteGuidanceState values, from `FceClusterOutput.kt:188-189` and `BydHudRouteState.kt:180-183`. **[read]**

| Value | State |
|---|---|
| 0 | NoRouteSet (ends the route) |
| 1 | RouteSet |
| 2 | Arrived (ends the route) |
| 3 | Loading |
| 4 | Locating |
| 5 | Rerouting |
| 6 | ProceedToRoute |

DiPlay treats {1,3,4,5,6} as active. The comment lists these names in that order.

**Distance units.** DiPlay treats 0x0A and 0x07 as metres. It does **not** decode any
display-string or display-units parameters. Its widget and cluster code do their own formatting
(`P/hud/FceClusterOutput.kt:225-233`, `common/.../NavigationWidget.kt:124-127`). Test:
`tlv(0x0a, 0,0,1,44)` gives `distanceMeters == 300` (`T/hud/BydHudRouteStateTest.kt:134,141`).

### 4.2 RouteGuidanceManeuverUpdate (0x5202), sent by the phone

The decoder is `P/hud/BydHudRouteState.kt:202-217`. **[read]**

| ID | Meaning | Type | Reference |
|---|---|---|---|
| 0x01 | Maneuver index: the key that 0x5201 parameter 0x0D refers to | u16 | `:209` |
| 0x03 | ManeuverType (enum in §5) | u8 | `:210` |
| 0x04 | After-maneuver road name: the road you turn onto. DiPlay prefers it and falls back to 0x5201's 0x03 when it is empty | utf8 | `:211`, `:136-137` |
| 0x08 | Driving side: **0 = right-hand traffic (the default when absent), 1 = left-hand** | u8 | `:205`, `:212`; `P/hud/BydManeuverCodes.kt:25` |

A maneuver is stored only when both 0x01 and 0x03 are present (`:215`).

DiPlay derives roundabout exits from the maneuver type: types 28..46, with **exit number = type −
27** (`P/hud/BydClusterFrame.kt:36-38`, `P/hud/BydManeuverCodes.kt:28-34`). DiPlay does **not**
read any junction, angle or description parameters.

### 4.3 LaneGuidanceInfoUpdate (0x5204), sent by the phone

The parser is `P/iap2/message/Iap2LaneGuidance.kt:6-56`. A real capture is in
`T/iap2/message/Iap2LaneGuidanceTest.kt:6-26`. **[read]**

Outer parameters:

| ID | Meaning | Type |
|---|---|---|
| 0 | Component ID; the phone echoes **42** | u16 |
| 1 | Lane guidance index | u16 |
| 2 | One lane (repeated, one per lane) | group |

Fields inside each lane group (parameter 2):

| ID | Field | Type / values |
|---|---|---|
| 0 | Lane index | u16 |
| 1 | Status | u8; **2 = recommended** (measured on the car) |
| 2 | Angle | i16, signed degrees: 0 is straight, + is right, − is left |
| 3 | Highlight angle | i16, optional |

An empty 0x5204 payload clears the lane strip (`T/glance/CarPlayGlanceTest.kt:144-150`).

The capture: Apple Maps, three lanes, with the third lane recommended and highlighted at 90°.

```
00 06 00 00 00 2a                                   comp=42
00 06 00 01 00 00                                   laneGuidanceIndex=0
00 15 00 02 | 00 06 00 00 00 00 | 00 05 00 01 00 | 00 06 00 02 ff a6           lane0 st=0 a=-90
00 15 00 02 | 00 06 00 00 00 01 | 00 05 00 01 00 | 00 06 00 02 00 00           lane1 st=0 a=0
00 1b 00 02 | 00 06 00 00 00 02 | 00 05 00 01 02 | 00 06 00 02 00 00 | 00 06 00 03 00 5a   lane2 st=2 a=0 hl=90
```

### 4.4 Example frames

The examples are built from the values in DiPlay's tests (`T/glance/CarPlayGlanceTest.kt:38-39`).
The bytes are computed.

- **0x5202:** index 7, type 2 (right turn), after-road "Main Street":
  ```
  40 40 00 21 52 02  00 06 00 01 00 07  00 05 00 03 02  00 10 00 04 4d 61 69 6e 20 53 74 72 65 65 74 00
  ```
- **0x5201:** state 1, distance to next maneuver 350 m, current list [7]:
  ```
  40 40 00 19 52 01  00 05 00 01 01  00 08 00 0a 00 00 01 5e  00 06 00 0d 00 07
  ```
- **0x5201** from a source-only app, such as Google Maps on an older iPhone:
  ```
  40 40 00 1b 52 01  00 05 00 01 01  00 10 00 13 47 6f 6f 67 6c 65 20 4d 61 70 73 00
  ```

### 4.5 0x5201/0x5202 parameters DiPlay does not decode

These IDs are not from DiPlay. luka-dev/mib2q-carplay-rgi has the same IDs and meanings from the
iPhone's own code (iOS 26.6, its `docs/cluster-and-rgi/IAP2_ROUTE_GUIDANCE_TLVS.md`). We have no
capture of our own yet. `libcpnav` uses only 0x0B of 0x5202.

**Exit angle (0x5202 parameter 0x0B):** degrees from straight on, 0 straight, positive right,
negative left, up to 180 either way. 1000 and -1000 mean none. MHI2-Carplay-Maps and
mib2q-carplay-rgi both draw roundabout exits from it in cars.

**0x5201:**

| ID | Name |
|---|---|
| 0 | RouteGuidanceDisplayComponentIDs (u16) |
| 2 | ManeuverState (enum) |
| 4 | DestinationName (utf8) |
| 8 | DistanceRemainingDisplayStr (utf8) |
| 9 | DistanceRemainingDisplayUnits (enum) |
| 11 | DistanceToNextManeuverDisplayStr (utf8) |
| 12 | DistanceToNextManeuverDisplayUnits (enum) |
| 14 | ManeuverCount (u16) |
| 15 | VisibleInApp (bool) |
| 16 | LaneGuidanceIndex (u16) |
| 17 | LaneGuidanceTotalCount (u16) |
| 18 | LaneGuidanceShowing (bool) |
| 20 | SourceSupportsRouteGuidance (bool) |

The units enum, as I remember it: 0 km, 1 miles, 2 m, 3 yards, 4 ft.

**0x5202:**

| ID | Name |
|---|---|
| 0 | RouteGuidanceDisplayComponentIDs (u16) |
| 2 | ManeuverDescription (utf8) |
| 5 | DistanceBetweenManeuver (u32) |
| 6 | DistanceBetweenManeuverDisplayStr (utf8) |
| 7 | DistanceBetweenManeuverDisplayUnits (enum) |
| 9 | JunctionType (0 intersection, 1 roundabout) |
| 10 | JunctionElementAngle (i16 list) |
| 11 | JunctionElementExitAngle (i16) |
| 12 | LinkedLaneGuidanceInfo |
| 13 | ExitInfo |

---

## 5. RouteGuidanceManeuverType (0x5202 parameter 0x03, u8)

DiPlay never names the individual values. It groups them the same way in five places, and the
"DiPlay group" column below is taken directly from that code:

- `P/hud/FceClusterOutput.kt:200-223`
- `P/hud/BydManeuverCodes.kt:26-50`
- `P/hud/BydClusterFrame.kt:29-55`
- `common/src/main/java/com/shilapi/xcertplay/NavigationWidget.kt:110-121`
- `T/hud/FceManeuverCodesTest.kt:21-55`, which says "keep and highway changes use the slight arrows" and "arrivals show the flag and roads show straight"

**[read]** for the groups. The **Apple name** column is **[inferred]** from Apple's iAP2 enum. It
fits every DiPlay grouping.

| Value | Apple name [inferred] | DiPlay group [read] |
|---|---|---|
| 0 | NoTurn | none / no arrow |
| 1 | LeftTurn | left |
| 2 | RightTurn | right |
| 3 | StraightAhead | straight |
| 4 | UTurn | U-turn (left for RHT, right when drivingSide=1) |
| 5 | FollowRoad | straight |
| 6 | EnterRoundabout | roundabout enter |
| 7 | ExitRoundabout | roundabout exit |
| 8 | OffRamp | straight |
| 9 | OnRamp | straight |
| 10 | ArriveEndOfNavigation | destination |
| 11 | StartRoute | straight |
| 12 | ArriveAtDestination | destination |
| 13 | KeepLeft | slight left |
| 14 | KeepRight | slight right |
| 15 | EnterFerry | straight (FCE/widget); none (BYD maps) |
| 16 | ExitFerry | straight (FCE/widget); none (BYD maps) |
| 17 | ChangeFerry | straight (FCE/widget); none (BYD maps) |
| 18 | StartRouteWithUTurn | U-turn |
| 19 | UTurnAtRoundabout | U-turn |
| 20 | LeftTurnAtEnd | left |
| 21 | RightTurnAtEnd | right |
| 22 | HighwayOffRampLeft | slight left |
| 23 | HighwayOffRampRight | slight right |
| 24 | ArriveAtDestinationLeft | destination |
| 25 | ArriveAtDestinationRight | destination |
| 26 | UTurnWhenPossible | U-turn |
| 27 | ArriveEndOfDirections | destination |
| 28-46 | RoundaboutExit1 … RoundaboutExit19 | roundabout, **exit = value − 27**; DiPlay's clusters draw exits 1-10 and fall back to plain "enter roundabout" above 10 |
| 47 | SharpLeftTurn | sharp left |
| 48 | SharpRightTurn | sharp right |
| 49 | SlightLeftTurn | slight left |
| 50 | SlightRightTurn | slight right |
| 51 | ChangeHighway | straight |
| 52 | ChangeHighwayLeft | slight left |
| 53 | ChangeHighwayRight | slight right |
| ≥54 | unknown | no arrow; FCE test asserts 54 and 99 → NONE (`FceManeuverCodesTest.kt:52-55`) |

Roundabout handling and driving side:

- In left-hand traffic (drivingSide = 1), DiPlay uses clockwise roundabout glyphs (`BydClusterFrame.kt:37`, `:48-49`).
- In left-hand traffic, DiPlay uses a separate Gaode exit base of 34 + exit, against 24 + exit for right-hand traffic (`BydManeuverCodes.kt:22-34`).

---

## 6. Gotchas DiPlay documents

1. **Road names need the length caps.** "Without these limits the iPhone may omit road names from 0x5201/0x5202" (`Iap2IdentificationClient.kt:393`). Send sub-params 2 and 4 of group 30. **[read]**
2. **Lane guidance needs two things.** The phone sends 0x5204 only if (a) group 30 carries sub-params 7 (MaxLaneGuidanceDescriptionLength) and 8 (MaxLaneGuidanceStorageCapacity), and (b) 0x5204 is listed in parameter 7. "Without these two it stays silent and no lane data arrives at all" (`Iap2IdentificationClient.kt:397-400`; commit `e358f24`; `Iap2RouteGuidanceSubscriptionTest.kt:30`). **[read]**
3. **Component ID must match.** The 0x5200 parameter 0 uses the same ID that group 30 declares (42). The test is named `startRouteGuidanceUpdatesRequestsDeclaredComponent` (`Iap2RouteGuidanceSubscriptionTest.kt:51`), and the phone echoes 42 in 0x5204 parameter 0. **[read]** DiPlay never tests a mismatch. That the phone would ignore one is **[inferred]**.
4. **The order is identify → authenticate → subscribe.** DiPlay sends 0x5200 only after IdentificationAccepted (0x1D02) and AuthenticationSucceeded (0xAA05). See §3.2. **[read]**
5. **0x5202 details are sent once per maneuver and never resent.** 0x5201's list (0x0D) refers to them by index later. Cache maneuvers by index. 0x5202 can arrive before the 0x5201 that makes it current; the tests send 0x5202 first. "The iPhone lists the same maneuver again without resending its 0x5202 details" (`T/hud/BydHudRouteStateTest.kt:155`; `BydHudRouteState.kt:185-187`). **[read]**
6. **Each 0x5201 is partial.** Each update carries only some parameters, so keep the last known value of each (`FceClusterOutput.kt:127-129`). DiPlay's parser only overwrites the fields that are present. **[read]**
7. **Brief empty current list.** "The iPhone briefly sends an empty current list every few seconds and while rerouting." This is parameter 0x0D with a zero-length payload. DiPlay keeps the last maneuver and hides it only after 3 s (`BydHudRouteState.kt:185-191`, `EMPTY_LIST_HIDE_NS = 3 s` `:262`). **[read]**
8. **Route end.** Only state 0 (NoRouteSet) and state 2 (Arrived) end the route (`BydHudRouteState.kt:180-183`). Two caveats:
   - A wireless handoff or teardown often sends NoRouteSet while the session is coming back, so DiPlay's overlay keeps the card (`:38-46`).
   - A driver who cancels the route also produces NoRouteSet, so the overlay hides after 5 s if guidance does not resume (`NO_ROUTE_HIDE_NS` `:263`; #511). **[read]**
9. **Stale guidance.** DiPlay treats the route as stale after 30 s with no 0x5201 (`STALE_ROUTE_NS` `:261`). 0x5201 normally repeats about every second (`P/transport/Iap2RxLog.kt:4-5`). **[read]**
10. **Source-only apps.** Google Maps on an older iPhone "sent only its source name and 'no route guidance'" and no maneuvers. DiPlay still treats a non-empty source name (0x13) as "navigation active", and an empty source name `""` as "navigation ended" (commit `8fb5290`; `docs/BYD_NAVIGATION.md:23`; `FceClusterOutput.kt:124-144`). **[read]**
11. **Older iOS rejects identification** if parameter 6 or 7 lists messages it does not know. iOS 13.6.1 rejected 0x4300/0x4301. IdentificationRejected (0x1D03) parameters 6 and 7 then carry the rejected message IDs as u16 BE values. DiPlay re-sends identification once without them (commit `87e8956`; `Iap2IdentificationClient.kt:184-187`, `:220-226`, `:251-299`). **[read]**
12. **Strict TLV check.** DiPlay drops the whole 0x5201 or 0x5202 frame if any parameter length is below 4 or runs past the end (`BydHudRouteState.kt:66`, `:228-237`). **[read]**
13. **Unknown maneuvers show no arrow.** "A wrong arrow at a real turn is worse than none" (`FceClusterOutput.kt:196-198`; release notes 0.2.11). **[read]**
14. **Wireless.** Group 30 is declared on both the Bluetooth bootstrap link and the Wi-Fi runtime iAP2 tunnel. Only location and vehicle data are removed from the Bluetooth link (`Iap2IdentificationClient.kt:118-136`). **[read]**

### Where DiPlay consumes these frames

The control client forwards every frame that is not a control message through `onIncoming`
(`Iap2WiredControlClient.kt:138-142`). `shared/src/main/java/com/shilapi/xcertplay/orchestration/CarPlayController.kt`
(`onRouteFrame`) then passes each frame to `RouteGuidanceTally`, `BydNavigationOutputs` and
`CarPlayGlance.onFrame`. I found this with GitHub code search and did not read that file in full.

---

## 7. Implications for an mm-ipod hook

**[inferred]** Everything in this section is my inference. What was built, and what the unit's driver
really does, is in `mm-ipod-hook.md`.

- **Identification must carry:**
  - Parameter 30 with at least sub-params 0 and 1. Add 2 and 4 to get road names, and 7 and 8 to get lanes.
  - 0x5200 (and 0x5203) in parameter 6.
  - 0x5201, 0x5202 and 0x5204 in parameter 7.

  If mm-ipod builds its own 0x1D01, these must be added to it. Adding them only to the later traffic is not enough.
- **Subscribing:** after 0xAA05 and 0x1D02, send exactly `40 40 00 14 52 00 00 06 00 00 00 2a 00 04 00 01 00 04 00 02`, with your own component ID in place of `00 2a` if it differs from 42.
- **Decoding:** parse 0x5201 and 0x5202 as flat TLV lists with the IDs in §4. Keep a per-index maneuver cache, and resolve the active maneuver as `cache[0x5201.0x0D[0]]`.
