import { registerPlugin } from "@capacitor/core";

export interface VersionInfo {
  versionCode: number;
  versionName: string;
  /** running on one of Google's automated test devices (Firebase Test Lab or a Google emulator image) */
  isGoogleTestDevice: boolean;
}
export interface VersionPlugin {
  getCurrent(): Promise<VersionInfo>;
}

const Version = registerPlugin<VersionPlugin>("Version", {
  web: () => import("./versionWebPlugin").then((m) => new m.VersionWeb()),
});

export default Version;
