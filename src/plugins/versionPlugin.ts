import { registerPlugin } from "@capacitor/core";

export interface VersionInfo {
  versionCode: number;
  versionName: string;
  /** running on a Firebase Test Lab device, e.g. for a Google Play pre-launch report */
  isTestLab: boolean;
}
export interface VersionPlugin {
  getCurrent(): Promise<VersionInfo>;
}

const Version = registerPlugin<VersionPlugin>("Version", {
  web: () => import("./versionWebPlugin").then((m) => new m.VersionWeb()),
});

export default Version;
