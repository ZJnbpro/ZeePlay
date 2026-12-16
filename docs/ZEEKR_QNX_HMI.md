# Zeekr 001: how the cluster / HUD (QNX) shows navigation

Interoperability notes from the 001 firmware (oem_qnx, ZeekrBaseMap V1230, ecarx.adaptapi). No vendor code is copied.

## Path
1. Android: `INaviInteraction` (ecarx.adaptapi) turns each call into JSON
   `{"domain":"Navi","id":"NAVI_UPDATE_NAVIGATION_INFO_NOTIFY","payload":{...}}` and sends it with
   `AdaptInternalManager.set("Navi", id, json)`. Fire-and-forget: no request or ack from the cluster.
2. QNX: `/usr/bin/fdbus_com_service` maps the ids to `NAVI_OUT_TO_CLUSTER_*` fdbus messages.
3. QNX HMI: Tuanjie (Unity) IL2CPP app `/usr/hmi/hmi` (GameAssembly.so + global-metadata.dat, metadata v31,
   Unity 2022.3.62 layout). Messages arrive as `Hmi_MsgID` + key/value pairs (protobuf).

The only callbacks from the cluster are actions (route home/work, address search), the projection state and
the DIM card choice; nothing has to be subscribed for the arrows or the times.

## Messages
- `NaviInfoData` (1406), keys `MsgKey_NaviInfo`: 0 status, **1 TurnId**, 2 next point name, 3 distance to it,
  4 distance to destination, 5 ETA (s left), 6 driving direction, ..., 9..29 lanes, 34/35 exit number/direction,
  38 road type, 40/41 service area, 42 distance unit.
- `NaviEtaInfo` (1432), keys `MsgKey_NaviETAInfo`: 1 remain time (s), 2/3 **arrive time high/low** (epoch ms,
  64-bit split), 4 remain distance (m). Sent by `INaviInteraction.updateETAInfo` (the stock
  `NaviControllerProxy`: arriveTime = now + remain * 1000).
- `NaviShowetainfo` (1422), keys `MsgKey_NaviShowETAInfo`: is-show, distance, time left h/min, **arrival h/min**,
  next-day count. This is what the HUD ETA (`DataTBT.UpdateHUDETAInfo` -> `DataUIEta.OnArrivingTimeData`) shows.
  With no arrive time (0) it showed 2:00 = epoch 0 in Kyiv.

## Arrow
`ModuleNavi.UpDateNaviData`: NaviInfo key 1 (TurnId) is stored as-is as `ArriveId` and sent to the HUD
(`DataUINaviTbt.OnArriveIdChange`), which calls `UIElementNaviTBT.SetIcon(id)`: sprite `"icon_" + id` from the
atlas `tbt_5.0/72`; 0 = no icon. No table in between: the id is the picture number (100 + AMap maneuver,
121..140 roundabout exits), the same as `qnx_resource/hmi/hud_hmi/.../tbt/<id>.png` and the stock
`IconIdMapUtil.getDimManeuverId`.

## Tools
Cpp2IL 2022.1.0-pre.21 (`--force-unity-version 2022.3.62 --output-as diffable-cs`) for the class/field list;
method addresses from the code registration (0x6576A78) code-gen modules, and aarch64 objdump with
metadata-usage decoding for string literals.
