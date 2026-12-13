package net.kdt.pojavlaunch.modloaders;

import net.kdt.pojavlaunch.Tools;
import net.kdt.pojavlaunch.utils.DownloadUtils;

import java.io.File;
import java.io.IOException;
import java.util.List;

/**
 * Downloads the OptiFine mod jar (not the installer profile) into the instance mods folder.
 * Used by the Forge + OptiFine combined install flow.
 */
public final class OptiFineModDownloader {
    private OptiFineModDownloader() {}

    public static File download(String minecraftVersion) throws IOException {
        OptiFineUtils.OptiFineVersions versions = OptiFineUtils.downloadOptiFineVersions();
        if (versions == null) throw new IOException("无法获取 OptiFine 版本列表");

        OptiFineUtils.OptiFineVersion selected = null;
        for (int i = 0; i < versions.minecraftVersions.size(); i++) {
            String groupVersion = versions.minecraftVersions.get(i);
            if (!groupVersion.equals(minecraftVersion) && !groupVersion.startsWith(minecraftVersion + " ")) continue;
            List<OptiFineUtils.OptiFineVersion> group = versions.optifineVersions.get(i);
            if (group != null && !group.isEmpty()) {
                selected = group.get(0);
                break;
            }
        }
        if (selected == null || selected.downloadUrl == null) {
            throw new IOException("没有适配 Minecraft " + minecraftVersion + " 的 OptiFine");
        }

        String directUrl = OFDownloadPageScraper.run(selected.downloadUrl);
        if (directUrl == null || directUrl.isEmpty()) throw new IOException("OptiFine 下载地址解析失败");

        String patch = selected.versionName == null ? "latest" : selected.versionName;
        int underscore = patch.lastIndexOf('_');
        if (underscore >= 0) patch = patch.substring(underscore + 1);
        String fileName = "OptiFine_" + minecraftVersion + "_" + patch + ".jar";
        File modsDir = new File(Tools.DIR_GAME_HOME, "mods");
        File target = new File(modsDir, fileName);
        if (target.isFile() && target.length() > 0) return target;

        modsDir.mkdirs();
        File part = new File(modsDir, fileName + ".part");
        try {
            DownloadUtils.downloadFileMonitored(directUrl, part, new byte[8192],
                    (curr, max) -> { });
            if (!part.renameTo(target)) {
                java.nio.file.Files.copy(part.toPath(), target.toPath(),
                        java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                part.delete();
            }
            return target;
        } catch (IOException e) {
            part.delete();
            throw e;
        }
    }
}
