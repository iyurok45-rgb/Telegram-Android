package org.telegram.ui;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.R;
import org.telegram.saiko.PluginManager;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

public class PluginCenterActivity extends BaseFragment {

    private static final int REQUEST_IMPORT_PLUGIN = 701;
    private static final int MAX_PLUGIN_SIZE = 262144;

    private LinearLayout pluginsContainer;
    private String pendingPluginName;
    private String pendingPluginCode;

    public PluginCenterActivity() {
        super();
    }

    @Override
    public View createView(Context context) {
        actionBar.setBackButtonImage(R.drawable.ic_ab_back);
        actionBar.setAllowOverlayTitle(true);
        actionBar.setTitle("SaikoGram Plugin Center");
        actionBar.setAddToContainer(false);
        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
            @Override
            public void onItemClick(int id) {
                if (id == -1) {
                    finishFragment();
                }
            }
        });

        FrameLayout root = new FrameLayout(context);
        root.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundGray));

        LinearLayout page = new LinearLayout(context);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(AndroidUtilities.dp(16), AndroidUtilities.dp(72),
                AndroidUtilities.dp(16), AndroidUtilities.dp(24));

        ScrollView scrollView = new ScrollView(context);
        scrollView.setFillViewport(true);
        scrollView.addView(page, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        root.addView(scrollView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));

        TextView warning = new TextView(context);
        warning.setText("Плагины запускают JavaScript-код внутри приложения и могут получать доступ к его Java API и локальным данным. Импортируй и запускай только код из источников, которым доверяешь.");
        warning.setTextSize(14);
        warning.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText));
        warning.setPadding(AndroidUtilities.dp(14), AndroidUtilities.dp(12),
                AndroidUtilities.dp(14), AndroidUtilities.dp(12));
        warning.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundWhite));
        page.addView(warning, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        Button importButton = new Button(context);
        importButton.setText("Импортировать .js файл");
        page.addView(importButton, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        importButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                openPluginPicker();
            }
        });

        Button refreshButton = new Button(context);
        refreshButton.setText("Обновить список");
        LinearLayout.LayoutParams refreshParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        refreshParams.topMargin = AndroidUtilities.dp(6);
        page.addView(refreshButton, refreshParams);
        refreshButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                refreshPlugins();
            }
        });

        TextView heading = new TextView(context);
        heading.setText("УСТАНОВЛЕННЫЕ ПЛАГИНЫ");
        heading.setTextSize(13);
        heading.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText2));
        heading.setPadding(0, AndroidUtilities.dp(22), 0, AndroidUtilities.dp(10));
        page.addView(heading, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        pluginsContainer = new LinearLayout(context);
        pluginsContainer.setOrientation(LinearLayout.VERTICAL);
        page.addView(pluginsContainer, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        root.addView(actionBar, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                AndroidUtilities.dp(56),
                Gravity.TOP));

        fragmentView = root;
        refreshPlugins();
        return fragmentView;
    }

    private void openPluginPicker() {
        if (getParentActivity() == null) {
            return;
        }

        try {
            Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            intent.setType("*/*");
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            getParentActivity().startActivityForResult(intent, REQUEST_IMPORT_PLUGIN);
        } catch (Exception e) {
            Toast.makeText(getParentActivity(), "Не удалось открыть выбор файлов", Toast.LENGTH_SHORT).show();
        }
    }

    @Override
    public void onActivityResultFragment(int requestCode, int resultCode, Intent data) {
        super.onActivityResultFragment(requestCode, resultCode, data);

        if (requestCode != REQUEST_IMPORT_PLUGIN || resultCode != Activity.RESULT_OK
                || data == null || data.getData() == null || getParentActivity() == null) {
            return;
        }

        Uri uri = data.getData();
        try {
            String displayName = getDisplayName(uri);
            if (displayName == null || !displayName.toLowerCase().endsWith(".js")) {
                showMessage("Выбери JavaScript-файл с расширением .js.");
                return;
            }

            String name = displayName.substring(0, displayName.length() - 3);
            name = name.replaceAll("[^A-Za-z0-9_-]", "_");
            if (name.length() == 0) {
                showMessage("Не удалось определить имя плагина из файла.");
                return;
            }
            if (name.length() > 40) {
                name = name.substring(0, 40);
            }

            String code = readPlugin(uri);
            if (code.trim().length() == 0) {
                showMessage("Файл пустой.");
                return;
            }

            pendingPluginName = name;
            pendingPluginCode = code;
            showInstallConfirmation();
        } catch (Exception e) {
            showMessage("Не удалось прочитать файл: " + e.getMessage());
        }
    }

    private String getDisplayName(Uri uri) {
        Cursor cursor = null;
        try {
            cursor = getParentActivity().getContentResolver().query(
                    uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null);
            if (cursor != null && cursor.moveToFirst()) {
                int index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (index >= 0) {
                    return cursor.getString(index);
                }
            }
        } catch (Exception ignored) {
        } finally {
            if (cursor != null) {
                cursor.close();
            }
        }

        String last = uri.getLastPathSegment();
        return last == null ? null : last;
    }

    private String readPlugin(Uri uri) throws Exception {
        InputStream input = getParentActivity().getContentResolver().openInputStream(uri);
        if (input == null) {
            throw new Exception("файл недоступен");
        }

        ByteArrayOutputStream output = new ByteArrayOutputStream();
        try {
            byte[] buffer = new byte[4096];
            int count;
            int total = 0;
            while ((count = input.read(buffer)) != -1) {
                total += count;
                if (total > MAX_PLUGIN_SIZE) {
                    throw new Exception("максимальный размер файла — 256 КБ");
                }
                output.write(buffer, 0, count);
            }
        } finally {
            input.close();
        }

        return new String(output.toByteArray(), StandardCharsets.UTF_8);
    }

    private void showInstallConfirmation() {
        if (getParentActivity() == null) {
            return;
        }

        new AlertDialog.Builder(getParentActivity())
                .setTitle("Запустить плагин?")
                .setMessage("Файл «" + pendingPluginName + ".js» будет установлен и его JavaScript-код будет выполнен внутри SaikoGram. Продолжай только если доверяешь источнику файла.")
                .setNegativeButton("Отмена", null)
                .setPositiveButton("Установить и запустить", (dialog, which) -> {
                    String error = PluginManager.installPluginFromUi(
                            pendingPluginName, pendingPluginCode);
                    if (error == null) {
                        Toast.makeText(getParentActivity(), "Плагин установлен: " + pendingPluginName,
                                Toast.LENGTH_SHORT).show();
                    } else {
                        showMessage("Не удалось установить плагин: " + error);
                    }
                    pendingPluginName = null;
                    pendingPluginCode = null;
                    refreshPlugins();
                })
                .show();
    }

    private void refreshPlugins() {
        if (pluginsContainer == null) {
            return;
        }

        pluginsContainer.removeAllViews();
        List<String> plugins = PluginManager.getInstalledPlugins();

        if (plugins == null || plugins.isEmpty()) {
            TextView empty = new TextView(getParentActivity());
            empty.setText("Пока нет установленных плагинов.");
            empty.setTextSize(14);
            empty.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText2));
            empty.setPadding(AndroidUtilities.dp(4), AndroidUtilities.dp(12),
                    AndroidUtilities.dp(4), AndroidUtilities.dp(12));
            pluginsContainer.addView(empty);
            return;
        }

        for (final String pluginName : plugins) {
            addPluginRow(pluginName);
        }
    }

    private void addPluginRow(final String pluginName) {
        Context context = getParentActivity();

        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(AndroidUtilities.dp(12), AndroidUtilities.dp(10),
                AndroidUtilities.dp(8), AndroidUtilities.dp(10));
        row.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundWhite));

        TextView name = new TextView(context);
        name.setText(pluginName);
        name.setTextSize(16);
        name.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText));
        name.setSingleLine(true);

        row.addView(name, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));

        Button remove = new Button(context);
        remove.setText("Удалить");
        row.addView(remove, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        remove.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                confirmRemove(pluginName);
            }
        });

        pluginsContainer.addView(row, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        View divider = new View(context);
        divider.setBackgroundColor(Theme.getColor(Theme.key_divider));
        pluginsContainer.addView(divider, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, AndroidUtilities.dp(1)));
    }

    private void confirmRemove(final String pluginName) {
        if (getParentActivity() == null) {
            return;
        }

        new AlertDialog.Builder(getParentActivity())
                .setTitle("Удалить плагин?")
                .setMessage("Удалить «" + pluginName + "» из SaikoGram?")
                .setNegativeButton("Отмена", null)
                .setPositiveButton("Удалить", (dialog, which) -> {
                    boolean removed = PluginManager.uninstallPluginFromUi(pluginName);
                    Toast.makeText(getParentActivity(),
                            removed ? "Плагин удалён" : "Не удалось удалить плагин",
                            Toast.LENGTH_SHORT).show();
                    refreshPlugins();
                })
                .show();
    }

    private void showMessage(String message) {
        if (getParentActivity() != null) {
            new AlertDialog.Builder(getParentActivity())
                    .setMessage(message)
                    .setPositiveButton("ОК", null)
                    .show();
        }
    }
}
