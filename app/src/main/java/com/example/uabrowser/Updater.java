package com.example.uabrowser;

import android.app.*;
import android.content.*;
import android.net.Uri;
import android.widget.Toast;
import java.io.*;
import java.net.*;
import org.json.*;

/** Hỏi GitHub Releases xem có bản mới không. Tag có dạng b<versionCode>. */
public class Updater {
    public static void check(final Activity a, final String repo, final int current, final boolean manual) {
        new Thread(new Runnable() {
            public void run() {
                int latest = 0;
                String url = null;
                try {
                    HttpURLConnection c = (HttpURLConnection) new URL("https://api.github.com/repos/" + repo + "/releases/latest").openConnection();
                    c.setConnectTimeout(8000);
                    c.setReadTimeout(8000);
                    BufferedReader r = new BufferedReader(new InputStreamReader(c.getInputStream(), "UTF-8"));
                    StringBuilder s = new StringBuilder();
                    for (String line; (line = r.readLine()) != null; ) s.append(line);
                    r.close();
                    JSONObject o = new JSONObject(s.toString());
                    latest = Integer.parseInt(o.getString("tag_name").substring(1));
                    url = o.getJSONArray("assets").getJSONObject(0).getString("browser_download_url");
                } catch (Exception ignored) { }
                final int found = latest;
                final String link = url;
                a.runOnUiThread(new Runnable() {
                    public void run() {
                        if (a.isFinishing()) return;
                        if (link != null && found > current) {
                            new AlertDialog.Builder(a).setTitle("Có bản mới " + found)
                                .setMessage("Tải file APK rồi mở để cài đè.")
                                .setPositiveButton("Tải về", new DialogInterface.OnClickListener() {
                                    public void onClick(DialogInterface d, int w) {
                                        try { a.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(link))); }
                                        catch (Exception e) { Toast.makeText(a, "Không mở được liên kết", Toast.LENGTH_SHORT).show(); }
                                    }
                                }).setNegativeButton("Để sau", null).show();
                        } else if (manual) {
                            Toast.makeText(a, link == null ? "Không kiểm tra được cập nhật" : "Bạn đang dùng bản mới nhất", Toast.LENGTH_SHORT).show();
                        }
                    }
                });
            }
        }).start();
    }
}
