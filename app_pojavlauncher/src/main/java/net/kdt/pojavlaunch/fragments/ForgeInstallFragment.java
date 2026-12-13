package net.kdt.pojavlaunch.fragments;

import android.content.Context;
import android.content.Intent;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.Toast;
import android.widget.ExpandableListAdapter;

import androidx.annotation.NonNull;

import net.kdt.pojavlaunch.JavaGUILauncherActivity;
import net.kdt.pojavlaunch.R;
import net.kdt.pojavlaunch.Tools;
import net.kdt.pojavlaunch.modloaders.ForgeDownloadTask;
import net.kdt.pojavlaunch.modloaders.ForgeUtils;
import net.kdt.pojavlaunch.modloaders.ForgeVersionListAdapter;
import net.kdt.pojavlaunch.modloaders.ModloaderListenerProxy;
import net.kdt.pojavlaunch.modloaders.OptiFineModDownloader;

import java.io.File;
import java.io.IOException;
import java.util.List;

public class ForgeInstallFragment extends ModVersionListFragment<List<String>> {
    public static final String TAG = "ForgeInstallFragment";
    private static final int REQUEST_INSTALL_FORGE = 0x4F46;
    private CheckBox mOptiFineCheckBox;
    private String mSelectedForge;

    public ForgeInstallFragment() {
        super(TAG);
    }

    @Override
    public void onAttach(@NonNull Context context) {
        super.onAttach(context);
    }

    @Override
    public void onViewCreated(@NonNull View view, android.os.Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        mOptiFineCheckBox = new CheckBox(requireContext());
        mOptiFineCheckBox.setText("同时安装 OptiFine（Forge 安装完成后放入 mods）");
        if (view instanceof LinearLayout) {
            ((LinearLayout) view).addView(mOptiFineCheckBox, 1);
        }
    }

    @Override
    public void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQUEST_INSTALL_FORGE) return;
        if (mOptiFineCheckBox == null || !mOptiFineCheckBox.isChecked() || mSelectedForge == null) return;
        final String minecraftVersion = mSelectedForge.split("-")[0];
        new Thread(() -> {
            try {
                OptiFineModDownloader.download(minecraftVersion);
                Tools.runOnUiThread(() -> Toast.makeText(requireContext(),
                        "Forge 已安装，OptiFine 已放入 mods", Toast.LENGTH_LONG).show());
            } catch (Throwable e) {
                Tools.runOnUiThread(() -> Toast.makeText(requireContext(),
                        "OptiFine 下载失败：" + e.getMessage(), Toast.LENGTH_LONG).show());
            }
        }).start();
    }

    @Override
    public int getTitleText() {
        return R.string.forge_dl_select_version;
    }

    @Override
    public int getNoDataMsg() {
        return R.string.forge_dl_no_installer;
    }

    @Override
    public List<String> loadVersionList() throws IOException {
        return ForgeUtils.downloadForgeVersions();
    }

    @Override
    public ExpandableListAdapter createAdapter(List<String> versionList, LayoutInflater layoutInflater) {
        return new ForgeVersionListAdapter(versionList, layoutInflater);
    }

    @Override
    public Runnable createDownloadTask(Object selectedVersion, ModloaderListenerProxy listenerProxy) {
        mSelectedForge = (String) selectedVersion;
        return new ForgeDownloadTask(listenerProxy, (String) selectedVersion);
    }

    @Override
    public void onDownloadFinished(Context context, File downloadedFile) {
        Intent modInstallerStartIntent = new Intent(context, JavaGUILauncherActivity.class);
        ForgeUtils.addAutoInstallArgs(modInstallerStartIntent, downloadedFile, true);
        requireActivity().startActivityForResult(modInstallerStartIntent, REQUEST_INSTALL_FORGE);
    }
}
