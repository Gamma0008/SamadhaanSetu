// Mobile compression before the R2 PUT (spec only, not built).
// Runtime: expo-image-manipulator 12.0 (pinned on install).
// A 5MB phone photo becomes ~800KB 720p JPEG, which is what survives 2G.
import * as ImageManipulator from "expo-image-manipulator";

export async function compressForR2(uri: string): Promise<string> {
  const res = await ImageManipulator.manipulateAsync(
    uri,
    [{ resize: { width: 1280 } }],
    { compress: 0.75, format: ImageManipulator.SaveFormat.JPEG },
  );
  return res.uri; // 5MB -> 800KB 720p mozjpeg equiv
}
// Note: Real mozjpeg is native, expo-manipulator is JS equiv for demo
