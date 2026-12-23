# 3D avatar foundation

The 3D editor uses Filament 1.75.1 and loads `avatar/dev_base.glb`; GitHub Actions downloads the development asset before Gradle builds. Camera analysis uses MediaPipe FaceLandmarker in IMAGE mode, and photo-picker content is decoded in memory. Camera frames and imported photos are not written to app storage. MediaPipe provides face landmarks and blendshape/head-pose measurements; it does **not** generate a complete Bitmoji or a 3D likeness. DUO maps measurements to suggested style values that users can correct manually. The final visual likeness depends on the replacement Blender asset and its rig/material setup.

## Blender asset contract

Export the replacement as a binary glTF 2.0 file at `app/src/main/assets/avatar/dev_base.glb`. Keep a centered, forward-facing character at the origin with a consistent scale and a camera-facing front along local `-Z`. Include a root node named `AvatarRoot`, with separately named nodes for `Head`, `Hair`, `Eyes`, `Eyebrows`, `Nose`, `Mouth`, `Torso`, `Arms`, `Legs`, `Shoes`, and optional accessory meshes. If the asset offers discrete mesh variants, name renderable nodes `<Part>_<index>` (for example `HairStyle_0`, `FaceShape_2`, `Eyes_1`, or `Outfit_3`) so the controller can switch their visibility from the selected option. Use materials named `Skin`, `Hair`, `Eyes`, `Brows`, `Outfit`, `Shoes`, and `Accessories`; expose a `baseColorFactor` or `baseColor` RGBA parameter for each tintable PBR material. If facial variation is modeled as morph targets, use the names `Smile`, `Blink`, and `Mouth_Open`. Keep optional geometry and morph targets valid when omitted; the sample CesiumMan has no stylized facial parts, so it remains the loaded base mesh while unsupported feature controls are stored and synced for a later compatible asset.

The development file is fetched from the Khronos glTF Sample Assets repository and is not included in the repository. The MediaPipe model is similarly downloaded by CI into `app/src/main/assets/mediapipe/face_landmarker.task`.

## Persistence and sync

`Avatar3dConfig` is stored as JSON in app-private SharedPreferences and synced as an optional `avatar3d` map on `users/{uid}` with Firestore merge semantics. Firestore rules validate the map and retain the existing user profile fields. A paired partner can read the field through the same active-pair profile read as the existing avatar. Face photos are never included in this data.
